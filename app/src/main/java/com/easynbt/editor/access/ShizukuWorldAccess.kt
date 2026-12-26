package com.easynbt.editor.access

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Reads Minecraft's private `Android/data` world folder using Shizuku (ADB
 * shell identity, no root required). Worlds are copied into the app's private
 * working directory first; LevelDB is never opened directly on the live path.
 */
class ShizukuWorldAccess : WorldAccess {

    companion object {
        private val WORLD_ROOTS = listOf(
            "/sdcard/Android/data/com.mojang.minecraftpe/files/games/com.mojang/minecraftWorlds",
            "/storage/emulated/0/Android/data/com.mojang.minecraftpe/files/games/com.mojang/minecraftWorlds",
            "/data/user/0/com.mojang.minecraftpe/files/games/com.mojang/minecraftWorlds"
        ).distinct()

        private const val ROOT_LABEL = "Android/data（Shizuku）"
    }

    override suspend fun listWorlds(): List<WorldSource> = withContext(Dispatchers.IO) {
        if (!ShizukuShell.isGranted()) return@withContext emptyList()
        val results = ArrayList<WorldSource>()
        val seen = HashSet<String>()
        for (root in WORLD_ROOTS) {
            val qRoot = ShizukuShell.quote(root)
            val found = ShizukuShell.run(
                "if [ -d $qRoot ]; then find $qRoot -mindepth 1 -maxdepth 2 -name level.dat -type f -print 2>/dev/null; fi",
                30_000
            )
            if (!found.ok) continue
            for (line in found.stdout.lineSequence()) {
                val levelDat = line.trim().takeIf { it.endsWith("/level.dat") } ?: continue
                val worldDir = levelDat.removeSuffix("/level.dat")
                val canonical = worldDir.trimEnd('/')
                if (!seen.add(canonical)) continue
                val qWorld = ShizukuShell.quote(canonical)
                val nameRes = ShizukuShell.run(
                    "if [ -f $qWorld/levelname.txt ]; then head -c 200 $qWorld/levelname.txt; fi",
                    10_000
                )
                val label = nameRes.stdout.trim().lines().firstOrNull()?.takeIf { it.isNotEmpty() }
                    ?: canonical.substringAfterLast('/')
                val stat = ShizukuShell.run("stat -c %Y $qWorld/level.dat 2>/dev/null", 10_000)
                results.add(
                    WorldSource(
                        id = "shizuku_" + canonical.hashCode().toUInt().toString(16),
                        displayName = label,
                        locationLabel = ROOT_LABEL,
                        accessKind = AccessKind.SHIZUKU,
                        path = canonical,
                        lastModified = stat.stdout.trim().toLongOrNull() ?: 0L
                    )
                )
            }
        }
        results.sortedByDescending { it.lastModified }
    }

    override suspend fun copyToWorkspace(source: WorldSource, workspace: File) =
        withContext(Dispatchers.IO) {
            val world = source.path ?: throw WorldAccessException("Shizuku 存档缺少路径")
            validateWorldPath(world)
            workspace.mkdirs()
            val qWorld = ShizukuShell.quote(world)
            val qWs = ShizukuShell.quote(workspace.absolutePath)
            val db = "$qWs/db"
            val cmd = buildString {
                append("mkdir -p $db && ")
                append("cp -a $qWorld/db/. $db/ || exit 1; ")
                for (name in WORLD_SINGLE_FILES) {
                    append("if [ -f $qWorld/$name ]; then cp -f $qWorld/$name $qWs/$name; fi; ")
                }
            }
            ShizukuShell.runChecked(cmd, 180_000)
            if (!File(workspace, "db").resolve("CURRENT").isFile) {
                throw WorldAccessException("复制存档数据库失败，请确认存档完整且 Minecraft 已退出")
            }
        }

    override suspend fun writeBack(source: WorldSource, workspace: File) =
        withContext(Dispatchers.IO) {
            val world = source.path ?: throw WorldAccessException("Shizuku 存档缺少路径")
            validateWorldPath(world)
            // Never copy LOCK / LOG from the working copy; only data files.
            val qWs = ShizukuShell.quote(workspace.absolutePath)
            val qWorld = ShizukuShell.quote(world)
            val cmd = buildString {
                append("if [ ! -d $qWorld/db ]; then mkdir -p $qWorld/db || exit 1; fi; ")
                append("for f in $qWs/db/*; do ")
                append("[ -f \"\$f\" ] || continue; ")
                append("b=\$(basename \"\$f\"); ")
                append("case \"\$b\" in LOCK|LOG|LOG.old) continue;; esac; ")
                append("cp -f \"\$f\" $qWorld/db/\"\$b\" || exit 1; ")
                append("done; ")
                append("if [ -f $qWs/level.dat ]; then cp -f $qWs/level.dat $qWorld/level.dat || exit 1; fi; ")
            }
            ShizukuShell.runChecked(cmd, 180_000)
            Unit
        }

    override suspend fun restoreFrom(source: WorldSource, snapshot: File) =
        withContext(Dispatchers.IO) {
            val world = source.path ?: throw WorldAccessException("Shizuku 存档缺少路径")
            validateWorldPath(world)
            if (!isValidWorldDirectory(snapshot)) {
                throw WorldAccessException("备份数据不完整，无法恢复")
            }
            val qWs = ShizukuShell.quote(snapshot.absolutePath)
            val qWorld = ShizukuShell.quote(world)
            val cmd = buildString {
                append("if [ ! -d $qWorld/db ]; then mkdir -p $qWorld/db || exit 1; fi; ")
                append("for f in $qWorld/db/*; do ")
                append("[ -f \"\$f\" ] || continue; ")
                append("b=\$(basename \"\$f\"); ")
                append("[ \"\$b\" = LOCK ] && continue; ")
                append("rm -f \"\$f\" || exit 1; ")
                append("done; ")
                append("for f in $qWs/db/*; do ")
                append("[ -f \"\$f\" ] || continue; ")
                append("b=\$(basename \"\$f\"); ")
                append("case \"\$b\" in LOCK|LOG|LOG.old) continue;; esac; ")
                append("cp -f \"\$f\" $qWorld/db/\"\$b\" || exit 1; ")
                append("done; ")
                append("if [ -f $qWs/level.dat ]; then cp -f $qWs/level.dat $qWorld/level.dat || exit 1; fi; ")
                append("if [ -f $qWs/levelname.txt ]; then cp -f $qWs/levelname.txt $qWorld/levelname.txt || exit 1; fi; ")
            }
            ShizukuShell.runChecked(cmd, 180_000)
            Unit
        }

    /** Refuses obviously wrong targets before any shell command is issued. */
    private fun validateWorldPath(path: String) {
        val p = path.trimEnd('/')
        require(p.startsWith("/") && p.length > 20) { "非法存档路径: $path" }
        require(!p.endsWith("/minecraftWorlds")) { "不能把整个世界根目录当作单个存档" }
        require(p.contains("/minecraftWorlds/") || p.contains("/games/com.mojang/")) {
            "存档路径不在 Minecraft 目录内: $path"
        }
        require(!p.contains("'") && !p.contains("\n") && !p.contains("$")) {
            "存档路径包含不允许的字符"
        }
    }
}
