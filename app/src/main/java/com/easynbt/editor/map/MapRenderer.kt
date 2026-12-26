package com.easynbt.editor.map

import android.graphics.Bitmap
import com.easynbt.core.world.BiomeCatalog
import com.easynbt.core.world.BlockCatalog
import com.easynbt.core.world.ChunkReader
import com.easynbt.core.world.Dimension
import java.util.Random
import kotlin.math.max
import kotlin.math.min

/** Map layer kinds, mirroring Blocktopograph's overlay modes. */
enum class MapMode {
    SATELLITE, HEIGHT, BIOME, CAVE, SLIME_CHUNK;

    val label: String
        get() = when (this) {
            SATELLITE -> com.easynbt.editor.ui.i18n.t("卫星图", "Satellite")
            HEIGHT -> com.easynbt.editor.ui.i18n.t("高度图", "Height")
            BIOME -> com.easynbt.editor.ui.i18n.t("生物群系", "Biomes")
            CAVE -> com.easynbt.editor.ui.i18n.t("洞穴", "Caves")
            SLIME_CHUNK -> com.easynbt.editor.ui.i18n.t("史莱姆区块", "Slime chunks")
        }
}

/**
 * Renders a top-down world map. One pixel per block column, chunks fetched and
 * decoded lazily through [ChunkReader] (which caches them). Callers should run
 * [render] on a background dispatcher and cache the resulting bitmap.
 */
