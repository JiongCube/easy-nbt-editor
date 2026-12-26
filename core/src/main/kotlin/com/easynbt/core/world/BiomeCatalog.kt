package com.easynbt.core.world

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One biome's display metadata. */
@Serializable
data class BiomeDef(
    val id: Int,
    val name: String,
    val displayName: String = "",
    val color: Int = 0xFF7FA05A.toInt()
)

@Serializable
data class BiomeList(val biomes: List<BiomeDef>)

/** Global biome table for the biome map layer. */
class BiomeCatalog(private val byId: Map<Int, BiomeDef>) {

    fun find(id: Int): BiomeDef? = byId[id]
    fun color(id: Int): Int = byId[id]?.color ?: FALLBACK_COLOR
    fun displayName(id: Int, chinese: Boolean = true): String {
        val def = byId[id] ?: return "Biome $id"
        return if (chinese && def.displayName.isNotEmpty()) def.displayName else def.name
    }

    companion object {
        const val FALLBACK_COLOR = 0xFF8A8A8A.toInt()
        private val json = Json { ignoreUnknownKeys = true }

        fun fromJson(text: String): BiomeCatalog {
            val list = json.decodeFromString<BiomeList>(text)
            return BiomeCatalog(list.biomes.associateBy { it.id })
        }
    }
}
