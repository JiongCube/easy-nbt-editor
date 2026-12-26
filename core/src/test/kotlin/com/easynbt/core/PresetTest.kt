package com.easynbt.core

import com.easynbt.core.item.ItemStack
import com.easynbt.core.preset.EnchantEntry
import com.easynbt.core.preset.ItemPreset
import com.easynbt.core.preset.PresetEngine
import com.easynbt.core.preset.PresetsCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetTest {

    private fun sword(): ItemStack = ItemStack.create("minecraft:netherite_sword", 1)

    @Test
    fun fillAllCompatibleRespectsItemKindAndVanillaCap() {
        val item = sword()
        val preset = ItemPreset(
            id = "combo_max_vanilla", nameZh = "满配", nameEn = "Maxed",
            category = "combo", fillAllCompatible = true, unbreakable = true, keepOnDeath = true
        )
        val report = PresetEngine.apply(item, preset, allowOverLimit = false)
        assertEquals(0, report.skippedCount)
        assertEquals(0, report.clampedCount)
        assertTrue(report.hasChanges)
        assertEquals(5, item.enchantLevel(9)) // Sharpness V
        assertEquals(3, item.enchantLevel(14)) // Looting III
        assertEquals(3, item.enchantLevel(17)) // Unbreaking III
        assertEquals(1, item.enchantLevel(26)) // Mending
        assertTrue(item.enchantLevel(0) == null) // no armour enchantments leak onto a sword
        assertTrue(item.unbreakable)
        assertTrue(item.keepOnDeath)
        assertTrue(report.propertiesChanged.contains("unbreakable"))
    }

    @Test
    fun overLimitIsClampedUnlessAllowed() {
        val item = sword()
        val preset = ItemPreset(
            id = "combo_32k", nameZh = "32K 神装", nameEn = "32K gear",
            fillAllCompatible = true, fixedLevel = 32767
        )
        val clampedReport = PresetEngine.apply(item, preset, allowOverLimit = false)
        assertEquals(5, item.enchantLevel(9))
        assertTrue(clampedReport.clampedCount > 0)

        val report = PresetEngine.apply(item, preset, allowOverLimit = true)
        assertEquals(32767, item.enchantLevel(9))
        assertEquals(32767, item.enchantLevel(17))
        assertEquals(0, report.clampedCount)
    }

    @Test
    fun explicitEntriesSkipIncompatibleEnchantments() {
        val item = sword()
        val preset = ItemPreset(
            id = "test", nameZh = "测试", nameEn = "Test", category = "enchant",
            entries = listOf(EnchantEntry(9, 5), EnchantEntry(0, 4), EnchantEntry(17, 3), EnchantEntry(999, 1))
        )
        val report = PresetEngine.apply(item, preset)
        assertEquals(5, item.enchantLevel(9))
        assertEquals(3, item.enchantLevel(17))
        assertTrue(item.enchantLevel(0) == null)
        assertEquals(2, report.skippedCount)
    }

    @Test
    fun propertyPresetOnlyTouchesFlags() {
        val item = ItemStack.create("minecraft:stone", 64)
        val preset = ItemPreset(
            id = "prop_lock", nameZh = "锁定", nameEn = "Lock", category = "property",
            unbreakable = true, itemLock = 2, keepOnDeath = true
        )
        val report = PresetEngine.apply(item, preset)
        assertTrue(item.unbreakable)
        assertEquals(2, item.itemLock)
        assertTrue(item.keepOnDeath)
        assertEquals(0, report.enchantsApplied)
        assertEquals(3, report.propertiesChanged.size)

        val unlock = ItemPreset(
            id = "prop_unlock", nameZh = "解锁", nameEn = "Unlock", category = "property",
            unbreakable = false, itemLock = 0, keepOnDeath = false
        )
        PresetEngine.apply(item, unlock)
        assertFalse(item.unbreakable)
        assertEquals(0, item.itemLock)
        assertFalse(item.keepOnDeath)
    }

    @Test
    fun captureThenReapplyOnAnotherItem() {
        val source = sword()
        source.setEnchantment(9, 5)
        source.setEnchantment(17, 3)
        source.unbreakable = true
        val captured = PresetEngine.capture(source, "custom_1", "我的剑", "My Sword")
        assertTrue(captured.entries.any { it.id == 9 && it.level == 5 })
        assertTrue(captured.unbreakable == true)

        // JSON round-trip
        val json = PresetsCodec.encodeList(listOf(captured))
        val decoded = PresetsCodec.decodeList(json)
        assertEquals(1, decoded.size)
        assertEquals(captured, decoded[0])

        val target = sword()
        PresetEngine.apply(target, decoded[0])
        assertEquals(5, target.enchantLevel(9))
        assertEquals(3, target.enchantLevel(17))
        assertTrue(target.unbreakable)
    }
}
