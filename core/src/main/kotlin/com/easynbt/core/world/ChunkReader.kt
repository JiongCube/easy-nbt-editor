package com.easynbt.core.world

import com.easynbt.core.db.NbtDatabase
import com.easynbt.core.nbt.BedrockNbtCodec
import com.easynbt.core.nbt.NbtCompound
import com.easynbt.core.nbt.NbtList

/** Identifies one chunk column across a dimension. */
data class ChunkPos(val x: Int, val z: Int, val dimension: Int)

/**
 * Read-only access to the terrain part of a Bedrock world: sub-chunks, the
 * height-map and biomes. All reads go through the LevelDB and are cached so a
 * map renderer can touch the same chunk many times without re-decoding it.
 */
class ChunkReader(private val db: NbtDatabase) {

    private val subChunkCache = LruCache<SubChunkKey, SubChunk>(512)
    private val heightCache = LruCache<ChunkPos, HeightData?>(512)
    private val biomeCache = LruCache<ChunkPos, BiomeData?>(256)

    data class SubChunkKey(val chunkX: Int, val chunkZ: Int, val dimension: Int, val subY: Int)

    /** Height-map: 256 values indexed by `(localZ << 4) | localX`. */
    class HeightData(val heights: IntArray, val isData3d: Boolean) {
        fun height(localX: Int, localZ: Int): Int = heights[(localZ shl 4) or localX]
    }

    class BiomeData(val biomes: IntArray) {
        fun biome(localX: Int, localZ: Int): Int = biomes[(localZ shl 4) or localX]
    }

    // ------------------------------------------------------------- sub-chunk

    fun getSubChunk(chunkX: Int, chunkZ: Int, dimension: Int, subY: Int): SubChunk? {
        val key = SubChunkKey(chunkX, chunkZ, dimension, subY)
        subChunkCache.get(key)?.let { return if (it.isError) null else it }
        val raw = db.get(ChunkKey.encode(chunkX, chunkZ, dimension, ChunkTag.TERRAIN, subY))
        val sub = if (raw == null) null else SubChunk.parse(raw, subY)
        subChunkCache.put(key, sub ?: SubChunk(subY, arrayOfNulls(2), true))
        return sub?.takeIf { !it.isError }
    }

    fun getBlockName(x: Int, y: Int, z: Int, dimension: Int): String {
        val chunkX = x shr 4
        val chunkZ = z shr 4
        val subY = y shr 4
        val sub = getSubChunk(chunkX, chunkZ, dimension, subY) ?: return "minecraft:air"
        return sub.blockName(x and 15, y and 15, z and 15)
    }

    // ------------------------------------------------------------- height map

    /** Reads the height-map for a chunk column, or null if the column has none. */
    fun getHeight(chunkX: Int, chunkZ: Int, dimension: Int): HeightData? {
        val key = ChunkPos(chunkX, chunkZ, dimension)
        heightCache.get(key)?.let { return it }
        val data = loadHeight(chunkX, chunkZ, dimension)
        heightCache.put(key, data)
        return data
    }

    private fun loadHeight(chunkX: Int, chunkZ: Int, dimension: Int): HeightData? {
        var bytes = db.get(ChunkKey.encode(chunkX, chunkZ, dimension, ChunkTag.DATA_3D))
        var is3d = true
        if (bytes == null) {
            bytes = db.get(ChunkKey.encode(chunkX, chunkZ, dimension, ChunkTag.DATA_2D))
            is3d = false
        }
        bytes ?: return null
        if (bytes.size < 512) return null
        val heights = IntArray(256)
        for (i in 0 until 256) heights[i] = ChunkKey.readIntLE(bytes, i * 2).toShort().toInt()
        if (is3d && dimension == Dimension.OVERWORLD) {
            for (i in 0 until 256) heights[i] -= 64
        }
        return HeightData(heights, is3d)
    }

    // ------------------------------------------------------------- biomes

