package com.easynbt.editor.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import com.easynbt.core.world.BlockCatalog
import com.easynbt.core.world.ChunkReader
import com.easynbt.core.world.Dimension
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max

/**
 * Isometric 3D terrain renderer using the vanilla block textures.
 *
 * Performance strategy:
 *  - chunk columns are decoded once and cached in an LRU (panning / rotation
 *    only re-composes cached columns, no LevelDB reads);
 *  - distance-based LOD samples far chunks at 2x / 4x block steps;
 *  - [renderProgressive] loads chunks in small batches on a background
 *    dispatcher and emits partial frames so the UI updates immediately instead
 *    of freezing while the whole radius is decoded;
 *  - isometric face transforms are cached per texture + tile size.
 */
class VoxelRenderer(
    context: Context,
    private val reader: ChunkReader,
    private val blocks: BlockCatalog,
    private val texturePack: TexturePack? = null
) {

    private val textureCache = LruCache<String, Bitmap?>(128)
    private val faceCache = LruCache<String, Bitmap?>(128 * 3)
    private val columnCache = LruCache<ChunkColumnKey, List<Column>>(512)
    private val assets = context.assets
    private val reusablePath = Path()
    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    data class Column(val worldX: Int, val worldZ: Int, val y: Int, val name: String)
    private data class ChunkColumnKey(
        val chunkX: Int, val chunkZ: Int, val dimension: Int, val step: Int
    )

    /** Synchronous render (cached chunks are reused; missing chunks are loaded). */
    fun render(
        centerX: Int, centerZ: Int, radius: Int,
        dimension: Int = Dimension.OVERWORLD,
        rotation: Int = 0,
        tileW: Float = 16f
    ): Bitmap {
        val columns = loadColumns(centerX, centerZ, radius, dimension)
        return compose(columns, centerX, centerZ, rotation and 3, tileW)
    }

    /**
     * Progressive render: emits a frame after every batch of chunks so the UI
     * can show near terrain first while far chunks continue loading. Honours
     * coroutine cancellation via [isActive].
     */
    suspend fun renderProgressive(
        centerX: Int, centerZ: Int, radius: Int,
        dimension: Int = Dimension.OVERWORLD,
        rotation: Int = 0,
        tileW: Float = 16f,
        onFrame: suspend (Bitmap) -> Unit
    ): Bitmap = withContext(Dispatchers.Default) {
        val centerChunkX = centerX shr 4
        val centerChunkZ = centerZ shr 4
        val chunkRadius = (radius shr 4) + 1
        val tasks = ArrayList<ChunkColumnKey>()
        for (dx in -chunkRadius..chunkRadius) {
            for (dz in -chunkRadius..chunkRadius) {
                val cx = centerChunkX + dx
                val cz = centerChunkZ + dz
                val dist = max(abs(dx), abs(dz))
                val step = lodStep(dist)
                tasks.add(ChunkColumnKey(cx, cz, dimension, step))
            }
        }
        tasks.sortBy { max(abs(it.chunkX - centerChunkX), abs(it.chunkZ - centerChunkZ)) }

        val columns = ArrayList<Column>(tasks.size * 256)
        var last = compose(columns, centerX, centerZ, rotation and 3, tileW)
        onFrame(last)

        for (batch in tasks.chunked(4)) {
            if (!isActive) break
            for (key in batch) {
                columns.addAll(loadChunkColumns(key))
            }
            last = compose(columns, centerX, centerZ, rotation and 3, tileW)
            onFrame(last)
        }
        last
    }

    private fun lodStep(chunkDistance: Int): Int = when {
        chunkDistance <= 3 -> 1
        chunkDistance <= 7 -> 2
        else -> 4
    }

    private fun loadColumns(
        centerX: Int, centerZ: Int, radius: Int, dimension: Int
    ): List<Column> {
        val centerChunkX = centerX shr 4
        val centerChunkZ = centerZ shr 4
        val chunkRadius = (radius shr 4) + 1
        val result = ArrayList<Column>()
        for (dx in -chunkRadius..chunkRadius) {
            for (dz in -chunkRadius..chunkRadius) {
                val dist = max(abs(dx), abs(dz))
                result.addAll(loadChunkColumns(
                    ChunkColumnKey(centerChunkX + dx, centerChunkZ + dz, dimension, lodStep(dist))
                ))
            }
        }
        return result
    }

    private fun loadChunkColumns(key: ChunkColumnKey): List<Column> {
        columnCache.get(key)?.let { return it }
        val minY = if (key.dimension == Dimension.OVERWORLD) -64 else 0
        val baseX = key.chunkX shl 4
        val baseZ = key.chunkZ shl 4
        val out = ArrayList<Column>(256 / (key.step * key.step) + 1)
        var step = key.step
        for (lx in 0 until 16 step step) {
            for (lz in 0 until 16 step step) {
                // Align sampled coordinates to the step grid so panning does
                // not make the LOD columns jump around.
                val wx = baseX + (lx / step) * step
                val wz = baseZ + (lz / step) * step
                val h = reader.getHeight(wx shr 4, wz shr 4, key.dimension)
                    ?.height(wx and 15, wz and 15) ?: continue
                var y = max(h - 1, minY)
                var name = "minecraft:air"
                while (y >= minY) {
                    name = reader.getBlockName(wx, y, wz, key.dimension)
                    if (name != "minecraft:air" && name != "minecraft:cave_air" &&
                        name != "minecraft:void_air" && name != "minecraft:water" &&
                        name != "minecraft:flowing_water"
                    ) break
                    y--
                }
                if (name != "minecraft:air") out.add(Column(wx, wz, y, name))
            }
        }
        columnCache.put(key, out)
        return out
    }

    private fun compose(
        columns: List<Column>, centerX: Int, centerZ: Int,
        rotation: Int, tileW: Float
    ): Bitmap {
        val tileH = tileW / 2f
        val blockH = tileW

        val projected = columns.map { col ->
            val dx = col.worldX - centerX
            val dz = col.worldZ - centerZ
            val (rx, rz) = when (rotation) {
                1 -> -dz to dx
                2 -> -dx to -dz
                3 -> dz to -dx
                else -> dx to dz
            }
            Projected(rx, rz, col.y, col.name)
        }

        val minX = projected.minOfOrNull { it.rx - it.rz } ?: 0
        val maxX = projected.maxOfOrNull { it.rx - it.rz } ?: 0
        val minY = projected.minOfOrNull { it.rx + it.rz - it.y * 2 } ?: 0
        val maxY = projected.maxOfOrNull { it.rx + it.rz - it.y * 2 } ?: 0

        val padding = tileW * 2
        val width = ((maxX - minX) * tileW + padding * 2).toInt().coerceIn(64, 4096)
        val height = ((maxY - minY) * tileH + padding * 2 + blockH + tileW).toInt().coerceIn(64, 4096)

        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(0xFF87CEEB.toInt())

        // Painter's algorithm: far-to-near (low rx+rz), then bottom-to-top.
        val sorted = projected.sortedWith(compareBy({ it.rx + it.rz }, { it.y }))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        for (col in sorted) {
            val ox = (col.rx - col.rz) * tileW - minX * tileW + padding
            val oy = (col.rx + col.rz) * tileH - col.y * blockH - minY * tileH + padding

            val base = blocks.color(col.name)
            val tex = loadTexture(col.name)
            val left = face(col.name, Face.LEFT, tex, base, tileW, blockH)
            val right = face(col.name, Face.RIGHT, tex, base, tileW, blockH)

            // Sides first, then the top face so the top is never occluded.
            if (left != null) {
                canvas.drawBitmap(left, ox - tileW, oy, paint)
            } else {
                drawSide(ox, oy, tileW, tileH, blockH, left = true, shade(base, 0.72f), canvas)
            }
            if (right != null) {
                canvas.drawBitmap(right, ox, oy + tileH, paint)
            } else {
                drawSide(ox, oy, tileW, tileH, blockH, left = false, shade(base, 0.55f), canvas)
            }

            val top = face(col.name, Face.TOP, tex, base, tileW, blockH)
            if (top != null) {
                canvas.drawBitmap(top, ox - tileW, oy - tileH, paint)
            } else {
                drawDiamond(canvas, ox, oy, tileW, tileH, base)
            }
        }
        return bmp
    }

    private enum class Face { TOP, LEFT, RIGHT }

    private data class Projected(val rx: Int, val rz: Int, val y: Int, val name: String)

    private fun face(
        blockName: String, face: Face, src: Bitmap?, base: Int,
        tileW: Float, blockH: Float
    ): Bitmap? {
        val key = blocks.texture(blockName) + "|" + face.name + "|${tileW.toInt()}"
        faceCache.get(key)?.let { return it }
        if (src == null) {
            faceCache.put(key, null)
            return null
        }
        val w = tileW.toInt().coerceAtLeast(8)
        val h = if (face == Face.TOP) (tileW / 2f).toInt().coerceAtLeast(4) else (tileW * 1.5f).toInt().coerceAtLeast(8)
        val out = Bitmap.createBitmap(w * 2, h * 2, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val scaleX = 2f
        val scaleY = 2f
        val tw = tileW * scaleX
        val th = (tileW / 2f) * scaleY
        val bh = blockH * scaleY
        val ox = tw
        val oy = th

        val m = Matrix()
        val sw = src.width.toFloat()
        val sh = src.height.toFloat()
        when (face) {
            Face.TOP -> {
                val dst = floatArrayOf(ox, oy - th, ox + tw, oy, ox, oy + th, ox - tw, oy)
                m.setPolyToPoly(floatArrayOf(0f, 0f, sw, 0f, sw, sh, 0f, sh), 0, dst, 0, 4)
            }
            Face.LEFT -> {
                val dst = floatArrayOf(ox - tw, oy, ox, oy + th, ox, oy + th + bh, ox - tw, oy + bh)
                m.setPolyToPoly(floatArrayOf(0f, 0f, sw, 0f, sw, sh, 0f, sh), 0, dst, 0, 4)
            }
            Face.RIGHT -> {
                val dst = floatArrayOf(ox, oy + th, ox + tw, oy, ox + tw, oy + bh, ox, oy + th + bh)
                m.setPolyToPoly(floatArrayOf(0f, 0f, sw, 0f, sw, sh, 0f, sh), 0, dst, 0, 4)
            }
        }
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(src, m, p)
        // Blend a subtle representative colour to keep the vanilla palette
        // even when the resource pack stores a greyscale overlay texture.
        tintPaint.color = (base and 0x00FFFFFF) or 0x40000000
        c.drawPaint(tintPaint)
        faceCache.put(key, out)
        return out
    }

    private fun drawDiamond(canvas: Canvas, ox: Float, oy: Float, tw: Float, th: Float, color: Int) {
        reusablePath.apply {
            reset()
            moveTo(ox, oy - th)
            lineTo(ox + tw, oy)
            lineTo(ox, oy + th)
            lineTo(ox - tw, oy)
            close()
        }
        tintPaint.color = color
        canvas.drawPath(reusablePath, tintPaint)
    }

    private fun drawSide(
        ox: Float, oy: Float, tw: Float, th: Float, blockH: Float,
        left: Boolean, color: Int, canvas: Canvas
    ) {
        reusablePath.apply {
            reset()
            if (left) {
                moveTo(ox - tw, oy)
                lineTo(ox, oy + th)
                lineTo(ox, oy + th + blockH)
                lineTo(ox - tw, oy + blockH)
            } else {
                moveTo(ox, oy + th)
                lineTo(ox + tw, oy)
                lineTo(ox + tw, oy + blockH)
                lineTo(ox, oy + th + blockH)
            }
            close()
        }
        tintPaint.color = color
        canvas.drawPath(reusablePath, tintPaint)
    }

    private fun shade(color: Int, factor: Float): Int {
        val r = ((color ushr 16) and 0xFF) * factor
        val g = ((color ushr 8) and 0xFF) * factor
        val b = (color and 0xFF) * factor
        return (0xFF shl 24) or (r.toInt() shl 16) or (g.toInt() shl 8) or b.toInt()
    }

    private fun loadTexture(blockName: String): Bitmap? {
        val key = blocks.texture(blockName)

        // User texture pack takes priority over the bundled vanilla textures.
        texturePack?.load(key, blockName)?.let { return it }

        if (key.isEmpty()) return null
        textureCache.get(key)?.let { return it }
        val bmp = try {
            assets.open("block_textures/$key.png").use { BitmapFactory.decodeStream(it) }
        } catch (t: Throwable) {
            null
        }
        textureCache.put(key, bmp)
        return bmp
    }

    fun clearCaches() {
        textureCache.clear()
        faceCache.clear()
        columnCache.clear()
    }

    private class LruCache<K, V>(private val capacity: Int) {
        private val map = object : LinkedHashMap<K, V>(capacity, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean = size > capacity
        }
        fun get(key: K): V? = map[key]
        fun put(key: K, value: V) { map[key] = value }
        fun clear() = map.clear()
    }
}
