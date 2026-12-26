package com.easynbt.core.nbt

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

/**
 * Little-endian Bedrock NBT codec.
 *
 * Format notes (verified against a real 1.20-era Bedrock world database):
 *  - strings: unsigned 16-bit byte length, then UTF-8 bytes
 *  - numbers: little-endian, fixed width
 *  - list: element type byte, signed int length, payload
 *  - compound: repeated (type byte, name, payload), terminated by 0x00
 *  - the root is `TAG_Compound` with an empty name and has NO 8-byte header
 *    when stored as the `~local_player` LevelDB value.
 *
 * A few files (notably `level.dat`) prefix the NBT payload with an 8-byte
 * header (storage version + payload length). [readLevelDat] / [writeLevelDat]
 * handle that variant explicitly.
 */
object BedrockNbtCodec {

    private const val MAX_DEPTH = 512

    data class Root(val name: String, val tag: NbtTag)

    // ------------------------------------------------------------------ read

    /** Reads a bare Bedrock NBT document. The root tag may be any non-End tag. */
    fun read(bytes: ByteArray, offset: Int = 0): Root {
        val reader = Reader(bytes, offset)
        val type = reader.readU8()
        if (type == NbtType.END) throw NbtFormatException("Empty NBT root")
        val name = reader.readString()
        val tag = reader.readPayload(type, 0)
        return Root(name, tag)
    }

    /** Reads a document whose root must be a compound (e.g. `~local_player`). */
    fun readCompound(bytes: ByteArray, offset: Int = 0): NbtCompound {
        val root = read(bytes, offset)
        return root.tag as? NbtCompound
            ?: throw NbtFormatException("Expected compound root, got ${NbtType.name(root.tag.typeId)}")
    }

    /**
     * Reads a single named NBT tag starting at [offset] and returns both the
     * tag and the number of bytes consumed. Used by chunk/sub-chunk readers
     * where an NBT palette is embedded inside a larger binary blob and the
     * caller must know where the next record begins.
     */
    fun readTagWithSize(bytes: ByteArray, offset: Int): Pair<NbtTag, Int> {
        val reader = Reader(bytes, offset)
        val type = reader.readU8()
        if (type == NbtType.END) throw NbtFormatException("Empty NBT root at offset $offset")
        reader.readString() // root name is ignored here
        val tag = reader.readPayload(type, 0)
        return tag to reader.position
    }

    /**
     * Reads `level.dat`: 4-byte storage version, 4-byte payload length, then
     * NBT. Some very old or hand-made files omit the header; if the first byte
     * already looks like `TAG_Compound` we accept those too.
     */
    fun readLevelDat(bytes: ByteArray): NbtCompound {
        if (bytes.isEmpty()) throw NbtFormatException("Empty level.dat")
        return readCompound(bytes, if (hasLevelDatHeader(bytes)) 8 else 0)
    }

