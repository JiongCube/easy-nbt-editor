package com.easynbt.core.world

import com.easynbt.core.nbt.BedrockNbtCodec
import com.easynbt.core.nbt.NbtCompound
import com.easynbt.core.nbt.NbtDouble
import com.easynbt.core.nbt.NbtFloat
import com.easynbt.core.nbt.NbtInt
import com.easynbt.core.nbt.NbtIntArray
import com.easynbt.core.nbt.NbtList
import com.easynbt.core.nbt.NbtLong
import com.easynbt.core.nbt.NbtShort
import com.easynbt.core.nbt.NbtTag
import com.easynbt.core.nbt.NbtType
import com.easynbt.core.nbt.asDoubleOrNull
import com.easynbt.core.nbt.asIntOrNull

/**
 * A decoded Bedrock structure template.
 *
 * The linear block index follows Bedrock's X-Y-Z flattening order:
 * `index = x * (sizeY * sizeZ) + y * sizeZ + z` (z fastest, x slowest), as
 * documented on the Minecraft Wiki for structure files.
 *
 * Unlike a plain `.mcstructure` (which only stores blocks), this model also
 * carries the region's [blockEntities] (chests, command blocks, ...) and, when
 * requested, [entities] (mobs, item drops, ...). Coordinates inside those NBT
 * compounds are stored *relative to the structure origin* (`minX/minY/minZ`),
 * so a structure can be re-placed anywhere.
 */
data class Structure(
    val sizeX: Int,
    val sizeY: Int,
    val sizeZ: Int,
    /** Palette of block state names; [primary] stores indices into this list. */
    val palette: List<String>,
    /** Primary layer indices, size `sizeX * sizeY * sizeZ`; -1 means "void". */
    val primary: IntArray,
    /** World position the structure was captured from (used for entity offsets). */
    val origin: Triple<Int, Int, Int>? = null,
    /** Block entities with x/y/z relative to the structure origin. */
    val blockEntities: List<NbtCompound> = emptyList(),
    /** Entities with `Pos` relative to the structure origin. */
    val entities: List<NbtCompound> = emptyList()
) {
    val blockCount: Int get() = sizeX * sizeY * sizeZ

    fun index(x: Int, y: Int, z: Int): Int = x * (sizeY * sizeZ) + y * sizeZ + z
}

/**
 * Captures, encodes, parses and decodes Bedrock structure templates.
 *
 * The on-disk format stays compatible with Bedrock `.mcstructure` (format
 * version 1; version 2 int-array input is also accepted). Block entities are
 * stored in an extra root-level `block_entities` tag that vanilla structure
 * blocks ignore, so a file can still be loaded in-game (losing only the block
 * entity data, which vanilla never stores anyway).
 */
object StructureCodec {

    /** Captures every block in [box] into a structure template, always including block entities. */
    fun capture(reader: ChunkReader, box: BlockBox, includeEntities: Boolean = false): Structure {
        val sx = box.maxX - box.minX + 1
        val sy = box.maxY - box.minY + 1
        val sz = box.maxZ - box.minZ + 1
        val nameToIndex = LinkedHashMap<String, Int>()
        val names = ArrayList<String>()
        val primary = IntArray(sx * sy * sz)
        var i = 0
        for (x in 0 until sx) {
            for (y in 0 until sy) {
                for (z in 0 until sz) {
                    val name = reader.getBlockName(box.minX + x, box.minY + y, box.minZ + z, box.dimension)
                    val idx = nameToIndex.getOrPut(name) {
                        names.add(name)
                        names.size - 1
                    }
                    primary[i++] = idx
                }
            }
        }
        val blockEntities = captureBlockEntities(reader, box)
        val entities = if (includeEntities) captureEntities(reader, box) else emptyList()
        return Structure(sx, sy, sz, names, primary, Triple(box.minX, box.minY, box.minZ), blockEntities, entities)
    }

