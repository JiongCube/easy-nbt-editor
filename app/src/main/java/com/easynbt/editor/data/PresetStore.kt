package com.easynbt.editor.data

import android.content.Context
import com.easynbt.core.preset.ItemPreset
import com.easynbt.core.preset.PresetFile
import com.easynbt.core.preset.PresetsCodec
import java.io.File

/** Built-in presets plus user-defined presets persisted as JSON. */
class PresetStore(context: Context, private val builtIn: List<ItemPreset>) {
    private val userFile = File(context.filesDir, "user_presets.json")

    private var userPresets: List<ItemPreset> = loadUser()

    fun all(): List<ItemPreset> = builtIn + userPresets
    fun userOnly(): List<ItemPreset> = userPresets
    fun find(id: String): ItemPreset? = all().firstOrNull { it.id == id }

    fun upsert(preset: ItemPreset): ItemPreset {
        val normalized = preset.copy(userDefined = true)
        val lockedIds = builtIn.map { it.id }.toSet()
        val safeId = if (normalized.id in lockedIds) "${normalized.id}_custom" else normalized.id
        val candidate = normalized.copy(id = safeId)
        userPresets = userPresets.filterNot { it.id == safeId } + candidate
        persist()
        return candidate
    }

    fun delete(id: String) {
        userPresets = userPresets.filterNot { it.id == id }
        persist()
    }

    fun exportUserJson(): String = PresetsCodec.encodeFile(PresetFile(1, userPresets))

    /** Imports a PresetFile or a bare JSON array; returns number of presets added. */
    fun importJson(text: String): Int {
        val trimmed = text.trim()
        val imported = if (trimmed.startsWith("[")) {
            PresetsCodec.decodeList(trimmed)
        } else {
            PresetsCodec.decodeFile(trimmed).presets
        }
        if (imported.isEmpty()) return 0
        val existing = all().map { it.id }.toSet()
        val additions = imported.map { preset ->
            var id = preset.id.ifBlank { "custom_${System.currentTimeMillis()}" }
            var suffix = 2
            while (id in existing) {
                id = "${preset.id}_$suffix"
                suffix++
            }
            preset.copy(id = id, userDefined = true)
        }
        userPresets = userPresets + additions
        persist()
        return additions.size
    }

    fun resetUserPresets() {
        userPresets = emptyList()
        persist()
    }

    private fun loadUser(): List<ItemPreset> = runCatching {
        if (!userFile.isFile) return@runCatching emptyList()
        PresetsCodec.decodeFile(userFile.readText(Charsets.UTF_8)).presets.map { it.copy(userDefined = true) }
    }.getOrDefault(emptyList())

    private fun persist() {
        userFile.writeText(PresetsCodec.encodeFile(PresetFile(1, userPresets)), Charsets.UTF_8)
    }
}
