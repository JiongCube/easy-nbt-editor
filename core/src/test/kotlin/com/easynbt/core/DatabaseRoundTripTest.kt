package com.easynbt.core

import com.easynbt.core.db.DbKeys
import com.easynbt.core.db.LevelDbDatabase
import com.easynbt.core.db.PlayerDatabase
import com.easynbt.core.inventory.InventoryArea
import com.easynbt.core.inventory.PlayerInventory
import com.easynbt.core.item.ItemStack
import com.easynbt.core.nbt.BedrockNbtCodec
import com.easynbt.core.nbt.NbtCompound
import com.easynbt.core.nbt.NbtList
import com.easynbt.core.nbt.NbtType
import com.easynbt.core.nbt.asIntOrNull
import com.easynbt.core.player.PlayerFields
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DatabaseRoundTripTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun samplePlayer(): NbtCompound = NbtCompound().apply {
        putInt("PlayerLevel", 7)
        putInt("PlayerGameMode", 1)
        putFloat("PlayerLevelProgress", 0.25f)
        putShort("Air", 300)
        this["Pos"] = NbtList(NbtType.FLOAT).apply {
            add(com.easynbt.core.nbt.NbtFloat(10f))
            add(com.easynbt.core.nbt.NbtFloat(64f))
            add(com.easynbt.core.nbt.NbtFloat(-20f))
        }
        this["Inventory"] = NbtList(NbtType.COMPOUND)
        this["Armor"] = NbtList(NbtType.COMPOUND)
        this["Offhand"] = NbtList(NbtType.COMPOUND)
        this["EnderChestInventory"] = NbtList(NbtType.COMPOUND)
    }

    @Test
    fun editPlayerAndPersistAcrossReopen() {
        val dbDir = tmp.newFolder("db")
        // 1. create a database the way a world would have one
        LevelDbDatabase.openOrCreate(dbDir).use { db ->
            val raw = BedrockNbtCodec.writeCompound(samplePlayer())
            db.put(DbKeys.LOCAL_PLAYER, raw)
            db.put("player_aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee".toByteArray(), raw)
        }

        // 2. reopen "the world", parse, edit inventory
        LevelDbDatabase.open(dbDir).use { db ->
            val players = PlayerDatabase(db)
            assertEquals(listOf("player_aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee", "~local_player"), players.listPlayerKeys())
            val raw = players.readPlayerRaw()!!
            val root = BedrockNbtCodec.readCompound(raw)
            val inv = PlayerInventory(root)
            val sword = inv.setItem(InventoryArea.INVENTORY, 0, "minecraft:netherite_sword", 1)
            sword.setEnchantment(9, 32767)
            sword.unbreakable = true
            inv.setItem(InventoryArea.ARMOR, 0, "minecraft:netherite_helmet", 1)
            PlayerFields.set(root, PlayerFields.common.first { it.key == "PlayerLevel" }, "99").getOrThrow()
            players.writePlayerRaw(value = BedrockNbtCodec.writeCompound(root))
        }

        // 3. reopen and verify bytes are still valid NBT with our edits
        LevelDbDatabase.open(dbDir).use { db ->
            val root = BedrockNbtCodec.readCompound(PlayerDatabase(db).readPlayerRaw()!!)
            val inv = PlayerInventory(root)
            assertEquals("minecraft:netherite_sword", inv.item(InventoryArea.INVENTORY, 0)!!.itemId)
            assertEquals(32767, inv.item(InventoryArea.INVENTORY, 0)!!.enchantLevel(9))
            assertTrue(inv.item(InventoryArea.INVENTORY, 0)!!.unbreakable)
            assertEquals("minecraft:netherite_helmet", inv.item(InventoryArea.ARMOR, 0)!!.itemId)
            assertEquals(99, root["PlayerLevel"]!!.asIntOrNull())
        }
    }

    @Test
    fun clearingItemLeavesEmptyGameShapedPlaceholder() {
        val root = samplePlayer()
        val inv = PlayerInventory(root)
        inv.setItem(InventoryArea.INVENTORY, 5, "minecraft:dirt", 64)
        inv.clear(InventoryArea.INVENTORY, 5)
        assertEquals(0, inv.usedCount(InventoryArea.INVENTORY))
        val entry = root.getList("Inventory")!![5] as NbtCompound
        assertEquals("", entry.getString("Name"))
        assertEquals(0, entry["Count"]!!.asIntOrNull())
        assertEquals(5, entry["Slot"]!!.asIntOrNull())
    }

    @Test
    fun playerFieldsValidateInput() {
        val root = samplePlayer()
        val pos = PlayerFields.common.first { it.key == "Pos" }
        val level = PlayerFields.common.first { it.key == "PlayerLevel" }
        PlayerFields.set(root, pos, "1.5, 70, -3").getOrThrow()
        val list = root.getList("Pos")!!
        assertEquals(1.5f, (list[0] as com.easynbt.core.nbt.NbtFloat).value, 0.0001f)
        assertEquals(70f, (list[1] as com.easynbt.core.nbt.NbtFloat).value, 0.0001f)
        assertTrue(PlayerFields.set(root, pos, "1 2").isFailure)
        assertTrue(PlayerFields.set(root, level, "abc").isFailure)
        PlayerFields.set(root, level, "12").getOrThrow()
        assertEquals(12, root["PlayerLevel"]!!.asIntOrNull())
        val health = PlayerFields.common.first { it.key == "Health" }
        assertTrue(PlayerFields.set(root, health, "20").isFailure) // absent field stays absent
    }
}
