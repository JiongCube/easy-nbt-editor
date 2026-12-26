package com.easynbt.editor.ui.screens

import com.easynbt.editor.ui.i18n.t

import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.PrimaryTabRow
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
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.easynbt.core.preset.ItemPreset
import com.easynbt.editor.ui.EditorViewModel
import com.easynbt.editor.ui.components.SmallTag

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PresetLibraryScreen(vm: EditorViewModel, onBack: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm.toast) {
        vm.toast?.let { snackbar.showSnackbar(it); vm.toast = null }
    }

    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            vm.repo.context.contentResolver.openInputStream(uri)?.use { input ->
                val count = vm.presetStore.importJson(input.bufferedReader(Charsets.UTF_8).readText())
                vm.toast = t("已导入 $count 个预设", "Imported $count presets")
            }
        }.onFailure { vm.toast = t("导入失败：${it.message}", "Import failed: ${it.message}") }
    }
    val exportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            vm.repo.context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(vm.presetStore.exportUserJson().toByteArray(Charsets.UTF_8))
            }
            vm.toast = t("已导出自定义预设", "Custom preset exported")
        }.onFailure { vm.toast = t("导出失败：${it.message}", "Export failed: ${it.message}") }
    }

    val list = if (tab == 0) vm.builtInPresets else vm.presetStore.userOnly()

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(t("一键预设库", "One-click presets")) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = t("返回", "Back")) }
                },
                actions = {
                    IconButton(onClick = { importPicker.launch(arrayOf("application/json", "text/plain")) }) {
                        Icon(Icons.Filled.Upload, contentDescription = t("导入预设", "Import presets"))
                    }
                    IconButton(onClick = { exportPicker.launch("easynbt_presets.json") }) {
                        Icon(Icons.Filled.Download, contentDescription = t("导出预设", "Export presets"))
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            PrimaryTabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 },
                    text = { Text(t("内置 (${vm.builtInPresets.size})", "Built-in (${vm.builtInPresets.size})")) })
                Tab(selected = tab == 1, onClick = { tab = 1 },
                    text = { Text(t("自定义 (${vm.presetStore.userOnly().size})", "Custom (${vm.presetStore.userOnly().size})")) })
            }
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(list, key = { it.id }) { preset ->
                    PresetCard(preset = preset, onDelete = if (tab == 1) {
                        { vm.presetStore.delete(preset.id); vm.toast = t("已删除预设", "Preset deleted") }
                    } else null)
                }
            }
        }
    }
}

@Composable
private fun PresetCard(preset: ItemPreset, onDelete: (() -> Unit)?) {
    Card(shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(preset.nameZh, style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                SmallTag(categoryLabel(preset.category))
                if (onDelete != null) {
                    IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, contentDescription = t("删除", "Delete")) }
                }
            }
            if (preset.descZh.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(preset.descZh, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (preset.fillAllCompatible) SmallTag(t("全部兼容附魔", "All compatible enchantments"), highlight = true)
                if (preset.entries.isNotEmpty()) SmallTag(t("${preset.entries.size} 项指定附魔", "${preset.entries.size} specified enchantments"))
                if (preset.fixedLevel != null) SmallTag(t("等级固定 ${preset.fixedLevel}", "Level locked to ${preset.fixedLevel}"))
                if (preset.unbreakable == true) SmallTag(t("不可破坏", "Unbreakable"))
                if (preset.keepOnDeath == true) SmallTag(t("死亡不掉落", "Keep on Death"))
                if (preset.itemLock != null && preset.itemLock!! > 0) SmallTag(t("槽位锁定 ${preset.itemLock}", "Slot lock: ${preset.itemLock}"))
            }
        }
    }
}

private fun categoryLabel(cat: String): String = when (cat) {
    "combo" -> t("组合", "Combined")
    "enchant" -> t("附魔", "Enchantments")
    "property" -> t("属性", "Attributes")
    "custom" -> t("自定义", "Custom")
    else -> cat
}
