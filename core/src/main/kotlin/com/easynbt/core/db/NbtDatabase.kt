package com.easynbt.core.db

import java.io.Closeable

/** Minimal ordered key/value view that the editor needs from a Bedrock world. */
interface NbtDatabase : Closeable {
    fun get(key: ByteArray): ByteArray?
    fun put(key: ByteArray, value: ByteArray)
    fun delete(key: ByteArray)

    /** Visits entries whose key starts with [prefix] in lexicographic order. */
    fun scan(prefix: ByteArray, limit: Int = Int.MAX_VALUE, visitor: (key: ByteArray, value: ByteArray) -> Boolean)

    /** Forces a durable write (fsync). */
    fun sync()

    val isClosed: Boolean
}

object DbKeys {
    val LOCAL_PLAYER = "~local_player".toByteArray(Charsets.UTF_8)
    const val LOCAL_PLAYER_NAME = "~local_player"
    const val PLAYER_PREFIX = "player_"
    const val PLAYER_SERVER_PREFIX = "player_server_"
}

/** Player-related convenience access layered over an [NbtDatabase]. */
class PlayerDatabase(private val db: NbtDatabase) {

    fun readPlayerRaw(key: String = DbKeys.LOCAL_PLAYER_NAME): ByteArray? = db.get(key.toByteArray(Charsets.UTF_8))

    fun writePlayerRaw(key: String = DbKeys.LOCAL_PLAYER_NAME, value: ByteArray) {
        db.put(key.toByteArray(Charsets.UTF_8), value)
        db.sync()
    }

    /** Lists `~local_player`, `player_*` and `player_server_*` keys that exist. */
    fun listPlayerKeys(): List<String> {
        val result = ArrayList<String>()
        val seen = HashSet<String>()
        for (candidate in listOf(DbKeys.LOCAL_PLAYER_NAME, DbKeys.PLAYER_PREFIX, DbKeys.PLAYER_SERVER_PREFIX)) {
            db.scan(candidate.toByteArray(Charsets.UTF_8), 500) { key, _ ->
                val name = String(key, Charsets.UTF_8)
                if (name.startsWith(candidate) && seen.add(name)) result.add(name)
                true
            }
        }
        return result.sorted()
    }
}
