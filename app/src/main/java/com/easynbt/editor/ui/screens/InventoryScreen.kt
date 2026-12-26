package com.easynbt.editor.ui.screens

import com.easynbt.editor.ui.i18n.t

import androidx.compose.material3.PrimaryTabRow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.easynbt.core.inventory.InventoryArea
import com.easynbt.core.item.ItemStack
import com.easynbt.editor.ui.EditorViewModel
import com.easynbt.editor.ui.SlotRef
import com.easynbt.editor.ui.components.ItemIcon

private val ARMOR_LABELS = listOf(t("头盔", "Helmet"), t("胸甲 / 鞘翅", "Chestplate / Elytra"), t("护腿", "Leggings"), t("靴子", "Boots"))

@Composable
fun InventoryTab(vm: EditorViewModel) {
    val session = vm.session ?: return
    @Suppress("UNUSED_VARIABLE") val rev = vm.revision

    Column(Modifier.fillMaxSize()) {
        val areas = InventoryArea.values()
        PrimaryTabRow(selectedTabIndex = areas.indexOf(vm.activeArea)) {
            areas.forEach { area ->
                Tab(
                    selected = vm.activeArea == area,
                    onClick = { vm.activeArea = area },
                    text = {
                        Text("${if (com.easynbt.editor.ui.i18n.I18n.isEnglish) area.labelEn else area.labelZh} (${session.inventory.usedCount(area)})")
                    }
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (vm.activeArea) {
                InventoryArea.INVENTORY -> {
                    item {
                        Text(t("快捷栏（1–9）", "Hotbar (1–9)"), style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(6.dp))
                        SlotGrid(vm, InventoryArea.INVENTORY, 0 until 9)
                    }
                    item {
                        Text(t("主背包（10–36）", "Main inventory (10–36)"), style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(6.dp))
                        SlotGrid(vm, InventoryArea.INVENTORY, 9 until 36)
                    }
                }
                InventoryArea.ENDER_CHEST -> {
                    item {
                        Text(t("末影箱（27 格）", "Ender chest (27 slots)"), style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(6.dp))
                        SlotGrid(vm, InventoryArea.ENDER_CHEST, 0 until 27)
                    }
                }
                InventoryArea.ARMOR -> {
                    item {
                        Text(t("盔甲槽（按位置对应）", "Armor slots (by position)"), style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(6.dp))
                        val count = session.inventory.slotCount(InventoryArea.ARMOR)
                        for (i in 0 until count) {
                            val label = ARMOR_LABELS.getOrNull(i) ?: t("附加槽 ${i + 1}", "Extra slot ${i + 1}")
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                            ) {
                                Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                Box(Modifier.size(56.dp)) {
                                    SlotCell(
                                        item = session.inventory.item(InventoryArea.ARMOR, i),
                                        slotLabel = "${i + 1}",
                                        onClick = { vm.selectedSlot = SlotRef(InventoryArea.ARMOR, i) }
                                    )
                                }
                            }
                        }
                    }
                }
                InventoryArea.OFFHAND -> {
                    item {
                        Text(t("副手", "Offhand"), style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(6.dp))
                        Box(Modifier.size(56.dp)) {
                            SlotCell(
                                item = session.inventory.item(InventoryArea.OFFHAND, 0),
                                slotLabel = "1",
                                onClick = { vm.selectedSlot = SlotRef(InventoryArea.OFFHAND, 0) }
                            )
                        }
                    }
                }
            }

            item {
                Text(
                    t("点击空格可放置新物品，点击已有物品可修改数量 / 附魔 / 属性 / 一键套用预设。", "Tap an empty slot to add an item; tap a filled slot to edit count / enchantments / attributes or apply a preset."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    vm.selectedSlot?.let { ref ->
        ItemEditorSheet(vm = vm, ref = ref, onDismiss = { vm.selectedSlot = null })
    }
}

@Composable
private fun SlotGrid(vm: EditorViewModel, area: InventoryArea, indices: IntRange) {
    val columns = 9
    val rows = (indices.count() + columns - 1) / columns
    for (row in 0 until rows) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
            for (col in 0 until columns) {
                val index = indices.first + row * columns + col
                if (index > indices.last) {
                    Spacer(Modifier.weight(1f).aspectRatio(1f))
                } else {
                    Box(Modifier.weight(1f)) {
                        SlotCell(
                            item = vm.session?.inventory?.item(area, index),
                            slotLabel = "${index + 1}",
                            onClick = { vm.selectedSlot = SlotRef(area, index) }
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(5.dp))
    }
}

/** 单个背包格子：原版物品图标 + 右下角数量角标，附魔物品加紫色描边。 */
@Composable
private fun SlotCell(
    item: ItemStack?,
    slotLabel: String,
    onClick: () -> Unit
) {
    val hasEnchant = item?.enchantments()?.isNotEmpty() == true
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(
                width = if (hasEnchant) 2.dp else 1.dp,
                color = if (hasEnchant) Color(0xFF9D5CFF) else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
    ) {
        // 槽位号（左上角淡字）
        Text(
            slotLabel,
            fontSize = 8.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.TopStart).padding(3.dp)
        )
        if (item != null) {
            ItemIcon(
                itemId = item.itemId,
                modifier = Modifier.fillMaxSize().padding(8.dp)
            )
            // 数量角标（右下角，白字 + 阴影，仿原版背包）
            Text(
                "${item.count}",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                style = MaterialTheme.typography.labelSmall.copy(
                    shadow = Shadow(color = Color.Black, offset = Offset(1f, 1f), blurRadius = 1f)
                ),
                modifier = Modifier.align(Alignment.BottomEnd).padding(3.dp)
            )
        } else {
            Text(
                "+",
                fontSize = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}
