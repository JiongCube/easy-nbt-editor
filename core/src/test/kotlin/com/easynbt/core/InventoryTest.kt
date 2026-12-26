package com.easynbt.core

import com.easynbt.core.inventory.InventoryArea
import com.easynbt.core.inventory.PlayerInventory
import com.easynbt.core.item.ItemKinds
import com.easynbt.core.item.ItemKind
import com.easynbt.core.item.ItemStack
import com.easynbt.core.nbt.NbtByte
import com.easynbt.core.nbt.NbtCompound
import com.easynbt.core.nbt.NbtList
import com.easynbt.core.nbt.NbtShort
import com.easynbt.core.nbt.NbtType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InventoryTest {

    private fun playerRoot(): NbtCompound = NbtCompound().apply {
        this["Inventory"] = NbtList(NbtType.COMPOUND)
        this["EnderChestInventory"] = NbtList(NbtType.COMPOUND)
        this["Armor"] = NbtList(NbtType.COMPOUND)
        this["Offhand"] = NbtList(NbtType.COMPOUND)
        putInt("PlayerLevel", 7)
        putFloat("PlayerLevelProgress", 0.5f)
        putShort("Air", 300)
        this["Pos"] = NbtList(NbtType.FLOAT).apply {
            add(com.easynbt.core.nbt.NbtFloat(1f))
            add(com.easynbt.core.nbt.NbtFloat(2f))
            add(com.easynbt.core.nbt.NbtFloat(3f))
        }
    }

    @Test
    fun itemStackReadsAndWritesGameShapedData() {
        val raw = NbtCompound().apply {
            putString("Name", "minecraft:netherite_helmet")
            putByte("Count", 1)
            putShort("Damage", 0)
            putByte("WasPickedUp", 0)
            this["tag"] = NbtCompound().apply {
                this["ench"] = NbtList(NbtType.COMPOUND).apply {
                    add(NbtCompound().apply { putShort("id", 5); putShort("lvl", 2) })
                    add(NbtCompound().apply { putShort("id", 0); putShort("lvl", 4) })
                }
                this["display"] = NbtCompound().apply { putString("Name", "{\"text\":\"头盔\"}") }
                putInt("Damage", 0)
            }
        }
        val item = ItemStack(raw)
        assertTrue(item.isPresent)
        assertEquals("minecraft:netherite_helmet", item.itemId)
        assertEquals(1, item.count)
        assertEquals(2, item.enchantments().size)
        assertEquals(4, item.enchantLevel(0))
        assertEquals("头盔", item.customName)

        item.count = 64
        assertEquals(64, item.count)
        assertTrue(raw["Count"] is NbtByte) // type preserved

        item.setEnchantment(0, 5)
        assertTrue(item.enchantLevel(0) == 5)
        item.setEnchantment(50, 1) // unknown id is still written verbatim
        assertEquals(3, item.enchantments().size)
        item.removeEnchantment(50)
        assertEquals(2, item.enchantments().size)

        item.unbreakable = true
        item.setKeepOnDeath(true)
        item.setItemLock(2)
        assertTrue(item.unbreakable)
        assertTrue(item.keepOnDeath)
        assertEquals(2, item.itemLock)
        // Existing ench entries stay Short
        val firstEnch = (raw.getCompound("tag")!!.getList("ench")!![0]) as NbtCompound
        assertTrue(firstEnch["lvl"] is NbtShort)

        item.unbreakable = false
        assertFalse(item.unbreakable)
        assertTrue(raw.getCompound("tag")!!.contains("ench"))
    }

    @Test
    fun legacyReadsButModernWrites() {
        val legacy = NbtCompound().apply {
            putString("Name", "minecraft:shield")
            putByte("Count", 1)
            putShort("Damage", 0)
            this["tag"] = NbtCompound().apply {
                putByte("KeepOnDeath", 1)
                putByte("ItemLock", 1)
            }
        }
        val item = ItemStack(legacy)
        assertTrue(item.keepOnDeath)
        assertEquals(1, item.itemLock)
        item.setKeepOnDeath(true)
        // existing legacy key is kept instead of duplicating
        assertTrue(legacy.getCompound("tag")!!.contains("KeepOnDeath"))
        assertFalse(legacy.getCompound("tag")!!.contains(ItemStack.KEY_KEEP_ON_DEATH_MODERN))
    }

    @Test
    fun inventorySlotsAreCreatedWithSlotBytes() {
        val root = playerRoot()
        val inv = PlayerInventory(root)
        val sword = inv.setItem(InventoryArea.INVENTORY, 0, "minecraft:diamond_sword", 1)
        sword.setEnchantment(9, 5)
        inv.setItem(InventoryArea.INVENTORY, 35, "minecraft:torch", 64)

        val list = root.getList("Inventory")!!
        assertEquals(36, list.size)
        list.items.forEachIndexed { i, tag ->
            val c = tag as NbtCompound
            assertEquals(i, (c["Slot"] as NbtByte).value.toInt())
            assertTrue(c["Count"] is NbtByte)
            assertTrue(c["Damage"] is NbtShort)
        }
        assertEquals(35, (list[35] as NbtCompound)["Slot"].let { (it as NbtByte).value.toInt() })

        val readBack = inv.item(InventoryArea.INVENTORY, 0)!!
        assertEquals(5, readBack.enchantLevel(9))
        assertEquals(64, inv.item(InventoryArea.INVENTORY, 35)!!.count)
        assertNull(inv.item(InventoryArea.INVENTORY, 10))
        assertEquals(2, inv.usedCount(InventoryArea.INVENTORY))

        inv.clear(InventoryArea.INVENTORY, 35)
        assertNull(inv.item(InventoryArea.INVENTORY, 35))
        val empty = list[35] as NbtCompound
        assertEquals("", empty.getString("Name"))
        assertEquals(0, (empty["Count"] as NbtByte).value.toInt())
        assertFalse(empty.contains("tag"))
        assertEquals(36, list.size)
    }

    @Test
    fun armorOffhandAndEnderChestUseTheirOwnShapes() {
        val root = playerRoot()
        val inv = PlayerInventory(root)

        inv.setItem(InventoryArea.ARMOR, 1, "minecraft:elytra", 1)
        inv.setItem(InventoryArea.ARMOR, 3, "minecraft:netherite_boots", 1)
        val armor = root.getList("Armor")!!
        assertEquals(4, armor.size)
        assertEquals("minecraft:elytra", (armor[1] as NbtCompound).getString("Name"))
        assertFalse((armor[1] as NbtCompound).contains("Slot")) // armor has no Slot key

        inv.setItem(InventoryArea.OFFHAND, 0, "minecraft:shield", 1)
        assertEquals("minecraft:shield", inv.item(InventoryArea.OFFHAND, 0)!!.itemId)
        assertEquals(1, root.getList("Offhand")!!.size)

        inv.setItem(InventoryArea.ENDER_CHEST, 26, "minecraft:enchanted_golden_apple", 3)
        val ender = root.getList("EnderChestInventory")!!
        assertEquals(27, ender.size)
        assertEquals(26, ((ender[26] as NbtCompound)["Slot"] as NbtByte).value.toInt())
        assertEquals(3, inv.item(InventoryArea.ENDER_CHEST, 26)!!.count)
    }

    @Test
    fun classificationMatchesEnchantmentRules() {
        assertEquals(ItemKind.SWORD, ItemKinds.classify("minecraft:netherite_sword"))
        assertEquals(ItemKind.HELMET, ItemKinds.classify("minecraft:netherite_helmet"))
        assertEquals(ItemKind.SPEAR, ItemKinds.classify("minecraft:iron_spear"))
        assertEquals(ItemKind.BOOK, ItemKinds.classify("minecraft:enchanted_book"))
        assertEquals(ItemKind.OTHER, ItemKinds.classify("minecraft:stone"))
        assertNotNull(ItemKinds.classify("diamond_pickaxe"))
    }
}
