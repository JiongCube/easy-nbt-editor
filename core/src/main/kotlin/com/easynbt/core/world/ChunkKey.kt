package com.easynbt.core.world

/**
 * Bedrock LevelDB chunk keys.
 *
 * Two key shapes coexist in a single world:
 *  - 9-byte  (`overworld`, no sub-chunk): `[x:4 LE][z:4 LE][tag:1]`
 *  - 10-byte (`overworld` sub-chunk):    `[x:4][z:4][tag:1][subY:1 signed]`
 *  - 13-byte (`dimension`, no sub-chunk): `[x:4][z:4][dim:4 LE][tag:1]`
 *  - 14-byte (`dimension` sub-chunk):     `[x:4][z:4][dim:4][tag:1][subY:1 signed]`
 *
 * `subY` is `y >> 4` stored as a signed byte, so for 1.18+ overworld worlds it
 * ranges from -4 (y = -64..-49) up to 19 (y = 304..319). The `tag` byte selects
 * the record kind (terrain, block entity, entity, height-map, biome, ...).
 */
object ChunkTag {
    const val DATA_3D = 0x2B          // '+' height-map + 3D biome (modern)
    const val VERSION = 0x2C          // ',' chunk version
    const val DATA_2D = 0x2D          // '-' height-map + 2D biome (legacy)
    const val DATA_2D_LEGACY = 0x2E   // '.'
    const val TERRAIN = 0x2F          // '/' sub-chunk terrain (block palette)
    const val V0_9_TERRAIN = 0x30     // '0'
    const val BLOCK_ENTITY = 0x31     // '1' block entity NBT (chest, furnace, ...)
    const val ENTITY = 0x32           // '2' entity NBT
    const val PENDING_TICKS = 0x33    // '3'
    const val BLOCK_EXTRA_DATA = 0x34 // '4'
    const val BIOME_STATE = 0x35      // '5' legacy 2D biome
    const val GENERATOR_STAGE = 0x36  // '6'
    const val LEGACY_VERSION = 0x76   // 'v'
}

object Dimension {
    const val OVERWORLD = 0
    const val NETHER = 1
    const val END = 2

    fun name(d: Int): String = when (d) {
        OVERWORLD -> "overworld"
        NETHER -> "nether"
        END -> "the_end"
        else -> "dim$d"
    }
}

/** Decoded chunk key. [subChunkY] is -1 for non-sub-chunk records. */
data class DecodedChunkKey(
    val x: Int,
    val z: Int,
    val dimension: Int,
    val tag: Int,
    val subChunkY: Int
)

object ChunkKey {

    fun encode(x: Int, z: Int, dimension: Int, tag: Int, subChunkY: Int = -1): ByteArray {
        val asSubChunk = subChunkY != -1
        val size = if (dimension == Dimension.OVERWORLD) {
            if (asSubChunk) 10 else 9
        } else {
            if (asSubChunk) 14 else 13
        }
        val key = ByteArray(size)
        writeIntLE(key, 0, x)
        writeIntLE(key, 4, z)
        if (dimension == Dimension.OVERWORLD) {
            key[8] = tag.toByte()
            if (asSubChunk) key[9] = subChunkY.toByte()
        } else {
            writeIntLE(key, 8, dimension)
            key[12] = tag.toByte()
            if (asSubChunk) key[13] = subChunkY.toByte()
        }
        return key
    }

    /**
     * Decodes a binary chunk key (9/10/13/14 bytes). Returns null for keys that
     * are not chunk records (e.g. `~local_player`, `portals`, `villages`, ...).
     */
    fun decode(key: ByteArray): DecodedChunkKey? = when (key.size) {
        9 -> DecodedChunkKey(readIntLE(key, 0), readIntLE(key, 4), Dimension.OVERWORLD, key[8].toInt() and 0xFF, -1)
        10 -> DecodedChunkKey(readIntLE(key, 0), readIntLE(key, 4), Dimension.OVERWORLD, key[8].toInt() and 0xFF, key[9].toInt())
        13 -> DecodedChunkKey(readIntLE(key, 0), readIntLE(key, 4), readIntLE(key, 8), key[12].toInt() and 0xFF, -1)
        14 -> DecodedChunkKey(readIntLE(key, 0), readIntLE(key, 4), readIntLE(key, 8), key[12].toInt() and 0xFF, key[13].toInt())
        else -> null
    }

    fun isChunkKey(key: ByteArray): Boolean = key.size == 9 || key.size == 10 || key.size == 13 || key.size == 14

    fun readIntLE(b: ByteArray, offset: Int): Int =
        (b[offset].toInt() and 0xFF) or
            ((b[offset + 1].toInt() and 0xFF) shl 8) or
            ((b[offset + 2].toInt() and 0xFF) shl 16) or
            ((b[offset + 3].toInt() and 0xFF) shl 24)

    fun writeIntLE(target: ByteArray, offset: Int, value: Int) {
        target[offset] = (value and 0xFF).toByte()
        target[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        target[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        target[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }
}
