package com.easynbt.editor.ui.screens

import com.easynbt.editor.ui.i18n.t

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.easynbt.core.nbt.Snbt
import com.easynbt.core.world.BlockBox
import com.easynbt.core.world.ChunkEditor
import com.easynbt.core.world.ChunkPos
import com.easynbt.core.world.Dimension
import com.easynbt.core.world.FlatLayer
import com.easynbt.core.world.FlatWorldSpec
import com.easynbt.core.world.StructureCodec
import com.easynbt.editor.ui.EditorViewModel
import com.easynbt.editor.ui.components.SectionCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolsScreen(vm: EditorViewModel, onBack: () -> Unit) {
    val session = vm.session ?: run { LaunchedEffect(Unit) { onBack() }; return }
    val context = LocalContext.current
    val scroll = rememberScrollState()

    // ------------------------------------------------------------- teleport
    var tpX by remember { mutableStateOf("0") }
    var tpY by remember { mutableStateOf("70") }
    var tpZ by remember { mutableStateOf("0") }
    LaunchedEffect(session) {
        session.currentPosition()?.let { (x, y, z) ->
            tpX = x.toInt().toString()
            tpY = y.toInt().toString()
            tpZ = z.toInt().toString()
        }
    }

    // ------------------------------------------------------------- region edit
    var editDimension by remember { mutableIntStateOf(Dimension.OVERWORLD) }
    var minX by remember { mutableStateOf("0") }
    var maxX by remember { mutableStateOf("15") }
    var minY by remember { mutableStateOf("60") }
    var maxY by remember { mutableStateOf("70") }
    var minZ by remember { mutableStateOf("0") }
    var maxZ by remember { mutableStateOf("15") }
    var fromBlock by remember { mutableStateOf("stone") }
    var toBlock by remember { mutableStateOf("diamond_block") }
    var replaceMode by remember { mutableStateOf(true) }

    // ------------------------------------------------------------- chunk reset
    var resetChunkX by remember { mutableStateOf("0") }
    var resetChunkZ by remember { mutableStateOf("0") }
    var resetRadius by remember { mutableIntStateOf(0) }
    var confirmReset by remember { mutableStateOf(false) }

    // ------------------------------------------------------------- superflat
    var flatLayers by remember { mutableStateOf(FlatWorldSpec.defaultLayers) }
    var flatBiome by remember { mutableStateOf("1") }
    var confirmFlat by remember { mutableStateOf(false) }

    // ------------------------------------------------------------- structure
    val exportStructure = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val box = runCatching {
            BlockBox(
                minX.toInt(), minY.toInt(), minZ.toInt(),
                maxX.toInt(), maxY.toInt(), maxZ.toInt(),
                editDimension
            )
        }.getOrNull()
        if (box == null) {
            vm.toast = t("选区坐标无效或范围过大", "Invalid selection or too large")
            return@rememberLauncherForActivityResult
        }
        vm.runWorldEdit { s ->
            try {
                val structure = StructureCodec.capture(s.chunkReader, box)
                val bytes = StructureCodec.encodeBytes(structure)
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: return@runWorldEdit t("写入文件失败", "Failed to write file")
                t("已导出结构 ${structure.sizeX}×${structure.sizeY}×${structure.sizeZ}，${structure.palette.size} 种方块", "Exported structure ${structure.sizeX}×${structure.sizeY}×${structure.sizeZ}, ${structure.palette.size} block types")
            } catch (e: Throwable) {
                t("导出失败：${e.message}", "Export failed: ${e.message}")
            }
        }
    }
    val importStructure = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        vm.runWorldEdit { s ->
            try {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: return@runWorldEdit t("读取文件失败", "Failed to read file")
                val structure = StructureCodec.decode(bytes)
                val px = minX.toIntOrNull()
                val py = minY.toIntOrNull()
                val pz = minZ.toIntOrNull()
                if (px == null || py == null || pz == null) return@runWorldEdit t("选区起点坐标无效", "Invalid origin coordinates")
                val result = s.chunkEditor.placeStructure(structure, px, py, pz, editDimension)
                s.markDirty()
                t("已放置 ${result.changedBlocks} 个方块到 ($px, $py, $pz)", "Placed ${result.changedBlocks} blocks at ($px, $py, $pz)")
            } catch (e: Throwable) {
                t("导入失败：${e.message}", "Import failed: ${e.message}")
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(t("世界工具", "World tools")) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, t("返回", "Back")) }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(scroll).padding(12.dp)) {
            SectionCard(title = t("传送与出生点", "Teleport & spawn"), subtitle = t("直接修改玩家 Pos 与 level.dat 出生点", "Directly edits player Pos and level.dat spawn")) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NumField("X", tpX, Modifier.weight(1f)) { tpX = it }
                    NumField("Y", tpY, Modifier.weight(1f)) { tpY = it }
                    NumField("Z", tpZ, Modifier.weight(1f)) { tpZ = it }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val x = tpX.toDoubleOrNull()
                            val y = tpY.toDoubleOrNull()
                            val z = tpZ.toDoubleOrNull()
                            if (x == null || y == null || z == null) {
                                vm.toast = t("请输入有效的 X / Y / Z 数字", "Enter valid X / Y / Z numbers")
                            } else if (session.teleport(x, y, z)) {
                                vm.markNbtEdited()
                                vm.toast = t("已传送 ${session.activePlayerKey} 到 $x, $y, $z（记得保存）", "Teleported ${session.activePlayerKey} to $x, $y, $z (remember to save)")
                            } else {
                                vm.toast = t("传送失败：该玩家缺少 Pos 字段", "Teleport failed: player Pos tag is missing")
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text(t("传送玩家", "Teleport player")) }
                    Button(onClick = {
                        val sp = session.spawnPoint()
                        if (sp == null) vm.toast = t("level.dat 中没有出生点字段", "No spawn field in level.dat")
                        else {
                            tpX = sp.first.toString()
                            tpY = sp.second.toString()
                            tpZ = sp.third.toString()
                            session.teleport(sp.first + 0.5, sp.second + 2.0, sp.third + 0.5)
                            vm.markNbtEdited()
                            vm.toast = t("已传送到出生点 ${sp.first}, ${sp.second}, ${sp.third}", "Teleported to spawn ${sp.first}, ${sp.second}, ${sp.third}")
                        }
                    }, modifier = Modifier.weight(1f)) { Text(t("去出生点", "Go to spawn")) }
                }
                Spacer(Modifier.height(6.dp))
                Button(onClick = {
                    val x = tpX.toIntOrNull()
                    val y = tpY.toIntOrNull()
                    val z = tpZ.toIntOrNull()
                    if (x == null || y == null || z == null) vm.toast = t("出生点需要整数坐标", "Spawn requires integer coordinates")
                    else if (session.setSpawnPoint(x, y, z)) vm.toast = t("已设置世界出生点（保存后生效）", "World spawn set (applies after saving)")
                    else vm.toast = t("写入出生点失败", "Failed to write spawn point")
                }, modifier = Modifier.fillMaxWidth()) { Text(t("将以上坐标设为世界出生点", "Set the above coordinates as world spawn")) }
            }

            Spacer(Modifier.height(10.dp))

            SectionCard(title = t("区域方块编辑", "Region block editing"), subtitle = t("按坐标选区替换或填充方块，支持跨区块", "Replace or fill blocks in a coordinate region, across chunks")) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(Dimension.OVERWORLD to t("主世界", "Overworld"), Dimension.NETHER to t("下界", "Nether"), Dimension.END to t("末地", "The End"))
                        .forEach { (d, label) ->
                            FilterChip(selected = editDimension == d, onClick = { editDimension = d }, label = { Text(label) })
                        }
                }
                Spacer(Modifier.height(8.dp))
                Text(t("选区范围（含边界）", "Selection bounds (inclusive)"), style = MaterialTheme.typography.labelLarge)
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
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(selected = replaceMode, onClick = { replaceMode = true }, label = { Text(t("查找替换", "Find & replace")) })
                    FilterChip(selected = !replaceMode, onClick = { replaceMode = false }, label = { Text(t("填充", "Fill")) })
                }
                Spacer(Modifier.height(8.dp))
                if (replaceMode) {
                    OutlinedTextField(value = fromBlock, onValueChange = { fromBlock = it }, label = { Text(t("原方块 ID", "Source block ID")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                }
                OutlinedTextField(
                    value = toBlock, onValueChange = { toBlock = it },
                    label = { Text(if (replaceMode) t("替换为目标方块 ID", "Replacement block ID") else t("填充方块 ID", "Fill block ID")) },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Text(
                    t("例如 stone / minecraft:grass_block / diamond_block；大范围操作可能需要几秒", "e.g. stone / minecraft:grass_block / diamond_block; large edits may take a few seconds"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        val box = runCatching {
                            BlockBox(
                                minX.toInt(), minY.toInt(), minZ.toInt(),
                                maxX.toInt(), maxY.toInt(), maxZ.toInt(),
                                editDimension
                            )
                        }.getOrNull()
                        if (box == null) {
                            vm.toast = t("选区坐标无效或范围过大（单轴上限 1024 区块 / 384 高度）", "Invalid selection or too large (max 1024 chunks / 384 blocks per axis)")
                        } else {
                            val from = fromBlock.trim()
                            val to = toBlock.trim()
                            if (to.isEmpty() || (replaceMode && from.isEmpty())) {
                                vm.toast = t("请填写方块 ID", "Enter a block ID")
                            } else {
                                vm.runWorldEdit { s ->
                                    val result = if (replaceMode) {
                                        s.chunkEditor.replaceBlocks(box, from, to)
                                    } else {
                                        s.chunkEditor.fillBlocks(box, to)
                                    }
                                    t("已处理 ${result.changedBlocks} 个方块，涉及 ${result.touchedChunks} 个区块", "Changed ${result.changedBlocks} blocks across ${result.touchedChunks} chunks") +
                                        if (result.failedChunks > 0) t("，${result.failedChunks} 个区块写入失败", ", ${result.failedChunks} chunks failed") else ""
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (replaceMode) t("执行替换", "Run replace") else t("执行填充", "Run fill")) }
            }

            Spacer(Modifier.height(10.dp))

            SectionCard(title = t("重置 / 删除区块", "Reset / delete chunks"), subtitle = t("删除区块全部记录，下次进入游戏由原版重新生成", "Deletes all chunk records; vanilla regenerates them next launch")) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NumField(t("区块 X", "Chunk X"), resetChunkX, Modifier.weight(1f)) { resetChunkX = it }
                    NumField(t("区块 Z", "Chunk Z"), resetChunkZ, Modifier.weight(1f)) { resetChunkZ = it }
                    NumField(t("半径", "Radius"), resetRadius.toString(), Modifier.weight(1f)) { resetRadius = it.toIntOrNull() ?: 0 }
                }
                Spacer(Modifier.height(8.dp))
                if (!confirmReset) {
                    Button(
                        onClick = { confirmReset = true },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(t("选择要删除的区块…", "Select chunks to delete…")) }
                } else {
                    Text(t("⚠ 将删除该区域所有地形、生物群系与实体数据，且不可撤销（保存前仍可放弃）", "⚠ Deletes all terrain, biomes and entities in this area. Irreversible (discard changes to abort)."), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { confirmReset = false }, modifier = Modifier.weight(1f)) { Text(t("取消", "Cancel")) }
                        Button(
                            onClick = {
                                confirmReset = false
                                val cx = resetChunkX.toIntOrNull()
                                val cz = resetChunkZ.toIntOrNull()
                                if (cx == null || cz == null) vm.toast = t("区块坐标无效", "Invalid chunk coordinates")
                                else vm.runWorldEdit { s ->
                                    val r = resetRadius.coerceIn(0, 8)
                                    val chunks = (cx - r..cx + r).flatMap { x ->
                                        (cz - r..cz + r).map { z -> ChunkPos(x, z, editDimension) }
                                    }
                                    val removed = s.chunkEditor.deleteChunks(chunks)
                                    t("已删除 ${chunks.size} 个区块的 $removed 条 LevelDB 记录", "Deleted $removed LevelDB records across ${chunks.size} chunks")
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.weight(1f)
                        ) { Text(t("确认删除", "Confirm deletion")) }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            SectionCard(title = t("超平坦世界", "Superflat world"), subtitle = t("设置 Generator=2 与 FlatWorldLayers，并清空旧地形重新生成", "Sets Generator=2 and FlatWorldLayers, then regenerates terrain")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t("生物群系 ID", "Biome ID"), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                    NumField("ID", flatBiome, Modifier.widthIn(min = 90.dp, max = 140.dp)) { flatBiome = it }
                }
                Spacer(Modifier.height(8.dp))
                Text(t("方块层（从下到上）", "Layers (bottom to top)"), style = MaterialTheme.typography.labelLarge)
                flatLayers.forEachIndexed { index, layer ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = layer.blockName,
                            onValueChange = { text ->
                                flatLayers = flatLayers.toMutableList().also { it[index] = layer.copy(blockName = text) }
                            },
                            label = { Text(t("方块", "Blocks")) },
                            singleLine = true,
                            modifier = Modifier.weight(2f)
                        )
                        OutlinedTextField(
                            value = layer.count.toString(),
                            onValueChange = { text ->
                                val n = text.toIntOrNull() ?: return@OutlinedTextField
                                if (n in 1..128) flatLayers = flatLayers.toMutableList().also { it[index] = layer.copy(count = n) }
                            },
                            label = { Text(t("层数", "Layers")) },
                            singleLine = true,
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = {
                            if (flatLayers.size > 1) flatLayers = flatLayers.toMutableList().also { it.removeAt(index) }
                        }) { Icon(Icons.Filled.Delete, t("删除层", "Remove layer")) }
                    }
                }
                androidx.compose.material3.TextButton(onClick = { flatLayers = flatLayers + FlatLayer("minecraft:stone", 1) }) {
                    Icon(Icons.Filled.Add, t("添加层", "Add layer"))
                    Text(t("添加层", "Add layer"))
                }
                Spacer(Modifier.height(4.dp))
                if (!confirmFlat) {
                    Button(
                        onClick = { confirmFlat = true },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(t("转换为超平坦…", "Convert to superflat…")) }
                } else {
                    Text(t("⚠ 将删除所有维度现有地形并按以上层配置重新生成，请先做好备份", "⚠ Deletes existing terrain in all dimensions and regenerates from the layers above. Back up first."), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { confirmFlat = false }, modifier = Modifier.weight(1f)) { Text(t("取消", "Cancel")) }
                        Button(
                            onClick = {
                                confirmFlat = false
                                val spec = FlatWorldSpec(biomeId = flatBiome.toIntOrNull() ?: 1, layers = flatLayers)
                                vm.runWorldEdit { s ->
                                    if (s.convertToSuperflat(spec)) t("已转换为超平坦世界（共 ${spec.layerCount} 层），保存后下次进入游戏生效", "Converted to superflat (${spec.layerCount} layers); applies after saving")
                                    else t("转换失败：无法写入 level.dat", "Conversion failed: cannot write level.dat")
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.weight(1f)
                        ) { Text(t("确认转换", "Confirm conversion")) }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            SectionCard(title = t("导出 NBT", "Export NBT"), subtitle = t("导出当前编辑对象的 NBT 文件，便于分享或备份", "Export the current NBT for sharing or backup")) {
                Button(onClick = {
                    val dir = File(context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS), "nbt")
                    dir.mkdirs()
                    val key = session.activePlayerKey.replace(Regex("[^\\w\\-]+"), "_").take(40)
                    val file = File(dir, "${key}_${System.currentTimeMillis()}.nbt")
                    file.writeBytes(com.easynbt.core.nbt.BedrockNbtCodec.writeCompound(session.root))
                    vm.toast = t("已导出 NBT：${file.name}", "NBT exported: ${file.name}")
                }, modifier = Modifier.fillMaxWidth()) { Text(t("导出当前玩家 NBT", "Export current player NBT")) }
                Spacer(Modifier.height(6.dp))
                Button(onClick = {
                    val dir = File(context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS), "nbt")
                    dir.mkdirs()
                    val key = session.activePlayerKey.replace(Regex("[^\\w\\-]+"), "_").take(40)
                    val file = File(dir, "${key}_${System.currentTimeMillis()}.snbt.txt")
                    file.writeText(Snbt.format(session.root))
                    vm.toast = t("已导出 SNBT 文本：${file.name}", "SNBT exported: ${file.name}")
                }, modifier = Modifier.fillMaxWidth()) { Text(t("导出 SNBT 文本", "Export SNBT text")) }
            }

            Spacer(Modifier.height(10.dp))

            SectionCard(title = t("结构导入导出", "Structure import / export"), subtitle = t("将选区导出为 .mcstructure，或导入结构放置到选区起点", "Export the selection as .mcstructure, or import one at the selection origin")) {
                Text(
                    t("导出使用上方「区域方块编辑」的选区（含维度）；导入会把结构放置到选区起点 (minX, minY, minZ)。结构文件与基岩版结构方块兼容。", "Export uses the selection above (and its dimension); import places the structure at the selection origin (minX, minY, minZ). Structure files are compatible with Bedrock structure blocks."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { exportStructure.launch("structure.mcstructure") },
                        modifier = Modifier.weight(1f)
                    ) { Text(t("导出选区为结构", "Export selection")) }
                    Button(
                        onClick = { importStructure.launch(arrayOf("*/*")) },
                        modifier = Modifier.weight(1f)
                    ) { Text(t("导入结构", "Import structure")) }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun NumField(label: String, value: String, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { text -> if (text.isEmpty() || text.toIntOrNull() != null || text == "-") onChange(text) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier
    )
}

