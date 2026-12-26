package com.easynbt.core.world

/** One vertical layer in a Bedrock superflat world, ordered bottom-to-top. */
data class FlatLayer(val blockName: String, val count: Int) {
    init {
        require(blockName.isNotBlank()) { "Block name must not be blank" }
        require(count in 1..128) { "Layer count must be between 1 and 128" }
    }

    val normalizedName: String
        get() = if (blockName.startsWith("minecraft:")) blockName else "minecraft:$blockName"
}

/**
 * Bedrock superflat generator configuration, stored as the `FlatWorldLayers`
 * string tag in `level.dat`. Requires `Generator = 2`.
 */
data class FlatWorldSpec(
    val biomeId: Int = 1,
    val layers: List<FlatLayer> = defaultLayers,
    val encodingVersion: Int = 6,
    val worldVersion: String = "version.post_1_18"
) {
    init {
        require(layers.isNotEmpty()) { "At least one layer is required" }
    }

    /** Total number of generated block layers (used to place the player on top). */
    val layerCount: Int get() = layers.sumOf { it.count }

    /** Serialises to the JSON string expected by `level.dat:FlatWorldLayers`. */
    fun toJson(): String {
        val items = layers.joinToString(",") { layer ->
            "{\"block_name\":\"${escape(layer.normalizedName)}\",\"count\":${layer.count}}"
        }
        val worldVersionPart = if (worldVersion.isNotEmpty()) ",\"world_version\":\"$worldVersion\"" else ""
        return "{\"biome_id\":$biomeId,\"encoding_version\":$encodingVersion," +
            "\"block_layers\":[$items],\"structure_options\":null$worldVersionPart}"
    }

    companion object {
        /** Classic Bedrock superflat: 1 bedrock, 2 dirt, 1 grass. */
        val defaultLayers = listOf(
            FlatLayer("minecraft:bedrock", 1),
            FlatLayer("minecraft:dirt", 2),
            FlatLayer("minecraft:grass_block", 1)
        )

        fun default(): FlatWorldSpec = FlatWorldSpec()

        /** Parses a `FlatWorldLayers` JSON string; returns null when malformed. */
        fun fromJson(json: String): FlatWorldSpec? = runCatching {
            val biome = Regex("\"biome_id\"\\s*:\\s*(-?\\d+)").find(json)
                ?.groupValues?.get(1)?.toInt() ?: 1
            val encoding = Regex("\"encoding_version\"\\s*:\\s*(\\d+)").find(json)
                ?.groupValues?.get(1)?.toInt() ?: 6
            val version = Regex("\"world_version\"\\s*:\\s*\"([^\"]+)\"").find(json)
                ?.groupValues?.get(1)
            val layers = Regex("\\{\"block_name\"\\s*:\\s*\"([^\"]+)\"\\s*,\\s*\"count\"\\s*:\\s*(\\d+)\\}")
                .findAll(json)
                .map { m -> FlatLayer(m.groupValues[1], m.groupValues[2].toInt()) }
                .toList()
            if (layers.isEmpty()) return null
            FlatWorldSpec(biome, layers, encoding, version ?: "")
        }.getOrNull()

        private fun escape(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"")
    }
}