    /** Captures every block entity whose x/y/z falls inside [box], coordinates made relative. */
    fun captureBlockEntities(reader: ChunkReader, box: BlockBox): List<NbtCompound> {
        val out = ArrayList<NbtCompound>()
        for (cx in box.chunkXRange) {
            for (cz in box.chunkZRange) {
                for (be in reader.getBlockEntities(cx, cz, box.dimension)) {
                    val x = be.getNumber("x")?.toInt() ?: continue
                    val y = be.getNumber("y")?.toInt() ?: continue
                    val z = be.getNumber("z")?.toInt() ?: continue
                    if (x < box.minX || x > box.maxX || y < box.minY || y > box.maxY || z < box.minZ || z > box.maxZ) continue
                    val copy = be.deepCopy() as NbtCompound
                    copy.putInt("x", x - box.minX)
                    copy.putInt("y", y - box.minY)
                    copy.putInt("z", z - box.minZ)
                    out.add(copy)
                }
            }
        }
        return out
    }

    /** Captures every entity whose `Pos` falls inside [box], coordinates made relative. */
    fun captureEntities(reader: ChunkReader, box: BlockBox): List<NbtCompound> {
        val out = ArrayList<NbtCompound>()
        for (cx in box.chunkXRange) {
            for (cz in box.chunkZRange) {
                for (e in reader.getEntities(cx, cz, box.dimension)) {
                    val pos = e.getList("Pos") ?: continue
                    if (pos.items.size < 3) continue
                    val x = pos.items[0].asDoubleOrNull() ?: continue
                    val y = pos.items[1].asDoubleOrNull() ?: continue
                    val z = pos.items[2].asDoubleOrNull() ?: continue
                    if (x < box.minX || x >= box.maxX + 1.0 ||
                        y < box.minY || y >= box.maxY + 1.0 ||
                        z < box.minZ || z >= box.maxZ + 1.0
                    ) continue
                    val copy = e.deepCopy() as NbtCompound
                    copy["Pos"] = offsetPos(pos, -box.minX.toDouble(), -box.minY.toDouble(), -box.minZ.toDouble())
                    out.add(copy)
                }
            }
        }
        return out
    }

    /**
     * Returns a copy of a position list with its first three elements shifted by
     * `(dx, dy, dz)`, preserving each element's original NBT type.
     */
    fun offsetPos(pos: NbtList, dx: Double, dy: Double, dz: Double): NbtList {
        val out = NbtList(pos.elementType)
        for (i in 0 until pos.items.size) {
            val delta = when (i) { 0 -> dx; 1 -> dy; 2 -> dz; else -> 0.0 }
            val v = pos.items[i].asDoubleOrNull()
            if (v == null) { out.add(pos.items[i].deepCopy()); continue }
            val shifted = v + delta
            out.add(
                when (val orig = pos.items[i]) {
                    is NbtFloat -> NbtFloat(shifted.toFloat())
                    is NbtDouble -> NbtDouble(shifted)
                    is NbtInt -> NbtInt(shifted.toInt())
                    is NbtLong -> NbtLong(shifted.toLong())
                    is NbtShort -> NbtShort(shifted.toInt().toShort())
                    else -> NbtFloat(shifted.toFloat())
                }
            )
        }
        return out
    }

