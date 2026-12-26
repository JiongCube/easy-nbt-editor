package com.easynbt.editor.access

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/**
 * Thin wrapper around Shizuku's shell process. Shizuku is optional: when it is
 * not available the app falls back to SAF or plain shared-storage directories.
 */
object ShizukuShell {

    const val REQUEST_CODE_PERMISSION = 2401

    fun isBinderAlive(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Throwable) {
        false
    }

    fun isGranted(): Boolean = try {
        isBinderAlive() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) {
        false
    }

    fun requestPermission() {
        if (isBinderAlive() && !isGranted()) {
            Shizuku.requestPermission(REQUEST_CODE_PERMISSION)
        }
    }

    /** Single-quotes a path for POSIX sh, including embedded single quotes. */
    fun quote(path: String): String = "'" + path.replace("'", "'\\''") + "'"

    /** Shizuku 13 hides newProcess from the public API; invoke it via reflection. */
    @Suppress("UNCHECKED_CAST")
    private fun newProcess(command: Array<String>): Process {
        val method = Shizuku::class.java.declaredMethods.firstOrNull {
            it.name == "newProcess" && it.parameterTypes.size == 3
        } ?: throw WorldAccessException("当前 Shizuku 版本不支持 newProcess")
        method.isAccessible = true
        return method.invoke(null, command, null, null) as Process
    }

    fun run(command: String, timeoutMs: Long = 120_000): ShellResult {
        if (!isGranted()) throw WorldAccessException("Shizuku 未授权或不可用")
        val process = try {
            newProcess(arrayOf("sh", "-c", command))
        } catch (t: WorldAccessException) {
            throw t
        } catch (t: Throwable) {
            throw WorldAccessException("无法启动 Shizuku shell: ${t.message}", t)
        }
        val stdout = StringBuilder()
        val stderr = StringBuilder()
        val outThread = Thread {
            BufferedReader(InputStreamReader(process.inputStream)).useLines { lines ->
                lines.forEach { stdout.append(it).append('\n') }
            }
        }
        val errThread = Thread {
            BufferedReader(InputStreamReader(process.errorStream)).useLines { lines ->
                lines.forEach { stderr.append(it).append('\n') }
            }
        }
        outThread.start()
        errThread.start()
        val finished = try {
            process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (t: InterruptedException) {
            process.destroy()
            Thread.currentThread().interrupt()
            throw WorldAccessException("Shizuku 命令被中断", t)
        }
        if (!finished) {
            process.destroyForcibly()
            throw WorldAccessException("Shizuku 命令超时（${timeoutMs / 1000} 秒）")
        }
        outThread.join(5_000)
        errThread.join(5_000)
        return ShellResult(process.exitValue(), stdout.toString(), stderr.toString())
    }

    fun runChecked(command: String, timeoutMs: Long = 120_000): ShellResult {
        val result = run(command, timeoutMs)
        if (!result.ok) {
            throw WorldAccessException("命令执行失败 (${result.exitCode}): ${result.combinedOutput.take(400)}")
        }
        return result
    }
}
