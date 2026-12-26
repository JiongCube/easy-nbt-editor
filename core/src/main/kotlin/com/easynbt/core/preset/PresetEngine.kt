package com.easynbt.core.preset

import com.easynbt.core.item.Enchantments
import com.easynbt.core.item.ItemStack

/**
 * Applies presets to an [ItemStack]. The engine never trusts a preset blindly:
 * it checks every enchantment against the target item, clamps levels unless
 * over-limit mode is enabled, and returns a detailed report.
 */
object PresetEngine {

    fun apply(
        item: ItemStack,
        preset: ItemPreset,
        allowOverLimit: Boolean = false,
        strictCompatibility: Boolean = true
    ): ApplyReport {
        if (!item.isPresent) {
            return ApplyReport(preset.id, 0, emptyList(), emptyList(), emptyList())
        }
        val applied = ArrayList<Int>()
        val skipped = ArrayList<Int>()
        val clamped = ArrayList<Int>()
        val props = ArrayList<String>()

        val requested: List<EnchantEntry> = if (preset.fillAllCompatible) {
            Enchantments.compatibleWith(item.itemId).map { def ->
                EnchantEntry(def.id, preset.fixedLevel ?: def.maxLevel)
            }
        } else {
            preset.entries.map { entry ->
                if (preset.fixedLevel != null) entry.copy(level = preset.fixedLevel) else entry
            }
        }

        for (entry in requested) {
            val def = Enchantments.byId(entry.id)
            if (def == null) {
                skipped.add(entry.id)
                continue
            }
            if (strictCompatibility && !Enchantments.appliesTo(def, com.easynbt.core.item.ItemKinds.classify(item.itemId))) {
                skipped.add(entry.id)
                continue
            }
            var level = entry.level
            if (level <= 0) {
                skipped.add(entry.id)
                continue
            }
            val cap = if (allowOverLimit) ItemStack.MAX_LEVEL else def.maxLevel
            if (level > cap) {
                level = cap
                clamped.add(entry.id)
            }
            level = level.coerceAtLeast(1)
            item.setEnchantment(entry.id, level)
            if (!applied.contains(entry.id)) applied.add(entry.id)
        }

        preset.unbreakable?.let {
            item.unbreakable = it
            props.add(if (it) "unbreakable" else "!unbreakable")
        }
        preset.keepOnDeath?.let {
            item.setKeepOnDeath(it)
            props.add(if (it) "keep_on_death" else "!keep_on_death")
        }
        preset.itemLock?.let {
            item.setItemLock(it)
            props.add("item_lock=$it")
        }

        return ApplyReport(preset.id, applied.size, skipped, clamped, props)
    }

    /** Captures the current enchantments/flags of an item as a reusable preset. */
    fun capture(
        item: ItemStack,
        id: String,
        nameZh: String,
        nameEn: String,
        category: String = "custom"
    ): ItemPreset {
        val entries = item.enchantments()
            .filter { it.def != null }
            .map { EnchantEntry(it.id, it.level.coerceIn(1, ItemStack.MAX_LEVEL)) }
        return ItemPreset(
            id = id,
            nameZh = nameZh,
            nameEn = nameEn,
            descZh = "来自物品 ${item.itemId}",
            descEn = "Captured from ${item.itemId}",
            category = category,
            entries = entries,
            fillAllCompatible = false,
            fixedLevel = null,
            unbreakable = if (item.unbreakable) true else null,
            keepOnDeath = if (item.keepOnDeath) true else null,
            itemLock = if (item.itemLock > 0) item.itemLock else null,
            userDefined = true
        )
    }
}
