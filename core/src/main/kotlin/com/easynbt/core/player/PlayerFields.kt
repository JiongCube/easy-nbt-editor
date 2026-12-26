package com.easynbt.core.player

import com.easynbt.core.nbt.NbtByte
import com.easynbt.core.nbt.NbtCompound
import com.easynbt.core.nbt.NbtDouble
import com.easynbt.core.nbt.NbtFloat
import com.easynbt.core.nbt.NbtInt
import com.easynbt.core.nbt.NbtList
import com.easynbt.core.nbt.NbtLong
import com.easynbt.core.nbt.NbtShort
import com.easynbt.core.nbt.NbtString
import com.easynbt.core.nbt.NbtTag
import com.easynbt.core.nbt.asBoolean
import com.easynbt.core.nbt.asDoubleOrNull
import com.easynbt.core.nbt.asIntOrNull
import java.util.Locale
import kotlin.math.roundToLong

enum class PlayerFieldKind { NUMBER, BOOLEAN, POSITION }

data class PlayerField(
    val key: String,
    val labelZh: String,
    val labelEn: String,
    val kind: PlayerFieldKind,
    val hintZh: String = "",
    val hintEn: String = ""
)

data class PlayerFieldView(
    val field: PlayerField,
    val present: Boolean,
    val typeName: String?,
    val valueText: String
)

/**
 * Curated "human-friendly" player fields shown on the 玩家 tab. Only fields
 * that already exist in the save are editable — we never invent a key with a
 * guessed type. Anything missing can still be added through the raw NBT tree.
 */
object PlayerFields {

    val common: List<PlayerField> = listOf(
        PlayerField("Health", "生命值", "Health", PlayerFieldKind.NUMBER, "例如 20", "e.g. 20"),
        PlayerField("PlayerLevel", "经验等级", "XP level", PlayerFieldKind.NUMBER, "0 起", "0 and up"),
        PlayerField("PlayerLevelProgress", "经验进度", "XP progress", PlayerFieldKind.NUMBER, "0.0 – 1.0", "0.0 – 1.0"),
        PlayerField("PlayerGameMode", "游戏模式", "Game mode", PlayerFieldKind.NUMBER, "0 生存 / 1 创造 / 2 冒险 / 3 旁观", "0 survival / 1 creative / 2 adventure"),
        PlayerField("Air", "氧气值", "Air supply", PlayerFieldKind.NUMBER, "300 = 满", "300 = full"),
        PlayerField("SelectedInventorySlot", "选中快捷栏", "Selected hotbar slot", PlayerFieldKind.NUMBER, "0 – 8", "0 – 8"),
        PlayerField("FallDistance", "下落距离", "Fall distance", PlayerFieldKind.NUMBER),
        PlayerField("Invulnerable", "无敌", "Invulnerable", PlayerFieldKind.BOOLEAN, "true / false"),
        PlayerField("Pos", "坐标", "Position", PlayerFieldKind.POSITION, "X Y Z，空格或逗号分隔", "X Y Z separated by spaces")
    )

    fun describe(root: NbtCompound): List<PlayerFieldView> = common.map { field ->
        val tag = root[field.key]
        when {
            tag == null -> PlayerFieldView(field, false, null, "（此存档没有该字段）")
            field.kind == PlayerFieldKind.POSITION -> {
                val list = tag as? NbtList
                val text = if (list != null) {
                    list.items.mapNotNull { it.asDoubleOrNull() }.joinToString(", ") { formatNumber(it) }
                } else listTagSummary(tag)
                PlayerFieldView(field, list != null && list.items.size >= 3, "List", text)
            }
            field.kind == PlayerFieldKind.BOOLEAN -> PlayerFieldView(
                field, tag.asIntOrNull() != null || tag is NbtString, typeName(tag), tag.asBoolean().toString()
            )
            else -> {
                val num = tag.asDoubleOrNull()
                if (num == null || tag is NbtString) {
                    PlayerFieldView(field, false, typeName(tag), "（类型不支持: ${typeName(tag)}）")
                } else {
                    PlayerFieldView(field, true, typeName(tag), formatNumber(num))
                }
            }
        }
    }

