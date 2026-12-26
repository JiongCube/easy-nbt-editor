package com.easynbt.core.world

import com.easynbt.core.nbt.BedrockNbtCodec
import com.easynbt.core.nbt.NbtCompound
import com.easynbt.core.nbt.NbtInt
import com.easynbt.core.nbt.NbtIntArray
import com.easynbt.core.nbt.NbtList
import com.easynbt.core.nbt.NbtTag
import com.easynbt.core.nbt.NbtType
import com.easynbt.core.nbt.asIntOrNull

/**
 * A decoded Bedrock structure template in the `.mcstructure` (structure NBT)
 * format. The linear block index follows Bedrock's X-Y-Z flattening order:
 * `index = x * (sizeY * sizeZ) + y * sizeZ + z` (z fastest, x slowest), as
 * documented on the Minecraft Wiki for structure files.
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
    val origin: Triple<Int, Int, Int>? = null
) {
    val blockCount: Int get() = sizeX * sizeY * sizeZ

    fun index(x: Int, y: Int, z: Int): Int = x * (sizeY * sizeZ) + y * sizeZ + z
}

/**
 * Captures, encodes, parses and decodes Bedrock `.mcstructure` NBT. The format
 * is version 1 (widest compatibility); version 2 input (int arrays) is also
 * accepted when parsing.
 */
object StructureCodec {

    /** Captures every block in [box] from the world into a structure template. */
    fun capture(reader: ChunkReader, box: BlockBox): Structure {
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
        return Structure(sx, sy, sz, names, primary, Triple(box.minX, box.minY, box.minZ))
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
        structure["entities"] = NbtList(NbtType.COMPOUND)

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

        return Structure(sx, sy, sz, paletteNames, primary, origin)
    }

    /** Parses bare `.mcstructure` NBT bytes. */
    fun decode(bytes: ByteArray): Structure = parse(BedrockNbtCodec.readCompound(bytes))

    private fun readIndices(tag: NbtTag?): IntArray? = when (tag) {
        is NbtList -> IntArray(tag.items.size) { i -> tag.items[i].asIntOrNull() ?: -1 }
        is NbtIntArray -> tag.value
        else -> null
    }
}
