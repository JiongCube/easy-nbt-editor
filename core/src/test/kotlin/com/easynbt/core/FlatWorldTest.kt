package com.easynbt.core

import com.easynbt.core.nbt.BedrockNbtCodec
import com.easynbt.core.nbt.NbtCompound
import com.easynbt.core.nbt.NbtInt
import com.easynbt.core.nbt.NbtLong
import com.easynbt.core.nbt.NbtString
import com.easynbt.core.nbt.asIntOrNull
import com.easynbt.core.world.FlatLayer
import com.easynbt.core.world.FlatWorldSpec
import com.easynbt.core.world.WorldFiles
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FlatWorldTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun specRoundTripsThroughJson() {
        val spec = FlatWorldSpec(
            biomeId = 1,
            layers = listOf(
                FlatLayer("minecraft:bedrock", 1),
                FlatLayer("minecraft:stone", 10),
                FlatLayer("minecraft:grass_block", 1)
            )
        )
        val parsed = FlatWorldSpec.fromJson(spec.toJson())
        assertNotNull(parsed)
        assertEquals(1, parsed!!.biomeId)
        assertEquals(3, parsed.layers.size)
        assertEquals("minecraft:stone", parsed.layers[1].blockName)
        assertEquals(10, parsed.layers[1].count)
        assertEquals(12, parsed.layerCount)
    }

    @Test
    fun applyFlatSpecUpdatesLevelDat() {
        val dir = tmp.newFolder("world")
        val root = NbtCompound().apply {
            putString("LevelName", "Test")
            this["StorageVersion"] = NbtInt(10)
            this["RandomSeed"] = NbtLong(12345L)
            this["SpawnY"] = NbtInt(64)
            this["Generator"] = NbtInt(1)
        }
        File(dir, "level.dat").writeBytes(BedrockNbtCodec.writeLevelDat(root, 10))

        val spec = FlatWorldSpec.default()
        assertTrue(WorldFiles.applyFlatSpec(dir, spec))

        val updated = BedrockNbtCodec.readLevelDat(File(dir, "level.dat").readBytes())
        assertEquals(2, updated["Generator"]!!.asIntOrNull())
        assertEquals("Test", updated.getString("LevelName"))
        val layers = updated["FlatWorldLayers"] as? NbtString
        assertNotNull(layers)
        assertEquals(spec.layerCount, FlatWorldSpec.fromJson(layers!!.value)!!.layerCount)
        assertEquals(spec.layerCount - 64 + 5, updated["SpawnY"]!!.asIntOrNull())
    }
}
