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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.easynbt.core.world.BlockBox
import com.easynbt.core.world.ChunkPos
import com.easynbt.core.world.Dimension
import com.easynbt.core.world.StructureCodec
import com.easynbt.editor.map.MapMode
import com.easynbt.editor.map.MapRenderer
import com.easynbt.editor.ui.EditorViewModel
import com.easynbt.editor.ui.components.SectionCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.min

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StructureScreen(vm: EditorViewModel, onBack: () -> Unit) {
    val session = vm.session ?: run { LaunchedEffect(Unit) { onBack() }; return }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()

    // ------------------------------------------------------------- selection
    var dimension by remember { mutableIntStateOf(Dimension.OVERWORLD) }
    var minX by remember { mutableStateOf("0") }
    var minY by remember { mutableStateOf("0") }
    var minZ by remember { mutableStateOf("0") }
    var maxX by remember { mutableStateOf("7") }
    var maxY by remember { mutableStateOf("7") }
    var maxZ by remember { mutableStateOf("7") }
    var includeEntities by remember { mutableStateOf(true) }

    // ------------------------------------------------------------- paste target
    var pasteX by remember { mutableStateOf("0") }
    var pasteY by remember { mutableStateOf("0") }
    var pasteZ by remember { mutableStateOf("0") }

    // ------------------------------------------------------------- chunk copy
    var chunkSrcX by remember { mutableStateOf("0") }
    var chunkSrcZ by remember { mutableStateOf("0") }
    var chunkDstX by remember { mutableStateOf("0") }
    var chunkDstZ by remember { mutableStateOf("0") }
    var chunkDim by remember { mutableIntStateOf(Dimension.OVERWORLD) }

    // ------------------------------------------------------------- inline map
    val mapRenderer = remember(session) { MapRenderer(session.chunkReader, vm.blocks, vm.biomes) }
    var mapCenterX by remember { mutableIntStateOf(0) }
    var mapCenterZ by remember { mutableIntStateOf(0) }
    var mapRadius by remember { mutableIntStateOf(6) }
    var mapBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var cornerA by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var cornerB by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var mapDim by remember { mutableIntStateOf(Dimension.OVERWORLD) }

    LaunchedEffect(session) {
        session.currentPosition()?.let { (x, _, z) ->
            mapCenterX = x.toInt() shr 4
            mapCenterZ = z.toInt() shr 4
            mapDim = dimension
        }
    }

    LaunchedEffect(mapCenterX, mapCenterZ, mapRadius, mapDim) {
        mapBitmap = withContext(Dispatchers.Default) {
            mapRenderer.render(MapMode.SATELLITE, mapCenterX, mapCenterZ, mapRadius, mapDim, session.worldSeed)
        }
    }

    // Sync the inline map centre to the current selection.
    fun centerMapOnSelection() {
        val x1 = minX.toIntOrNull() ?: return
        val x2 = maxX.toIntOrNull() ?: return
        val z1 = minZ.toIntOrNull() ?: return
        val z2 = maxZ.toIntOrNull() ?: return
        mapCenterX = ((x1 + x2) / 2) shr 4
        mapCenterZ = ((z1 + z2) / 2) shr 4
        mapDim = dimension
    }

    fun selectWorldPoint(bx: Int, bz: Int) {
        if (cornerA == null || (cornerA != null && cornerB != null)) {
            cornerA = bx to bz
            cornerB = null
        } else {
            val a = cornerA!!
            cornerB = bx to bz
            minX = min(a.first, bx).toString()
            maxX = (a.first.coerceAtLeast(bx)).toString()
            minZ = min(a.second, bz).toString()
            maxZ = (a.second.coerceAtLeast(bz)).toString()
        }
    }

    // ------------------------------------------------------------- export / import
    val exportStructure = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val box = runCatching {
            BlockBox(minX.toInt(), minY.toInt(), minZ.toInt(), maxX.toInt(), maxY.toInt(), maxZ.toInt(), dimension)
        }.getOrNull()
        if (box == null) {
            vm.toast = t("选区坐标无效或范围过大", "Invalid selection or too large")
            return@rememberLauncherForActivityResult
        }
        vm.runWorldEdit { s ->
            try {
                val structure = StructureCodec.capture(s.chunkReader, box, includeEntities)
                val bytes = StructureCodec.encodeBytes(structure)
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: return@runWorldEdit t("写入文件失败", "Failed to write file")
                val ent = if (includeEntities) t("、${structure.entities.size} 个实体", ", ${structure.entities.size} entities") else ""
                t(
                    "已导出结构 ${structure.sizeX}×${structure.sizeY}×${structure.sizeZ}：${structure.palette.size} 种方块、${structure.blockEntities.size} 个方块实体$ent",
                    "Exported ${structure.sizeX}×${structure.sizeY}×${structure.sizeZ}: ${structure.palette.size} block types, ${structure.blockEntities.size} block entities$ent"
                )
            } catch (e: Throwable) {
                t("导出失败：${e.message}", "Export failed: ${e.message}")
            }
        }
    }
    val importStructure = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val structure = withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException(t("读取文件失败", "Failed to read file"))
                    StructureCodec.decode(bytes)
                }
                vm.structureClipboard = structure
                val ent = if (structure.entities.isNotEmpty()) t("、${structure.entities.size} 个实体", ", ${structure.entities.size} entities") else ""
                vm.toast = t(
                    "已加载结构 ${structure.sizeX}×${structure.sizeY}×${structure.sizeZ}：${structure.palette.size} 种方块、${structure.blockEntities.size} 个方块实体$ent，请设置粘贴坐标",
                    "Loaded ${structure.sizeX}×${structure.sizeY}×${structure.sizeZ}: ${structure.palette.size} block types, ${structure.blockEntities.size} block entities$ent; set a paste target"
                )
            } catch (e: Throwable) {
                vm.toast = t("导入失败：${e.message}", "Import failed: ${e.message}")
            }
        }
    }

    val sx = ((maxX.toIntOrNull() ?: 0) - (minX.toIntOrNull() ?: 0)) + 1
    val sy = ((maxY.toIntOrNull() ?: 0) - (minY.toIntOrNull() ?: 0)) + 1
    val sz = ((maxZ.toIntOrNull() ?: 0) - (minZ.toIntOrNull() ?: 0)) + 1

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(t("结构工具", "Structure tools")) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, t("返回", "Back")) }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(scroll).padding(12.dp)) {
            SectionCard(
                title = t("3D 框选选区", "3D region selection"),
                subtitle = t("精确到方块：X/Z 可在地图上点选两个角点，Y 用输入框（含边界）", "Block-precise: pick two corners on the map for X/Z, set Y with the inputs (inclusive)")
            ) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        Dimension.OVERWORLD to t("主世界", "Overworld"),
                        Dimension.NETHER to t("下界", "Nether"),
                        Dimension.END to t("末地", "The End")
                    ).forEach { (d, label) ->
                        FilterChip(selected = dimension == d, onClick = { dimension = d; mapDim = d }, label = { Text(label) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NumField("minX", minX, Modifier.weight(1f)) { minX = it }
                    NumField("maxX", maxX, Modifier.weight(1f)) { maxX = it }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NumField("minY", minY, Modifier.weight(1f)) { minY = it }
                    NumField("maxY", maxY, Modifier.weight(1f)) { maxY = it }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NumField("minZ", minZ, Modifier.weight(1f)) { minZ = it }
                    NumField("maxZ", maxZ, Modifier.weight(1f)) { maxZ = it }
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t("包含生物 / 实体", "Include entities"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = includeEntities, onCheckedChange = { includeEntities = it })
                }
                Text(
                    t("尺寸 ${sx}×${sy}×${sz} = ${sx * sy * sz} 方块（基岩版结构上限 64×384×64）", "Size ${sx}×${sy}×${sz} = ${sx * sy * sz} blocks (Bedrock limit 64×384×64)"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = {
                    val box = runCatching {
                        BlockBox(minX.toInt(), minY.toInt(), minZ.toInt(), maxX.toInt(), maxY.toInt(), maxZ.toInt(), dimension)
                    }.getOrNull()
                    if (box == null) vm.toast = t("选区坐标无效或范围过大（单轴上限 1024 区块 / 384 高度）", "Invalid selection or too large (max 1024 chunks / 384 blocks per axis)")
                    else vm.captureStructure(box, includeEntities)
                }, modifier = Modifier.fillMaxWidth()) { Text(t("复制选区（含容器 / 命令方块等数据）", "Copy selection (incl. container / command block data)")) }
            }

            Spacer(Modifier.height(10.dp))

            SectionCard(title = t("在地图上框选", "Pick on map"), subtitle = t("点击两次设置两个角点；「居中到选区」把地图移到当前选区", "Tap twice to set the two corners; \"Centre on selection\" moves the map to the current selection")) {
                SelectionMap(
                    bitmap = mapBitmap,
                    centerChunkX = mapCenterX,
                    centerChunkZ = mapCenterZ,
                    radius = mapRadius,
                    cornerA = cornerA,
                    cornerB = cornerB,
                    onTapWorld = ::selectWorldPoint
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { centerMapOnSelection() }, modifier = Modifier.weight(1f)) {
                        Text(t("居中到选区", "Centre on selection"))
                    }
                    Button(onClick = {
                        cornerA = null; cornerB = null
                    }, modifier = Modifier.weight(1f)) { Text(t("清除角点", "Clear corners")) }
                }
            }

            Spacer(Modifier.height(10.dp))

            val clip = vm.structureClipboard
            SectionCard(title = t("粘贴结构", "Paste structure"), subtitle = t("把剪贴板中的结构放置到目标坐标原点（可粘贴到其他维度）", "Places the clipboard structure at the target origin (any dimension)")) {
                if (clip == null) {
                    Text(
                        t("尚未复制或导入结构。请先在上方「复制选区」或「导入结构」。", "No structure copied or imported yet. Use \"Copy selection\" above or \"Import\"."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        t("剪贴板：${clip.sizeX}×${clip.sizeY}×${clip.sizeZ}，${clip.palette.size} 种方块，${clip.blockEntities.size} 个方块实体，${clip.entities.size} 个实体", "Clipboard: ${clip.sizeX}×${clip.sizeY}×${clip.sizeZ}, ${clip.palette.size} block types, ${clip.blockEntities.size} block entities, ${clip.entities.size} entities"),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        NumField("X", pasteX, Modifier.weight(1f)) { pasteX = it }
                        NumField("Y", pasteY, Modifier.weight(1f)) { pasteY = it }
                        NumField("Z", pasteZ, Modifier.weight(1f)) { pasteZ = it }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(t("同时放置实体", "Place entities too"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(checked = includeEntities, onCheckedChange = { includeEntities = it })
                    }
                    Spacer(Modifier.height(6.dp))
                    Button(onClick = {
                        val px = pasteX.toIntOrNull()
                        val py = pasteY.toIntOrNull()
                        val pz = pasteZ.toIntOrNull()
                        if (px == null || py == null || pz == null) vm.toast = t("粘贴坐标无效", "Invalid paste coordinates")
                        else vm.pasteStructure(px, py, pz, dimension, includeEntities)
                    }, modifier = Modifier.fillMaxWidth()) { Text(t("粘贴到 ($pasteX, $pasteY, $pasteZ)", "Paste at ($pasteX, $pasteY, $pasteZ)")) }
                }
            }

            Spacer(Modifier.height(10.dp))

            SectionCard(title = t("导入 / 导出结构文件", "Import / export structure"), subtitle = t("导出包含方块实体（容器、命令方块等）与可选生物；文件与基岩版 .mcstructure 兼容", "Export includes block entities (containers, command blocks, ...) and optional mobs; compatible with Bedrock .mcstructure")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { exportStructure.launch("structure.mcstructure") }, modifier = Modifier.weight(1f)) {
                        Text(t("导出选区", "Export selection"))
                    }
                    Button(onClick = { importStructure.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f)) {
                        Text(t("导入结构", "Import structure"))
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            SectionCard(title = t("区块复制", "Chunk copy"), subtitle = t("把整个区块列（地形、方块实体、实体、生物群系）复制到另一坐标", "Copies a whole chunk column (terrain, block entities, entities, biomes) to another location")) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        Dimension.OVERWORLD to t("主世界", "Overworld"),
                        Dimension.NETHER to t("下界", "Nether"),
                        Dimension.END to t("末地", "The End")
                    ).forEach { (d, label) ->
                        FilterChip(selected = chunkDim == d, onClick = { chunkDim = d }, label = { Text(label) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(t("源区块", "Source chunk"), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NumField(t("区块 X", "Chunk X"), chunkSrcX, Modifier.weight(1f)) { chunkSrcX = it }
                    NumField(t("区块 Z", "Chunk Z"), chunkSrcZ, Modifier.weight(1f)) { chunkSrcZ = it }
                }
                Spacer(Modifier.height(4.dp))
                Text(t("目标区块", "Target chunk"), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NumField(t("区块 X", "Chunk X"), chunkDstX, Modifier.weight(1f)) { chunkDstX = it }
                    NumField(t("区块 Z", "Chunk Z"), chunkDstZ, Modifier.weight(1f)) { chunkDstZ = it }
                }
                Spacer(Modifier.height(8.dp))
                Button(onClick = {
                    val sx = chunkSrcX.toIntOrNull()
                    val sz = chunkSrcZ.toIntOrNull()
                    val dx = chunkDstX.toIntOrNull()
                    val dz = chunkDstZ.toIntOrNull()
                    if (sx == null || sz == null || dx == null || dz == null) vm.toast = t("区块坐标无效", "Invalid chunk coordinates")
                    else vm.runWorldEdit { s ->
                        val copied = s.chunkEditor.copyChunk(sx, sz, chunkDim, dx, dz, chunkDim)
                        s.markDirty()
                        t("已复制 $copied 条区块记录：($sx, $sz) → ($dx, $dz)（记得保存）", "Copied $copied chunk records: ($sx, $sz) → ($dx, $dz) (remember to save)")
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text(t("复制区块", "Copy chunk")) }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SelectionMap(
    bitmap: Bitmap?,
    centerChunkX: Int,
    centerChunkZ: Int,
    radius: Int,
    cornerA: Pair<Int, Int>?,
    cornerB: Pair<Int, Int>?,
    onTapWorld: (Int, Int) -> Unit
) {
    val display = remember(bitmap, cornerA, cornerB, centerChunkX, centerChunkZ, radius) {
        val b = bitmap ?: return@remember null
        drawCorners(b, cornerA, cornerB, centerChunkX - radius, centerChunkZ - radius)
    }
    val onTap by rememberUpdatedState(onTapWorld)
    val bmp by rememberUpdatedState(bitmap)
    val ccx by rememberUpdatedState(centerChunkX)
    val ccz by rememberUpdatedState(centerChunkZ)
    val rad by rememberUpdatedState(radius)

    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val b = bmp ?: return@detectTapGestures
                    val world = mapTapToWorld(offset, size, b, ccx, ccz, rad) ?: return@detectTapGestures
                    onTap(world.first, world.second)
                }
            }
    ) {
        if (display != null) {
            Image(
                bitmap = display.asImageBitmap(),
                contentDescription = t("框选地图", "Selection map"),
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit
            )
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(t("渲染中…", "Rendering…"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun mapTapToWorld(
    tap: Offset, layoutSize: IntSize, bmp: Bitmap,
    centerChunkX: Int, centerChunkZ: Int, radius: Int
): Pair<Int, Int>? {
    val scale = min(layoutSize.width.toFloat() / bmp.width, layoutSize.height.toFloat() / bmp.height)
    if (scale <= 0f) return null
    val offX = (layoutSize.width - bmp.width * scale) / 2f
    val offY = (layoutSize.height - bmp.height * scale) / 2f
    val px = ((tap.x - offX) / scale).toInt().coerceIn(0, bmp.width - 1)
    val py = ((tap.y - offY) / scale).toInt().coerceIn(0, bmp.height - 1)
    val wx = (centerChunkX - radius) * 16 + px
    val wz = (centerChunkZ - radius) * 16 + py
    return wx to wz
}

private fun drawCorners(
    src: Bitmap, a: Pair<Int, Int>?, b: Pair<Int, Int>?,
    originChunkX: Int, originChunkZ: Int
): Bitmap {
    val out = src.copy(Bitmap.Config.ARGB_8888, false)
    val c = Canvas(out)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    fun mark(p: Pair<Int, Int>, color: Int) {
        val px = p.first - originChunkX * 16
        val py = p.second - originChunkZ * 16
        if (px in 0 until src.width && py in 0 until src.height) {
            paint.color = color
            paint.style = Paint.Style.FILL
            c.drawRect(px.toFloat() - 2f, py.toFloat() - 2f, px.toFloat() + 2f, py.toFloat() + 2f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1f
            c.drawRect(px.toFloat() - 5f, py.toFloat() - 5f, px.toFloat() + 5f, py.toFloat() + 5f, paint)
        }
    }
    a?.let { mark(it, Color.RED) }
    b?.let { mark(it, Color.CYAN) }
    return out
}

@Composable
private fun NumField(label: String, value: String, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { text -> if (text.isEmpty() || text.toIntOrNull() != null || text == "-") onChange(text) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier
    )
}