    /** Encodes a structure as Bedrock `.mcstructure` NBT (format_version 1). */
    fun encode(s: Structure): NbtCompound {
        val root = NbtCompound()
        root.putInt("format_version", 1)

        val sizeList = NbtList(NbtType.INT)
        sizeList.add(NbtInt(s.sizeX))
        sizeList.add(NbtInt(s.sizeY))
        sizeList.add(NbtInt(s.sizeZ))
        root["size"] = sizeList

        // Two layers sharing one palette: primary + an all-void secondary layer.
        val primaryList = NbtList(NbtType.INT)
        for (v in s.primary) primaryList.add(NbtInt(v))
        val secondaryList = NbtList(NbtType.INT)
        repeat(s.blockCount) { secondaryList.add(NbtInt(-1)) }
        val blockIndices = NbtList(NbtType.LIST)
        blockIndices.add(primaryList)
        blockIndices.add(secondaryList)

        val structure = NbtCompound()
        structure["block_indices"] = blockIndices
        val entityList = NbtList(NbtType.COMPOUND)
        for (e in s.entities) entityList.add(e.deepCopy())
        structure["entities"] = entityList

        val blockPalette = NbtList(NbtType.COMPOUND)
        for (name in s.palette) {
            val perm = NbtCompound()
            perm.putString("name", name)
            perm["states"] = NbtCompound()
            perm.putInt("version", 0)
            blockPalette.add(perm)
        }
        val default = NbtCompound()
        default["block_palette"] = blockPalette
        val palette = NbtCompound()
        palette["default"] = default
        structure["palette"] = palette
        root["structure"] = structure

        // Custom extension: block entities (vanilla ignores this tag).
        val beList = NbtList(NbtType.COMPOUND)
        for (be in s.blockEntities) beList.add(be.deepCopy())
        root["block_entities"] = beList

        val origin = s.origin ?: Triple(0, 0, 0)
        val originList = NbtList(NbtType.INT)
        originList.add(NbtInt(origin.first))
        originList.add(NbtInt(origin.second))
        originList.add(NbtInt(origin.third))
        root["structure_world_origin"] = originList

        return root
    }

    /** Serialises to bare Bedrock NBT bytes (what `.mcstructure` stores). */
    fun encodeBytes(s: Structure): ByteArray = BedrockNbtCodec.write(encode(s), "")

    /** Parses a `.mcstructure` NBT compound (accepts version 1 and 2). */
    fun parse(root: NbtCompound): Structure {
        val sizeList = root.getList("size")
        val sx = sizeList?.items?.getOrNull(0)?.asIntOrNull() ?: 0
        val sy = sizeList?.items?.getOrNull(1)?.asIntOrNull() ?: 0
        val sz = sizeList?.items?.getOrNull(2)?.asIntOrNull() ?: 0
        require(sx > 0 && sy > 0 && sz > 0) { "Invalid structure size ${sx}x${sy}x${sz}" }

        val structure = root.getCompound("structure") ?: throw IllegalArgumentException("Missing structure tag")
        val blockIndices = structure.getList("block_indices") ?: throw IllegalArgumentException("Missing block_indices")
        val primary = readIndices(blockIndices.items.firstOrNull()) ?: IntArray(0)

        val paletteNames = ArrayList<String>()
        val palette = structure.getCompound("palette")
            ?.getCompound("default")
            ?.getList("block_palette")
        if (palette != null) {
            for (item in palette.items) {
                val c = item as? NbtCompound ?: continue
                paletteNames.add(c.getString("name") ?: "minecraft:air")
            }
        }

        val originList = root.getList("structure_world_origin")
        val origin = originList?.let {
            Triple(
                it.items.getOrNull(0)?.asIntOrNull() ?: 0,
                it.items.getOrNull(1)?.asIntOrNull() ?: 0,
                it.items.getOrNull(2)?.asIntOrNull() ?: 0
            )
        }

        val entities = structure.getList("entities")
            ?.items?.mapNotNull { it as? NbtCompound } ?: emptyList()
        val blockEntities = root.getList("block_entities")
            ?.items?.mapNotNull { it as? NbtCompound } ?: emptyList()

        return Structure(sx, sy, sz, paletteNames, primary, origin, blockEntities, entities)
    }

    /** Parses bare `.mcstructure` NBT bytes. */
    fun decode(bytes: ByteArray): Structure = parse(BedrockNbtCodec.readCompound(bytes))

    private fun readIndices(tag: NbtTag?): IntArray? = when (tag) {
        is NbtList -> IntArray(tag.items.size) { i -> tag.items[i].asIntOrNull() ?: -1 }
        is NbtIntArray -> tag.value
        else -> null
    }
}
