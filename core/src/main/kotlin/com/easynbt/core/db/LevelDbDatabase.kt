package com.easynbt.core.db

import org.iq80.leveldb.CompressionType
import org.iq80.leveldb.DB
import org.iq80.leveldb.DBIterator
import org.iq80.leveldb.Options
import org.iq80.leveldb.WriteOptions
import org.iq80.leveldb.impl.Iq80DBFactory
import java.io.File
import java.io.IOException

/**
 * Opens a Minecraft Bedrock `db/` folder with the pure-Java MCPE fork of
 * LevelDB (Zlib/ZlibRaw block support). No native library is required, so the
 * same code runs on Android and on a desktop JVM for tests.
 */
class LevelDbDatabase private constructor(private val db: DB) : NbtDatabase {

    @Volatile
    private var closed = false

    override val isClosed: Boolean get() = closed

    override fun get(key: ByteArray): ByteArray? {
        checkOpen()
        return db.get(key)
    }

    override fun put(key: ByteArray, value: ByteArray) {
        checkOpen()
        db.put(key, value, WRITE_SYNC)
    }

    override fun delete(key: ByteArray) {
        checkOpen()
        db.delete(key, WRITE_SYNC)
    }

    override fun scan(prefix: ByteArray, limit: Int, visitor: (key: ByteArray, value: ByteArray) -> Boolean) {
        checkOpen()
        var count = 0
        val iterator: DBIterator = db.iterator()
        try {
            iterator.seek(prefix)
            while (iterator.hasNext() && count < limit) {
                val entry = iterator.next()
                val key = entry.key
                if (prefix.isNotEmpty() && !startsWith(key, prefix)) break
                count++
                if (!visitor(key, entry.value)) break
            }
        } finally {
            iterator.close()
        }
    }

    override fun sync() {
        checkOpen()
        // Every put/delete in this wrapper is issued with WriteOptions.sync(true),
        // so the WAL is already flushed when the call returns. Nothing to do.
    }

    override fun close() {
        if (closed) return
        closed = true
        db.close()
    }

    private fun checkOpen() {
        if (closed) throw IllegalStateException("Database is closed")
    }

    private fun startsWith(key: ByteArray, prefix: ByteArray): Boolean {
        if (key.size < prefix.size) return false
        for (i in prefix.indices) if (key[i] != prefix[i]) return false
        return true
    }

    companion object {
        private val WRITE_SYNC = WriteOptions().sync(true)

        /** Creates or opens a LevelDB folder for tests and import tooling. */
        @Throws(IOException::class)
        fun openOrCreate(dbFolder: File): LevelDbDatabase {
            if (!dbFolder.isDirectory && !dbFolder.mkdirs()) {
                throw IOException("Cannot create directory: ${dbFolder.absolutePath}")
            }
            val options = Options()
                .createIfMissing(true)
                .errorIfExists(false)
                .compressionType(CompressionType.ZLIB_RAW)
                .maxOpenFiles(256)
            return try {
                LevelDbDatabase(Iq80DBFactory.factory.open(dbFolder, options))
            } catch (t: Throwable) {
                throw IOException("无法创建 LevelDB: ${t.message}", t)
            }
        }

        /**
         * Opens an existing Bedrock `db` folder. Fails with a clear message if
         * the folder is missing, empty or locked by another process (for
         * example Minecraft still running).
         */
        @Throws(IOException::class)
        fun open(dbFolder: File): LevelDbDatabase {
            if (!dbFolder.isDirectory) throw IOException("Not a directory: ${dbFolder.absolutePath}")
            if (!File(dbFolder, "CURRENT").isFile) {
                throw IOException("Not a Bedrock LevelDB folder (CURRENT missing): ${dbFolder.absolutePath}")
            }
            val options = Options()
                .createIfMissing(false)
                .errorIfExists(false)
                .compressionType(CompressionType.ZLIB_RAW)
                .paranoidChecks(true)
                .maxOpenFiles(256)
            return try {
                LevelDbDatabase(Iq80DBFactory.factory.open(dbFolder, options))
            } catch (t: Throwable) {
                throw IOException(
                    "无法打开存档数据库（请确认 Minecraft 已完全退出，且存档未被占用）: ${t.message}",
                    t
                )
            }
        }
    }
}
