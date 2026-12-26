package com.easynbt.editor.map

import android.graphics.Bitmap
import com.easynbt.core.world.BlockCatalog
import com.easynbt.core.world.ChunkReader
import com.easynbt.core.world.Dimension
import kotlin.math.max
import kotlin.math.min

/** Plane shown by the cross-section viewer. */
enum class SlicePlane {
    HORIZONTAL, VERTICAL_X, VERTICAL_Z;

    val label: String
        get() = when (this) {
            HORIZONTAL -> com.easynbt.editor.ui.i18n.t("水平层 (Y)", "Horizontal (Y)")
            VERTICAL_X -> com.easynbt.editor.ui.i18n.t("垂直剖面 (X)", "Vertical (X)")
            VERTICAL_Z -> com.easynbt.editor.ui.i18n.t("垂直剖面 (Z)", "Vertical (Z)")
        }
}

/**
 * Renders a horizontal (fixed Y) or vertical (fixed X / Z) cross-section of the
 * world using the same vanilla block palette as the 2D map. Pixels are sampled
 * lazily from [ChunkReader], so only the visible sub-chunks are decoded.
 */
class SliceRenderer(
    private val reader: ChunkReader,
    private val blocks: BlockCatalog
) {
    data class Options(
        val plane: SlicePlane = SlicePlane.HORIZONTAL,
        val centerX: Int = 0,
        val centerZ: Int = 0,
        val fixedY: Int = 64,
        val horizontalSpan: Int = 64,   // blocks on the horizontal axis
        val heightSpan: Int = 128,      // blocks on the vertical axis (vertical views)
        val yBottom: Int = -64,         // bottom of the vertical window
        val dimension: Int = Dimension.OVERWORLD
    ) {
        val width: Int get() = horizontalSpan.coerceIn(8, 256)
        val height: Int get() = if (plane == SlicePlane.HORIZONTAL) width
        else heightSpan.coerceIn(16, 256).coerceAtMost(256)
    }

    /** Returns the ARGB colour of every pixel plus the bitmap. */
    fun render(opt: Options): Bitmap {
        val w = opt.width
        val h = opt.height
        val pixels = IntArray(w * h)
        val half = w / 2
        for (py in 0 until h) {
            for (px in 0 until w) {
                val coord = blockAt(opt, px, py, w, h)
                pixels[py * w + px] = colorOf(coord.first, coord.second, coord.third, opt.dimension)
            }
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        return bmp
    }

    /** World coordinates (x, y, z) represented by a clicked pixel. */
    fun blockAt(opt: Options, px: Int, py: Int): Triple<Int, Int, Int> =
        blockAt(opt, px, py, opt.width, opt.height)

    private fun blockAt(opt: Options, px: Int, py: Int, w: Int, h: Int): Triple<Int, Int, Int> {
        val half = w / 2
        return when (opt.plane) {
            SlicePlane.HORIZONTAL -> {
                val x = opt.centerX + (px - half)
                val z = opt.centerZ + (py - half)
                Triple(x, opt.fixedY, z)
            }
            SlicePlane.VERTICAL_X -> {
                val z = opt.centerZ + (px - half)
                val y = opt.yBottom + (h - 1 - py)
                Triple(opt.centerX, y, z)
            }
            SlicePlane.VERTICAL_Z -> {
                val x = opt.centerX + (px - half)
                val y = opt.yBottom + (h - 1 - py)
                Triple(x, y, opt.centerZ)
            }
        }
    }

    private fun colorOf(x: Int, y: Int, z: Int, dimension: Int): Int {
        val name = reader.getBlockName(x, y, z, dimension)
        return when (name) {
            "minecraft:air", "minecraft:cave_air", "minecraft:void_air" -> AIR_COLOR
            else -> blocks.color(name)
        }
    }

    /** Suggests a sensible Y slice at the surface height of a column. */
    fun surfaceY(x: Int, z: Int, dimension: Int): Int {
        val h = reader.getHeight(x shr 4, z shr 4, dimension)?.height(x and 15, z and 15)
        return max(min((h ?: 64) - 1, 320), -64)
    }

    companion object {
        private const val AIR_COLOR = 0xFF101018.toInt()
    }
}
