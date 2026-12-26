package com.easynbt.editor.access

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/** Channel-specific import / write-back of a Bedrock world directory. */
interface WorldAccess {
    suspend fun listWorlds(): List<WorldSource>
    suspend fun copyToWorkspace(source: WorldSource, workspace: File)
    suspend fun writeBack(source: WorldSource, workspace: File)

    /**
     * Replaces the target's LevelDB data with [snapshot] (used by one-click restore).
     * Unlike [writeBack], stale SST/MANIFEST files in the target are removed first
     * so the restored database cannot reference deleted or mismatched files.
     */
    suspend fun restoreFrom(source: WorldSource, snapshot: File) = writeBack(source, snapshot)
}

/** Files that make up the editor's working copy; everything else is ignored. */
internal val WORLD_SINGLE_FILES = listOf("level.dat", "levelname.txt", "world_icon.jpeg")
internal const val WORLD_DB_DIR = "db"

/** Files LevelDB creates for locking/logging that must not be copied back. */
internal val LEVELDB_SKIP_NAMES = setOf("LOCK", "LOG", "LOG.old")

internal fun copyFile(src: File, dst: File) {
    dst.parentFile?.mkdirs()
    FileInputStream(src).use { input ->
        FileOutputStream(dst).use { output -> input.copyTo(output, 64 * 1024) }
    }
}

internal fun copyDirContents(src: File, dst: File, skipNames: Set<String> = emptySet()) {
    if (!src.isDirectory) return
    dst.mkdirs()
    val children = src.listFiles() ?: return
    for (child in children) {
        if (child.name in skipNames) continue
        if (child.isDirectory) {
            copyDirContents(child, File(dst, child.name), skipNames)
        } else if (child.isFile) {
            copyFile(child, File(dst, child.name))
        }
    }
}

internal fun worldDisplayName(dir: File): String {
    val nameFile = File(dir, "levelname.txt")
    if (nameFile.isFile) {
        val fromTxt = nameFile.readText(Charsets.UTF_8).trim()
        if (fromTxt.isNotEmpty()) return fromTxt
    }
    return dir.name
}

internal fun isValidWorldDirectory(dir: File): Boolean =
    dir.isDirectory && File(dir, "level.dat").isFile && File(dir, WORLD_DB_DIR).isDirectory &&
        File(File(dir, WORLD_DB_DIR), "CURRENT").isFile
