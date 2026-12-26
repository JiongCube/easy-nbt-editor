package com.easynbt.editor.access

import android.net.Uri

enum class AccessKind { SHIZUKU, SAF, DIRECT }

/**
 * A single Bedrock world directory discovered through one of the access channels.
 *
 * [path] is set for [AccessKind.SHIZUKU] and [AccessKind.DIRECT];
 * [treeUri] is set for [AccessKind.SAF].
 */
data class WorldSource(
    val id: String,
    val displayName: String,
    val locationLabel: String,
    val sizeBytes: Long = 0L,
    val accessKind: AccessKind,
    val path: String? = null,
    val treeUri: Uri? = null,
    val lastModified: Long = 0L
) {
    val isShizuku: Boolean get() = accessKind == AccessKind.SHIZUKU
}

data class ShellResult(val exitCode: Int, val stdout: String, val stderr: String) {
    val ok: Boolean get() = exitCode == 0
    val combinedOutput: String get() = if (stderr.isBlank()) stdout else "$stdout\n$stderr"
}

/** Thrown when a world cannot be opened or safely written back. */
class WorldAccessException(message: String, cause: Throwable? = null) : Exception(message, cause)
