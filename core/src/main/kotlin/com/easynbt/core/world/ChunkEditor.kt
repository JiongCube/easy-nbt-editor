package com.easynbt.core.world

import com.easynbt.core.db.NbtDatabase
import com.easynbt.core.nbt.BedrockNbtCodec
import com.easynbt.core.nbt.NbtCompound
import com.easynbt.core.nbt.NbtList
import com.easynbt.core.nbt.NbtType
import com.easynbt.core.nbt.asDoubleOrNull
import java.io.ByteArrayOutputStream

/** An inclusive axis-aligned block region in one dimension. */
data class BlockBox(
    val minX: Int, val minY: Int, val minZ: Int,
    val maxX: Int, val maxY: Int, val maxZ: Int,
    val dimension: Int = Dimension.OVERWORLD
) {
    init {
        require(minX <= maxX && minY <= maxY && minZ <= maxZ) { "Invalid block box" }
        require(maxX - minX <= 1024 && maxZ - minZ <= 1024 && maxY - minY <= 384) {
            "Block box too large; split the operation into smaller batches"
        }
    }

    val chunkXRange: IntRange get() = (minX shr 4)..(maxX shr 4)
    val chunkZRange: IntRange get() = (minZ shr 4)..(maxZ shr 4)
}

/**
 * Block-level and chunk-level editing on top of [ChunkReader].
 * Every write goes through the working-copy LevelDB and immediately invalidates
 * the corresponding cached sub-chunk so subsequent reads see the new data.
 */
