package com.easynbt.editor.ui.screens

import com.easynbt.editor.ui.i18n.t

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.easynbt.editor.access.WorldSource
import com.easynbt.editor.ui.EditorViewModel
import com.easynbt.editor.ui.components.SectionCard

@Composable
fun HomeScreen(
    vm: EditorViewModel,
    onOpenWorld: (WorldSource) -> Unit,
    onOpenPresets: () -> Unit,
    onOpenBackups: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenIcons: () -> Unit
) {
    var pathDialog by remember { mutableStateOf(false) }
    var customPath by remember { mutableStateOf("") }
    var showSafety by remember { mutableStateOf(false) }
    val context = LocalContext.current

    val pickTree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.addSafRoot(uri)
    }

    LaunchedEffect(Unit) { vm.refreshWorlds() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text(t("简易 NBT 编辑器", "Easy NBT Editor"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(t("基岩版离线存档 · 安卓端 · 无作弊", "Bedrock offline worlds · Android · No cheats"), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onOpenAbout) { Icon(Icons.Filled.Info, contentDescription = t("关于", "About")) }
            }
            com.easynbt.editor.ui.i18n.LanguageSelector()
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                    Text(t("开始之前", "Before you start"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        t("请先完全退出 Minecraft，不要在联机/实时存档上编辑。打开时自动复制工作副本，保存前会保留编辑前备份。", "Quit Minecraft completely before editing. A working copy is opened and a pre-edit backup is kept on save."),
                        style = MaterialTheme.typography.bodySmall
                    )
                    TextButton(onClick = { showSafety = true }) { Text(t("查看完整安全说明", "Full safety notes")) }
                }
            }
        }

        item {
            SectionCard(title = t("存档访问", "World access")) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (vm.shizukuGranted) t("Shizuku 已连接 · 可直接读取游戏目录", "Shizuku connected · direct access to game folder")
                            else t("Shizuku 未授权 · 可选，用于访问 Android/data", "Shizuku not authorized · optional, for Android/data"),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (!vm.shizukuGranted) {
                        FilledTonalButton(onClick = { vm.requestShizuku() }) { Text(t("授权", "Authorize")) }
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
                    TextButton(onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                )
                            )
                        }
                    }) { Text(t("授予「所有文件访问」权限（共享目录模式需要）", "Grant All Files Access (needed for shared storage)")) }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { pickTree.launch(null) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(t("选择目录", "Choose folder"))
                    }
                    OutlinedButton(onClick = { pathDialog = true }) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(t("路径", "Path"))
                    }
                    IconButton(onClick = { vm.refreshWorlds() }) {
                        Icon(Icons.Filled.Refresh, contentDescription = t("刷新", "Refresh"))
                    }
                }
                if (vm.safRootUris().isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(t("已授权目录：${vm.safRootUris().size} 个", "Authorized folders: ${vm.safRootUris().size}"), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(t("发现的世界（${vm.worlds.size}）", "Worlds found (${vm.worlds.size})"), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (vm.scanning) LinearProgressIndicator(Modifier.fillMaxWidth().height(3.dp))
            }
        }

        if (vm.worlds.isEmpty() && !vm.scanning) {
            item {
                Card(shape = RoundedCornerShape(14.dp)) {
                    Column(Modifier.fillMaxWidth().padding(20.dp)) {
                        Text(t("还没有找到存档", "No worlds found"), style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            t("三种方式任选其一：\n", "Choose any of these three ways:\n") +
                                t("1. 安装并授权 Shizuku，直接读取游戏目录；\n", "1. Install and authorize Shizuku to read the game folder;\n") +
                                t("2. 点击「选择目录」用系统文件选择器选中 minecraftWorlds 或某个世界；\n", "2. Tap Choose folder and select minecraftWorlds or a world;\n") +
                                t("3. 把存档复制到 Download 后点「路径」输入完整路径。", "3. Copy the world to Download and tap Path to enter its full path."),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        items(vm.worlds, key = { it.id }) { world ->
            WorldCard(world = world, vm = vm, onOpen = { onOpenWorld(world) })
        }

        item {
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onOpenPresets, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Tune, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(t("预设库", "Presets"))
                }
                OutlinedButton(onClick = onOpenBackups, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Backup, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(t("备份", "Backups"))
                }
                OutlinedButton(onClick = onOpenIcons, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.GridOn, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(t("图标库", "Icon gallery"))
                }
            }
        }
    }

    if (pathDialog) {
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { pathDialog = false },
            title = { Text(t("输入存档目录路径", "Enter world folder path")) },
            text = {
                Column {
                    Text(t("适用于已复制到 Download 等共享目录的世界，需包含 level.dat 和 db/。", "For worlds copied to shared storage (e.g. Download); must contain level.dat and db/."),
                        style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = customPath,
                        onValueChange = { customPath = it; error = null },
                        label = { Text(t("完整路径", "Full path")) },
                        placeholder = { Text("/sdcard/Download/My World") },
                        singleLine = true
                    )
                    if (error != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val found = vm.inspectDirectPath(customPath.trim())
                    if (found != null) {
                        pathDialog = false
                        vm.refreshWorlds()
                        vm.toast = t("已找到：${found.displayName}", "Found: ${found.displayName}")
                    } else {
                        error = t("该路径下没有有效的基岩版存档", "No valid Bedrock world at this path")
                    }
                }) { Text(t("添加", "Add")) }
            },
            dismissButton = { TextButton(onClick = { pathDialog = false }) { Text(t("取消", "Cancel")) } }
        )
    }

    if (showSafety) {
        AlertDialog(
            onDismissRequest = { showSafety = false },
            title = { Text(t("离线编辑安全说明", "Offline editing safety")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(t("• 本工具直接修改存档数据，不依赖游戏内命令、Add-on 或任何作弊机制。", "• Edits world data directly; no in-game commands, Add-ons or cheats."), style = MaterialTheme.typography.bodySmall)
                    Text(t("• 编辑前请彻底退出 Minecraft（包括后台），否则数据库可能被占用或覆盖。", "• Quit Minecraft completely (including background) before editing to avoid DB lock or overwrite."), style = MaterialTheme.typography.bodySmall)
                    Text(t("• 本工具只在应用私有目录里打开工作副本，保存前生成编辑前快照备份；写回仅覆盖/新增 LevelDB 数据文件，不做删除。", "• Edits happen in a private working copy; write-back only overwrites/adds LevelDB data files."), style = MaterialTheme.typography.bodySmall)
                    Text(t("• 建议仅编辑单人离线世界；Realms 或联机世界请先手动复制一份完整备份。", "• Prefer single-player offline worlds; back up Realms / multiplayer worlds manually first."), style = MaterialTheme.typography.bodySmall)
                    Text(t("• 附魔默认限制在原版上限；32K 等超限数值需在编辑页主动开启「允许超限」。", "• Enchantments are capped at vanilla limits; enable Allow over-limit (32K) explicitly."), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { showSafety = false }) { Text(t("知道了", "Got it")) } }
        )
    }
}

@Composable
private fun WorldCard(world: WorldSource, vm: EditorViewModel, onOpen: () -> Unit) {
    Card(shape = RoundedCornerShape(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(world.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(3.dp))
                Text("${vm.accessLabel(world.accessKind)} · ${world.locationLabel}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(onClick = onOpen, enabled = !vm.busy) { Text(t("编辑", "Edit")) }
        }
    }
}
