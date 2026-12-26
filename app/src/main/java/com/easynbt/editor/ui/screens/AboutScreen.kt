package com.easynbt.editor.ui.screens

import com.easynbt.editor.ui.i18n.t

import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.easynbt.editor.ui.components.SectionCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(t("关于", "About")) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = t("返回", "Back")) }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                com.easynbt.editor.ui.i18n.LanguageSelector()
            }
            item {
                SectionCard(title = t("简易 NBT 编辑器 · 0.3.0-alpha03", "Easy NBT Editor · 0.3.0-alpha03")) {
                    Text(
                        t("面向 Minecraft 基岩版安卓端的离线存档编辑器，定位类似 Blocktopograph（BTR）：", "Offline Bedrock world editor for Android, inspired by Blocktopograph (BTR):") +
                            t("可视化背包/附魔/预设编辑、多玩家切换、实体与方块实体编辑、2D 俯视图与 3D 体素视图、", "Visual inventory/enchantment/preset editing, multi-player switching, entity editing, 2D map and 3D voxel view,") +
                            t("世界工具（传送/区域替换/区块重置/超平坦）、8270 个原版图标，并可一键切换到原版 BTR 无 UI 原始模式。", "World tools (teleport / replace / chunk reset / superflat), 8270 vanilla icons, and a one-click BTR raw mode."),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(t("无作弊：不注入游戏进程，不使用命令 / Add-on / Script API，只读写存档 LevelDB。", "No cheats: no process injection, no commands / Add-ons / Script API; only offline LevelDB read/write."),
                        style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                }
            }
            item {
                SectionCard(title = t("使用流程", "How to use")) {
                    val steps = listOf(
                        t("1. 完全退出 Minecraft（避免数据库占用）。", "1. Quit Minecraft completely (avoid DB lock)."),
                        t("2. 通过 Shizuku、SAF 文件选择器或共享目录路径打开世界。", "2. Open a world via Shizuku, SAF folder picker or shared storage path."),
                        t("3. 在「背包」页点击格子修改物品、数量、附魔、属性或套用预设。", "3. In the Inventory tab, tap a slot to edit item, count, enchantments, attributes or apply a preset."),
                        t("4. 点击右上角保存图标：先生成编辑前备份，再把修改写回原存档。", "4. Tap the Save icon: a pre-edit backup is created before changes are written back."),
                        t("5. 重新进入游戏查看结果；如需回退，可在「备份」页导出 ZIP 后恢复。", "5. Relaunch Minecraft to check; to roll back, export or restore a ZIP in Backups.")
                    )
                    steps.forEach {
                        Text(it, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
            item {
                SectionCard(title = t("开源组件与数据来源", "Open-source components & data sources")) {
                    val lines = listOf(
                        t("• HiveGamesOSS/leveldb-mcpe-java — 纯 Java MCPE LevelDB（Apache-2.0），已内置并移除 JNI Snappy 分支", "• HiveGamesOSS/leveldb-mcpe-java — pure Java MCPE LevelDB (Apache-2.0), JNI Snappy removed"),
                        t("• PrismarineJS/minecraft-data — 基岩版 1.26.70 物品 ID 列表（MIT）", "• PrismarineJS/minecraft-data — Bedrock 1.26.70 item IDs (MIT)"),
                        t("• Mojang/bedrock-samples — 语言文件、物品/方块/UI 原版纹理（MIT），已内置 8270 个图标", "• Mojang/bedrock-samples — language files & vanilla textures (MIT), 8270 icons bundled"),
                        t("• RikkaApps/Shizuku — ADB 级文件访问（Apache-2.0）", "• RikkaApps/Shizuku — ADB-level file access (Apache-2.0)"),
                        "• Jetpack Compose / Kotlin / kotlinx.serialization — Apache-2.0"
                    )
                    lines.forEach {
                        Text(it, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
            item {
                SectionCard(title = t("免责声明", "Disclaimer")) {
                    Text(
                        t("修改存档有风险。请始终自行备份重要世界；本软件按「原样」提供，不附带任何担保。", "Editing worlds carries risk. Always back up important worlds; provided as-is without warranty.") +
                            t("不是 Mojang 或 Microsoft 的官方产品，与 Minecraft 商标无关联。", "Not affiliated with Mojang or Microsoft; not an official Minecraft product."),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}