class MapRenderer(
    private val reader: ChunkReader,
    private val blocks: BlockCatalog,
    private val biomes: BiomeCatalog
) {

    fun render(
        mode: MapMode,
        centerChunkX: Int,
        centerChunkZ: Int,
        chunkRadius: Int,
        dimension: Int = Dimension.OVERWORLD,
        seed: Long = 0L
    ): Bitmap {
        val chunkSpan = chunkRadius * 2 + 1
        val size = chunkSpan * 16
        val pixels = IntArray(size * size)

        val minChunkX = centerChunkX - chunkRadius
        val minChunkZ = centerChunkZ - chunkRadius

        for (cx in 0 until chunkSpan) {
            for (cz in 0 until chunkSpan) {
                val chunkX = minChunkX + cx
                val chunkZ = minChunkZ + cz
                renderChunk(pixels, size, cx * 16, cz * 16, chunkX, chunkZ, dimension, mode, seed)
            }
        }

        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, size, 0, 0, size, size)
        return bmp
    }

    private fun renderChunk(
        pixels: IntArray, stride: Int,
        px0: Int, py0: Int,
        chunkX: Int, chunkZ: Int, dimension: Int, mode: MapMode, seed: Long
    ) {
        when (mode) {
            MapMode.SLIME_CHUNK -> {
                val isSlime = isSlimeChunk(chunkX, chunkZ, seed)
                val c = if (isSlime) SLIME_COLOR else EMPTY_CHUNK_COLOR
                for (x in 0 until 16) for (z in 0 until 16) {
                    val idx = (py0 + z) * stride + (px0 + x)
                    pixels[idx] = c
                }
                return
            }
            else -> {
                val heights = reader.getHeight(chunkX, chunkZ, dimension)
                if (heights == null) {
                    // No terrain data: checkerboard empty chunk.
                    val c = if ((chunkX + chunkZ) and 1 == 0) EMPTY_CHUNK_COLOR else EMPTY_CHUNK_COLOR_ALT
                    for (x in 0 until 16) for (z in 0 until 16) {
                        val idx = (py0 + z) * stride + (px0 + x)
                        pixels[idx] = c
                    }
                    return
                }
                val biomeData = if (mode == MapMode.BIOME) reader.getBiome(chunkX, chunkZ, dimension) else null
                for (x in 0 until 16) {
                    for (z in 0 until 16) {
                        val idx = (py0 + z) * stride + (px0 + x)
                        pixels[idx] = columnColor(mode, chunkX, chunkZ, dimension, x, z, heights.height(x, z), biomeData)
                    }
                }
            }
        }
    }

    private fun columnColor(
        mode: MapMode, chunkX: Int, chunkZ: Int, dimension: Int,
        x: Int, z: Int, height: Int, biomeData: ChunkReader.BiomeData?
    ): Int {
        return when (mode) {
            MapMode.SATELLITE -> surfaceColor(chunkX, chunkZ, dimension, x, z, height)
            MapMode.HEIGHT -> heightColor(height)
            MapMode.BIOME -> biomeData?.let { biomes.color(it.biome(x, z)) } ?: EMPTY_CHUNK_COLOR
            MapMode.CAVE -> caveColor(chunkX, chunkZ, dimension, x, z, height)
            MapMode.SLIME_CHUNK -> EMPTY_CHUNK_COLOR
        }
    }

    /** Colour of the highest non-air, non-water block in a column. */
    private fun surfaceColor(chunkX: Int, chunkZ: Int, dimension: Int, x: Int, z: Int, height: Int): Int {
        val worldX = (chunkX shl 4) + x
        val worldZ = (chunkZ shl 4) + z
        var y = max(height - 1, -64)
        while (y >= -64) {
            val name = reader.getBlockName(worldX, y, worldZ, dimension)
            if (name != "minecraft:air" && name != "minecraft:cave_air" &&
                name != "minecraft:void_air" && name != "minecraft:water" &&
                name != "minecraft:flowing_water"
            ) {
                return blocks.color(name)
            }
            y--
        }
        return EMPTY_CHUNK_COLOR
    }

    private fun caveColor(chunkX: Int, chunkZ: Int, dimension: Int, x: Int, z: Int, height: Int): Int {
        val worldX = (chunkX shl 4) + x
        val worldZ = (chunkZ shl 4) + z
        // A cave is an air pocket below the surface; render it bright, rock dark.
        var y = max(height - 2, -64)
        var depth = 0
        while (y >= -64 && depth < 64) {
            val name = reader.getBlockName(worldX, y, worldZ, dimension)
            if (name == "minecraft:air" || name == "minecraft:cave_air") {
                return CAVE_COLOR
            }
            y--
            depth++
        }
        return ROCK_COLOR
    }

    private fun heightColor(h: Int): Int {
        val t = when {
            h < 0 -> 0f
            h >= 256 -> 1f
            else -> h / 256f
        }
        // Low = deep water blue, mid = green, high = brown then snow white.
        val r: Int; val g: Int; val b: Int
        when {
            h < 0 -> { r = 40; g = 40; b = 60 }
            h < 60 -> { r = 0x3F; g = 0x76; b = 0xE4 }
            h < 80 -> { r = 0x7C; g = 0xBD; b = 0x6B }
            h < 100 -> { r = 0x8B; g = 0x7A; b = 0x3F }
            h < 140 -> { r = 0x9B; g = 0x8B; b = 0x6B }
            else -> { r = 0xE0; g = 0xE8; b = 0xF0 }
        }
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    companion object {
        /** Deterministic slime-chunk test derived from the world seed. */
        fun isSlimeChunk(chunkX: Int, chunkZ: Int, seed: Long): Boolean {
            val rnd = Random(
                seed +
                    (chunkX.toLong() * chunkX * 0x4c1906) +
                    (chunkX * 0x5ac0db) +
                    (chunkZ.toLong() * chunkZ) * 0x4307a7L +
                    (chunkZ * 0x5f24f) xor 0x3ad8025f
            )
            return rnd.nextInt(10) == 0
        }

        private const val EMPTY_CHUNK_COLOR = 0xFF2A2A2A.toInt()
        private const val EMPTY_CHUNK_COLOR_ALT = 0xFF303030.toInt()
        private const val CAVE_COLOR = 0xFFFFF176.toInt()
        private const val ROCK_COLOR = 0xFF1B1B1B.toInt()
        private const val SLIME_COLOR = 0xFF4CAF50.toInt()
    }
}
