package com.easynbt.core.nbt

/**
 * Compact SNBT-like formatter for display and copy/paste. It is deliberately
 * readable rather than strict SNBT (valid SNBT can be parsed by Java tools).
 */
object Snbt {

    fun format(tag: NbtTag, maxStringLength: Int = 512): String {
        val sb = StringBuilder()
        append(sb, tag, maxStringLength)
        return sb.toString()
    }

    /** One-line preview for list rows. */
    fun preview(tag: NbtTag, maxLength: Int = 96): String {
        val full = format(tag)
        return if (full.length <= maxLength) full else full.substring(0, maxLength - 1) + "…"
    }

    private fun append(sb: StringBuilder, tag: NbtTag, maxStringLength: Int) {
        when (tag) {
            NbtEnd -> sb.append("End")
            is NbtByte -> sb.append(tag.value).append('b')
            is NbtShort -> sb.append(tag.value).append('s')
            is NbtInt -> sb.append(tag.value)
            is NbtLong -> sb.append(tag.value).append('L')
            is NbtFloat -> sb.append(tag.value).append('f')
            is NbtDouble -> sb.append(tag.value).append('d')
            is NbtByteArray -> {
                sb.append("[B; ")
                appendArray(sb, tag.value.map { "${it}b" }, 64)
                sb.append(']')
            }
            is NbtString -> sb.append(quote(tag.value, maxStringLength))
            is NbtIntArray -> {
                sb.append("[I; ")
                appendArray(sb, tag.value.map { it.toString() }, 64)
                sb.append(']')
            }
            is NbtLongArray -> {
                sb.append("[L; ")
                appendArray(sb, tag.value.map { "${it}L" }, 64)
                sb.append(']')
            }
            is NbtList -> {
                sb.append('[')
                val limit = 64
                tag.items.take(limit).forEachIndexed { index, item ->
                    if (index > 0) sb.append(", ")
                    append(sb, item, maxStringLength)
                }
                if (tag.items.size > limit) sb.append(", … +").append(tag.items.size - limit)
                sb.append(']')
            }
            is NbtCompound -> {
                sb.append('{')
                var first = true
                for ((key, value) in tag.entries) {
                    if (!first) sb.append(", ")
                    first = false
                    sb.append(key).append(": ")
                    append(sb, value, maxStringLength)
                }
                sb.append('}')
            }
        }
    }

    private fun appendArray(sb: StringBuilder, parts: List<String>, limit: Int) {
        parts.take(limit).forEachIndexed { index, s ->
            if (index > 0) sb.append(", ")
            sb.append(s)
        }
        if (parts.size > limit) sb.append(", … +").append(parts.size - limit)
    }

    fun quote(value: String, maxLength: Int = Int.MAX_VALUE): String {
        val clipped = if (value.length > maxLength) value.substring(0, maxLength) + "…" else value
        val escaped = clipped
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")
        return "\"$escaped\""
    }
}
