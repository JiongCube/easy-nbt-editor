package com.easynbt.core

import com.easynbt.core.db.LevelDbDatabase
import com.easynbt.core.world.BlockBox
import com.easynbt.core.world.ChunkEditor
import com.easynbt.core.world.ChunkKey
import com.easynbt.core.world.ChunkReader
import com.easynbt.core.world.ChunkTag
import com.easynbt.core.world.Dimension
import com.easynbt.core.world.SubChunk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChunkEditorTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun subChunkRoundTripSurvivesPaletteGrowth() {
        val sub = SubChunk.empty(0)
        val names = (0 until 24).map { "minecraft:wool_$it" }
        names.forEachIndexed { i, name ->
            assertTrue(sub.setBlock(i and 15, (i shr 4) and 15, 3, 0, name))
        }
        val parsed = SubChunk.parse(sub.toBytes(), 0)
        assertEquals(false, parsed.isError)
        names.forEachIndexed { i, name ->
            assertEquals("block $i", name, parsed.blockName(i and 15, (i shr 4) and 15, 3))
        }
        assertEquals("minecraft:air", parsed.blockName(15, 15, 15))
    }

    @Test
    fun replaceAndFillRespectBoxAndInvalidateCache() {
        val dbDir = tmp.newFolder("db")
        LevelDbDatabase.openOrCreate(dbDir).use { db ->
            val reader = ChunkReader(db)
            val editor = ChunkEditor(db, reader)
            val sub = SubChunk.empty(0)
            for (x in 0..15) for (z in 0..15) sub.setBlock(x, 0, z, 0, "minecraft:stone")
            editor.writeSubChunk(0, 0, Dimension.OVERWORLD, sub)
            assertEquals("minecraft:stone", reader.getBlockName(3, 0, 3, Dimension.OVERWORLD))

            val replaced = editor.replaceBlocks(
                BlockBox(2, 0, 2, 5, 0, 5),
                "stone", "minecraft:diamond_block"
            )
            assertEquals(16, replaced.changedBlocks)
            assertEquals("minecraft:diamond_block", reader.getBlockName(3, 0, 3, Dimension.OVERWORLD))
            assertEquals("minecraft:stone", reader.getBlockName(1, 0, 3, Dimension.OVERWORLD))

            val filled = editor.fillBlocks(
                BlockBox(0, 1, 0, 1, 1, 1),
                "minecraft:gold_block"
            )
            assertEquals(4, filled.changedBlocks)
            assertEquals("minecraft:gold_block", reader.getBlockName(1, 1, 1, Dimension.OVERWORLD))
            assertEquals("minecraft:stone", reader.getBlockName(1, 0, 2, Dimension.OVERWORLD))
            reader.close()
        }
    }

    @Test
    fun deleteChunkRemovesAllassociatedRecords() {
        val dbDir = tmp.newFolder("db")
        LevelDbDatabase.openOrCreate(dbDir).use { db ->
            val reader = ChunkReader(db)
            val editor = ChunkEditor(db, reader)
            val keys = listOf(
                ChunkKey.encode(1, -2, Dimension.OVERWORLD, ChunkTag.TERRAIN, 0),
                ChunkKey.encode(1, -2, Dimension.OVERWORLD, ChunkTag.DATA_3D),
                ChunkKey.encode(1, -2, Dimension.OVERWORLD, ChunkTag.ENTITY),
                ChunkKey.encode(1, -2, Dimension.OVERWORLD, ChunkTag.BLOCK_ENTITY),
                ChunkKey.encode(1, -2, Dimension.NETHER, ChunkTag.TERRAIN, 0),
                ChunkKey.encode(9, 9, Dimension.OVERWORLD, ChunkTag.TERRAIN, 0)
            )
            for (k in keys) db.put(k, byteArrayOf(1))

            assertEquals(4, editor.deleteChunk(1, -2, Dimension.OVERWORLD))
            for (i in 0 until 4) assertNull(db.get(keys[i]))
            assertEquals(1, db.get(keys[4])?.size)
            assertEquals(1, db.get(keys[5])?.size)
            reader.close()
        }
    }
}
