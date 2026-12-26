package com.easynbt.editor.map

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/**
 * Optional user-provided texture pack: a directory of PNG block textures that
 * override the bundled vanilla textures. Files are matched by texture key first
 * (e.g. `grass_top.png`), then by block id (e.g. `stone.png`).
 */
class TexturePack(private val dir: File?) {

    val isActive: Boolean get() = dir != null && dir.isDirectory

    private val cache = object : LinkedHashMap<String, Bitmap?>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap?>?): Boolean = size > 256
    }

    /** Loads an overriding texture for [blockName], or null when not found. */
    fun load(textureKey: String, blockName: String): Bitmap? {
        val d = dir ?: return null
        if (!d.isDirectory) return null
        val candidates = LinkedHashSet<String>()
        if (textureKey.isNotEmpty()) candidates.add(textureKey)
        val id = blockName.removePrefix("minecraft:")
        if (id.isNotEmpty()) candidates.add(id)
        for (candidate in candidates) {
            cache[candidate]?.let { return it }
            val file = File(d, "$candidate.png")
            if (file.isFile) {
                val bmp = try {
                    BitmapFactory.decodeFile(file.absolutePath)
                } catch (t: Throwable) {
                    null
                }
                cache[candidate] = bmp
                if (bmp != null) return bmp
            }
        }
        return null
    }

    fun clear() {
        cache.clear()
    }
}
