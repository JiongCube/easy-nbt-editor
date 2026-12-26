package com.easynbt.editor.ui.screens

import com.easynbt.editor.ui.i18n.t

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.easynbt.core.nbt.NbtDouble
import com.easynbt.core.nbt.NbtFloat
import com.easynbt.core.nbt.NbtList
import com.easynbt.core.world.Dimension
import com.easynbt.editor.map.HtmlMapExporter
import com.easynbt.editor.map.MapMode
import com.easynbt.editor.map.MapRenderer
import com.easynbt.editor.map.SlicePlane
import com.easynbt.editor.map.SliceRenderer
import com.easynbt.editor.map.TexturePack
import com.easynbt.editor.map.VoxelRenderer
import com.easynbt.editor.ui.EditorViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

data class MapProbe(
    val x: Int, val y: Int, val z: Int,
    val block: String, val biome: String, val slime: Boolean
)

enum class MapView(val label: String) {
    MAP(t("2D 地图", "2D Map")), THREE_D(t("3D 视图", "3D View")), SLICE(t("截面", "Cross-section"))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(vm: EditorViewModel, onBack: () -> Unit) {
    val session = vm.session ?: run { LaunchedEffect(Unit) { onBack() }; return }
    val context = LocalContext.current

    var view by remember { mutableStateOf(MapView.MAP) }
    var mode by remember { mutableStateOf(MapMode.SATELLITE) }
    var dimension by remember { mutableIntStateOf(Dimension.OVERWORLD) }
    var chunkRadius by remember { mutableIntStateOf(10) }
    var rotation by remember { mutableIntStateOf(0) }
    var zoom by remember { mutableIntStateOf(1) }
    var centerChunkX by remember { mutableIntStateOf(0) }
    var centerChunkZ by remember { mutableIntStateOf(0) }
    var centerBlockX by remember { mutableIntStateOf(0) }
    var centerBlockZ by remember { mutableIntStateOf(0) }
    var slicePlane by remember { mutableStateOf(SlicePlane.HORIZONTAL) }
    var sliceY by remember { mutableIntStateOf(64) }
    var sliceBottom by remember { mutableIntStateOf(-64) }
    var sliceSpan by remember { mutableIntStateOf(64) }
    var mapBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var probe by remember { mutableStateOf<MapProbe?>(null) }
    var playerPos by remember { mutableStateOf<DoubleArray?>(null) }
    var rendering by remember { mutableStateOf(false) }

    val mapRenderer = remember(session) { MapRenderer(session.chunkReader, vm.blocks, vm.biomes) }
    var texturePack by remember { mutableStateOf<TexturePack?>(null) }
    var texturePackPath by remember { mutableStateOf("") }
    var showTextureDialog by remember { mutableStateOf(false) }
    val voxelRenderer = remember(session, texturePack) { VoxelRenderer(context, session.chunkReader, vm.blocks, texturePack) }
    val sliceRenderer = remember(session) { SliceRenderer(session.chunkReader, vm.blocks) }

    val exportHtml = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/html")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        vm.runWorldEdit { s ->
            try {
                val html = HtmlMapExporter(s.chunkReader, vm.blocks, vm.biomes)
                    .export(centerChunkX, centerChunkZ, chunkRadius, dimension, s.worldSeed)
                context.contentResolver.openOutputStream(uri)?.use { it.write(html.toByteArray(Charsets.UTF_8)) }
                    ?: return@runWorldEdit t("写入文件失败", "Failed to write file")
                t("已导出交互式 HTML 地图（浏览器打开可查看坐标/方块/高度）", "Interactive HTML map exported (open in a browser to inspect coordinates / blocks / heights)")
            } catch (e: Throwable) {
                t("导出失败：${e.message}", "Export failed: ${e.message}")
            }
        }
    }

    val sliceOptions = SliceRenderer.Options(
        plane = slicePlane,
        centerX = centerBlockX,
        centerZ = centerBlockZ,
        fixedY = sliceY,
        horizontalSpan = sliceSpan,
        heightSpan = 128,
        yBottom = sliceBottom,
        dimension = dimension
    )

    fun refreshPlayerPos() {
        playerPos = readPlayerPos(session.root.getList("Pos"))
    }

    // Initial centre from the player position.
    LaunchedEffect(session) {
        val pos = readPlayerPos(session.root.getList("Pos"))
        if (pos != null) {
            playerPos = pos
            centerBlockX = pos[0].toInt()
            centerBlockZ = pos[2].toInt()
            centerChunkX = centerBlockX shr 4
            centerChunkZ = centerBlockZ shr 4
        }
        sliceY = sliceRenderer.surfaceY(centerBlockX, centerBlockZ, Dimension.OVERWORLD)
    }

    LaunchedEffect(view, mode, dimension, chunkRadius, centerChunkX, centerChunkZ,
        centerBlockX, centerBlockZ, rotation, zoom, slicePlane, sliceY, sliceBottom, sliceSpan) {
        rendering = true
        when (view) {
            MapView.THREE_D -> voxelRenderer.renderProgressive(
                centerBlockX, centerBlockZ, (10 + zoom * 6).coerceAtMost(28),
                dimension, rotation, 10f + zoom * 4f,
                onFrame = { frame -> withContext(Dispatchers.Main) { mapBitmap = frame } }
            )
            MapView.SLICE, MapView.MAP -> {
                val bmp = withContext(Dispatchers.Default) {
                    if (view == MapView.SLICE) sliceRenderer.render(sliceOptions)
                    else mapRenderer.render(mode, centerChunkX, centerChunkZ, chunkRadius, dimension, session.worldSeed)
                }
                mapBitmap = bmp
            }
        }
        rendering = false
    }

    val displayBitmap = remember(mapBitmap, playerPos, view, centerChunkX, centerChunkZ, chunkRadius) {
        val b = mapBitmap
        if (b == null || view != MapView.MAP || playerPos == null) b
        else drawMarker(
            b,
            playerPos!![0].toInt() - (centerChunkX - chunkRadius) * 16,
            playerPos!![2].toInt() - (centerChunkZ - chunkRadius) * 16
        )
    }

    val title = when (view) {
        MapView.MAP -> t("世界地图 · ${mode.label}", "World map · ${mode.label}")
        MapView.THREE_D -> t("3D 视图 · ${90 * rotation}°", "3D View · ${90 * rotation}°")
        MapView.SLICE -> t("截面 · ${slicePlane.label}", "Cross-section · ${slicePlane.label}")
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, t("返回", "Back"))
                    }
                },
                actions = {
                    IconButton(onClick = {
                        refreshPlayerPos()
                        val pos = playerPos ?: return@IconButton
                        centerBlockX = pos[0].toInt()
                        centerBlockZ = pos[2].toInt()
                        centerChunkX = centerBlockX shr 4
                        centerChunkZ = centerBlockZ shr 4
                        probe = null
                    }) { Icon(Icons.Filled.MyLocation, t("定位玩家", "Locate player")) }
                    IconButton(onClick = {
                        val bmp = mapBitmap ?: return@IconButton
                        val dir = File(context.getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES), "maps")
                        dir.mkdirs()
                        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                        val file = File(dir, "map_${view.name.lowercase()}_${stamp}.png")
                        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                        vm.toast = t("已导出地图截图：${file.name}", "Map screenshot exported: ${file.name}")
                    }) { Icon(Icons.Filled.Download, t("导出地图截图", "Export map screenshot")) }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MapView.entries.forEach { v ->
                    FilterChip(selected = view == v, onClick = { view = v; probe = null }, label = { Text(v.label) })
                }
                when (view) {
                    MapView.MAP -> MapMode.entries.forEach { m ->
                        FilterChip(selected = mode == m, onClick = { mode = m; probe = null }, label = { Text(m.label) })
                    }
                    MapView.THREE_D -> {
                        IconButton(onClick = { rotation = (rotation + 1) and 3 }) {
                            Icon(Icons.Filled.RotateRight, t("旋转 90°", "Rotate 90°"))
                        }
                        IconButton(onClick = { zoom = (zoom + 1).coerceAtMost(3) }) {
                            Icon(Icons.Filled.Add, t("放大", "Zoom in"))
                        }
                        IconButton(onClick = { zoom = (zoom - 1).coerceAtLeast(0) }) {
                            Icon(Icons.Filled.Remove, t("缩小", "Zoom out"))
                        }
                        OutlinedButton(onClick = { showTextureDialog = true }) {
                            Text(if (texturePack?.isActive == true) t("纹理包：开", "Pack: on") else t("纹理包", "Texture pack"))
                        }
                    }
                    MapView.SLICE -> SlicePlane.entries.forEach { p ->
                        FilterChip(selected = slicePlane == p, onClick = { slicePlane = p; probe = null }, label = { Text(p.label) })
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(Dimension.OVERWORLD to t("主世界", "Overworld"), Dimension.NETHER to t("下界", "Nether"), Dimension.END to t("末地", "The End"))
                    .forEach { (d, label) ->
                        FilterChip(selected = dimension == d, onClick = { dimension = d; probe = null }, label = { Text(label) })
                    }
            }
            if (view == MapView.SLICE) {
                if (slicePlane == SlicePlane.HORIZONTAL) {
                    Slider(
                        value = sliceY.toFloat(),
                        onValueChange = { sliceY = it.toInt() },
                        valueRange = -64f..320f,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
                    )
                    Text(
                        t("高度 Y = $sliceY  ·  跨度 ${sliceSpan} 格", "Height Y = $sliceY · span ${sliceSpan} blocks"),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                } else {
                    Slider(
                        value = sliceBottom.toFloat(),
                        onValueChange = { sliceBottom = it.toInt() },
                        valueRange = -64f..192f,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
                    )
                    Text(
                        t("窗口底部 Y = $sliceBottom（高 128 格） · 跨度 ${sliceSpan} 格", "Window bottom Y = $sliceBottom (128 tall) · span ${sliceSpan} blocks"),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(t("视野跨度", "View span"), style = MaterialTheme.typography.labelSmall)
                    IconButton(onClick = { sliceSpan = (sliceSpan - 16).coerceAtLeast(16) }) {
                        Icon(Icons.Filled.Remove, t("缩小", "Zoom out"))
                    }
                    IconButton(onClick = { sliceSpan = (sliceSpan + 16).coerceAtMost(256) }) {
                        Icon(Icons.Filled.Add, t("放大", "Zoom in"))
                    }
                }
            } else {
                Spacer(Modifier.height(4.dp))
            }

            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp)) {
                val bmp = displayBitmap
                if (bmp != null) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .pointerInput(view, chunkRadius, centerChunkX, centerChunkZ, centerBlockX, centerBlockZ, dimension) {
                                detectDragGestures(
                                    onDragStart = { probe = null },
                                    onDrag = { change, drag ->
                                        change.consume()
                                        when (view) {
                                            MapView.THREE_D -> {
                                                centerBlockX -= drag.x.toInt() * 2
                                                centerBlockZ -= drag.y.toInt() * 2
                                            }
                                            MapView.SLICE -> {
                                                when (slicePlane) {
                                                    SlicePlane.VERTICAL_X -> centerBlockZ -= drag.x.toInt()
                                                    SlicePlane.VERTICAL_Z -> centerBlockX -= drag.x.toInt()
                                                    SlicePlane.HORIZONTAL -> {
                                                        centerBlockX -= drag.x.toInt()
                                                        centerBlockZ -= drag.y.toInt()
                                                    }
                                                }
                                                centerChunkX = centerBlockX shr 4
                                                centerChunkZ = centerBlockZ shr 4
                                            }
                                            MapView.MAP -> {
                                                centerChunkX -= (drag.x / 16f).toInt()
                                                centerChunkZ -= (drag.y / 16f).toInt()
                                                centerBlockX = centerChunkX * 16 + 8
                                                centerBlockZ = centerChunkZ * 16 + 8
                                            }
                                        }
                                    }
                                )
                            }
                            .pointerInput(bmp, view, chunkRadius, centerChunkX, centerChunkZ, dimension,
                                slicePlane, sliceY, sliceBottom, sliceSpan, centerBlockX, centerBlockZ) {
                                detectTapGestures { offset ->
                                    probe = when (view) {
                                        MapView.MAP -> probeAt(
                                            offset, size, bmp,
                                            centerChunkX - chunkRadius, centerChunkZ - chunkRadius,
                                            dimension, session, vm
                                        )
                                        MapView.SLICE -> probeSlice(offset, size, bmp, sliceOptions, sliceRenderer, session, vm)
                                        MapView.THREE_D -> null
                                    }
                                }
                            }
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = t("地图", "Map"),
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )
                    }
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(if (rendering) t("渲染中…", "Rendering…") else t("准备地图…", "Preparing map…"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            val p = probe
            Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                if (p != null) {
                    Text("X ${p.x} · Y ${p.y} · Z ${p.z}", style = MaterialTheme.typography.titleSmall)
                    Text(
                        t("方块：${vm.blocks.displayName(p.block)} · 生物群系：${p.biome}", "Block: ${vm.blocks.displayName(p.block)} · Biome: ${p.biome}") +
                            if (p.slime) t(" · 史莱姆区块", " · Slime chunk") else "",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val y = (p.y + 2).toDouble()
                                if (session.teleport(p.x + 0.5, y, p.z + 0.5)) {
                                    vm.markNbtEdited()
                                    refreshPlayerPos()
                                    vm.toast = t("已传送到 ${p.x}, ${p.y + 2}, ${p.z}（记得保存）", "Teleported to ${p.x}, ${p.y + 2}, ${p.z} (remember to save)")
                                } else {
                                    vm.toast = t("传送失败：存档缺少 Pos 字段", "Teleport failed: Pos tag is missing")
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text(t("传送到此", "Teleport here")) }
                        IconButton(onClick = { probe = null }) { Icon(Icons.Filled.Close, t("关闭", "Close")) }
                    }
                } else {
                    Text(
                        when (view) {
                            MapView.MAP -> t("点击地图查询坐标、方块与生物群系；拖拽平移。", "Tap the map to inspect coordinates, block and biome; drag to pan.")
                            MapView.SLICE -> t("拖动滑块切换截面高度，点击像素查看该处方块并传送。", "Drag the slider to change slice height; tap a pixel to inspect and teleport.")
                            MapView.THREE_D -> t("3D 视图支持旋转与缩放；点击 2D 地图或截面可查询方块。", "3D view supports rotation and zoom; use 2D map or cross-section to inspect blocks.")
                        } + if (view == MapView.THREE_D) t(" 原版纹理已启用缓存。", " Vanilla textures are cached.") else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (view == MapView.MAP) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(t("视野 ${chunkRadius * 2 + 1} 区块", "View: ${chunkRadius * 2 + 1} chunks"), style = MaterialTheme.typography.labelSmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { exportHtml.launch("world_map.html") }) {
                            Text(t("导出 HTML 地图", "Export HTML"))
                        }
                        IconButton(onClick = { chunkRadius = (chunkRadius - 2).coerceAtLeast(4) }) {
                            Icon(Icons.Filled.Remove, t("缩小", "Zoom out"))
                        }
                        IconButton(onClick = { chunkRadius = (chunkRadius + 2).coerceAtMost(32) }) {
                            Icon(Icons.Filled.Add, t("放大", "Zoom in"))
                        }
                    }
                }
            }
        }
    }

    if (showTextureDialog) {
        AlertDialog(
            onDismissRequest = { showTextureDialog = false },
            title = { Text(t("加载纹理包", "Load texture pack")) },
            text = {
                Column {
                    Text(
                        t("输入包含方块纹理 PNG 的目录绝对路径。文件按纹理名或方块 ID 命名（如 stone.png、grass_top.png），优先于内置原版纹理；清空路径可恢复原版。", "Enter the absolute path of a directory containing block texture PNGs, named by texture key or block id (e.g. stone.png, grass_top.png). They override built-in textures; clear the path to restore vanilla."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = texturePackPath,
                        onValueChange = { texturePackPath = it },
                        label = { Text(t("目录路径", "Directory path")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showTextureDialog = false
                    val path = texturePackPath.trim()
                    val pack = if (path.isEmpty()) null else TexturePack(File(path))
                    if (path.isEmpty()) {
                        texturePack = null
                        vm.toast = t("已恢复内置原版纹理", "Restored built-in vanilla textures")
                    } else if (pack?.isActive == true) {
                        texturePack = pack
                        vm.toast = t("已加载纹理包：$path", "Texture pack loaded: $path")
                    } else {
                        vm.toast = t("目录无效或不存在：$path", "Invalid or missing directory: $path")
                    }
                }) { Text(t("确定", "OK")) }
            },
            dismissButton = {
                TextButton(onClick = { showTextureDialog = false }) { Text(t("取消", "Cancel")) }
            }
        )
    }
}

/** Maps a tap inside the Fit-scaled map image back to world block coordinates. */
private fun probeAt(
    tap: Offset, layoutSize: androidx.compose.ui.unit.IntSize,
    bmp: Bitmap, originChunkX: Int, originChunkZ: Int,
    dimension: Int, session: com.easynbt.editor.access.WorldSession,
    vm: EditorViewModel
): MapProbe? {
    val pxPy = imagePixel(tap, layoutSize, bmp) ?: return null
    val wx = originChunkX * 16 + pxPy.first
    val wz = originChunkZ * 16 + pxPy.second
    val reader = session.chunkReader
    val height = reader.getHeight(wx shr 4, wz shr 4, dimension)?.height(wx and 15, wz and 15)
    var y = height?.minus(1) ?: -64
    var block = "minecraft:air"
    while (y >= -64) {
        val name = reader.getBlockName(wx, y, wz, dimension)
        if (name != "minecraft:air" && name != "minecraft:cave_air" &&
            name != "minecraft:void_air" && name != "minecraft:water" &&
            name != "minecraft:flowing_water"
        ) {
            block = name
            break
        }
        y--
    }
    val biomeId = reader.getBiome(wx shr 4, wz shr 4, dimension)?.biome(wx and 15, wz and 15)
    val biome = if (biomeId != null) vm.biomes.displayName(biomeId) else t("未知", "Unknown")
    val slime = MapRenderer.isSlimeChunk(wx shr 4, wz shr 4, session.worldSeed)
    return MapProbe(wx, y, wz, block, biome, slime)
}

private fun probeSlice(
    tap: Offset, layoutSize: androidx.compose.ui.unit.IntSize,
    bmp: Bitmap, options: SliceRenderer.Options,
    renderer: SliceRenderer, session: com.easynbt.editor.access.WorldSession,
    vm: EditorViewModel
): MapProbe? {
    val pxPy = imagePixel(tap, layoutSize, bmp) ?: return null
    val (x, y, z) = renderer.blockAt(options, pxPy.first, pxPy.second)
    val biomeId = session.chunkReader.getBiome(x shr 4, z shr 4, options.dimension)?.biome(x and 15, z and 15)
    val biome = if (biomeId != null) vm.biomes.displayName(biomeId) else t("未知", "Unknown")
    val block = session.chunkReader.getBlockName(x, y, z, options.dimension)
    return MapProbe(x, y, z, block, biome, MapRenderer.isSlimeChunk(x shr 4, z shr 4, session.worldSeed))
}

private fun imagePixel(
    tap: Offset, layoutSize: androidx.compose.ui.unit.IntSize, bmp: Bitmap
): Pair<Int, Int>? {
    val scale = minOf(layoutSize.width.toFloat() / bmp.width, layoutSize.height.toFloat() / bmp.height)
    if (scale <= 0f) return null
    val offX = (layoutSize.width - bmp.width * scale) / 2f
    val offY = (layoutSize.height - bmp.height * scale) / 2f
    val px = ((tap.x - offX) / scale).toInt().coerceIn(0, bmp.width - 1)
    val py = ((tap.y - offY) / scale).toInt().coerceIn(0, bmp.height - 1)
    return px to py
}

/** Draws a small red player marker on a copy of the map bitmap. */
private fun drawMarker(src: Bitmap, px: Int, py: Int): Bitmap {
    val out = src.copy(Bitmap.Config.ARGB_8888, false)
    val c = Canvas(out)
    val radius = (src.width / 160f).coerceIn(2f, 6f)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = Color.RED
    c.drawCircle(px.toFloat(), py.toFloat(), radius, paint)
    paint.color = Color.WHITE
    c.drawCircle(px.toFloat(), py.toFloat(), radius * 0.4f, paint)
    return out
}

private fun readPlayerPos(posTag: NbtList?): DoubleArray? {
    posTag ?: return null
    if (posTag.items.size < 3) return null
    return DoubleArray(3) { i ->
        when (val v = posTag.items[i]) {
            is NbtFloat -> v.value.toDouble()
            is NbtDouble -> v.value
            else -> 0.0
        }
    }
}
