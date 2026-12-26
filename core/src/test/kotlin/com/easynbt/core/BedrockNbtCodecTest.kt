package com.easynbt.core

import com.easynbt.core.nbt.BedrockNbtCodec
import com.easynbt.core.nbt.NbtByte
import com.easynbt.core.nbt.NbtByteArray
import com.easynbt.core.nbt.NbtCompound
import com.easynbt.core.nbt.NbtDouble
import com.easynbt.core.nbt.NbtFloat
import com.easynbt.core.nbt.NbtFormatException
import com.easynbt.core.nbt.NbtInt
import com.easynbt.core.nbt.NbtIntArray
import com.easynbt.core.nbt.NbtList
import com.easynbt.core.nbt.NbtLong
import com.easynbt.core.nbt.NbtLongArray
import com.easynbt.core.nbt.NbtShort
import com.easynbt.core.nbt.NbtString
import com.easynbt.core.nbt.NbtType
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BedrockNbtCodecTest {

    @Test
    fun writesKnownLittleEndianBytes() {
        // { Count: 1b } with an empty root name: 0A 0000 | 01 0500 "Count" 01 | 00
        // Bedrock NBT is little-endian, including unsigned short string lengths.
        val root = NbtCompound().apply { putByte("Count", 1) }
        val bytes = BedrockNbtCodec.writeCompound(root)
        val expected = byteArrayOf(
            0x0A, 0x00, 0x00,
            0x01, 0x05, 0x00, 0x43, 0x6F, 0x75, 0x6E, 0x74, 0x01,
            0x00
        )
        assertArrayEquals(expected, bytes)
    }

    @Test
    fun roundTripsEveryTagType() {
        val root = NbtCompound().apply {
            putByte("b", -5)
            putShort("s", 32767)
            putInt("i", -123456)
            putLong("l", 1234567890123L)
            putFloat("f", 1.5f)
            putDouble("d", -2.25)
            putString("str", "下界合金剑 \"quoted\"")
            this["bytes"] = NbtByteArray(byteArrayOf(1, 2, -1))
            this["ints"] = NbtIntArray(intArrayOf(1, -2, 3))
            this["longs"] = NbtLongArray(longArrayOf(1L, Long.MAX_VALUE))
            this["emptyList"] = NbtList(NbtType.END)
            val strings = NbtList(NbtType.STRING).apply { add(NbtString("a")); add(NbtString("b")) }
            this["strings"] = strings
            val listOfCompounds = NbtList(NbtType.COMPOUND)
            listOfCompounds.add(NbtCompound().apply { putShort("id", 9); putShort("lvl", 32767) })
            this["ench"] = listOfCompounds
            this["nested"] = NbtCompound().apply {
                this["inner"] = NbtCompound().apply { putString("name", "deep") }
            }
        }
        val encoded = BedrockNbtCodec.writeCompound(root)
        val decoded = BedrockNbtCodec.readCompound(encoded)

        assertEquals(-5, (decoded["b"] as NbtByte).value.toInt())
        assertEquals(32767, (decoded["s"] as NbtShort).value.toInt())
        assertEquals(-123456, (decoded["i"] as NbtInt).value)
        assertEquals(1234567890123L, (decoded["l"] as NbtLong).value)
        assertEquals(1.5f, (decoded["f"] as NbtFloat).value, 0f)
        assertEquals(-2.25, (decoded["d"] as NbtDouble).value, 0.0)
        assertEquals("下界合金剑 \"quoted\"", decoded.getString("str"))
        assertArrayEquals(byteArrayOf(1, 2, -1), (decoded["bytes"] as NbtByteArray).value)
        assertArrayEquals(intArrayOf(1, -2, 3), (decoded["ints"] as NbtIntArray).value)
        assertArrayEquals(longArrayOf(1L, Long.MAX_VALUE), (decoded["longs"] as NbtLongArray).value)
        assertEquals(0, (decoded["emptyList"] as NbtList).size)
        assertEquals(2, (decoded["strings"] as NbtList).size)
        val ench = (decoded["ench"] as NbtList)
        assertEquals(NbtType.COMPOUND, ench.elementType)
        assertEquals(32767, (ench[0] as NbtCompound).getNumber("lvl")!!.toInt())
        assertEquals("deep", decoded.getCompound("nested")?.getCompound("inner")?.getString("name"))
    }

    @Test
    fun fromRealSaveShapedPlayerFragment() {
        // The shape Minecraft writes for an ankle-height player inventory item.
        val root = NbtCompound()
        val inventory = NbtList(NbtType.COMPOUND)
        val item = NbtCompound().apply {
            putString("Name", "minecraft:diamond_sword")
            putByte("Count", 1)
            putShort("Damage", 0)
            putByte("Slot", 0)
            putByte("WasPickedUp", 0)
            this["tag"] = NbtCompound().apply {
                this["ench"] = NbtList(NbtType.COMPOUND).apply {
                    add(NbtCompound().apply { putShort("id", 9); putShort("lvl", 5) })
                }
            }
        }
        inventory.add(item)
        root["Inventory"] = inventory
        val decoded = BedrockNbtCodec.readCompound(BedrockNbtCodec.writeCompound(root))
        val e = ((decoded.getList("Inventory")!![0]) as NbtCompound)
        assertEquals("minecraft:diamond_sword", e.getString("Name"))
        val ench = (e.getCompound("tag")!!.getList("ench")!![0]) as NbtCompound
        assertEquals(9, (ench["id"] as NbtShort).value.toInt())
        assertEquals(5, (ench["lvl"] as NbtShort).value.toInt())
    }

    @Test
    fun levelDatHeaderIsHandled() {
        val root = NbtCompound().apply {
            putInt("StorageVersion", 10)
            putString("LevelName", "Test World")
            putLong("LastPlayed", 123456789L)
        }
        val bytes = BedrockNbtCodec.writeLevelDat(root)
        assertEquals(8, (bytes[0].toInt() and 0xFF))
        // payload length stored at offset 4, little endian
        val len = (bytes[4].toInt() and 0xFF) or ((bytes[5].toInt() and 0xFF) shl 8) or
            ((bytes[6].toInt() and 0xFF) shl 16) or ((bytes[7].toInt() and 0xFF) shl 24)
        assertEquals(bytes.size - 8, len)
        val decoded = BedrockNbtCodec.readLevelDat(bytes)
        assertEquals("Test World", decoded.getString("LevelName"))
        assertEquals(10, (decoded["StorageVersion"] as NbtInt).value)
    }

    @Test
    fun deepCopyIsIndependent() {
        val root = NbtCompound().apply { putString("k", "v") }
        val copy = root.deepCopy() as NbtCompound
        copy.putString("k", "changed")
        assertEquals("v", root.getString("k"))
    }

    @Test(expected = NbtFormatException::class)
    fun rejectsTruncatedInput() {
        BedrockNbtCodec.readCompound(byteArrayOf(0x0A, 0x00, 0x00, 0x01))
    }

    @Test(expected = NbtFormatException::class)
    fun rejectsHeterogeneousList() {
        val list = NbtList(NbtType.COMPOUND)
        list.items.add(NbtString("not a compound"))
        BedrockNbtCodec.writeCompound(NbtCompound().apply { this["l"] = list })
    }

    @Test
    fun emptyListCanBePromoted() {
        val list = NbtList(NbtType.END)
        list.add(NbtString("x"))
        assertEquals(NbtType.STRING, list.elementType)
        assertTrue(list.items.isNotEmpty())
        assertFalse(BedrockNbtCodec.writeCompound(NbtCompound().apply { this["l"] = list }).isEmpty())
    }
}
