package com.easynbt.editor.ui.screens

import com.easynbt.editor.ui.i18n.t

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.easynbt.core.item.Enchantments
import com.easynbt.core.item.ItemStack
import com.easynbt.core.nbt.Snbt
import com.easynbt.core.preset.ItemPreset
import com.easynbt.editor.ui.EditorViewModel
import com.easynbt.editor.ui.SlotRef
import com.easynbt.editor.ui.components.ItemIcon
import com.easynbt.editor.ui.components.SectionCard
import com.easynbt.editor.ui.components.StepperField
import com.easynbt.editor.ui.components.SmallTag

private val QUICK_ITEMS = listOf(
    "diamond_sword", "netherite_sword", "diamond_pickaxe", "netherite_pickaxe",
    "diamond_axe", "diamond_shovel", "bow", "crossbow", "trident", "mace",
    "enchanted_book", "diamond_helmet", "diamond_chestplate", "diamond_leggings",
    "diamond_boots", "elytra", "shield", "ender_pearl", "totem_of_undying",
    "golden_apple", "cobblestone", "oak_planks", "torch", "bucket"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemEditorSheet(
    vm: EditorViewModel,
    ref: SlotRef,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showPicker by remember { mutableStateOf(vm.itemAt(ref) == null) }
    var showAddEnchant by remember { mutableStateOf(false) }
    var showRawNbt by remember { mutableStateOf(false) }
    var captureDialog by remember { mutableStateOf(false) }

    // Read revision so the sheet recomposes after each edit.
    @Suppress("UNUSED_VARIABLE") val rev = vm.revision
    val item = vm.itemAt(ref)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 720.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                if (item != null) {
                    ItemIcon(
                        itemId = item.itemId,
                        modifier = Modifier.size(40.dp).padding(end = 10.dp)
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        t("${ref.area.labelZh} · 槽位 ${ref.index + 1}", "${ref.area.labelEn} · Slot ${ref.index + 1}"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        item?.let { vm.catalog.displayName(it.itemId) } ?: t("空槽位", "Empty slot"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { vm.copySlot(ref) }) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = t("复制槽位", "Copy slot"))
                }
                IconButton(onClick = { vm.pasteSlot(ref) }, enabled = vm.clipboard != null) {
                    Icon(Icons.Filled.ContentPaste, contentDescription = t("粘贴槽位", "Paste slot"))
                }
                if (item != null) {
                    IconButton(onClick = { vm.clearSlot(ref); onDismiss() }) {
                        Icon(Icons.Filled.Delete, contentDescription = t("清空槽位", "Clear slot"))
                    }
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = t("关闭", "Close")) }
            }

            if (showPicker || item == null) {
                ItemPicker(
                    vm = vm,
                    onPick = { id ->
                        val max = vm.catalog.maxStack(id)
                        vm.setSlotItem(ref, id, count = 1.coerceAtMost(max))
                        showPicker = false
                    },
                    onClose = { showPicker = false }
                )
            }

            if (item != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { showPicker = !showPicker }) {
                        Text(if (showPicker) t("收起物品选择", "Collapse item picker") else t("更换物品", "Change item"))
                    }
                    Text(
                        item.itemId,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                }

                SectionCard(title = t("基础属性", "Basic fields")) {
                    val maxStack = vm.catalog.maxStack(item.itemId)
                    StepperField(
                        label = t("数量（Count）", "Count"),
                        value = item.count,
                        min = 1,
                        max = ItemStack.MAX_COUNT,
                        hint = t("此物品常规堆叠上限为 $maxStack；字节上限 127", "Normal stack limit for this item is $maxStack; byte cap is 127")
                    ) { v -> vm.editItem(ref) { it.count = v } }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AssistChip(onClick = { vm.editItem(ref) { it.count = 1 } }, label = { Text("×1") })
                        AssistChip(onClick = { vm.editItem(ref) { it.count = maxStack } }, label = { Text("×$maxStack") })
                        AssistChip(onClick = { vm.editItem(ref) { it.count = 127 } }, label = { Text("×127") })
                    }
                    Spacer(Modifier.height(8.dp))
                    StepperField(
                        label = t("数据值（Damage）", "Data value (Damage)"),
                        value = item.dataValue,
                        min = 0,
                        max = 0xFFFF,
                        hint = t("物品数据值（如羊毛颜色），不是工具耐久损耗", "Item data value (e.g. wool colour), not tool wear")
                    ) { v -> vm.editItem(ref) { it.dataValue = v } }
                }

                SectionCard(title = t("一键预设", "Quick preset"), subtitle = t("按物品类型自动匹配兼容附魔；默认不超过原版上限", "Auto-matches compatible enchantments; vanilla limits by default")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(t("允许超限（32K）", "Allow over-limit (32K)"), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Switch(checked = vm.allowOverLimit, onCheckedChange = { vm.allowOverLimit = it })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(t("严格兼容性检查", "Strict compatibility check"), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Switch(checked = vm.strictCompatibility, onCheckedChange = { vm.strictCompatibility = it })
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        vm.presetStore.all().forEach { preset ->
                            FilterChip(
                                selected = false,
                                onClick = { vm.applyPreset(preset, ref) },
                                label = { Text(preset.nameZh) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { captureDialog = true }) { Text(t("把当前物品保存为预设", "Save current item as a preset")) }
                }

                SectionCard(title = t("附魔（${item.enchantments().size}）", "Enchantments (${item.enchantments().size})")) {
                    val enchants = item.enchantments()
                    if (enchants.isEmpty()) {
                        Text(t("暂无附魔", "No enchantments"), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    enchants.forEach { entry ->
                        val def = Enchantments.byId(entry.id)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(def?.zhName ?: t("未知附魔 #${entry.id}", "Unknown enchantment #${entry.id}"), style = MaterialTheme.typography.bodyMedium)
                                if (def != null) {
                                    Text(t("ID ${def.id} · 原版上限 ${def.maxLevel}", "ID ${def.id} · vanilla max ${def.maxLevel}"), style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            OutlinedTextField(
                                value = entry.level.toString(),
                                onValueChange = { text ->
                                    text.toIntOrNull()?.let { lvl ->
                                        val cap = if (vm.allowOverLimit) ItemStack.MAX_LEVEL else (def?.maxLevel ?: ItemStack.MAX_LEVEL)
                                        vm.editItem(ref) { it.setEnchantment(entry.id, lvl.coerceIn(1, cap)) }
                                    }
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.width(86.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            IconButton(onClick = { vm.editItem(ref) { it.removeEnchantment(entry.id) } }) {
                                Icon(Icons.Filled.Delete, contentDescription = t("移除附魔", "Remove enchantment"))
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { showAddEnchant = !showAddEnchant }) {
                            Text(if (showAddEnchant) t("收起附魔列表", "Collapse enchantment list") else t("添加附魔", "Add enchantment"))
                        }
                        OutlinedButton(onClick = {
                            val cap = if (vm.allowOverLimit) ItemStack.MAX_LEVEL else null
                            vm.editItem(ref) { stack ->
                                Enchantments.compatibleWith(stack.itemId).forEach { def ->
                                    stack.setEnchantment(def.id, cap ?: def.maxLevel)
                                }
                            }
                        }) { Text(t("一键填满兼容附魔", "Fill all compatible enchantments")) }
                    }
                    if (showAddEnchant) {
                        Spacer(Modifier.height(8.dp))
                        val compatible = Enchantments.compatibleWith(item.itemId).map { it.id }.toSet()
                        val candidates = Enchantments.all.sortedByDescending { it.id in compatible }
                        Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                            candidates.forEach { def ->
                                val isCompat = def.id in compatible
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val cap = if (vm.allowOverLimit) ItemStack.MAX_LEVEL else def.maxLevel
                                            vm.editItem(ref) { it.setEnchantment(def.id, cap) }
                                            showAddEnchant = false
                                        }
                                        .padding(vertical = 7.dp, horizontal = 4.dp)
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(def.zhName, style = MaterialTheme.typography.bodyMedium)
                                            Spacer(Modifier.width(6.dp))
                                            if (isCompat) SmallTag(t("适用", "Applies"), highlight = true) else SmallTag(t("不兼容", "Incompatible"))
                                        }
                                        Text(t("ID ${def.id} · 上限 ${def.maxLevel} · ${def.enName}", "ID ${def.id} · max ${def.maxLevel} · ${def.enName}"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text("+", style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        }
                    }
                }

                SectionCard(title = t("其它属性", "Other properties")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(t("不可破坏（Unbreakable）", "Unbreakable"), style = MaterialTheme.typography.bodyMedium)
                            Text(t("工具与盔甲不会损耗耐久", "Tools and armor take no damage"), style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = item.unbreakable,
                            onCheckedChange = { v -> vm.editItem(ref) { it.unbreakable = v } })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(t("死亡不掉落（Keep on Death）", "Keep on Death"), style = MaterialTheme.typography.bodyMedium)
                        }
                        Switch(checked = item.keepOnDeath,
                            onCheckedChange = { v -> vm.editItem(ref) { it.setKeepOnDeath(v) } })
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(t("槽位锁定（Item Lock）", "Slot lock (Item Lock)"), style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(t("不锁定", "Unlocked") to 0, t("锁定在槽位", "Lock in slot") to 1, t("锁定在物品栏", "Lock in inventory") to 2).forEach { (label, mode) ->
                            FilterChip(
                                selected = item.itemLock == mode,
                                onClick = { vm.editItem(ref) { it.setItemLock(mode) } },
                                label = { Text(label) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    val currentTagDamage = item.tagDamage ?: 0
                    StepperField(
                        label = t("已消耗耐久（tag.Damage）", "Damage already taken (tag.Damage)"),
                        value = currentTagDamage,
                        min = 0,
                        max = 1_000_000,
                        hint = t("留空/0 表示全新；仅对有耐久的工具生效", "Blank/0 means pristine; only for durable tools")
                    ) { v -> vm.editItem(ref) { it.setTagDamage(v) } }
                    val currentRepair = item.repairCost ?: 0
                    StepperField(
                        label = t("铁砧修复费用（RepairCost）", "Anvil repair cost (RepairCost)"),
                        value = currentRepair,
                        min = 0,
                        max = 1_000_000
                    ) { v -> vm.editItem(ref) { it.setRepairCost(v) } }
                }

                SectionCard(title = t("显示名称与描述", "Display name & lore")) {
                    var nameInput by remember(ref, item.itemId) { mutableStateOf(item.customName ?: "") }
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = {
                            nameInput = it
                            vm.editItem(ref) { stack -> stack.setCustomName(it.ifEmpty { null }) }
                        },
                        label = { Text(t("自定义名称", "Custom name")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    var loreInput by remember(ref, item.itemId) { mutableStateOf(item.lore().joinToString("\n")) }
                    OutlinedTextField(
                        value = loreInput,
                        onValueChange = {
                            loreInput = it
                            vm.editItem(ref) { stack -> stack.setLore(it.lines().toList()) }
                        },
                        label = { Text(t("Lore（每行一条）", "Lore (one per line)")) },
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                HorizontalDivider()
                TextButton(onClick = { showRawNbt = !showRawNbt }) {
                    Text(if (showRawNbt) t("隐藏原始 NBT", "Hide raw NBT") else t("查看原始 NBT", "View raw NBT"))
                }
                if (showRawNbt) {
                    Text(
                        Snbt.format(item.nbt),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 200.dp)
                            .verticalScroll(rememberScrollState())
                    )
                }
            }
        }
    }

    if (captureDialog) {
        var nameZh by remember { mutableStateOf("") }
        var nameEn by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { captureDialog = false },
            title = { Text(t("保存为自定义预设", "Save as custom preset")) },
            text = {
                Column {
                    OutlinedTextField(value = nameZh, onValueChange = { nameZh = it },
                        label = { Text(t("中文名称", "Chinese name")) }, singleLine = true)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = nameEn, onValueChange = { nameEn = it },
                        label = { Text(t("英文名称（可选）", "English name (optional)")) }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.capturePreset(ref, nameZh.ifBlank { t("自定义预设", "Custom preset") }, nameEn.ifBlank { "Custom" })
                    captureDialog = false
                }) { Text(t("保存", "Save")) }
            },
            dismissButton = { TextButton(onClick = { captureDialog = false }) { Text(t("取消", "Cancel")) } }
        )
    }
}

@Composable
private fun ItemPicker(
    vm: EditorViewModel,
    onPick: (String) -> Unit,
    onClose: (() -> Unit)? = null
) {
    var query by remember { mutableStateOf("") }
    val results = remember(query) { vm.catalog.search(query, 40) }
    SectionCard(title = t("选择物品", "Choose item"), subtitle = t("支持中文名、英文名或 ID 搜索，共 ${vm.catalog.size} 种", "Search by Chinese/English name or ID; ${vm.catalog.size} items")) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text(t("搜索物品", "Search items")) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))
        Text(t("常用", "Common"), style = MaterialTheme.typography.labelSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState())) {
            QUICK_ITEMS.forEach { id ->
                AssistChip(
                    onClick = { onPick(id) },
                    label = { Text(vm.catalog.displayName(id)) },
                    leadingIcon = { ItemIcon(id, Modifier.size(18.dp)) }
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
            results.forEach { def ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPick(def.id) }
                        .padding(vertical = 6.dp, horizontal = 2.dp)
                ) {
                    ItemIcon(def.id, Modifier.size(30.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (def.zh.isNotEmpty()) def.zh else def.en, style = MaterialTheme.typography.bodyMedium)
                        Text(t("${def.id} · 堆叠 ${def.stack}", "${def.id} · stack ${def.stack}"), style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(t("选择", "Select"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        if (onClose != null) {
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = onClose) { Text(t("收起", "Collapse")) }
        }
    }
}
