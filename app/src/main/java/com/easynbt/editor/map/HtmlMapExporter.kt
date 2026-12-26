package com.easynbt.editor.map

import android.graphics.Bitmap
import android.util.Base64
import com.easynbt.core.world.BiomeCatalog
import com.easynbt.core.world.BlockCatalog
import com.easynbt.core.world.ChunkReader
import com.easynbt.core.world.Dimension
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

/**
 * Exports a self-contained interactive HTML map. The page embeds the rendered
 * satellite PNG plus per-pixel block names and heights, so hovering the map
 * shows world coordinates, the surface block and the terrain height without
 * needing the LevelDB database at view time.
 */
class HtmlMapExporter(
    private val reader: ChunkReader,
    private val blocks: BlockCatalog,
    private val biomes: BiomeCatalog
) {

    fun export(
        centerChunkX: Int,
        centerChunkZ: Int,
        chunkRadius: Int,
        dimension: Int = Dimension.OVERWORLD,
        seed: Long = 0L
    ): String {
        val chunkSpan = chunkRadius * 2 + 1
        val size = chunkSpan * 16
        val pixels = IntArray(size * size)
        val names = Array(size * size) { "minecraft:air" }
        val heights = ShortArray(size * size)

        val minChunkX = centerChunkX - chunkRadius
        val minChunkZ = centerChunkZ - chunkRadius

        for (cx in 0 until chunkSpan) {
            for (cz in 0 until chunkSpan) {
                val chunkX = minChunkX + cx
                val chunkZ = minChunkZ + cz
                val heightsData = reader.getHeight(chunkX, chunkZ, dimension)
                for (x in 0 until 16) {
                    for (z in 0 until 16) {
                        val px = cx * 16 + x
                        val py = cz * 16 + z
                        val idx = py * size + px
                        val h = heightsData?.height(x, z) ?: -64
                        heights[idx] = h.toShort()
                        val surface = surfaceBlock(chunkX, chunkZ, dimension, x, z, h)
                        names[idx] = surface.first
                        pixels[idx] = blocks.color(surface.first)
                    }
                }
            }
        }

        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, size, 0, 0, size, size)
        val pngB64 = pngToBase64(bmp)

        // Build a compact per-pixel palette (0..255) of distinct block names.
        val nameToIdx = LinkedHashMap<String, Int>()
        val palette = ArrayList<String>()
        val blockIdx = ByteArray(size * size)
        for (i in 0 until size * size) {
            val n = names[i]
            var pi = nameToIdx[n]
            if (pi == null) {
                if (palette.size >= 255) {
                    pi = 255
                } else {
                    pi = palette.size
                    nameToIdx[n] = pi
                    palette.add(n)
                }
            }
            blockIdx[i] = pi.toByte()
        }

        val heightsB64 = Base64.encodeToString(shortsToBytes(heights), Base64.NO_WRAP)
        val blockIdxB64 = Base64.encodeToString(blockIdx, Base64.NO_WRAP)

        val paletteJson = palette.joinToString(",") { "\"" + escapeJs(it) + "\"" }
        val originX = minChunkX * 16
        val originZ = minChunkZ * 16

        return buildHtml(size, originX, originZ, paletteJson, blockIdxB64, heightsB64, pngB64)
    }

    private fun surfaceBlock(
        chunkX: Int, chunkZ: Int, dimension: Int, x: Int, z: Int, height: Int
    ): Pair<String, Int> {
        val worldX = (chunkX shl 4) + x
        val worldZ = (chunkZ shl 4) + z
        var y = max(height - 1, -64)
        while (y >= -64) {
            val name = reader.getBlockName(worldX, y, worldZ, dimension)
            if (name != "minecraft:air" && name != "minecraft:cave_air" &&
                name != "minecraft:void_air" && name != "minecraft:water" &&
                name != "minecraft:flowing_water"
            ) {
                return name to y
            }
            y--
        }
        return "minecraft:air" to -64
    }

    private fun pngToBase64(bmp: Bitmap): String {
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    private fun shortsToBytes(values: ShortArray): ByteArray {
        val buf = ByteBuffer.allocate(values.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (v in values) buf.putShort(v)
        return buf.array()
    }

    private fun escapeJs(s: String): String =
        s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")

    private fun buildHtml(
        size: Int,
        originX: Int,
        originZ: Int,
        paletteJson: String,
        blockIdxB64: String,
        heightsB64: String,
        pngB64: String
    ): String {
        return """<!DOCTYPE html>
<html lang="zh">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Minecraft 世界地图 · World Map</title>
<style>
  body{margin:0;font-family:system-ui,-apple-system,sans-serif;background:#1e1e1e;color:#eee;}
  #bar{position:sticky;top:0;padding:8px 12px;display:flex;gap:8px;align-items:center;background:#2a2a2a;border-bottom:1px solid #444;flex-wrap:wrap;}
  #bar button{background:#3a3a3a;color:#eee;border:1px solid #555;border-radius:6px;padding:6px 12px;cursor:pointer;}
  #bar button:hover{background:#4a4a4a;}
  #bar .hint{font-size:12px;color:#aaa;}
  #wrap{overflow:auto;margin:12px;border:1px solid #444;border-radius:8px;}
  canvas{display:block;image-rendering:pixelated;cursor:crosshair;}
  #tip{position:fixed;display:none;background:rgba(0,0,0,.88);padding:7px 11px;border-radius:6px;font-size:13px;line-height:1.5;pointer-events:none;z-index:10;border:1px solid #555;white-space:nowrap;}
  #tip .coord{color:#8fd3ff;font-weight:600;}
</style>
</head>
<body>
<div id="bar">
  <button onclick="zoomBy(2)">+ 放大 Zoom in</button>
  <button onclick="zoomBy(0.5)">− 缩小 Zoom out</button>
  <button onclick="zoomTo(1)">1:1</button>
  <span class="hint">悬停查看坐标 / 方块 / 高度 · Hover to inspect coordinates, block &amp; height</span>
</div>
<div id="wrap"><canvas id="map"></canvas></div>
<div id="tip"></div>
<script>
const W = $size, H = $size;
const originX = $originX, originZ = $originZ;
const palette = [$paletteJson];
const blockIdx = b64ToBytes("$blockIdxB64");
const heights = b64ToShorts("$heightsB64");
const canvas = document.getElementById('map');
const ctx = canvas.getContext('2d');
canvas.width = W; canvas.height = H;
let zoom = 1;
function zoomBy(f){ zoom = Math.max(0.25, Math.min(8, zoom * f)); applyZoom(); }
function zoomTo(f){ zoom = f; applyZoom(); }
function applyZoom(){ canvas.style.width = (W * zoom) + 'px'; canvas.style.height = (H * zoom) + 'px'; }
const img = new Image();
img.onload = () => { ctx.drawImage(img, 0, 0); applyZoom(); };
img.src = "data:image/png;base64,$pngB64";
const tip = document.getElementById('tip');
canvas.addEventListener('mousemove', e => {
  const rect = canvas.getBoundingClientRect();
  const px = Math.floor((e.clientX - rect.left) / rect.width * W);
  const py = Math.floor((e.clientY - rect.top) / rect.height * H);
  if (px < 0 || px >= W || py < 0 || py >= H) { tip.style.display = 'none'; return; }
  const wx = originX + px, wz = originZ + py;
  const i = py * W + px;
  const bi = blockIdx[i] & 0xFF;
  const block = (bi >= 0 && bi < palette.length) ? palette[bi] : '?';
  const h = heights[i];
  tip.innerHTML = '<span class="coord">X ' + wx + ' · Z ' + wz + ' · Y ' + h + '</span><br>' + block;
  tip.style.display = 'block';
  tip.style.left = Math.min(e.clientX + 14, window.innerWidth - 240) + 'px';
  tip.style.top = (e.clientY + 14) + 'px';
});
canvas.addEventListener('mouseleave', () => { tip.style.display = 'none'; });
function b64ToBytes(b64){
  const bin = atob(b64);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}
function b64ToShorts(b64){
  const bytes = b64ToBytes(b64);
  const out = new Int16Array(bytes.length / 2);
  for (let i = 0; i < out.length; i++) out[i] = bytes[i*2] | (bytes[i*2+1] << 8);
  return out;
}
</script>
</body>
</html>"""
    }
}
