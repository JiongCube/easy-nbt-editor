package com.easynbt.editor.ui

import com.easynbt.editor.ui.i18n.t

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.easynbt.core.inventory.InventoryArea
import com.easynbt.core.item.ItemStack
import com.easynbt.core.nbt.BedrockNbtCodec
import com.easynbt.core.preset.ApplyReport
import com.easynbt.core.preset.ItemPreset
import com.easynbt.core.preset.PresetEngine
import com.easynbt.core.player.PlayerField
import com.easynbt.core.player.PlayerFields
import com.easynbt.core.world.BlockBox
import com.easynbt.core.world.Structure
import com.easynbt.core.world.StructureCodec
import com.easynbt.editor.access.AccessKind
import com.easynbt.editor.access.SafRootsStore
import com.easynbt.editor.access.ShizukuShell
import com.easynbt.editor.access.WorldAccessException
import com.easynbt.editor.access.WorldRepository
import com.easynbt.editor.access.WorldSession
import com.easynbt.editor.access.WorldSource
import com.easynbt.editor.data.AssetCatalog
import com.easynbt.editor.data.PresetStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class SlotRef(val area: InventoryArea, val index: Int)

/** Single source of truth for the editor UI. */
class EditorViewModel(application: Application) : AndroidViewModel(application) {

    val repo = WorldRepository(application)
    private val assetCatalog = AssetCatalog(application)
    val catalog: com.easynbt.core.item.ItemCatalog get() = assetCatalog.items
    val blocks: com.easynbt.core.world.BlockCatalog get() = assetCatalog.blocks
    val biomes: com.easynbt.core.world.BiomeCatalog get() = assetCatalog.biomes
    val builtInPresets: List<ItemPreset> get() = assetCatalog.builtInPresets
    val presetStore = PresetStore(application, assetCatalog.builtInPresets)
    private val safRoots = SafRootsStore(application)

    var worlds by mutableStateOf<List<WorldSource>>(emptyList())
        private set
    var scanning by mutableStateOf(false)
        private set
    var shizukuGranted by mutableStateOf(ShizukuShell.isGranted())
        private set
    var session by mutableStateOf<WorldSession?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var toast by mutableStateOf<String?>(null)
    var revision by mutableIntStateOf(0)
        private set
    var activeArea by mutableStateOf(InventoryArea.INVENTORY)
    var selectedSlot by mutableStateOf<SlotRef?>(null)
    var clipboard by mutableStateOf<ItemStack?>(null)
    var allowOverLimit by mutableStateOf(false)
    var strictCompatibility by mutableStateOf(true)
    /** Visual compose UI vs. original BTR-style raw NBT tree. */
    var btrRawMode by mutableStateOf(false)
    var canUndo by mutableStateOf(false)
        private set
    var lastExportBackup by mutableStateOf<File?>(null)

    /** Copied region (structure template) for paste / export, set by the structure tool. */
    var structureClipboard by mutableStateOf<Structure?>(null)

    private val undoStack = ArrayDeque<ByteArray>()

    fun refreshWorlds() {
        scanning = true
        shizukuGranted = ShizukuShell.isGranted()
        viewModelScope.launch(Dispatchers.IO) {
            val found = runCatching { repo.listWorlds() }.getOrElse { emptyList() }
            withContext(Dispatchers.Main) {
                worlds = found
                scanning = false
            }
        }
    }

    fun onShizukuPermissionResult(granted: Boolean) {
        shizukuGranted = granted && ShizukuShell.isGranted()
        refreshWorlds()
    }

    fun requestShizuku() {
        ShizukuShell.requestPermission()
        shizukuGranted = ShizukuShell.isGranted()
    }

    fun addSafRoot(uri: Uri) {
        safRoots.add(uri)
        toast = t("已添加文档目录", "Folder added")
        refreshWorlds()
    }

    fun removeSafRoot(uri: Uri) {
        safRoots.remove(uri)
        refreshWorlds()
    }

