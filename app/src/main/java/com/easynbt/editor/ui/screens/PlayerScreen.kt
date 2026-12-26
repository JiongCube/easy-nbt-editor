package com.easynbt.editor.ui.screens

import com.easynbt.editor.ui.i18n.t

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import com.easynbt.core.player.PlayerFields
import com.easynbt.editor.ui.EditorViewModel
import com.easynbt.editor.ui.components.SectionCard

@Composable
fun PlayerScreen(vm: EditorViewModel) {
    val session = vm.session ?: return
    @Suppress("UNUSED_VARIABLE") val rev = vm.revision
    val views = PlayerFields.describe(session.root)
    val players = vm.playerOptions()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (players.size > 1) {
            item {
                SectionCard(title = t("玩家", "Players"), subtitle = t("切换到不同玩家（本机 / 其他玩家）进行编辑", "Switch between local and other players")) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        players.forEach { (key, label) ->
                            FilterChip(
                                selected = key == vm.activePlayerKey,
                                onClick = { vm.switchPlayer(key) },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }
        }

        item {
            SectionCard(title = t("玩家常用字段", "Common player fields"), subtitle = t("仅编辑存档中已存在的字段，并保持原 NBT 数值类型", "Edits existing fields only, preserving NBT numeric types")) {
                views.forEach { view ->
                    var input by remember(view.field.key, rev) { mutableStateOf(view.valueText) }
                    var error by remember(view.field.key, rev) { mutableStateOf<String?>(null) }
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (com.easynbt.editor.ui.i18n.I18n.isEnglish) view.field.labelEn else view.field.labelZh,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            if (view.present) SmallType(view.typeName.orEmpty())
                        }
                        Text(view.field.hintZh, style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = input,
                                onValueChange = { input = it; error = null },
                                enabled = view.present,
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    val result = vm.setPlayerField(view.field, input)
                                    error = result.exceptionOrNull()?.message
                                },
                                enabled = view.present
                            ) { Text(t("应用", "Apply")) }
                        }
                        if (error != null) {
                            Text(error!!, color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        item {
            val info = session.worldInfo
            SectionCard(title = t("世界信息（level.dat）", "World info (level.dat)")) {
                if (info == null) {
                    Text(t("无法读取 level.dat", "Cannot read level.dat"), style = MaterialTheme.typography.bodySmall)
                } else {
                    InfoLine(t("世界名称", "World name"), info.levelName ?: "—")
                    InfoLine(t("游戏模式", "Game mode"), info.gameType?.let { modeName(it) } ?: "—")
                    InfoLine(t("存储版本", "Storage version"), info.storageVersion?.toString() ?: "—")
                    InfoLine(t("种子", "Seed"), info.randomSeed?.toString() ?: "—")
                }
                Spacer(Modifier.height(8.dp))
                Text("存档中的玩家键：${session.playerKeys.joinToString("、")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun modeName(code: Int): String = when (code) {
    0 -> t("生存", "Survival")
    1 -> t("创造", "Creative")
    2 -> t("冒险", "Adventure")
    3 -> t("旁观", "Spectator")
    else -> t("未知 ($code)", "Unknown ($code)")
}

@Composable
private fun SmallType(type: String) {
    Text("[$type]", style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
    }
}
