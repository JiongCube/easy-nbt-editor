package com.easynbt.editor.data

import android.content.Context
import com.easynbt.core.item.ItemCatalog
import com.easynbt.core.preset.ItemPreset
import com.easynbt.core.preset.PresetsCodec
import com.easynbt.core.world.BiomeCatalog
import com.easynbt.core.world.BlockCatalog

/** Loads the bundled Chinese item dictionary, block palette, biomes and presets. */
class AssetCatalog(context: Context) {
    val items: ItemCatalog
    val blocks: BlockCatalog
    val biomes: BiomeCatalog
    val builtInPresets: List<ItemPreset>

    init {
        val assets = context.assets
        items = ItemCatalog.fromJson(assets.open("items.json").bufferedReader(Charsets.UTF_8).use { it.readText() })
        blocks = BlockCatalog.fromJson(assets.open("blocks.json").bufferedReader(Charsets.UTF_8).use { it.readText() })
        biomes = BiomeCatalog.fromJson(assets.open("biomes.json").bufferedReader(Charsets.UTF_8).use { it.readText() })
        val presetText = assets.open("presets.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        builtInPresets = PresetsCodec.decodeFile(presetText).presets
    }
}
