package com.easynbt.core.item

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Locale

@Serializable
data class ItemDef(
    val id: String,
    val zh: String = "",
    val en: String = "",
    val stack: Int = 64,
    val cat: String = "misc"
)

@Serializable
data class ItemCatalogFile(
    val version: String = "",
    val source: String = "",
    val items: List<ItemDef> = emptyList()
)

/** Built-in item name/stack-size catalog, generated from Mojang's sample data. */
class ItemCatalog(private val items: List<ItemDef>) {

    private val byId: Map<String, ItemDef> = HashMap<String, ItemDef>(items.size * 2).apply {
        for (item in items) put(item.id.lowercase(Locale.ROOT), item)
    }

    val size: Int get() = items.size
    fun all(): List<ItemDef> = items

    fun normalize(id: String): String =
        id.trim().lowercase(Locale.ROOT).removePrefix("minecraft:")

    fun find(id: String): ItemDef? = byId[normalize(id)]

    fun displayName(id: String, chinese: Boolean = true): String {
        if (id.isEmpty()) return ""
        val def = find(id) ?: return id
        val name = if (chinese) def.zh else def.en
        return name.ifEmpty { if (chinese) def.zh else def.en }
    }

    fun maxStack(id: String): Int = find(id)?.stack?.coerceIn(1, ItemStack.MAX_COUNT) ?: defaultStackFor(id)?.coerceAtLeast(1) ?: 64

    fun category(id: String): String = find(id)?.cat ?: "misc"

    /** Search by Chinese/English name or id. Empty query returns popular items first. */
    fun search(query: String, limit: Int = 80): List<ItemDef> {
        val q = normalize(query)
        if (q.isEmpty()) return items.take(limit)
        val starts = ArrayList<ItemDef>()
        val contains = ArrayList<ItemDef>()
        for (item in items) {
            val id = item.id
            val en = item.en.lowercase(Locale.ROOT)
            if (id.startsWith(q) || en.startsWith(q) || item.zh.startsWith(q)) {
                starts.add(item)
            } else if (item.zh.contains(q) || en.contains(q) || id.contains(q)) {
                contains.add(item)
            }
            if (starts.size >= limit) break
        }
        return (starts + contains).distinctBy { it.id }.take(limit)
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        fun fromJson(text: String): ItemCatalog {
            val file = json.decodeFromString(ItemCatalogFile.serializer(), text)
            return ItemCatalog(file.items)
        }

        /** Stack-size guess used when the catalog has no entry. */
        fun defaultStackFor(itemId: String): Int? = when (ItemKinds.classify(itemId)) {
            ItemKind.OTHER -> null
            ItemKind.BOOK -> 1
            else -> 1 // tools, armour, weapons, elytra, shield ...
        }
    }
}
