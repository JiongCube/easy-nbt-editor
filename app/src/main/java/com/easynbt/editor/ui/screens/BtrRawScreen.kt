package com.easynbt.editor.ui.screens

import com.easynbt.editor.ui.i18n.t

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.easynbt.core.db.DbKeys
import com.easynbt.core.inventory.PlayerInventory
import com.easynbt.core.nbt.BedrockNbtCodec
import com.easynbt.core.nbt.NbtCompound
import com.easynbt.core.nbt.NbtList
import com.easynbt.core.nbt.NbtType
import com.easynbt.core.world.ChunkKey
import com.easynbt.core.world.ChunkTag
import com.easynbt.core.world.Dimension
import com.easynbt.core.world.WorldFiles
import com.easynbt.editor.access.WorldSession
import com.easynbt.editor.ui.EditorViewModel
import java.io.ByteArrayOutputStream
import java.io.File

data class RawKeyEntry(
    val label: String,
    val subtitle: String,
    val dbKey: ByteArray? = null,
    val isLevelDat: Boolean = false,
    val isPlayer: Boolean = false
)

/**
 * Original BTR-style "no UI" mode: a flat list of raw LevelDB / NBT records
 * that can be opened directly in the editable NBT tree, with no visual
 * item/inventory abstractions in between.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BtrRawScreen(vm: EditorViewModel, onBack: () -> Unit, onSwitchToVisual: () -> Unit) {
    val session = vm.session ?: run { LaunchedEffect(Unit) { onBack() }; return }
    var entries by remember(session) { mutableStateOf(collectRawEntries(session)) }
    var selected by remember(session) { mutableStateOf<RawKeyEntry?>(null) }
    var editedRoot by remember(session) { mutableStateOf<NbtCompound?>(null) }
    var rawWasList by remember(session) { mutableStateOf(false) }

    if (selected != null && editedRoot != null) {
        val entry = selected!!
        val root = editedRoot!!
        NbtEditorScreen(
            title = t("原始编辑 · ${entry.label}", "Raw edit · ${entry.label}"),
            root = root,
            onChanged = { session.markDirty() },
            onBack = { selected = null; editedRoot = null },
            footer = {
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Button(
                        onClick = {
                            val message = commitRawEntry(session, entry, root, rawWasList)
                            vm.toast = message
                            entries = collectRawEntries(session)
                            selected = null
                            editedRoot = null
                            if (message.startsWith(t("已写回", "Written back"))) vm.markNbtEdited()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(t("写回此键", "Write back this key")) }
                    Spacer(Modifier.height(4.dp))
                    TextButton(onClick = { selected = null; editedRoot = null }) {
                        Text(t("放弃修改并返回", "Discard changes & back"))
                    }
                }
            }
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(t("BTR 原始模式 · ${entries.size} 项", "BTR raw mode · ${entries.size} entries")) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, t("返回", "Back")) }
                },
                actions = {
                    IconButton(onClick = onSwitchToVisual) {
                        Icon(Icons.Filled.Visibility, t("切换到可视化 UI 模式", "Switch to visual UI mode"))
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text(
                t("仿原版 BTR 的无 UI 编辑：直接列出存档中的 NBT 记录，点击条目编辑原始标签并写回。", "BTR-style raw editing: lists NBT records directly; tap an entry to edit raw tags and write back."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            )
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp)
            ) {
                items(entries, key = { it.isLevelDat.toString() + it.label + it.subtitle }) { entry ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                val loaded = loadRawEntry(session, entry) ?: run {
                                    vm.toast = t("无法解析该记录：${entry.label}", "Cannot parse record: ${entry.label}")
                                    return@clickable
                                }
                                rawWasList = entry.dbKey?.let { session.db.get(it)?.firstOrNull()?.toInt() == NbtType.LIST } ?: false
                                editedRoot = loaded
                                selected = entry
                            }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                entry.label,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(entry.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

private fun collectRawEntries(session: WorldSession): List<RawKeyEntry> {
    val out = ArrayList<RawKeyEntry>()
    out.add(RawKeyEntry("level.dat", t("世界配置文件", "World configuration")))
    session.db.scan(ByteArray(0)) { key, _ ->
        val textKey = runCatching { String(key, Charsets.UTF_8) }.getOrNull()
        if (textKey != null && (textKey == DbKeys.LOCAL_PLAYER_NAME || textKey.startsWith(DbKeys.PLAYER_PREFIX))) {
            out.add(RawKeyEntry(textKey, t("玩家 NBT", "Player NBT"), dbKey = key.copyOf(), isPlayer = true))
        } else {
            val d = ChunkKey.decode(key)
            if (d != null && d.tag in intArrayOf(ChunkTag.ENTITY, ChunkTag.BLOCK_ENTITY, ChunkTag.PENDING_TICKS)) {
                val kind = when (d.tag) {
                    ChunkTag.ENTITY -> t("实体", "Entities")
                    ChunkTag.BLOCK_ENTITY -> t("方块实体", "Block entities")
                    else -> t("计划刻", "Pending ticks")
                }
                out.add(
                    RawKeyEntry(
                        "$kind (${d.x}, ${d.z})",
                        "${Dimension.name(d.dimension)} · tag 0x${d.tag.toString(16)}",
                        dbKey = key.copyOf()
                    )
                )
            }
        }
        true
    }
    return out
}

private fun loadRawEntry(session: WorldSession, entry: RawKeyEntry): NbtCompound? =
    runCatching {
        if (entry.isLevelDat) {
            val root = BedrockNbtCodec.readLevelDat(File(session.workspace, WorldFiles.LEVEL_DAT).readBytes())
            root
        } else {
            val raw = entry.dbKey?.let { session.db.get(it) } ?: return null
            if (entry.isPlayer) {
                BedrockNbtCodec.readCompound(raw)
            } else {
                val records = session.chunkReader.parseEntityRecords(raw)
                val wrapper = NbtCompound()
                wrapper["records"] = NbtList(NbtType.COMPOUND, records.toMutableList())
                wrapper
            }
        }
    }.getOrNull()

private fun commitRawEntry(
    session: WorldSession,
    entry: RawKeyEntry,
    edited: NbtCompound,
    rawWasList: Boolean
): String = runCatching {
    when {
        entry.isLevelDat -> {
            if (WorldFiles.writeLevelDatRoot(session.workspace, edited)) {
                session.refreshWorldInfo()
                session.markDirty()
                t("已写回 level.dat", "Written back to level.dat")
            } else t("写回 level.dat 失败", "Failed to write level.dat")
        }
        entry.isPlayer -> {
            session.writeRawDbKey(entry.dbKey!!, BedrockNbtCodec.writeCompound(edited))
            if (entry.label == session.activePlayerKey) {
                session.root.clear()
                session.root.entries.putAll(edited.entries)
                session.refreshInventory()
            }
            t("已写回玩家 ${entry.label}", "Written back to player ${entry.label}")
        }
        else -> {
            val list = edited.getList("records")
                ?: return t("编辑结果缺少 records 列表，未写回", "Edited NBT lacks a records list; nothing written")
            val records = list.items.filterIsInstance<NbtCompound>()
            val out = ByteArrayOutputStream()
            if (rawWasList) {
                out.write(BedrockNbtCodec.write(NbtList(NbtType.COMPOUND, records.toMutableList()), ""))
            } else {
                for (r in records) out.write(BedrockNbtCodec.writeCompound(r))
            }
            session.writeRawDbKey(entry.dbKey!!, out.toByteArray())
            t("已写回 ${records.size} 条记录", "Wrote back ${records.size} records")
        }
    }
}.getOrElse { t("写回失败：${it.message}", "Write-back failed: ${it.message}") }