    /** Parses user text and writes it into [root], preserving the existing tag type. */
    fun set(root: NbtCompound, field: PlayerField, input: String): Result<Unit> {
        val existing = root[field.key] ?: return Result.failure(IllegalArgumentException("此存档没有字段 ${field.key}"))
        return when (field.kind) {
            PlayerFieldKind.POSITION -> setPosition(existing, input)
            PlayerFieldKind.BOOLEAN -> {
                val b = when (input.trim().lowercase(Locale.ROOT)) {
                    "true", "1", "yes", "是", "开" -> 1.0
                    "false", "0", "no", "否", "关" -> 0.0
                    else -> return Result.failure(IllegalArgumentException("请输入 true 或 false"))
                }
                writeNumeric(root, field.key, existing, b, forceInteger = true)
            }
            PlayerFieldKind.NUMBER -> {
                val value = input.trim().replace(',', '.').toDoubleOrNull()
                    ?: return Result.failure(IllegalArgumentException("请输入数字"))
                writeNumeric(root, field.key, existing, value, forceInteger = existing !is NbtFloat && existing !is NbtDouble)
            }
        }
    }

    /** Directly writes an [x],[y],[z] position into the player's `Pos` list. */
    fun setPosition(root: NbtCompound, x: Double, y: Double, z: Double): Result<Unit> {
        val existing = root["Pos"] ?: return Result.failure(IllegalArgumentException("此存档没有 Pos 字段"))
        return setPosition(existing, "$x $y $z")
    }

    private fun setPosition(existing: NbtTag, input: String): Result<Unit> {
        val list = existing as? NbtList
            ?: return Result.failure(IllegalArgumentException("坐标字段不是列表"))
        if (list.items.size < 3) return Result.failure(IllegalArgumentException("坐标列表不足 3 项"))
        val parts = input.trim().split(Regex("[\\s,]+")).filter { it.isNotEmpty() }
        if (parts.size != 3) return Result.failure(IllegalArgumentException("请填写 3 个数字：X Y Z"))
        val values = parts.map { it.toDoubleOrNull() ?: return Result.failure(IllegalArgumentException("坐标必须是数字")) }
        for (i in 0 until 3) {
            val item = list.items[i]
            val replaced = when (item) {
                is NbtFloat -> NbtFloat(values[i].toFloat())
                is NbtDouble -> NbtDouble(values[i])
                is NbtInt -> NbtInt(values[i].toInt())
                is NbtLong -> NbtLong(values[i].toLong())
                is NbtShort -> NbtShort(values[i].toInt().toShort())
                is NbtByte -> NbtByte(values[i].toInt().toByte())
                else -> return Result.failure(IllegalArgumentException("坐标列表第 ${i + 1} 项类型不支持"))
            }
            list.items[i] = replaced
        }
        return Result.success(Unit)
    }

    private fun writeNumeric(
        root: NbtCompound,
        key: String,
        existing: NbtTag,
        value: Double,
        forceInteger: Boolean
    ): Result<Unit> {
        val replacement: NbtTag = when (existing) {
            is NbtByte -> NbtByte(value.toLong().coerceIn(Byte.MIN_VALUE.toLong(), Byte.MAX_VALUE.toLong()).toByte())
            is NbtShort -> NbtShort(value.toLong().coerceIn(Short.MIN_VALUE.toLong(), Short.MAX_VALUE.toLong()).toShort())
            is NbtInt -> NbtInt(value.roundToLong().coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt())
            is NbtLong -> NbtLong(value.roundToLong())
            is NbtFloat -> {
                val f = if (forceInteger) value.roundToLong().toFloat() else value.toFloat()
                NbtFloat(f)
            }
            is NbtDouble -> NbtDouble(if (forceInteger) value.roundToLong().toDouble() else value)
            else -> return Result.failure(IllegalArgumentException("字段 $key 的类型不支持编辑"))
        }
        root[key] = replacement
        return Result.success(Unit)
    }

    private fun formatNumber(value: Double): String =
        if (value == Math.rint(value) && !value.isInfinite()) value.toLong().toString()
        else String.format(Locale.ROOT, "%.4f", value).trimEnd('0').trimEnd('.')

    private fun typeName(tag: NbtTag): String = tag.javaClass.simpleName.removePrefix("Nbt")

    private fun listTagSummary(tag: NbtTag): String = tag.toString()
}
