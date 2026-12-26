package com.easynbt.core.world

import com.easynbt.core.nbt.BedrockNbtCodec
import com.easynbt.core.nbt.NbtCompound
import com.easynbt.core.nbt.NbtInt
import com.easynbt.core.nbt.NbtShort
import com.easynbt.core.nbt.NbtString
import java.io.ByteArrayOutputStream

/**
 * One decoded Bedrock sub-chunk (16x16x16 blocks) in the modern palette format
 * (storage version 8 or 9). Mutable: supports block replacement and re-encoding
 * so the chunk editor can write changes back to LevelDB.
 */
class SubChunk internal constructor(
    val subChunkY: Int,
    private val layers: Array<BlockLayer?>,
    val isError: Boolean,
    val storageVersion: Int = 9
) {

    class BlockLayer(
        var bitsPerBlock: Int,
        val palette: MutableList<PaletteEntry>,
        var words: IntArray
    ) {
        private fun blocksPerWord() = if (bitsPerBlock > 0) 32 / bitsPerBlock else 0
        private fun mask() = if (bitsPerBlock in 1..16) (1 shl bitsPerBlock) - 1 else 0

        fun paletteIndex(x: Int, y: Int, z: Int): Int {
            val b = blocksPerWord()
            if (b == 0) return 0
            val offset = ((x shl 4) or z shl 4) or y
            val wordIndex = offset / b
            val bitOffset = (offset % b) * bitsPerBlock
            val word = words.getOrElse(wordIndex) { 0 }
            return (word ushr bitOffset) and mask()
        }

        fun setPaletteIndex(x: Int, y: Int, z: Int, index: Int) {
            val b = blocksPerWord()
            if (b == 0) return
            val offset = ((x shl 4) or z shl 4) or y
            val wordIndex = offset / b
            val bitOffset = (offset % b) * bitsPerBlock
            if (wordIndex >= words.size) return
            val m = mask()
            words[wordIndex] = (words[wordIndex] and (m shl bitOffset).inv()) or ((index and m) shl bitOffset)
        }
    }

    data class PaletteEntry(
        val name: String,
        val states: NbtCompound?,
        val legacyVal: Short?
    ) {
        companion object {
            const val AIR_NAME = "minecraft:air"
        }
    }

    fun blockName(x: Int, y: Int, z: Int, layer: Int = 0): String {
        val l = layers.getOrNull(layer)
        if (l == null || l.bitsPerBlock == 0) return PaletteEntry.AIR_NAME
        val idx = l.paletteIndex(x, y, z)
        return l.palette.getOrNull(idx)?.name ?: PaletteEntry.AIR_NAME
    }

    /** Replaces the block at local [x],[y],[z] in [layer], extending the palette if needed. */
    fun setBlock(x: Int, y: Int, z: Int, layer: Int, blockName: String): Boolean {
        val l = layers.getOrNull(layer) ?: return false
        val name = if (blockName.startsWith("minecraft:")) blockName else "minecraft:$blockName"
        var index = l.palette.indexOfFirst { it.name == name }
        if (index < 0) {
            if (l.bitsPerBlock == 0) {
                l.bitsPerBlock = 1
                l.words = IntArray(128)
            }
            val maxEntries = 1 shl l.bitsPerBlock
            if (l.palette.size >= maxEntries) {
                // Grow the code length and rebuild the index array.
                val newBits = l.bitsPerBlock + 1
                if (newBits > 16) return false
                val newBlocksPerWord = 32 / newBits
                val newWordCount = 4095 / newBlocksPerWord + 1
                val newWords = IntArray(newWordCount)
                val oldPalette = l.palette.toList()
                val oldBits = l.bitsPerBlock
                val oldWords = l.words
                val oldBlocksPerWord = 32 / oldBits
                val oldMask = (1 shl oldBits) - 1
                for (i in 0 until 4096) {
                    // Linear index matches offset = ((x << 4) | z) << 4 | y.
                    val wordIndex = i / oldBlocksPerWord
                    val bitOffset = (i % oldBlocksPerWord) * oldBits
                    val oldIdx = if (wordIndex < oldWords.size)
                        (oldWords[wordIndex] ushr bitOffset) and oldMask
                    else 0
                    val safeIdx = oldIdx.coerceAtMost(oldPalette.lastIndex).coerceAtLeast(0)
                    val off = i / newBlocksPerWord
                    val bit = (i % newBlocksPerWord) * newBits
                    newWords[off] = newWords[off] or ((safeIdx and ((1 shl newBits) - 1)) shl bit)
                }
                l.bitsPerBlock = newBits
                l.words = newWords
            }
            index = l.palette.size
            l.palette.add(PaletteEntry(name, NbtCompound(), null))
        }
        l.setPaletteIndex(x, y, z, index)
        return true
    }

    /** Serialises the sub-chunk back into the on-disk format (version preserved). */
    fun toBytes(storageVersion: Int = this.storageVersion): ByteArray {
        val out = ByteArrayOutputStream(2048)
        val layerCount = layers.count { it != null }.coerceAtLeast(1)
        out.write(storageVersion)
        out.write(layerCount)
        if (storageVersion == 9) out.write(subChunkY)
        for (layer in 0 until layerCount) {
            val l = layers[layer]
            if (l == null) {
                out.write(0) // empty layer
                continue
            }
            out.write(l.bitsPerBlock shl 1)
            for (word in l.words) {
                out.write(word and 0xFF)
                out.write((word ushr 8) and 0xFF)
                out.write((word ushr 16) and 0xFF)
                out.write((word ushr 24) and 0xFF)
            }
            val paletteBytes = encodePalette(l.palette)
            writeIntLE(out, l.palette.size)
            out.write(paletteBytes)
        }
        return out.toByteArray()
    }

    private fun encodePalette(palette: List<PaletteEntry>): ByteArray {
        val out = ByteArrayOutputStream()
        for (entry in palette) {
            val c = NbtCompound()
            c.putString("name", entry.name)
            entry.legacyVal?.let { c.putShort("val", it.toInt()) }
            entry.states?.let { c["states"] = it }
            out.write(BedrockNbtCodec.write(c, ""))
        }
        return out.toByteArray()
    }

    private fun writeIntLE(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 24) and 0xFF)
    }

    companion object {
        private const val BLOCKS_PER_SUBCHUNK = 4096

        /** Creates a blank, all-air sub-chunk suitable for writing new blocks into. */
        fun empty(subChunkY: Int): SubChunk {
            val layer0 = BlockLayer(1, mutableListOf(PaletteEntry(PaletteEntry.AIR_NAME, NbtCompound(), null)), IntArray(128))
            val layer1 = BlockLayer(0, mutableListOf(), IntArray(0))
            return SubChunk(subChunkY, arrayOf(layer0, layer1), false, 9)
        }

        fun parse(bytes: ByteArray, subChunkYFromKey: Int): SubChunk {
            if (bytes.isEmpty()) return SubChunk(subChunkYFromKey, arrayOfNulls(2), true, 9)
            var pos = 0
            val version = bytes[pos++].toInt() and 0xFF
            val layerCount = bytes[pos++].toInt() and 0xFF
            var subChunkY = subChunkYFromKey
            if (version == 9) {
                if (pos >= bytes.size) return SubChunk(subChunkY, arrayOfNulls(2), true, version)
                subChunkY = bytes[pos++].toInt()
            }
            if (version != 1 && version != 8 && version != 9) {
                return SubChunk(subChunkY, arrayOfNulls(2), true, version)
            }
            val layers = arrayOfNulls<BlockLayer>(2)
            val actual = if (version == 1) 1 else layerCount.coerceAtLeast(1).coerceAtMost(2)
            for (layer in 0 until actual) {
                if (pos >= bytes.size) break
                val blockCodeByte = bytes[pos++].toInt() and 0xFF
                val bitsPerBlock = blockCodeByte shr 1
                if (bitsPerBlock == 0) {
                    layers[layer] = BlockLayer(0, mutableListOf(), IntArray(0))
                    continue
                }
                if (bitsPerBlock > 16) return SubChunk(subChunkY, arrayOfNulls(2), true, version)
                val blocksPerWord = 32 / bitsPerBlock
                val wordCount = (BLOCKS_PER_SUBCHUNK - 1) / blocksPerWord + 1
                val byteCount = wordCount * 4
                if (pos + byteCount > bytes.size) return SubChunk(subChunkY, arrayOfNulls(2), true, version)
                val words = IntArray(wordCount)
                for (i in 0 until wordCount) words[i] = ChunkKey.readIntLE(bytes, pos + i * 4)
                pos += byteCount

                if (pos + 4 > bytes.size) return SubChunk(subChunkY, arrayOfNulls(2), true, version)
                val paletteSize = ChunkKey.readIntLE(bytes, pos)
                pos += 4
                if (paletteSize < 0 || paletteSize > 4096) return SubChunk(subChunkY, arrayOfNulls(2), true, version)

                val palette = ArrayList<PaletteEntry>(paletteSize)
                for (i in 0 until paletteSize) {
                    val (tag, consumed) = BedrockNbtCodec.readTagWithSize(bytes, pos)
                    pos += consumed
                    val c = tag as? NbtCompound
                    palette.add(
                        PaletteEntry(
                            name = c?.getString("name") ?: PaletteEntry.AIR_NAME,
                            states = c?.getCompound("states"),
                            legacyVal = (c?.get("val") as? NbtShort)?.value
                        )
                    )
                }
                layers[layer] = BlockLayer(bitsPerBlock, palette, words)
            }
            return SubChunk(subChunkY, layers, false, version)
        }
    }
}