    /** Reads 2D biome ids (legacy) or the resolved 3D biome at surface height. */
    fun getBiome(chunkX: Int, chunkZ: Int, dimension: Int): BiomeData? {
        val key = ChunkPos(chunkX, chunkZ, dimension)
        biomeCache.get(key)?.let { return it }
        val data = loadBiome(chunkX, chunkZ, dimension)
        biomeCache.put(key, data)
        return data
    }

    private fun loadBiome(chunkX: Int, chunkZ: Int, dimension: Int): BiomeData? {
        val data3d = db.get(ChunkKey.encode(chunkX, chunkZ, dimension, ChunkTag.DATA_3D))
        if (data3d != null && data3d.size >= 512) {
            // Modern 3D biome; resolve the palette at the surface height.
            val heights = getHeight(chunkX, chunkZ, dimension) ?: return null
            val out = IntArray(256)
            for (localZ in 0 until 16) for (localX in 0 until 16) {
                val y = heights.height(localX, localZ).coerceAtLeast(0)
                out[(localZ shl 4) or localX] = resolve3dBiome(data3d, localX, localZ, y)
            }
            return BiomeData(out)
        }
        val data2d = db.get(ChunkKey.encode(chunkX, chunkZ, dimension, ChunkTag.DATA_2D))
            ?: db.get(ChunkKey.encode(chunkX, chunkZ, dimension, ChunkTag.BIOME_STATE))
        data2d ?: return null
        if (data2d.size < 0x300) return null
        val out = IntArray(256)
        for (i in 0 until 256) out[i] = data2d[0x200 + i].toInt() and 0xFF
        return BiomeData(out)
    }

    private fun resolve3dBiome(data3d: ByteArray, localX: Int, localZ: Int, y: Int): Int {
        val targetSub = y shr 4
        val localY = y and 15
        var offset = 512
        var paletteValue = 127
        for (sub in -4..targetSub) {
            if (offset >= data3d.size) return paletteValue
            val header = data3d[offset].toInt() and 0xFF
            offset++
            when {
                header == 0xFF -> continue
                header == 0x01 -> {
                    if (sub == targetSub) return data3d.getOrElse(offset) { 127 }.toInt() and 0xFF
                    offset += 4
                }
                else -> {
                    val bitsPerIndex = (header shr 1) and 0x7F
                    if (bitsPerIndex == 0) return paletteValue
                    val blocksPerWord = 32 / bitsPerIndex
                    val wordCount = (4096 + blocksPerWord - 1) / blocksPerWord
                    val indexStart = offset
                    offset += wordCount * 4
                    if (offset + 4 > data3d.size) return paletteValue
                    val paletteLength = ChunkKey.readIntLE(data3d, offset)
                    offset += 4
                    if (paletteLength < 0 || paletteLength > 4096) return paletteValue
                    if (sub == targetSub) {
                        val localIndex = (localX shl 8) or (localZ shl 4) or localY
                        val wordIndex = localIndex / blocksPerWord
                        val bitOffset = (localIndex % blocksPerWord) * bitsPerIndex
                        val wordStart = indexStart + wordIndex * 4
                        if (wordStart + 4 > data3d.size) return paletteValue
                        val word = ChunkKey.readIntLE(data3d, wordStart)
                        val paletteIndex = (word ushr bitOffset) and ((1 shl bitsPerIndex) - 1)
                        val p = offset + paletteIndex * 4
                        if (p + 4 > data3d.size) return paletteValue
                        paletteValue = ChunkKey.readIntLE(data3d, p)
                    }
                    offset += paletteLength * 4
                }
            }
        }
        return paletteValue
    }

    // ------------------------------------------------------------- enumeration

    /** Returns the distinct chunk columns that have terrain data for [dimension]. */
    fun listChunks(dimension: Int): List<ChunkPos> {
        val result = LinkedHashSet<ChunkPos>()
        db.scan(ByteArray(0)) { key, _ ->
            val decoded = ChunkKey.decode(key) ?: return@scan true
            if (decoded.dimension == dimension &&
                (decoded.tag == ChunkTag.TERRAIN ||
                    decoded.tag == ChunkTag.DATA_3D ||
                    decoded.tag == ChunkTag.DATA_2D)
            ) {
                result.add(ChunkPos(decoded.x, decoded.z, decoded.dimension))
            }
            true
        }
        return result.toList()
    }

