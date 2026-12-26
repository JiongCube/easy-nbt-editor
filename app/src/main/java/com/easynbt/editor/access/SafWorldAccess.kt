package com.easynbt.editor.access

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/** Remembers SAF directory URIs the user has granted access to. */
class SafRootsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("easynbt_saf_roots", Context.MODE_PRIVATE)

    fun all(): List<Uri> = prefs.getStringSet("roots", emptySet()).orEmpty()
        .mapNotNull { runCatching { Uri.parse(it) }.getOrNull() }

    fun add(uri: Uri) {
        val set = prefs.getStringSet("roots", emptySet()).orEmpty().toMutableSet()
        set.add(uri.toString())
        prefs.edit().putStringSet("roots", set).apply()
    }

    fun remove(uri: Uri) {
        val set = prefs.getStringSet("roots", emptySet()).orEmpty().toMutableSet()
        set.remove(uri.toString())
        prefs.edit().putStringSet("roots", set).apply()
    }
}

/**
 * Storage Access Framework channel: the user picks either the `minecraftWorlds`
 * folder or a single world folder from any file manager / DocumentsUI.
 */
class SafWorldAccess(
    private val context: Context,
    private val rootsStore: SafRootsStore
) : WorldAccess {

    override suspend fun listWorlds(): List<WorldSource> = withContext(Dispatchers.IO) {
        val result = ArrayList<WorldSource>()
        val seen = HashSet<String>()
        for (uri in rootsStore.all()) {
            val root = DocumentFile.fromTreeUri(context, uri) ?: continue
            if (!root.isDirectory) continue
            if (root.isWorldDir()) {
                if (seen.add(uri.toString())) result.add(root.toSource(uri))
                continue
            }
            for (child in root.listFiles().take(120)) {
                if (child.isDirectory && child.isWorldDir() && seen.add(child.uri.toString())) {
                    result.add(child.toSource(child.uri))
                }
            }
        }
        result.sortedByDescending { it.lastModified }
    }

    override suspend fun copyToWorkspace(source: WorldSource, workspace: File) =
        withContext(Dispatchers.IO) {
            val uri = source.treeUri ?: throw WorldAccessException("SAF 存档缺少 URI")
            val doc = DocumentFile.fromTreeUri(context, uri)
                ?: throw WorldAccessException("SAF 授权已失效，请重新选择目录")
            if (!doc.isWorldDir()) throw WorldAccessException("所选目录不是有效的基岩版存档")
            workspace.mkdirs()
            val dbDoc = doc.findFile(WORLD_DB_DIR)
                ?: throw WorldAccessException("存档缺少 db 目录")
            copyDocDir(dbDoc, File(workspace, WORLD_DB_DIR))
            for (name in WORLD_SINGLE_FILES) {
                val file = doc.findFile(name)
                if (file != null && file.isFile) {
                    copyDocFile(file, File(workspace, name))
                }
            }
            if (!File(File(workspace, WORLD_DB_DIR), "CURRENT").isFile) {
                throw WorldAccessException("存档数据库不完整")
            }
        }

    override suspend fun writeBack(source: WorldSource, workspace: File) =
        withContext(Dispatchers.IO) {
            val uri = source.treeUri ?: throw WorldAccessException("SAF 存档缺少 URI")
            val doc = DocumentFile.fromTreeUri(context, uri)
                ?: throw WorldAccessException("SAF 授权已失效，无法写回")
            val dbDoc = doc.findFile(WORLD_DB_DIR)
                ?: doc.createDirectory(WORLD_DB_DIR)
                ?: throw WorldAccessException("无法访问目标 db 目录")
            val localDb = File(workspace, WORLD_DB_DIR)
            val files = localDb.listFiles() ?: emptyArray()
            for (file in files) {
                if (!file.isFile || file.name in LEVELDB_SKIP_NAMES) continue
                writeDocFile(dbDoc, file.name, file)
            }
            val levelDat = File(workspace, "level.dat")
            if (levelDat.isFile) writeDocFile(doc, "level.dat", levelDat)
        }

    override suspend fun restoreFrom(source: WorldSource, snapshot: File) =
        withContext(Dispatchers.IO) {
            val uri = source.treeUri ?: throw WorldAccessException("SAF 存档缺少 URI")
            val doc = DocumentFile.fromTreeUri(context, uri)
                ?: throw WorldAccessException("SAF 授权已失效，无法恢复")
            if (!isValidWorldDirectory(snapshot)) {
                throw WorldAccessException("备份数据不完整，无法恢复")
            }
            val dbDoc = doc.findFile(WORLD_DB_DIR)
                ?: doc.createDirectory(WORLD_DB_DIR)
                ?: throw WorldAccessException("无法访问目标 db 目录")
            for (old in dbDoc.listFiles()) {
                if (old.isFile && old.name != "LOCK") old.delete()
            }
            for (file in File(snapshot, WORLD_DB_DIR).listFiles() ?: emptyArray()) {
                if (file.isFile && file.name !in LEVELDB_SKIP_NAMES) {
                    writeDocFile(dbDoc, file.name, file)
                }
            }
            writeDocFile(doc, "level.dat", File(snapshot, "level.dat"))
            val nameFile = File(snapshot, "levelname.txt")
            if (nameFile.isFile) writeDocFile(doc, "levelname.txt", nameFile)
        }

    private fun DocumentFile.isWorldDir(): Boolean {
        if (!isDirectory) return false
        val dat = findFile("level.dat")
        val db = findFile(WORLD_DB_DIR)
        return dat != null && dat.isFile && db != null && db.isDirectory &&
            db.findFile("CURRENT")?.isFile == true
    }

    private fun DocumentFile.toSource(uri: Uri): WorldSource {
        val levelName = findFile("levelname.txt")?.let { file ->
            context.contentResolver.openInputStream(file.uri)?.use { input ->
                input.bufferedReader(Charsets.UTF_8).readLine()?.trim()
            }
        }?.takeIf { it.isNotEmpty() }
        val display = levelName ?: this.name ?: uri.lastPathSegment.orEmpty()
        return WorldSource(
            id = "saf_" + uri.toString().hashCode().toUInt().toString(16),
            displayName = display,
            locationLabel = "文档选择器（SAF）",
            accessKind = AccessKind.SAF,
            treeUri = uri,
            lastModified = findFile("level.dat")?.lastModified() ?: 0L
        )
    }

    private fun copyDocDir(src: DocumentFile, dst: File) {
        dst.mkdirs()
        for (child in src.listFiles()) {
            val name = child.name ?: continue
            if (child.isDirectory) copyDocDir(child, File(dst, name))
            else if (child.isFile) copyDocFile(child, File(dst, name))
        }
    }

    private fun copyDocFile(src: DocumentFile, dst: File) {
        dst.parentFile?.mkdirs()
        context.contentResolver.openInputStream(src.uri)?.use { input ->
            FileOutputStream(dst).use { output -> input.copyTo(output, 64 * 1024) }
        } ?: throw WorldAccessException("无法读取文件: ${src.name}")
    }

    private fun writeDocFile(parent: DocumentFile, name: String, src: File) {
        val existing = parent.findFile(name)
        val target = if (existing != null && existing.isFile) {
            existing
        } else {
            parent.createFile("application/octet-stream", name)
                ?: throw WorldAccessException("无法创建文件: $name")
        }
        val out = context.contentResolver.openOutputStream(target.uri, "wt")
            ?: throw WorldAccessException("无法写入文件: $name")
        out.use { FileInputStream(src).use { input -> input.copyTo(out, 64 * 1024) } }
    }
}