class ChunkEditor(
    private val db: NbtDatabase,
    private val reader: ChunkReader
) {
    data class Result(val changedBlocks: Int, val touchedChunks: Int, val failedChunks: Int)

    /** Writes a single decoded sub-chunk back to its TERRAIN record. */
    fun writeSubChunk(chunkX: Int, chunkZ: Int, dimension: Int, sub: SubChunk) {
        db.put(ChunkKey.encode(chunkX, chunkZ, dimension, ChunkTag.TERRAIN, sub.subChunkY), sub.toBytes())
        db.sync()
        reader.invalidateSubChunk(chunkX, chunkZ, dimension, sub.subChunkY)
    }

    /** Replaces every [from] block inside [box] with [to]. */
    fun replaceBlocks(
        box: BlockBox,
        from: String,
        to: String,
        layer: Int = 0,
        progress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Result = editRegion(box, layer, progress) { sub, lx, ly, lz ->
        val normalize = { name: String -> if (name.startsWith("minecraft:")) name else "minecraft:$name" }
        if (normalize(sub.blockName(lx, ly, lz, layer)) == normalize(from)) {
            sub.setBlock(lx, ly, lz, layer, to)
        } else false
    }

    /** Overwrites every block inside [box] with [block]. */
    fun fillBlocks(
        box: BlockBox,
        block: String,
        layer: Int = 0,
        progress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Result = editRegion(box, layer, progress) { sub, lx, ly, lz ->
        sub.setBlock(lx, ly, lz, layer, block)
    }

    private inline fun editRegion(
        box: BlockBox,
        layer: Int,
        progress: (done: Int, total: Int) -> Unit,
        edit: (SubChunk, Int, Int, Int) -> Boolean
    ): Result {
        val chunkCount = box.chunkXRange.count() * box.chunkZRange.count()
        var done = 0
        var failed = 0
        var changed = 0

        for (cx in box.chunkXRange) {
            for (cz in box.chunkZRange) {
                val minLocalX = maxOf(0, box.minX - (cx shl 4))
                val maxLocalX = minOf(15, box.maxX - (cx shl 4))
                val minLocalZ = maxOf(0, box.minZ - (cz shl 4))
                val maxLocalZ = minOf(15, box.maxZ - (cz shl 4))

                // Group edits by sub-chunk so each sub-chunk is decoded and written once.
                val subYRange = (box.minY shr 4)..(box.maxY shr 4)
                for (subY in subYRange) {
                    val sub = reader.getSubChunk(cx, cz, box.dimension, subY) ?: SubChunk.empty(subY)
                    val minLocalY = maxOf(0, box.minY - (subY shl 4))
                    val maxLocalY = minOf(15, box.maxY - (subY shl 4))
                    var subChanged = false
                    for (lx in minLocalX..maxLocalX) {
                        for (lz in minLocalZ..maxLocalZ) {
                            for (ly in minLocalY..maxLocalY) {
                                if (edit(sub, lx, ly, lz)) {
                                    subChanged = true
                                    changed++
                                }
                            }
                        }
                    }
                    if (subChanged) {
                        try {
                            writeSubChunk(cx, cz, box.dimension, sub)
                        } catch (_: Exception) {
                            failed++
                        }
                    }
                }
                done++
                progress(done, chunkCount)
            }
        }
        return Result(changed, done, failed)
    }

    /**
     * Places a [structure] with its origin (min corner) at
     * `[minX, minY, minZ]`. Palette index -1 (structure void) leaves the
     * existing block untouched.
     */
    fun placeStructure(
        structure: Structure,
        minX: Int,
        minY: Int,
        minZ: Int,
        dimension: Int = Dimension.OVERWORLD,
        includeEntities: Boolean = true
    ): Result {
        val sx = structure.sizeX
        val sy = structure.sizeY
        val sz = structure.sizeZ
        if (sx <= 0 || sy <= 0 || sz <= 0) return Result(0, 0, 0)
        val box = BlockBox(minX, minY, minZ, minX + sx - 1, minY + sy - 1, minZ + sz - 1, dimension)
        val yz = sy * sz
        var changed = 0
        var failed = 0
        var done = 0

        for (cx in box.chunkXRange) {
            for (cz in box.chunkZRange) {
                for (subY in (box.minY shr 4)..(box.maxY shr 4)) {
                    val sub = reader.getSubChunk(cx, cz, dimension, subY) ?: SubChunk.empty(subY)
                    val minLocalX = maxOf(0, box.minX - (cx shl 4))
                    val maxLocalX = minOf(15, box.maxX - (cx shl 4))
                    val minLocalY = maxOf(0, box.minY - (subY shl 4))
                    val maxLocalY = minOf(15, box.maxY - (subY shl 4))
                    val minLocalZ = maxOf(0, box.minZ - (cz shl 4))
                    val maxLocalZ = minOf(15, box.maxZ - (cz shl 4))
                    var subChanged = false
                    for (lx in minLocalX..maxLocalX) {
                        val relX = (cx shl 4) + lx - minX
                        if (relX !in 0 until structure.sizeX) continue
                        for (lz in minLocalZ..maxLocalZ) {
                            val relZ = (cz shl 4) + lz - minZ
                            if (relZ !in 0 until structure.sizeZ) continue
                            for (ly in minLocalY..maxLocalY) {
                                val relY = (subY shl 4) + ly - minY
                                if (relY !in 0 until structure.sizeY) continue
                                val idx = structure.primary[relX * yz + relY * structure.sizeZ + relZ]
                                if (idx < 0 || idx >= structure.palette.size) continue
                                if (sub.setBlock(lx, ly, lz, 0, structure.palette[idx])) {
                                    subChanged = true
                                    changed++
                                }
                            }
                        }
                    }
                    if (subChanged) {
                        try {
                            writeSubChunk(cx, cz, dimension, sub)
                        } catch (_: Exception) {
                            failed++
                        }
                    }
                }
                done++
            }
        }

        // Place block entities (chests, command blocks, ...) with restored coordinates.
        val placedBlockEntities = structure.blockEntities.mapNotNull { be ->
            val rx = be.getNumber("x")?.toInt() ?: return@mapNotNull null
            val ry = be.getNumber("y")?.toInt() ?: return@mapNotNull null
            val rz = be.getNumber("z")?.toInt() ?: return@mapNotNull null
            val copy = be.deepCopy() as NbtCompound
            copy.putInt("x", rx + minX)
            copy.putInt("y", ry + minY)
            copy.putInt("z", rz + minZ)
            copy
        }
        placedBlockEntities
            .groupBy { Triple(it.getNumber("x")!!.toInt() shr 4, it.getNumber("z")!!.toInt() shr 4, dimension) }
            .forEach { (chunk, bes) -> mergeBlockEntities(chunk.first, chunk.second, chunk.third, bes) }

        // Place entities (optional). UniqueID is dropped so the game re-assigns it.
        if (includeEntities && structure.entities.isNotEmpty()) {
            val placedEntities = structure.entities.mapNotNull { e ->
                val pos = e.getList("Pos") ?: return@mapNotNull null
                if (pos.items.size < 3) return@mapNotNull null
                val copy = e.deepCopy() as NbtCompound
                copy["Pos"] = StructureCodec.offsetPos(pos, minX.toDouble(), minY.toDouble(), minZ.toDouble())
                copy.remove("UniqueID")
                copy
            }
            placedEntities.groupBy {
                val p = it.getList("Pos")!!
                val x = p.items[0].asDoubleOrNull() ?: 0.0
                val z = p.items[2].asDoubleOrNull() ?: 0.0
                Triple(x.toInt() shr 4, z.toInt() shr 4, dimension)
            }.forEach { (chunk, es) -> mergeEntities(chunk.first, chunk.second, chunk.third, es) }
        }

        return Result(changed, done, failed)
    }

    /**
     * Copies a whole chunk column (every LevelDB record belonging to it) from
     * `[srcX, srcZ, srcDim]` to `[dstX, dstZ, dstDim]`. The target column is
     * cleared first so no stale records remain.
     */
    fun copyChunk(srcX: Int, srcZ: Int, srcDim: Int, dstX: Int, dstZ: Int, dstDim: Int): Int {
        if (srcX == dstX && srcZ == dstZ && srcDim == dstDim) return 0
        val records = ArrayList<Pair<ByteArray, ByteArray>>()
        db.scan(ByteArray(0)) { key, value ->
            val decoded = ChunkKey.decode(key) ?: return@scan true
            if (decoded.x == srcX && decoded.z == srcZ && decoded.dimension == srcDim) {
                val newKey = ChunkKey.encode(dstX, dstZ, dstDim, decoded.tag, decoded.subChunkY)
                records.add(newKey to value.copyOf())
            }
            true
        }
        if (records.isEmpty()) return 0
        deleteChunk(dstX, dstZ, dstDim)
        for ((k, v) in records) db.put(k, v)
        db.sync()
        reader.invalidateChunkColumn(dstX, dstZ, dstDim)
        return records.size
    }

    /** Merges [additional] block entities into a chunk, replacing any at the same coordinates. */
    private fun mergeBlockEntities(chunkX: Int, chunkZ: Int, dimension: Int, additional: List<NbtCompound>) {
        val coords = additional.mapNotNull { be ->
            val x = be.getNumber("x")?.toInt() ?: return@mapNotNull null
            val y = be.getNumber("y")?.toInt() ?: return@mapNotNull null
            val z = be.getNumber("z")?.toInt() ?: return@mapNotNull null
            Triple(x, y, z)
        }.toHashSet()
        val existing = reader.getBlockEntities(chunkX, chunkZ, dimension).filter { be ->
            val x = be.getNumber("x")?.toInt() ?: return@filter true
            val y = be.getNumber("y")?.toInt() ?: return@filter true
            val z = be.getNumber("z")?.toInt() ?: return@filter true
            Triple(x, y, z) !in coords
        }
        val merged = existing.toMutableList()
        merged.addAll(additional)
        writeBlockEntities(chunkX, chunkZ, dimension, merged)
    }

    /** Appends [additional] entities to a chunk (duplicates allowed). */
    private fun mergeEntities(chunkX: Int, chunkZ: Int, dimension: Int, additional: List<NbtCompound>) {
        val merged = reader.getEntities(chunkX, chunkZ, dimension).toMutableList()
        merged.addAll(additional)
        writeEntities(chunkX, chunkZ, dimension, merged)
    }

    private fun writeBlockEntities(chunkX: Int, chunkZ: Int, dimension: Int, entities: List<NbtCompound>) {
        val out = ByteArrayOutputStream()
        for (e in entities) out.write(BedrockNbtCodec.write(e, ""))
        db.put(ChunkKey.encode(chunkX, chunkZ, dimension, ChunkTag.BLOCK_ENTITY), out.toByteArray())
        db.sync()
    }

    private fun writeEntities(chunkX: Int, chunkZ: Int, dimension: Int, entities: List<NbtCompound>) {
        val list = NbtList(NbtType.COMPOUND, entities.toMutableList())
        db.put(ChunkKey.encode(chunkX, chunkZ, dimension, ChunkTag.ENTITY), BedrockNbtCodec.write(list, ""))
        db.sync()
    }

    /**
     * Deletes every LevelDB record belonging to a chunk column so Minecraft
     * regenerates it on next load (BTR's "reset / delete chunk" behaviour).
     */
    fun deleteChunks(chunks: Collection<ChunkPos>): Int {
        if (chunks.isEmpty()) return 0
        val targets = HashSet(chunks)
        val toRemove = ArrayList<ByteArray>()
        db.scan(ByteArray(0)) { key, _ ->
            val decoded = ChunkKey.decode(key)
            if (decoded != null) {
                val pos = ChunkPos(decoded.x, decoded.z, decoded.dimension)
                if (pos in targets) {
                    toRemove.add(key.copyOf())
                    reader.invalidateSubChunk(decoded.x, decoded.z, decoded.dimension, decoded.subChunkY)
                }
            }
            true
        }
        for (key in toRemove) db.delete(key)
        if (toRemove.isNotEmpty()) db.sync()
        return toRemove.size
    }

    fun deleteChunk(chunkX: Int, chunkZ: Int, dimension: Int): Int =
        deleteChunks(listOf(ChunkPos(chunkX, chunkZ, dimension)))
}