    /** Returns every chunk column across every dimension. */
    fun listAllChunks(): List<ChunkPos> {
        val result = LinkedHashSet<ChunkPos>()
        db.scan(ByteArray(0)) { key, _ ->
            val decoded = ChunkKey.decode(key)
            if (decoded != null &&
                (decoded.tag == ChunkTag.TERRAIN ||
                    decoded.tag == ChunkTag.DATA_3D ||
                    decoded.tag == ChunkTag.DATA_2D)
            ) {
                result.add(ChunkPos(decoded.x, decoded.z, decoded.dimension))
            }
            true
        }
        return result.toList()
    }

    // ------------------------------------------------------------- entities

    /** All block entities (chests, furnaces, ...) in a chunk column, in NBT form. */
    fun getBlockEntities(chunkX: Int, chunkZ: Int, dimension: Int): List<NbtCompound> {
        val bytes = db.get(ChunkKey.encode(chunkX, chunkZ, dimension, ChunkTag.BLOCK_ENTITY)) ?: return emptyList()
        return parseEntityRecords(bytes)
    }

    /** All entities (mobs, items, players, ...) in a chunk column, in NBT form. */
    fun getEntities(chunkX: Int, chunkZ: Int, dimension: Int): List<NbtCompound> {
        val bytes = db.get(ChunkKey.encode(chunkX, chunkZ, dimension, ChunkTag.ENTITY)) ?: return emptyList()
        return parseEntityRecords(bytes)
    }

    /** Parses a chunk entity/block-entity payload into a list of compounds. */
    fun parseEntityRecords(bytes: ByteArray): List<NbtCompound> {
        if (bytes.isEmpty()) return emptyList()
        val out = ArrayList<NbtCompound>()
        // Modern storage is a TAG_List of compounds; some writers emit several
        // root compounds back-to-back. Support both.
        var pos = 0
        var listParsed = false
        while (pos < bytes.size && out.size < 4096) {
            val (tag, consumed) = BedrockNbtCodec.readTagWithSize(bytes, pos)
            pos += consumed
            when (tag) {
                is NbtCompound -> out.add(tag)
                is NbtList -> {
                    for (item in tag.items) (item as? NbtCompound)?.let { out.add(it) }
                    listParsed = true
                }
                else -> Unit
            }
            if (listParsed) break
        }
        return out
    }

    fun close() {
        subChunkCache.clear()
        heightCache.clear()
        biomeCache.clear()
    }

    /** Drops a cached sub-chunk so the next read reflects a fresh write. */
    fun invalidateSubChunk(chunkX: Int, chunkZ: Int, dimension: Int, subY: Int) {
        subChunkCache.remove(SubChunkKey(chunkX, chunkZ, dimension, subY))
        heightCache.remove(ChunkPos(chunkX, chunkZ, dimension))
        biomeCache.remove(ChunkPos(chunkX, chunkZ, dimension))
    }

    /** Drops every cached sub-chunk of one chunk column (used after copy/delete). */
    fun invalidateChunkColumn(chunkX: Int, chunkZ: Int, dimension: Int) {
        for (subY in -4..31) subChunkCache.remove(SubChunkKey(chunkX, chunkZ, dimension, subY))
        heightCache.remove(ChunkPos(chunkX, chunkZ, dimension))
        biomeCache.remove(ChunkPos(chunkX, chunkZ, dimension))
    }

    /** Tiny thread-safe-ish LRU used only from a single render thread. */
    private class LruCache<K, V>(private val capacity: Int) {
        private val map = object : LinkedHashMap<K, V>(capacity, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean =
                size > capacity
        }
        fun get(key: K): V? = map[key]
        fun put(key: K, value: V) { map[key] = value }
        fun remove(key: K): V? = map.remove(key)
        fun clear() = map.clear()
    }
}
