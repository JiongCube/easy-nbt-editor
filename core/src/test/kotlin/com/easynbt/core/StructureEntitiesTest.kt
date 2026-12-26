package com.easynbt.core

import com.easynbt.core.db.LevelDbDatabase
import com.easynbt.core.nbt.BedrockNbtCodec
import com.easynbt.core.nbt.NbtCompound
import com.easynbt.core.nbt.NbtFloat
import com.easynbt.core.nbt.NbtList
import com.easynbt.core.nbt.NbtType
import com.easynbt.core.world.BlockBox
import com.easynbt.core.world.ChunkEditor
import com.easynbt.core.world.ChunkKey
import com.easynbt.core.world.ChunkReader
import com.easynbt.core.world.ChunkTag
import com.easynbt.core.world.Dimension
import com.easynbt.core.world.StructureCodec
import com.easynbt.core.world.SubChunk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream

class StructureEntitiesTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun chestAt(x: Int, y: Int, z: Int): NbtCompound {
        val chest = NbtCompound()
        chest.putString("id", "Chest")
        chest.putInt("x", x)
        chest.putInt("y", y)
        chest.putInt("z", z)
        chest.putString("CustomName", "宝藏箱")
        val items = NbtList(NbtType.COMPOUND)
        val item = NbtCompound()
        item.putByte("Slot", 0)
        item.putString("Name", "minecraft:diamond")
        item.putByte("Count", 64)
        items.add(item)
        chest["Items"] = items
        return chest
    }

    private fun commandBlockAt(x: Int, y: Int, z: Int): NbtCompound {
        val cmd = NbtCompound()
        cmd.putString("id", "CommandBlock")
        cmd.putInt("x", x)
        cmd.putInt("y", y)
        cmd.putInt("z", z)
        cmd.putString("Command", "say hi")
        return cmd
    }

    private fun entityAt(id: String, x: Float, y: Float, z: Float, uniqueId: Long): NbtCompound {
        val e = NbtCompound()
        e.putString("identifier", id)
        val pos = NbtList(NbtType.FLOAT)
        pos.add(NbtFloat(x))
        pos.add(NbtFloat(y))
        pos.add(NbtFloat(z))
        e["Pos"] = pos
        e.putLong("UniqueID", uniqueId)
        return e
    }

    @Test
    fun captureAndPlaceBlockEntitiesPreservesContainerData() {
        val dbDir = tmp.newFolder("db")
        LevelDbDatabase.openOrCreate(dbDir).use { db ->
            val reader = ChunkReader(db)
            val editor = ChunkEditor(db, reader)

            // Two block entities in chunk (0, 0).
            val out = ByteArrayOutputStream()
            out.write(BedrockNbtCodec.write(chestAt(1, 0, 2), ""))
            out.write(BedrockNbtCodec.write(commandBlockAt(3, 0, 4), ""))
            db.put(ChunkKey.encode(0, 0, Dimension.OVERWORLD, ChunkTag.BLOCK_ENTITY), out.toByteArray())

            val box = BlockBox(0, 0, 0, 4, 1, 4, Dimension.OVERWORLD)
            val captured = StructureCodec.capture(reader, box)
            assertEquals(2, captured.blockEntities.size)

            // Coordinates are made relative to the box origin (0,0,0).
            val chest = captured.blockEntities.first { it.getString("id") == "Chest" }
            assertEquals(1, chest.getNumber("x")!!.toInt())
            assertEquals(2, chest.getNumber("z")!!.toInt())
            assertEquals("minecraft:diamond", chest.getList("Items")!!.items[0].let { (it as NbtCompound).getString("Name") })

            // Encode/decode round-trip keeps block entities.
            val decoded = StructureCodec.decode(StructureCodec.encodeBytes(captured))
            assertEquals(2, decoded.blockEntities.size)

            // Place at a fresh location.
            editor.placeStructure(decoded, 100, 50, 100, Dimension.OVERWORLD)
            val placed = reader.getBlockEntities(6, 6, Dimension.OVERWORLD)
            assertEquals(2, placed.size)
            val placedChest = placed.first { it.getString("id") == "Chest" }
            assertEquals(101, placedChest.getNumber("x")!!.toInt())
            assertEquals(50, placedChest.getNumber("y")!!.toInt())
            assertEquals(102, placedChest.getNumber("z")!!.toInt())
            assertEquals("minecraft:diamond", placedChest.getList("Items")!!.items[0].let { (it as NbtCompound).getString("Name") })
            reader.close()
        }
    }

    @Test
    fun captureAndPlaceEntitiesOffsetsPosAndDropsUniqueId() {
        val dbDir = tmp.newFolder("db")
        LevelDbDatabase.openOrCreate(dbDir).use { db ->
            val reader = ChunkReader(db)
            val editor = ChunkEditor(db, reader)

            val list = NbtList(NbtType.COMPOUND)
            list.add(entityAt("minecraft:zombie", 1.5f, 64f, 2.5f, 111L))
            list.add(entityAt("minecraft:item", 0.5f, 64f, 0.5f, 222L))
            db.put(ChunkKey.encode(0, 0, Dimension.OVERWORLD, ChunkTag.ENTITY), BedrockNbtCodec.write(list, ""))

            val box = BlockBox(0, 60, 0, 3, 70, 3, Dimension.OVERWORLD)
            val captured = StructureCodec.capture(reader, box, includeEntities = true)
            assertEquals(2, captured.entities.size)

            // Round-trip through bytes.
            val decoded = StructureCodec.decode(StructureCodec.encodeBytes(captured))
            assertEquals(2, decoded.entities.size)

            // Place at (100, 60, 100).
            editor.placeStructure(decoded, 100, 60, 100, Dimension.OVERWORLD, includeEntities = true)
            val placed = reader.getEntities(6, 6, Dimension.OVERWORLD)
            assertEquals(2, placed.size)
            val zombie = placed.first { it.getString("identifier") == "minecraft:zombie" }
            assertNull("UniqueID must be dropped", zombie.getNumber("UniqueID"))
            val pos = zombie.getList("Pos")!!
            assertEquals(101.5f, (pos.items[0] as NbtFloat).value)
            assertEquals(64f, (pos.items[1] as NbtFloat).value)
            assertEquals(102.5f, (pos.items[2] as NbtFloat).value)
            reader.close()
        }
    }

    @Test
    fun copyChunkDuplicatesAllRecordsAndClearsTarget() {
        val dbDir = tmp.newFolder("db")
        LevelDbDatabase.openOrCreate(dbDir).use { db ->
            val reader = ChunkReader(db)
            val editor = ChunkEditor(db, reader)

            // Source chunk (1, -2) with several record kinds.
            db.put(ChunkKey.encode(1, -2, Dimension.OVERWORLD, ChunkTag.TERRAIN, 0), byteArrayOf(1))
            db.put(ChunkKey.encode(1, -2, Dimension.OVERWORLD, ChunkTag.DATA_3D), byteArrayOf(2))
            db.put(ChunkKey.encode(1, -2, Dimension.OVERWORLD, ChunkTag.ENTITY), byteArrayOf(3))
            // Pre-existing record in the target chunk that must be cleared.
            db.put(ChunkKey.encode(5, 6, Dimension.OVERWORLD, ChunkTag.DATA_2D), byteArrayOf(9))

            val copied = editor.copyChunk(1, -2, Dimension.OVERWORLD, 5, 6, Dimension.OVERWORLD)
            assertEquals(3, copied)

            // Target now holds the copied records.
            assertEquals(1, db.get(ChunkKey.encode(5, 6, Dimension.OVERWORLD, ChunkTag.TERRAIN, 0))?.size)
            assertEquals(1, db.get(ChunkKey.encode(5, 6, Dimension.OVERWORLD, ChunkTag.DATA_3D))?.size)
            assertEquals(1, db.get(ChunkKey.encode(5, 6, Dimension.OVERWORLD, ChunkTag.ENTITY))?.size)
            assertNull(db.get(ChunkKey.encode(5, 6, Dimension.OVERWORLD, ChunkTag.DATA_2D)))
            // Source remains intact.
            assertEquals(1, db.get(ChunkKey.encode(1, -2, Dimension.OVERWORLD, ChunkTag.TERRAIN, 0))?.size)
            reader.close()
        }
    }
}
