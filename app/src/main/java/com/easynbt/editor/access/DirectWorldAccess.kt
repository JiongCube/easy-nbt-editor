package com.easynbt.editor.access

import android.content.Context
import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Access for worlds the user has copied out of `Android/data` into ordinary
 * shared storage (Download / Documents / MinecraftWorlds / ...). Works without
 * Shizuku or root on every Android version.
 */
class DirectWorldAccess(private val context: Context) : WorldAccess {

    private val roots: List<File>
        get() {
            val external = Environment.getExternalStorageDirectory()
            return listOf(
                File(external, "Download"),
                File(external, "Documents"),
                File(external, "MinecraftWorlds"),
                File(external, "Games")
            )
        }

    override suspend fun listWorlds(): List<WorldSource> = withContext(Dispatchers.IO) {
        val result = ArrayList<WorldSource>()
        val seen = HashSet<String>()
        for (root in roots) {
            if (!root.isDirectory) continue
            val dirs = root.listFiles { f -> f.isDirectory } ?: continue
            for (first in dirs.take(120)) {
                if (isValidWorldDirectory(first) && seen.add(first.absolutePath)) {
                    result.add(first.toSource())
                }
                val nested = first.listFiles { f -> f.isDirectory } ?: continue
                for (second in nested.take(60)) {
                    if (isValidWorldDirectory(second) && seen.add(second.absolutePath)) {
                        result.add(second.toSource())
                    }
                }
            }
        }
        result.sortedByDescending { it.lastModified }
    }

    /** Validates an arbitrary user-picked shared-storage directory. */
    fun inspect(dir: File): WorldSource? =
        if (isValidWorldDirectory(dir)) dir.toSource() else null

    override suspend fun copyToWorkspace(source: WorldSource, workspace: File) =
        withContext(Dispatchers.IO) {
            val dir = File(source.path ?: throw WorldAccessException("直接访问存档缺少路径"))
            if (!isValidWorldDirectory(dir)) {
                throw WorldAccessException("不是有效的基岩版存档目录：${dir.absolutePath}")
            }
            workspace.mkdirs()
            copyDirContents(File(dir, WORLD_DB_DIR), File(workspace, WORLD_DB_DIR))
            for (name in WORLD_SINGLE_FILES) {
                val file = File(dir, name)
                if (file.isFile) copyFile(file, File(workspace, name))
            }
            if (!File(File(workspace, WORLD_DB_DIR), "CURRENT").isFile) {
                throw WorldAccessException("存档数据库不完整")
            }
        }

    override suspend fun writeBack(source: WorldSource, workspace: File) =
        withContext(Dispatchers.IO) {
            val dir = File(source.path ?: throw WorldAccessException("直接访问存档缺少路径"))
            if (!isValidWorldDirectory(dir)) {
                throw WorldAccessException("目标存档目录已丢失，写回已中止")
            }
            copyDirContents(
                File(workspace, WORLD_DB_DIR),
                File(dir, WORLD_DB_DIR),
                LEVELDB_SKIP_NAMES
            )
            val levelDat = File(workspace, "level.dat")
            if (levelDat.isFile) copyFile(levelDat, File(dir, "level.dat"))
        }

    override suspend fun restoreFrom(source: WorldSource, snapshot: File) =
        withContext(Dispatchers.IO) {
            val dir = File(source.path ?: throw WorldAccessException("直接访问存档缺少路径"))
            if (!isValidWorldDirectory(dir)) {
                throw WorldAccessException("目标存档目录已丢失，恢复已中止")
            }
            if (!isValidWorldDirectory(snapshot)) {
                throw WorldAccessException("备份数据不完整，无法恢复")
            }
            val targetDb = File(dir, WORLD_DB_DIR)
            for (f in targetDb.listFiles() ?: emptyArray()) {
                if (f.isFile && f.name != "LOCK") f.delete()
            }
            copyDirContents(File(snapshot, WORLD_DB_DIR), targetDb, LEVELDB_SKIP_NAMES)
            copyFile(File(snapshot, "level.dat"), File(dir, "level.dat"))
            val nameFile = File(snapshot, "levelname.txt")
            if (nameFile.isFile) copyFile(nameFile, File(dir, "levelname.txt"))
        }

    private fun File.toSource(): WorldSource = WorldSource(
        id = "direct_" + absolutePath.hashCode().toUInt().toString(16),
        displayName = worldDisplayName(this),
        locationLabel = "共享存储 · ${parentFile?.name ?: "根目录"}",
        sizeBytes = File(this, WORLD_DB_DIR).listFiles()?.sumOf { it.length() } ?: 0L,
        accessKind = AccessKind.DIRECT,
        path = absolutePath,
        lastModified = File(this, "level.dat").lastModified()
    )
}
