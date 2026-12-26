package com.easynbt.core.nbt

/**
 * Numeric NBT tag ids used by Minecraft Bedrock Edition.
 *
 * Bedrock writes all multi-byte numbers in little-endian order and stores its
 * numeric values as standard NBT tags (there is no varint encoding on disk).
 */
object NbtType {
    const val END = 0
    const val BYTE = 1
    const val SHORT = 2
    const val INT = 3
    const val LONG = 4
    const val FLOAT = 5
    const val DOUBLE = 6
    const val BYTE_ARRAY = 7
    const val STRING = 8
    const val LIST = 9
    const val COMPOUND = 10
    const val INT_ARRAY = 11
    const val LONG_ARRAY = 12

    fun name(typeId: Int): String = when (typeId) {
        END -> "End"
        BYTE -> "Byte"
        SHORT -> "Short"
        INT -> "Int"
        LONG -> "Long"
        FLOAT -> "Float"
        DOUBLE -> "Double"
        BYTE_ARRAY -> "Byte[]"
        STRING -> "String"
        LIST -> "List"
        COMPOUND -> "Compound"
        INT_ARRAY -> "Int[]"
        LONG_ARRAY -> "Long[]"
        else -> "Unknown($typeId)"
    }

    fun isValid(typeId: Int): Boolean = typeId in BYTE..LONG_ARRAY
}

/**
 * Base class of all NBT values. Values are mutable on purpose: the editor
 * changes them in place inside a parsed player compound, then serialises the
 * compound again.
 */
sealed class NbtTag(val typeId: Int) {
    /** Deep copy, used for "discard changes" and for preset snapshots. */
    abstract fun deepCopy(): NbtTag
}

object NbtEnd : NbtTag(NbtType.END) {
    override fun deepCopy(): NbtTag = this
    override fun toString(): String = "End"
}

class NbtByte(var value: Byte) : NbtTag(NbtType.BYTE) {
    override fun deepCopy(): NbtTag = NbtByte(value)
    override fun toString(): String = "${value}b"
}

class NbtShort(var value: Short) : NbtTag(NbtType.SHORT) {
    override fun deepCopy(): NbtTag = NbtShort(value)
    override fun toString(): String = "${value}s"
}

class NbtInt(var value: Int) : NbtTag(NbtType.INT) {
    override fun deepCopy(): NbtTag = NbtInt(value)
    override fun toString(): String = value.toString()
}

class NbtLong(var value: Long) : NbtTag(NbtType.LONG) {
    override fun deepCopy(): NbtTag = NbtLong(value)
    override fun toString(): String = "${value}L"
}

class NbtFloat(var value: Float) : NbtTag(NbtType.FLOAT) {
    override fun deepCopy(): NbtTag = NbtFloat(value)
    override fun toString(): String = "${value}f"
}

class NbtDouble(var value: Double) : NbtTag(NbtType.DOUBLE) {
    override fun deepCopy(): NbtTag = NbtDouble(value)
    override fun toString(): String = "${value}d"
}

class NbtByteArray(var value: ByteArray) : NbtTag(NbtType.BYTE_ARRAY) {
    override fun deepCopy(): NbtTag = NbtByteArray(value.copyOf())
    override fun toString(): String = "[B; size=${value.size}]"
}

class NbtString(var value: String) : NbtTag(NbtType.STRING) {
    override fun deepCopy(): NbtTag = NbtString(value)
    override fun toString(): String = value
}

class NbtIntArray(var value: IntArray) : NbtTag(NbtType.INT_ARRAY) {
    override fun deepCopy(): NbtTag = NbtIntArray(value.copyOf())
    override fun toString(): String = "[I; size=${value.size}]"
}

class NbtLongArray(var value: LongArray) : NbtTag(NbtType.LONG_ARRAY) {
    override fun deepCopy(): NbtTag = NbtLongArray(value.copyOf())
    override fun toString(): String = "[L; size=${value.size}]"
}

/**
 * A homogeneous list. In Bedrock files an empty list stores element type
 * [NbtType.END]; the first added element promotes the list to that element's
 * type. If a list contains mixed tags (only possible through manual editing),
 * [elementType] reports the first element's type and writing fails loudly
 * instead of silently corrupting the save.
 */
class NbtList(
    var elementType: Int,
    val items: MutableList<NbtTag> = ArrayList()
) : NbtTag(NbtType.LIST) {

    override fun deepCopy(): NbtTag = NbtList(elementType, items.mapTo(ArrayList()) { it.deepCopy() })

    fun add(tag: NbtTag) {
        if (elementType == NbtType.END && items.isEmpty()) elementType = tag.typeId
        if (tag.typeId != elementType) {
            throw NbtFormatException("Cannot add ${NbtType.name(tag.typeId)} to a list of ${NbtType.name(elementType)}")
        }
        items.add(tag)
    }

    fun addCompound(name: String? = null): NbtCompound {
        val c = NbtCompound()
        add(c)
        return c
    }

    fun removeAt(index: Int): NbtTag = items.removeAt(index)
    val size: Int get() = items.size
    operator fun get(index: Int): NbtTag = items[index]
}

