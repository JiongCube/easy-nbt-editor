package com.easynbt.core

import com.easynbt.core.db.LevelDbDatabase
import com.easynbt.core.nbt.BedrockNbtCodec
import com.easynbt.core.world.BlockBox
import com.easynbt.core.world.ChunkEditor
import com.easynbt.core.world.ChunkReader
import com.easynbt.core.world.Dimension
import com.easynbt.core.world.Structure
import com.easynbt.core.world.StructureCodec
import com.easynbt.core.world.SubChunk
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StructureTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun sampleStructure() = Structure(
        sizeX = 3,
        sizeY = 2,
        sizeZ = 2,
        palette = listOf("minecraft:air", "minecraft:stone", "minecraft:diamond_block"),
        primary = intArrayOf(
            // z fastest, then y, then x
            0, 0, 0, 0, 1, 1,  // x=0: (y0,z0)=0 (y0,z1)=0 (y1,z0)=0 (y1,z1)=0 then x=1...
            2, 0, 0, 0, 0, 0,
            0, 0, 0, 0, 0, 0
        ),
        origin = Triple(10, 20, 30)
    )

    @Test
    fun encodeThenParsePreservesFields() {
        val encoded = StructureCodec.encode(sampleStructure())
        val bytes = BedrockNbtCodec.write(encoded, "")
        val parsed = StructureCodec.decode(bytes)

        assertEquals(3, parsed.sizeX)
        assertEquals(2, parsed.sizeY)
        assertEquals(2, parsed.sizeZ)
        assertEquals(listOf("minecraft:air", "minecraft:stone", "minecraft:diamond_block"), parsed.palette)
        assertArrayEquals(sampleStructure().primary, parsed.primary)
        assertEquals(Triple(10, 20, 30), parsed.origin)
    }

    @Test
    fun indexFollowsBedrockXyzFlatteningOrder() {
        // index = x*(sizeY*sizeZ) + y*sizeZ + z
        val s = sampleStructure()
        assertEquals(0, s.index(0, 0, 0))
        assertEquals(1, s.index(0, 0, 1))
        assertEquals(2, s.index(0, 1, 0))
        assertEquals(4, s.index(1, 0, 0))
    }

    @Test
    fun placeStructureWritesBlocksIntoWorld() {
        val dbDir = tmp.newFolder("db")
        LevelDbDatabase.openOrCreate(dbDir).use { db ->
            val reader = ChunkReader(db)
            val editor = ChunkEditor(db, reader)

            // Baseline: fill a sub-chunk area with air so placement is observable.
            val sub = SubChunk.empty(0)
            editor.writeSubChunk(0, 0, Dimension.OVERWORLD, sub)

            val structure = Structure(
                sizeX = 2, sizeY = 1, sizeZ = 2,
                palette = listOf("minecraft:stone", "minecraft:gold_block"),
                primary = intArrayOf(
                    0, 0,  // x=0: (y0,z0)=stone (y0,z1)=stone
                    1, -1  // x=1: (y0,z0)=gold (y0,z1)=void
                )
            )
            val result = editor.placeStructure(structure, 1, 4, 2, Dimension.OVERWORLD)
            assertTrue(result.changedBlocks >= 3)

            // x=1,y=4,z=2 -> stone; x=1,y=4,z=3 -> stone; x=2,y=4,z=2 -> gold
            assertEquals("minecraft:stone", reader.getBlockName(1, 4, 2, Dimension.OVERWORLD))
            assertEquals("minecraft:stone", reader.getBlockName(1, 4, 3, Dimension.OVERWORLD))
            assertEquals("minecraft:gold_block", reader.getBlockName(2, 4, 2, Dimension.OVERWORLD))
            // void slot keeps previous air
            assertEquals("minecraft:air", reader.getBlockName(2, 4, 3, Dimension.OVERWORLD))
            reader.close()
        }
    }

    @Test
    fun captureThenEncodeThenPlaceRoundTrip() {
        val dbDir = tmp.newFolder("db")
        LevelDbDatabase.openOrCreate(dbDir).use { db ->
            val reader = ChunkReader(db)
            val editor = ChunkEditor(db, reader)
            val sub = SubChunk.empty(0)
            sub.setBlock(0, 0, 0, 0, "minecraft:stone")
            sub.setBlock(1, 0, 0, 0, "minecraft:dirt")
            sub.setBlock(0, 1, 0, 0, "minecraft:oak_planks")
            editor.writeSubChunk(0, 0, Dimension.OVERWORLD, sub)

            val box = BlockBox(0, 0, 0, 2, 1, 1, Dimension.OVERWORLD)
            val captured = StructureCodec.capture(reader, box)
            assertNotNull(captured.palette)
            assertTrue(captured.palette.contains("minecraft:stone"))

            val bytes = StructureCodec.encodeBytes(captured)
            val decoded = StructureCodec.decode(bytes)
            assertEquals(captured.palette, decoded.palette)
            assertArrayEquals(captured.primary, decoded.primary)

            // Place it at a fresh location and verify blocks land correctly.
            editor.placeStructure(decoded, 10, 2, 10, Dimension.OVERWORLD)
            assertEquals("minecraft:stone", reader.getBlockName(10, 2, 10, Dimension.OVERWORLD))
            assertEquals("minecraft:dirt", reader.getBlockName(11, 2, 10, Dimension.OVERWORLD))
            assertEquals("minecraft:oak_planks", reader.getBlockName(10, 3, 10, Dimension.OVERWORLD))
            reader.close()
        }
    }
}
