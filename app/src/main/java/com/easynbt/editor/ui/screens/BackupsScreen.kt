package com.easynbt.editor.ui.screens

import com.easynbt.editor.ui.i18n.t

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.easynbt.editor.access.WorldSource
import com.easynbt.editor.ui.EditorViewModel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupsScreen(vm: EditorViewModel, onBack: () -> Unit) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm.toast) { vm.toast?.let { snackbar.showSnackbar(it); vm.toast = null } }
    LaunchedEffect(Unit) { vm.refreshWorlds() }
    val backups = vm.repo.listBackups()
    val worlds = vm.worlds
    var restoreTarget by remember { mutableStateOf<Pair<File, WorldSource>?>(null) }

    val exportZip = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val target = vm.lastExportBackup ?: return@rememberLauncherForActivityResult
        runCatching {
            vm.repo.context.contentResolver.openOutputStream(uri)?.use { out ->
                ZipOutputStream(out).use { zip ->
                    target.walkTopDown().filter { it.isFile }.forEach { file ->
                        val entryName = target.name + "/" + file.relativeTo(target).path
                        zip.putNextEntry(ZipEntry(entryName))
                        file.inputStream().use { it.copyTo(zip, 64 * 1024) }
                        zip.closeEntry()
                    }
                }
            }
            vm.toast = t("备份已导出为 ZIP", "Backup exported as ZIP")
        }.onFailure { vm.toast = t("导出失败：${it.message}", "Export failed: ${it.message}") }
    }

    val importZip = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importBackupZip(uri)
    }

    if (restoreTarget != null) {
        val (backup, target) = restoreTarget!!
        AlertDialog(
            onDismissRequest = { restoreTarget = null },
            title = { Text(t("确认恢复备份", "Confirm backup restore")) },
            text = {
                Column {
                    Text(
                        t("将把「${backup.name}」覆盖写回存档「${target.displayName}」。", "Overwrite world '${target.displayName}' with backup '${backup.name}'?"),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        t("恢复前会自动为当前存档创建一份保护快照，随时可以再恢复回来。请确认 Minecraft 已完全退出。", "A protective snapshot of the current world is created automatically. Make sure Minecraft is fully closed."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.restoreBackup(backup, target)
                    restoreTarget = null
                }) { Text(t("恢复", "Restore"), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { restoreTarget = null }) { Text(t("取消", "Cancel")) } }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(t("备份与恢复", "Backups & restore")) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = t("返回", "Back"))
                    }
                },
                actions = {
                    IconButton(onClick = { importZip.launch(arrayOf("application/zip")) }) {
                        Icon(Icons.Filled.Upload, contentDescription = t("导入 ZIP 备份", "Import ZIP backup"))
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Card(shape = RoundedCornerShape(12.dp)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Text(t("每次保存前自动创建", "Created automatically before every save"), style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            t("备份是打开存档时生成的编辑前完整快照，保存在应用私有目录。可一键恢复到原存档，也可导出 ZIP 长期保存或从 ZIP 导入。", "Snapshots taken when a world is opened. One-click restore, ZIP export and ZIP import are supported."),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { importZip.launch(arrayOf("application/zip")) }) {
                            Icon(Icons.Filled.Upload, contentDescription = null)
                            Text(t("  导入 ZIP 备份", "  Import ZIP backup"))
                        }
                    }
                }
            }
            if (backups.isEmpty()) {
                item {
                    Text(t("暂无备份。保存一次存档后会出现在这里。", "No backups yet. Save a world once to create one."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(backups, key = { it.name }) { backup ->
                val guessed = vm.repo.guessBackupWorld(backup, worlds)
                Card(shape = RoundedCornerShape(12.dp)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(backup.name, style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold)
                                Text(
                                    dateLabel(backup) + " · " + sizeLabel(backup) +
                                        if (guessed != null) " · ${guessed.displayName}" else t(" · 目标需选择", " · Target to choose"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                vm.lastExportBackup = backup
                                exportZip.launch(backup.name + ".zip")
                            }) {
                                Icon(Icons.Filled.Download, contentDescription = null)
                                Text(t(" 导出", " Export"))
                            }
                            OutlinedButton(
                                onClick = {
                                    val target = guessed ?: worlds.firstOrNull()
                                    if (target != null) restoreTarget = backup to target
                                    else vm.toast = t("未找到可恢复的存档，请先打开该世界并授权", "No matching world found; open and grant access first")
                                },
                                enabled = worlds.isNotEmpty()
                            ) {
                                Icon(Icons.Filled.Restore, contentDescription = null)
                                Text(t(" 恢复", " Restore"))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun dateLabel(dir: File): String = runCatching {
    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(Date(dir.lastModified()))
}.getOrDefault(t("未知时间", "Unknown time"))

private fun sizeLabel(dir: File): String {
    val bytes = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    return if (bytes >= 1024 * 1024) "%.1f MB".format(bytes / (1024.0 * 1024.0))
    else "%.1f KB".format(bytes / 1024.0)
}
