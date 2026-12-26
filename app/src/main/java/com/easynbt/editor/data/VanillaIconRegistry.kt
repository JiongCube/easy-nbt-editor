package com.easynbt.editor.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import org.json.JSONObject

/**
 * Full vanilla texture/icon registry generated from Mojang/bedrock-samples.
 *
 * assets/vanilla_icons.json maps a resource-pack relative key (e.g.
 * `items/diamond_sword`, `ui/sidebar_icons/inventory`) to a flat 32x32 PNG in
 * assets/vanilla_icons/. Enables browsing and using every vanilla icon.
 */
object VanillaIconRegistry {

    private const val MAX_CACHE = 512
    private var entries: List<Pair<String, String>> = emptyList()
    private var byKey: Map<String, String> = emptyMap()
    private var loaded = false
    private val cache = LruCache<String, Bitmap>(MAX_CACHE)

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val text = context.assets.open("vanilla_icons.json")
                .bufferedReader(Charsets.UTF_8).use { it.readText() }
            val obj = JSONObject(text)
            val icons = obj.getJSONObject("icons")
            val list = ArrayList<Pair<String, String>>(icons.length())
            icons.keys().forEach { key -> list.add(key to icons.getString(key)) }
            list.sortBy { it.first }
            entries = list
            byKey = list.toMap()
            loaded = true
        }
    }

    fun all(): List<Pair<String, String>> = entries

    fun search(query: String, limit: Int = 300): List<Pair<String, String>> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return entries.take(limit)
        return entries.filter { it.first.contains(q) }.take(limit)
    }

    fun fileName(key: String): String? = byKey[key]

    fun load(context: Context, name: String): Bitmap? {
        cache.get(name)?.let { return it }
        return try {
            val bmp = context.assets.open("vanilla_icons/$name").use { BitmapFactory.decodeStream(it) }
            if (bmp != null) cache.put(name, bmp)
            bmp
        } catch (_: Throwable) {
            null
        }
    }
}