    fun safRootUris(): List<Uri> = safRoots.all()

    fun inspectDirectPath(path: String): WorldSource? =
        runCatching { repo.inspectDirect(File(path)) }.getOrNull()

    fun openWorld(source: WorldSource) {
        if (busy) return
        busy = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val existing = session
                existing?.close()
                val opened = repo.open(source)
                undoStack.clear()
                canUndo = false
                selectedSlot = null
                activeArea = InventoryArea.INVENTORY
                withContext(Dispatchers.Main) {
                    session = opened
                    revision++
                    toast = t("已打开：${source.displayName}", "Opened: ${source.displayName}")
                }
            } catch (t: Throwable) {
                val msg = if (t is WorldAccessException) t.message else t("打开失败：${t.message}", "Open failed: ${t.message}")
                withContext(Dispatchers.Main) { toast = msg }
            } finally {
                withContext(Dispatchers.Main) { busy = false }
            }
        }
    }

    fun saveWorld() {
        val current = session ?: return
        if (busy) return
        busy = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val backup = current.save()
                withContext(Dispatchers.Main) {
                    toast = t("已保存并写回；编辑前备份：${backup.name}", "Saved & written back; pre-edit backup: ${backup.name}")
                    revision++
                }
            } catch (t: Throwable) {
                withContext(Dispatchers.Main) {
                    toast = t("保存失败：${t.message}（已保留编辑前备份，存档未被覆盖为错误数据）", "Save failed: ${t.message} (pre-edit backup kept; world not overwritten)")
                }
            } finally {
                withContext(Dispatchers.Main) { busy = false }
            }
        }
    }

    fun closeWorld() {
        session?.close()
        session = null
        selectedSlot = null
        undoStack.clear()
        canUndo = false
        revision++
    }

    fun itemAt(ref: SlotRef): ItemStack? = session?.inventory?.item(ref.area, ref.index)

    private fun pushUndo() {
        val current = session ?: return
        undoStack.addLast(BedrockNbtCodec.writeCompound(current.root))
        while (undoStack.size > 20) undoStack.removeFirst()
        canUndo = true
    }

    fun undo() {
        val current = session ?: return
        val snapshot = undoStack.removeLastOrNull() ?: return
        val restored = BedrockNbtCodec.readCompound(snapshot)
        current.root.clear()
        current.root.entries.putAll(restored.entries)
        current.markDirty()
        canUndo = undoStack.isNotEmpty()
        revision++
        toast = t("已撤销上一步", "Undid last change")
    }

    private fun mutate(block: () -> Unit) {
        val current = session ?: return
        pushUndo()
        block()
        current.markDirty()
        revision++
    }

    fun editItem(ref: SlotRef, block: (ItemStack) -> Unit) {
        mutate {
            val item = session?.inventory?.item(ref.area, ref.index) ?: return@mutate
            block(item)
        }
    }

    fun setSlotItem(ref: SlotRef, id: String, count: Int = 1, data: Int = 0) {
        mutate { session?.inventory?.setItem(ref.area, ref.index, id, count, data) }
    }

    fun clearSlot(ref: SlotRef) {
        mutate { session?.inventory?.clear(ref.area, ref.index) }
    }

    fun copySlot(ref: SlotRef) {
        val item = itemAt(ref) ?: return
        clipboard = item.deepCopy()
        toast = t("已复制：${catalog.displayName(item.itemId)}", "Copied: ${catalog.displayName(item.itemId)}")
    }

    fun pasteSlot(ref: SlotRef) {
        val copied = clipboard ?: return
        mutate {
            val inv = session?.inventory ?: return@mutate
            val target = if (inv.item(ref.area, ref.index) == null) {
                inv.setItem(ref.area, ref.index, copied.itemId)
            } else {
                inv.item(ref.area, ref.index)!!
            }
            val copy = copied.deepCopy()
            target.nbt.clear()
            target.nbt.entries.putAll(copy.nbt.entries)
            if (ref.area == InventoryArea.INVENTORY || ref.area == InventoryArea.ENDER_CHEST) {
                target.nbt.putByte(ItemStack.KEY_SLOT, ref.index)
            } else {
                target.nbt.remove(ItemStack.KEY_SLOT)
            }
        }
        toast = t("已粘贴到槽位 ${ref.index + 1}", "Pasted into slot ${ref.index + 1}")
    }

    fun applyPreset(preset: ItemPreset, ref: SlotRef): ApplyReport? {
        val current = session ?: return null
        val item = current.inventory.item(ref.area, ref.index) ?: return null
        pushUndo()
        val report = PresetEngine.apply(item, preset, allowOverLimit, strictCompatibility)
        if (report.hasChanges) {
            current.markDirty()
            revision++
        } else {
            undoStack.removeLastOrNull()
            canUndo = undoStack.isNotEmpty()
        }
        toast = when {
            !report.hasChanges -> t("预设未产生变化（请检查物品是否为空或兼容性）", "Preset made no changes (check item slot and compatibility)")
            report.clampedCount > 0 && !allowOverLimit ->
                t("已应用 ${report.enchantsApplied} 项，${report.clampedCount} 项已回落到原版上限", "Applied ${report.enchantsApplied}; ${report.clampedCount} clamped to vanilla limits")
            report.skippedCount > 0 ->
                t("已应用 ${report.enchantsApplied} 项，跳过 ${report.skippedCount} 项不兼容附魔", "Applied ${report.enchantsApplied}; skipped ${report.skippedCount} incompatible enchantments")
            else -> t("已应用预设：${preset.nameZh}", "Preset applied: ${preset.nameZh}")
        }
        return report
    }

    fun capturePreset(ref: SlotRef, nameZh: String, nameEn: String): ItemPreset? {
        val item = itemAt(ref) ?: return null
        val id = "custom_" + System.currentTimeMillis().toString(36)
        val preset = PresetEngine.capture(item, id, nameZh, nameEn)
        val saved = presetStore.upsert(preset)
        toast = t("已保存自定义预设：${saved.nameZh}", "Custom preset saved: ${saved.nameZh}")
        return saved
    }

    fun setPlayerField(field: PlayerField, input: String): Result<Unit> {
        val current = session ?: return Result.failure(IllegalStateException(t("未打开存档", "No world opened")))
        pushUndo()
        val result = PlayerFields.set(current.root, field, input)
        if (result.isSuccess) {
            current.markDirty()
            revision++
        } else {
            undoStack.removeLastOrNull()
            canUndo = undoStack.isNotEmpty()
        }
        return result
    }

    fun accessLabel(kind: AccessKind): String = when (kind) {
        AccessKind.SHIZUKU -> "Shizuku"
        AccessKind.SAF -> "SAF"
        AccessKind.DIRECT -> t("共享目录", "Shared storage")
    }

    // ------------------------------------------------------------- multi-player

    val activePlayerKey: String get() = session?.activePlayerKey ?: com.easynbt.core.db.DbKeys.LOCAL_PLAYER_NAME

    fun playerOptions(): List<Pair<String, String>> {
        val s = session ?: return emptyList()
        return s.playerKeys.map { it to s.playerLabel(it) }
    }

    fun switchPlayer(key: String) {
        val current = session ?: return
        if (current.activePlayerKey == key) return
        if (current.switchPlayer(key)) {
            undoStack.clear()
            canUndo = false
            selectedSlot = null
            activeArea = InventoryArea.INVENTORY
            revision++
            toast = t("已切换到：${current.playerLabel(key)}", "Switched to: ${current.playerLabel(key)}")
        }
    }

    /** Marks the raw NBT as edited (used by the editable NBT tree). */
    fun markNbtEdited() {
        session?.markDirty()
        revision++
    }

    fun restoreBackup(backup: File, target: WorldSource) {
        if (busy) return
        val active = session
        if (active != null && active.source.id == target.id) {
            active.close()
            session = null
        }
        busy = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val protection = repo.restoreBackup(backup, target)
                val reopened = if (active != null && active.source.id == target.id) {
                    repo.open(target)
                } else null
                withContext(Dispatchers.Main) {
                    if (reopened != null) session = reopened
                    undoStack.clear()
                    canUndo = false
                    toast = t("已恢复到 ${target.displayName}；恢复前快照：${protection.name}", "Restored ${target.displayName}; pre-restore snapshot: ${protection.name}")
                    revision++
                }
            } catch (t: Throwable) {
                withContext(Dispatchers.Main) { toast = t("恢复失败：${t.message}", "Restore failed: ${t.message}") }
            } finally {
                withContext(Dispatchers.Main) { busy = false }
            }
        }
    }

    fun importBackupZip(uri: Uri) {
        if (busy) return
        busy = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val imported = repo.importBackupZip(uri)
                withContext(Dispatchers.Main) { toast = t("已导入备份：${imported.name}", "Backup imported: ${imported.name}") }
            } catch (t: Throwable) {
                withContext(Dispatchers.Main) { toast = t("导入失败：${t.message}", "Import failed: ${t.message}") }
            } finally {
                withContext(Dispatchers.Main) { busy = false }
            }
        }
    }

    /** Captures a 3D region into the structure clipboard (blocks + block entities + optional entities). */
    fun captureStructure(box: BlockBox, includeEntities: Boolean) {
        val current = session ?: return
        if (busy) return
        busy = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val structure = StructureCodec.capture(current.chunkReader, box, includeEntities)
                withContext(Dispatchers.Main) {
                    structureClipboard = structure
                    val ent = if (includeEntities) t("、${structure.entities.size} 个实体", ", ${structure.entities.size} entities") else ""
                    toast = t(
                        "已复制结构 ${structure.sizeX}×${structure.sizeY}×${structure.sizeZ}：${structure.palette.size} 种方块、${structure.blockEntities.size} 个方块实体$ent",
                        "Copied ${structure.sizeX}×${structure.sizeY}×${structure.sizeZ}: ${structure.palette.size} block types, ${structure.blockEntities.size} block entities$ent"
                    )
                    revision++
                }
            } catch (t: Throwable) {
                withContext(Dispatchers.Main) { toast = t("复制失败：${t.message}", "Copy failed: ${t.message}") }
            } finally {
                withContext(Dispatchers.Main) { busy = false }
            }
        }
    }

    /** Pastes the clipboard structure with its origin at `[minX, minY, minZ]`. */
    fun pasteStructure(minX: Int, minY: Int, minZ: Int, dimension: Int, includeEntities: Boolean) {
        val structure = structureClipboard ?: return
        val current = session ?: return
        if (busy) return
        busy = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val result = current.chunkEditor.placeStructure(structure, minX, minY, minZ, dimension, includeEntities)
                current.markDirty()
                withContext(Dispatchers.Main) {
                    toast = t("已粘贴 ${result.changedBlocks} 个方块到 ($minX, $minY, $minZ)", "Pasted ${result.changedBlocks} blocks at ($minX, $minY, $minZ)")
                    revision++
                }
            } catch (t: Throwable) {
                withContext(Dispatchers.Main) { toast = t("粘贴失败：${t.message}", "Paste failed: ${t.message}") }
            } finally {
                withContext(Dispatchers.Main) { busy = false }
            }
        }
    }

    /** Runs a potentially long-running world/chunk operation off the UI thread. */
    fun runWorldEdit(block: suspend (WorldSession) -> String) {
        val current = session ?: return
        if (busy) return
        busy = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val message = block(current)
                withContext(Dispatchers.Main) {
                    toast = message
                    revision++
                }
            } catch (t: Throwable) {
                withContext(Dispatchers.Main) { toast = t("操作失败：${t.message}", "Operation failed: ${t.message}") }
            } finally {
                withContext(Dispatchers.Main) { busy = false }
            }
        }
    }
}
