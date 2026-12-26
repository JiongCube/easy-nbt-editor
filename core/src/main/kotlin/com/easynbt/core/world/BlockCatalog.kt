package com.easynbt.core.world

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One block's display metadata (name, id, map colour, texture key). */
@Serializable
data class BlockDef(
    val name: String,
    val id: Int = -1,
    val displayName: String = "",
    val color: Int = 0xFF808080.toInt(),
    val texture: String = ""
)

@Serializable
data class BlockList(val blocks: List<BlockDef>)

/**
 * Global block palette used by map renderers: maps a block-state name (with or
 * without the `minecraft:` prefix) to a display name and a representative map
 * colour. The texture key references an entry under `textures/blocks/`.
 */
class BlockCatalog(private val byName: Map<String, BlockDef>) {

    private val known: Set<String> = byName.keys

    fun normalize(name: String): String =
        if (name.startsWith("minecraft:")) name else "minecraft:$name"

    fun find(name: String): BlockDef? = byName[normalize(name)] ?: byName[name]

    fun color(name: String): Int = find(name)?.color ?: FALLBACK_COLOR

    fun displayName(name: String, chinese: Boolean = true): String {
        val def = find(name) ?: return name.removePrefix("minecraft:")
        return if (chinese && def.displayName.isNotEmpty()) def.displayName
        else def.displayName.ifEmpty { def.name.removePrefix("minecraft:") }
    }

    fun texture(name: String): String = find(name)?.texture ?: ""

    fun contains(name: String): Boolean = normalize(name) in known

    val size: Int get() = byName.size

    companion object {
        const val FALLBACK_COLOR = 0xFF8A8A8A.toInt()
        const val AIR_NAME = "minecraft:air"
        private val json = Json { ignoreUnknownKeys = true }

        fun fromJson(text: String): BlockCatalog {
            val list = json.decodeFromString<BlockList>(text)
            val map = HashMap<String, BlockDef>(list.blocks.size * 2)
            for (b in list.blocks) {
                map[b.name] = b
                if (b.name.startsWith("minecraft:")) {
                    map[b.name.removePrefix("minecraft:")] = b
                } else {
                    map["minecraft:${b.name}"] = b
                }
            }
            return BlockCatalog(map)
        }
    }
}
