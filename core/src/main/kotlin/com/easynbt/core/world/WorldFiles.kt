package com.easynbt.core.world

import com.easynbt.core.nbt.BedrockNbtCodec
import com.easynbt.core.nbt.NbtCompound
import com.easynbt.core.nbt.NbtInt
import com.easynbt.core.nbt.NbtString
import com.easynbt.core.nbt.asIntOrNull
import java.io.File

/** Summary of the fields an editor usually displays for a world. */
data class LevelDatInfo(
    val levelName: String?,
    val storageVersion: Int?,
    val gameType: Int?,
    val lastPlayed: Long?,
    val randomSeed: Long?,
    val generator: Int?,
    val spawnX: Int? = null,
    val spawnY: Int? = null,
    val spawnZ: Int? = null
)

object WorldFiles {
    const val DB_DIR = "db"
    const val LEVEL_DAT = "level.dat"
    const val LEVEL_NAME_TXT = "levelname.txt"
    const val ICON_FILE = "world_icon.jpeg"

    fun isValidWorldDir(dir: File): Boolean =
        dir.isDirectory && File(dir, DB_DIR).isDirectory && File(dir, LEVEL_DAT).isFile

    /** `levelname.txt` is authoritative; fall back to level.dat then the folder name. */
    fun readWorldName(dir: File): String {
        val txt = File(dir, LEVEL_NAME_TXT)
        if (txt.isFile) {
            runCatching { txt.readText(Charsets.UTF_8).trim() }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
        }
        val info = runCatching { readLevelDat(dir) }.getOrNull()
        info?.levelName?.takeIf { it.isNotEmpty() }?.let { return it }
        return dir.name
    }

    /** Parses `level.dat` (8-byte header tolerated). Returns null if unreadable. */
    fun readLevelDat(dir: File): LevelDatInfo? {
        val file = File(dir, LEVEL_DAT)
        if (!file.isFile) return null
        return runCatching { parseLevelDat(file.readBytes()) }.getOrNull()
    }

    fun parseLevelDat(bytes: ByteArray): LevelDatInfo? {
        val root = runCatching { BedrockNbtCodec.readLevelDat(bytes) }.getOrNull() ?: return null
        return fromLevelDatRoot(root)
    }

    fun fromLevelDatRoot(root: NbtCompound): LevelDatInfo = LevelDatInfo(
        levelName = root.getString("LevelName")?.takeIf { it.isNotEmpty() },
        storageVersion = root["StorageVersion"]?.asIntOrNull(),
        gameType = root["GameType"]?.asIntOrNull(),
        lastPlayed = root["LastPlayed"]?.let { (it as? com.easynbt.core.nbt.NbtLong)?.value },
        randomSeed = root["RandomSeed"]?.let { (it as? com.easynbt.core.nbt.NbtLong)?.value },
        generator = root["Generator"]?.asIntOrNull(),
        spawnX = root["SpawnX"]?.asIntOrNull(),
        spawnY = root["SpawnY"]?.asIntOrNull(),
        spawnZ = root["SpawnZ"]?.asIntOrNull()
    )

    /** Reads the world spawn point from `level.dat` if present. */
    fun readSpawnPoint(dir: File): Triple<Int, Int, Int>? {
        val root = runCatching { BedrockNbtCodec.readLevelDat(File(dir, LEVEL_DAT).readBytes()) }.getOrNull()
            ?: return null
        val x = root["SpawnX"]?.asIntOrNull() ?: return null
        val y = root["SpawnY"]?.asIntOrNull() ?: return null
        val z = root["SpawnZ"]?.asIntOrNull() ?: return null
        return Triple(x, y, z)
    }

    /** Updates `SpawnX/Y/Z` in `level.dat`, preserving its 8-byte header when present. */
    fun writeSpawnPoint(dir: File, x: Int, y: Int, z: Int): Boolean = runCatching {
        val file = File(dir, LEVEL_DAT)
        val bytes = file.readBytes()
        val hasHeader = BedrockNbtCodec.hasLevelDatHeader(bytes)
        val root = BedrockNbtCodec.readLevelDat(bytes)
        root["SpawnX"] = NbtInt(x)
        root["SpawnY"] = NbtInt(y)
        root["SpawnZ"] = NbtInt(z)
        val out = if (hasHeader) {
            BedrockNbtCodec.writeLevelDat(root, ChunkKey.readIntLE(bytes, 0))
        } else {
            BedrockNbtCodec.writeCompound(root)
        }
        file.writeBytes(out)
        true
    }.getOrDefault(false)

    /** Writes a modified `level.dat` root compound, preserving its 8-byte header. */
    fun writeLevelDatRoot(dir: File, root: NbtCompound): Boolean = runCatching {
        val file = File(dir, LEVEL_DAT)
        val bytes = file.readBytes()
        val hasHeader = BedrockNbtCodec.hasLevelDatHeader(bytes)
        val out = if (hasHeader) {
            BedrockNbtCodec.writeLevelDat(root, ChunkKey.readIntLE(bytes, 0))
        } else {
            BedrockNbtCodec.writeCompound(root)
        }
        file.writeBytes(out)
        true
    }.getOrDefault(false)

    /**
     * Configures [dir] as a superflat world using [spec]. Existing terrain
     * chunks are left untouched; call [ChunkEditor.deleteChunks] to regenerate.
     */
    fun applyFlatSpec(dir: File, spec: FlatWorldSpec): Boolean = runCatching {
        val file = File(dir, LEVEL_DAT)
        val root = BedrockNbtCodec.readLevelDat(file.readBytes())
        root["Generator"] = NbtInt(2)
        root["FlatWorldLayers"] = NbtString(spec.toJson())
        val spawnY = spec.layerCount - 64 + 5
        root["SpawnY"] = NbtInt(spawnY)
        writeLevelDatRoot(dir, root)
    }.getOrDefault(false)

    fun totalSizeBytes(dir: File): Long {
        var total = 0L
        dir.walkTopDown().forEach { f -> if (f.isFile) total += f.length() }
        return total
    }
}