    /**
     * Detects the 8-byte `level.dat` header `[storageVersion:4 LE][payloadLength:4 LE]`.
     * `StorageVersion` can be 10, which collides with `TAG_Compound`, so we also
     * require a plausible version and an exact payload-length match, followed by
     * the compound root tag at offset 8.
     */
    fun hasLevelDatHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 9) return false
        val version = readIntLE(bytes, 0)
        val declared = readIntLE(bytes, 4)
        return version in 1..64 && declared > 0 &&
            declared == bytes.size - 8 && bytes[8].toInt() == NbtType.COMPOUND
    }

    private fun readIntLE(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)

    // ----------------------------------------------------------------- write

    /** Serialises a bare Bedrock NBT document (no 8-byte header). */
    fun write(tag: NbtTag, rootName: String = ""): ByteArray {
        val out = ByteArrayOutputStream(4096)
        val writer = Writer(out)
        writer.writeU8(tag.typeId)
        writer.writeString(rootName)
        writer.writePayload(tag, 0)
        return out.toByteArray()
    }

    fun writeCompound(compound: NbtCompound, rootName: String = ""): ByteArray = write(compound, rootName)

    /** Serialises `level.dat` including its 8-byte header. */
    fun writeLevelDat(compound: NbtCompound, storageVersion: Int = 8): ByteArray {
        val payload = write(compound, "")
        val out = ByteArray(payload.size + 8)
        writeIntLE(out, 0, storageVersion)
        writeIntLE(out, 4, payload.size)
        System.arraycopy(payload, 0, out, 8, payload.size)
        return out
    }

    // ---------------------------------------------------------------- reader

    private class Reader(private val bytes: ByteArray, private val start: Int) {
        private var pos = start

        /** Current read position (number of bytes consumed from [start]). */
        val position: Int get() = pos - start

        private fun need(n: Int) {
            if (n < 0 || pos + n > bytes.size) {
                throw NbtFormatException("Unexpected end of NBT data at offset $pos (need $n bytes)")
            }
        }

        fun readU8(): Int {
            need(1)
            return bytes[pos++].toInt() and 0xFF
        }

        private fun readS8(): Byte {
            need(1)
            return bytes[pos++]
        }

        private fun readU16LE(): Int {
            need(2)
            val v = (bytes[pos].toInt() and 0xFF) or ((bytes[pos + 1].toInt() and 0xFF) shl 8)
            pos += 2
            return v
        }

        private fun readS16LE(): Short {
            need(2)
            val v = (bytes[pos].toInt() and 0xFF) or (bytes[pos + 1].toInt() shl 8)
            pos += 2
            return v.toShort()
        }

        private fun readS32LE(): Int {
            need(4)
            val v = (bytes[pos].toInt() and 0xFF) or
                ((bytes[pos + 1].toInt() and 0xFF) shl 8) or
                ((bytes[pos + 2].toInt() and 0xFF) shl 16) or
                ((bytes[pos + 3].toInt() and 0xFF) shl 24)
            pos += 4
            return v
        }

        private fun readS64LE(): Long {
            need(8)
            var v = 0L
            for (i in 0 until 8) {
                v = v or ((bytes[pos + i].toLong() and 0xFF) shl (8 * i))
            }
            pos += 8
            return v
        }

        fun readString(): String {
            val len = readU16LE()
            need(len)
            val s = String(bytes, pos, len, StandardCharsets.UTF_8)
            pos += len
            return s
        }

        fun readPayload(type: Int, depth: Int): NbtTag {
            if (depth > MAX_DEPTH) throw NbtFormatException("NBT nesting is too deep (limit $MAX_DEPTH)")
            return when (type) {
                NbtType.BYTE -> NbtByte(readS8())
                NbtType.SHORT -> NbtShort(readS16LE())
                NbtType.INT -> NbtInt(readS32LE())
                NbtType.LONG -> NbtLong(readS64LE())
                NbtType.FLOAT -> NbtFloat(Float.fromBits(readS32LE()))
                NbtType.DOUBLE -> NbtDouble(Double.fromBits(readS64LE()))
                NbtType.BYTE_ARRAY -> {
                    val n = readS32LE()
                    if (n < 0) throw NbtFormatException("Negative byte-array length $n")
                    need(n)
                    val arr = bytes.copyOfRange(pos, pos + n)
                    pos += n
                    NbtByteArray(arr)
                }
                NbtType.STRING -> NbtString(readString())
                NbtType.LIST -> {
                    val elementType = readU8()
                    val n = readS32LE()
                    if (n < 0) throw NbtFormatException("Negative list length $n")
                    if (elementType == NbtType.END && n > 0) {
                        throw NbtFormatException("List with $n elements but End element type")
                    }
                    // Guard against absurd allocations from corrupt files: each
                    // element needs at least one byte on disk.
                    if (n > bytes.size - pos + 8) {
                        throw NbtFormatException("List length $n exceeds remaining NBT data")
                    }
                    val items = ArrayList<NbtTag>(n.coerceAtMost(4096))
                    repeat(n) { items.add(readPayload(elementType, depth + 1)) }
                    NbtList(elementType, items)
                }
                NbtType.COMPOUND -> {
                    val c = NbtCompound()
                    while (true) {
                        val next = readU8()
                        if (next == NbtType.END) break
                        if (!NbtType.isValid(next)) throw NbtFormatException("Unknown tag type $next at offset $pos")
                        val name = readString()
                        c.entries[name] = readPayload(next, depth + 1)
                    }
                    c
                }
                NbtType.INT_ARRAY -> {
                    val n = readS32LE()
                    if (n < 0) throw NbtFormatException("Negative int-array length $n")
                    if (n.toLong() * 4 > (bytes.size - pos)) throw NbtFormatException("Int array overruns data")
                    val arr = IntArray(n) { readS32LE() }
                    NbtIntArray(arr)
                }
                NbtType.LONG_ARRAY -> {
                    val n = readS32LE()
                    if (n < 0) throw NbtFormatException("Negative long-array length $n")
                    if (n.toLong() * 8 > (bytes.size - pos)) throw NbtFormatException("Long array overruns data")
                    val arr = LongArray(n) { readS64LE() }
                    NbtLongArray(arr)
                }
                else -> throw NbtFormatException("Unknown tag type $type")
            }
        }
    }

    // ---------------------------------------------------------------- writer

    private class Writer(private val out: ByteArrayOutputStream) {

        fun writeU8(v: Int) {
            out.write(v and 0xFF)
        }

        fun writeString(s: String) {
            val encoded = s.toByteArray(StandardCharsets.UTF_8)
            if (encoded.size > 0xFFFF) throw NbtFormatException("String is too long for NBT (${encoded.size} bytes)")
            writeU16LE(encoded.size)
            out.write(encoded)
        }

        private fun writeU16LE(v: Int) {
            out.write(v and 0xFF)
            out.write((v ushr 8) and 0xFF)
        }

        private fun writeS16LE(v: Int) {
            out.write(v and 0xFF)
            out.write((v ushr 8) and 0xFF)
        }

        private fun writeS32LE(v: Int) {
            out.write(v and 0xFF)
            out.write((v ushr 8) and 0xFF)
            out.write((v ushr 16) and 0xFF)
            out.write((v ushr 24) and 0xFF)
        }

        private fun writeS64LE(v: Long) {
            for (i in 0 until 8) out.write(((v ushr (8 * i)) and 0xFF).toInt())
        }

        fun writePayload(tag: NbtTag, depth: Int) {
            if (depth > MAX_DEPTH) throw NbtFormatException("NBT nesting is too deep (limit $MAX_DEPTH)")
            when (tag) {
                is NbtByte -> writeU8(tag.value.toInt())
                is NbtShort -> writeS16LE(tag.value.toInt())
                is NbtInt -> writeS32LE(tag.value)
                is NbtLong -> writeS64LE(tag.value)
                is NbtFloat -> writeS32LE(tag.value.toRawBits())
                is NbtDouble -> writeS64LE(tag.value.toRawBits())
                is NbtByteArray -> {
                    writeS32LE(tag.value.size)
                    out.write(tag.value)
                }
                is NbtString -> writeString(tag.value)
                is NbtList -> {
                    if (tag.items.isNotEmpty() && tag.items[0].typeId != tag.elementType) {
                        throw NbtFormatException("List element type ${tag.elementType} does not match its first item")
                    }
                    val elementType = if (tag.items.isEmpty()) tag.elementType else tag.items[0].typeId
                    writeU8(elementType)
                    writeS32LE(tag.items.size)
                    for (item in tag.items) {
                        if (item.typeId != elementType) {
                            throw NbtFormatException("Mixed types in NBT list (${NbtType.name(elementType)} vs ${NbtType.name(item.typeId)})")
                        }
                        writePayload(item, depth + 1)
                    }
                }
                is NbtCompound -> {
                    for ((name, value) in tag.entries) {
                        if (value is NbtEnd) continue
                        writeU8(value.typeId)
                        writeString(name)
                        writePayload(value, depth + 1)
                    }
                    writeU8(NbtType.END)
                }
                is NbtIntArray -> {
                    writeS32LE(tag.value.size)
                    for (v in tag.value) writeS32LE(v)
                }
                is NbtLongArray -> {
                    writeS32LE(tag.value.size)
                    for (v in tag.value) writeS64LE(v)
                }
                NbtEnd -> throw NbtFormatException("Cannot write an End tag as a value")
            }
        }
    }

    private fun writeIntLE(target: ByteArray, offset: Int, value: Int) {
        target[offset] = (value and 0xFF).toByte()
        target[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        target[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        target[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }
}