class NbtCompound(
    val entries: LinkedHashMap<String, NbtTag> = LinkedHashMap()
) : NbtTag(NbtType.COMPOUND) {

    override fun deepCopy(): NbtTag {
        val copy = NbtCompound()
        for ((k, v) in entries) copy.entries[k] = v.deepCopy()
        return copy
    }

    val size: Int get() = entries.size
    fun isEmpty(): Boolean = entries.isEmpty()
    fun contains(key: String): Boolean = entries.containsKey(key)
    operator fun get(key: String): NbtTag? = entries[key]
    operator fun set(key: String, tag: NbtTag) {
        entries[key] = tag
    }

    fun remove(key: String): NbtTag? = entries.remove(key)
    fun clear() = entries.clear()
    fun keys(): Set<String> = entries.keys

    fun getCompound(key: String): NbtCompound? = entries[key] as? NbtCompound
    fun getList(key: String): NbtList? = entries[key] as? NbtList
    fun getString(key: String): String? = (entries[key] as? NbtString)?.value
    fun getNumber(key: String): Number? = entries[key]?.asNumber()

    fun putByte(key: String, value: Int) { entries[key] = NbtByte(value.toByte()) }
    fun putShort(key: String, value: Int) { entries[key] = NbtShort(value.toShort()) }
    fun putInt(key: String, value: Int) { entries[key] = NbtInt(value) }
    fun putLong(key: String, value: Long) { entries[key] = NbtLong(value) }
    fun putFloat(key: String, value: Float) { entries[key] = NbtFloat(value) }
    fun putDouble(key: String, value: Double) { entries[key] = NbtDouble(value) }
    fun putString(key: String, value: String) { entries[key] = NbtString(value) }

    /**
     * Writes a numeric value using the same tag type the key already had, so a
     * `Count` stored as Byte stays a Byte and the game never sees a type it did
     * not write itself. Falls back to [defaultType] when the key is new.
     */
    fun putNumberPreservingType(key: String, value: Number, defaultType: Int): Boolean {
        val existing = entries[key]
        val type = existing?.typeId ?: defaultType
        val ok = when (type) {
            NbtType.BYTE -> { entries[key] = NbtByte(value.toByte()); true }
            NbtType.SHORT -> { entries[key] = NbtShort(value.toShort()); true }
            NbtType.INT -> { entries[key] = NbtInt(value.toInt()); true }
            NbtType.LONG -> { entries[key] = NbtLong(value.toLong()); true }
            NbtType.FLOAT -> { entries[key] = NbtFloat(value.toFloat()); true }
            NbtType.DOUBLE -> { entries[key] = NbtDouble(value.toDouble()); true }
            else -> false
        }
        return ok
    }
}

/** Thrown for malformed or unsupported NBT input. */
class NbtFormatException(message: String) : RuntimeException(message)

// ---- Numeric helpers -------------------------------------------------------

fun NbtTag.asNumber(): Number? = when (this) {
    is NbtByte -> value
    is NbtShort -> value
    is NbtInt -> value
    is NbtLong -> value
    is NbtFloat -> value
    is NbtDouble -> value
    else -> null
}

fun NbtTag.asIntOrNull(): Int? = when (this) {
    is NbtByte -> value.toInt()
    is NbtShort -> value.toInt()
    is NbtInt -> value
    is NbtLong -> value.toInt()
    is NbtFloat -> value.toInt()
    is NbtDouble -> value.toInt()
    else -> null
}

fun NbtTag.asLongOrNull(): Long? = when (this) {
    is NbtByte -> value.toLong()
    is NbtShort -> value.toLong()
    is NbtInt -> value.toLong()
    is NbtLong -> value
    is NbtFloat -> value.toLong()
    is NbtDouble -> value.toLong()
    else -> null
}

fun NbtTag.asDoubleOrNull(): Double? = when (this) {
    is NbtByte -> value.toDouble()
    is NbtShort -> value.toDouble()
    is NbtInt -> value.toDouble()
    is NbtLong -> value.toDouble()
    is NbtFloat -> value.toDouble()
    is NbtDouble -> value
    else -> null
}

fun NbtTag.asBoolean(): Boolean = when (this) {
    is NbtByte -> value.toInt() != 0
    is NbtShort -> value.toInt() != 0
    is NbtInt -> value != 0
    is NbtLong -> value != 0L
    is NbtString -> value == "true" || value == "1"
    else -> false
}

// ---- Small builders --------------------------------------------------------

fun nbtCompound(block: NbtCompound.() -> Unit): NbtCompound = NbtCompound().apply(block)
