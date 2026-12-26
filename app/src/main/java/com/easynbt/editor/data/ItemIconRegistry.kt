package com.easynbt.editor.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import org.json.JSONObject

/**
 * 原版物品图标注册表。
 *
 * 图标由 tools/gen_icons.py 从 Mojang/bedrock-samples 资源包提取，
 * 统一放大到 48x48 后放进 assets/item_icons/，映射表在 assets/item_icons.json。
 * 运行时按物品 id 查出文件名，再解码成 Bitmap；LruCache 避免重复解码。
 */
object ItemIconRegistry {

    private const val MAX_CACHE = 512
    private var mapping: Map<String, String> = emptyMap()
    private var loaded = false
    private val cache = LruCache<String, Bitmap>(MAX_CACHE)

    fun fileName(itemId: String): String = mapping[itemId] ?: "unknown.png"

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val text = context.assets.open("item_icons.json")
                .bufferedReader(Charsets.UTF_8).use { it.readText() }
            val icons = JSONObject(text).getJSONObject("icons")
            val map = HashMap<String, String>(icons.length())
            icons.keys().forEach { key -> map[key] = icons.getString(key) }
            mapping = map
            loaded = true
        }
    }

    /** 从 assets 解码图标；命中缓存则直接返回。线程安全（Bitmap 只读）。 */
    fun load(context: Context, name: String): Bitmap? {
        cache.get(name)?.let { return it }
        return try {
            val bmp = context.assets.open("item_icons/$name").use { input ->
                BitmapFactory.decodeStream(input)
            }
            if (bmp != null) cache.put(name, bmp)
            bmp
        } catch (_: Throwable) {
            null
        }
    }
}
