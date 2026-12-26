package com.easynbt.core.preset

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class EnchantEntry(val id: Int, val level: Int = 1)

/**
 * A one-tap item preset.
 *
 * `category`: `combo` (enchantments + properties), `enchant` (enchantments
 * only) or `property` (flags only).
 *
 * - [fillAllCompatible] adds every enchantment that applies to the target
 *   item, at each enchantment's vanilla max level, or at [fixedLevel] when set.
 * - [entries] adds/updates specific enchantments (id from [com.easynbt.core.item.Enchantments]).
 * - [fixedLevel] overrides every level, e.g. `32767` for the classic 32k gear.
 * - Nullable flags mean "leave unchanged"; non-null values are applied.
 */
@Serializable
data class ItemPreset(
    val id: String,
    val nameZh: String,
    val nameEn: String,
    val descZh: String = "",
    val descEn: String = "",
    val category: String = "enchant",
    val entries: List<EnchantEntry> = emptyList(),
    val fillAllCompatible: Boolean = false,
    val fixedLevel: Int? = null,
    val unbreakable: Boolean? = null,
    val keepOnDeath: Boolean? = null,
    val itemLock: Int? = null,
    val userDefined: Boolean = false
)

@Serializable
data class PresetFile(val version: Int = 1, val presets: List<ItemPreset> = emptyList())

/** Result of applying a preset, used to inform the user what was skipped/clamped. */
data class ApplyReport(
    val presetId: String,
    val enchantsApplied: Int,
    val skippedEnchants: List<Int>,
    val clampedEnchants: List<Int>,
    val propertiesChanged: List<String>
) {
    val hasChanges: Boolean get() = enchantsApplied > 0 || propertiesChanged.isNotEmpty()
    val skippedCount: Int get() = skippedEnchants.size
    val clampedCount: Int get() = clampedEnchants.size
}

object PresetsCodec {
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
        isLenient = false
    }

    fun decodeFile(text: String): PresetFile = json.decodeFromString(PresetFile.serializer(), text)
    fun encodeFile(file: PresetFile): String = json.encodeToString(PresetFile.serializer(), file)

    fun decodeList(text: String): List<ItemPreset> = json.decodeFromString(
        kotlinx.serialization.builtins.ListSerializer(ItemPreset.serializer()), text
    )

    fun encodeList(presets: List<ItemPreset>): String = json.encodeToString(
        kotlinx.serialization.builtins.ListSerializer(ItemPreset.serializer()), presets
    )
}
