package com.easynbt.editor.access

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipInputStream

/** Discovers worlds and manages isolated working copies + backups. */
class WorldRepository(val context: Context) {
    val shizuku = ShizukuWorldAccess()
    val safRoots = SafRootsStore(context)
    val saf = SafWorldAccess(context, safRoots)
    val direct = DirectWorldAccess(context)

    suspend fun listWorlds(): List<WorldSource> {
        val result = ArrayList<WorldSource>()
        result.addAll(direct.listWorlds())
        result.addAll(saf.listWorlds())
        if (ShizukuShell.isGranted()) result.addAll(shizuku.listWorlds())
        return result
    }

    fun accessFor(kind: AccessKind): WorldAccess = when (kind) {
        AccessKind.SHIZUKU -> shizuku
        AccessKind.SAF -> saf
        AccessKind.DIRECT -> direct
    }

    fun addSafRoot(uri: Uri) = safRoots.add(uri)
    fun removeSafRoot(uri: Uri) = safRoots.remove(uri)

    fun inspectDirect(dir: File): WorldSource? = direct.inspect(dir)

    suspend fun open(source: WorldSource): WorldSession {
        val id = source.id.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val base = File(context.filesDir, "workspaces/$id")
        if (base.exists() && !base.deleteRecursively()) {
            throw WorldAccessException("无法清理上次的工作目录")
        }
        val workspace = File(base, "world")
        val snapshot = File(base, "snapshot")
        return try {
            accessFor(source.accessKind).copyToWorkspace(source, workspace)
            copyDirContents(workspace, snapshot)
            WorldSession(context, source, accessFor(source.accessKind), workspace, snapshot)
        } catch (t: Throwable) {
            base.deleteRecursively()
            if (t is WorldAccessException) throw t
            throw WorldAccessException("打开存档失败: ${t.message}", t)
        }
    }

    fun listBackups(): List<File> =
        File(context.filesDir, "backups").listFiles { f -> f.isDirectory }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()

    fun backupsRoot(): File = File(context.filesDir, "backups")

    /** Guesses which world a backup belongs to from its `yyyyMMdd_HHmmss_<name>` prefix. */
    fun guessBackupWorld(backup: File, worlds: List<WorldSource>): WorldSource? {
        val name = backup.name.replaceFirst(Regex("^\\d{8}_\\d{6}_"), "")
            .replace(Regex("_\\d+$"), "")
        val normalized = name.replace("_", " ").trim().lowercase(Locale.ROOT)
        return worlds.firstOrNull { w ->
            val a = w.displayName.replace("_", " ").trim().lowercase(Locale.ROOT)
            a == normalized || (normalized.isNotEmpty() && a.contains(normalized)) ||
                (a.isNotEmpty() && normalized.contains(a))
        }
    }

    /**
     * Restores [backup] over [target], first taking a protective snapshot of the
     * current target so the operation can always be rolled back.
     * Returns the protective backup directory.
     */
    suspend fun restoreBackup(backup: File, target: WorldSource): File {
        if (!isValidWorldDirectory(backup)) {
            throw WorldAccessException("备份数据不完整，无法恢复")
        }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safeName = target.displayName.replace(Regex("[^\\w\\-一-龥]+"), "_").take(48)
        val protection = File(backupsRoot(), "${stamp}_恢复前_$safeName")
        val tmp = File(context.cacheDir, "restore_tmp_${System.currentTimeMillis()}")
        try {
            accessFor(target.accessKind).copyToWorkspace(target, tmp)
            if (!isValidWorldDirectory(tmp)) {
                throw WorldAccessException("读取当前存档失败，已中止恢复")
            }
            copyDirContents(tmp, protection)
            accessFor(target.accessKind).restoreFrom(target, backup)
            return protection
        } catch (t: Throwable) {
            protection.deleteRecursively()
            if (t is WorldAccessException) throw t
            throw WorldAccessException("恢复失败：${t.message}", t)
        } finally {
            tmp.deleteRecursively()
        }
    }

    /** Imports a backup ZIP exported by this app and returns the extracted backup folder. */
    suspend fun importBackupZip(uri: Uri): File {
        val tmp = File(context.cacheDir, "zip_import_${System.currentTimeMillis()}")
        val root = File(backupsRoot(), "导入_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}")
        try {
            tmp.mkdirs()
            context.contentResolver.openInputStream(uri)?.use { input ->
                ZipInputStream(input).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        val clean = entry.name.replace('\\', '/').removePrefix("/")
                        if (clean.contains("..") || clean.startsWith("/")) continue
                        val out = File(tmp, clean)
                        if (entry.isDirectory) {
                            out.mkdirs()
                        } else {
                            out.parentFile?.mkdirs()
                            FileOutputStream(out).use { zip.copyTo(it, 64 * 1024) }
                        }
                        zip.closeEntry()
                    }
                }
            } ?: throw WorldAccessException("无法读取所选 ZIP")
            val worldDir = findWorldDir(tmp)
                ?: throw WorldAccessException("ZIP 中没有找到有效的基岩版存档目录")
            root.mkdirs()
            copyDirContents(worldDir, root)
            return root
        } catch (t: Throwable) {
            root.deleteRecursively()
            if (t is WorldAccessException) throw t
            throw WorldAccessException("导入备份失败：${t.message}", t)
        } finally {
            tmp.deleteRecursively()
        }
    }

    private fun findWorldDir(root: File): File? {
        if (isValidWorldDirectory(root)) return root
        val queue = ArrayDeque<File>()
        queue.add(root)
        var depth = 0
        while (queue.isNotEmpty() && depth < 6) {
            val next = ArrayDeque<File>()
            while (queue.isNotEmpty()) {
                val dir = queue.removeFirst()
                val children = dir.listFiles { f -> f.isDirectory } ?: continue
                for (child in children) {
                    if (isValidWorldDirectory(child)) return child
                    next.add(child)
                }
            }
            queue.addAll(next)
            depth++
        }
        return null
    }
}
