package com.easynbt.core

import com.easynbt.core.db.LevelDbDatabase
import com.easynbt.core.world.ChunkReader
import com.easynbt.core.world.Dimension
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * End-to-end validation of the chunk reader against a real Bedrock world.
 * Skipped silently when no world is configured via the `EASYNBT_WORLD` system
 * property (or the default example-world path is absent).
 */
class ChunkReaderTest {

    private fun worldDbDir(): File? {
        val explicit = System.getProperty("EASYNBT_WORLD")
        val candidates = listOfNotNull(
            explicit?.let { File(it, "db") },
            File("/tmp/inved/ExampleWorld/db")
        )
        return candidates.firstOrNull { it.isDirectory }
    }

    @Test
    fun readsSubChunksAndBlocksFromRealWorld() {
        val dbDir = worldDbDir() ?: return
        val db = LevelDbDatabase.open(dbDir)
        try {
            val reader = ChunkReader(db)

            // The example world's spawn chunk at x=0,z=0 exists and holds terrain.
            val sub = reader.getSubChunk(0, 0, Dimension.OVERWORLD, 0)
            assertNotNull("spawn chunk sub-chunk 0 should exist", sub)
            if (sub != null) {
                assertTrue(!sub.isError)
                // Bottom sub-chunk of a 1.18+ overworld contains bedrock/stone/deepslate.
                val any = (0 until 16).any { x ->
                    (0 until 16).any { z ->
                        val name = sub.blockName(x, 0, z)
                        name != "minecraft:air"
                    }
                }
                assertTrue("sub-chunk 0 should contain non-air blocks", any)
            }

            // Height-map must be present for the spawn chunk.
            val height = reader.getHeight(0, 0, Dimension.OVERWORLD)
            assertNotNull("spawn chunk height-map should exist", height)
            if (height != null) {
                assertTrue(height.height(8, 8) >= -64)
            }

            // A column should resolve to a concrete block near the surface.
            val h = height?.height(8, 8) ?: 64
            val surface = (h downTo (h - 20)).firstOrNull { y ->
                reader.getBlockName(8, y, 8, Dimension.OVERWORLD) != "minecraft:air"
            }
            assertNotNull("surface block should be findable", surface)
        } finally {
            db.close()
        }
    }

    @Test
    fun listsChunks() {
        val dbDir = worldDbDir() ?: return
        val db = LevelDbDatabase.open(dbDir)
        try {
            val reader = ChunkReader(db)
            val chunks = reader.listChunks(Dimension.OVERWORLD)
            assertTrue("world should contain overworld chunks", chunks.isNotEmpty())
        } finally {
            db.close()
        }
    }
}
