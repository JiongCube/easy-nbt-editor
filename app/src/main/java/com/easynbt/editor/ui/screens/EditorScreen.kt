package com.easynbt.editor.ui.screens

import com.easynbt.editor.ui.i18n.t

import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import com.easynbt.editor.ui.EditorViewModel
import com.easynbt.editor.ui.components.ItemIcon

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    vm: EditorViewModel,
    onBack: () -> Unit,
    onOpenMap: () -> Unit,
    onOpenEntities: () -> Unit,
    onOpenTools: () -> Unit,
    onOpenStructure: () -> Unit
) {
    val session = vm.session
    if (session == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    if (vm.btrRawMode) {
        BtrRawScreen(vm, onBack = onBack, onSwitchToVisual = { vm.btrRawMode = false })
        return
    }
    var tab by remember { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm.toast) {
        vm.toast?.let { snackbar.showSnackbar(it); vm.toast = null }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(session.source.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (session.dirty) t("有未保存的更改", "Unsaved changes") else t("已同步", "Synced"),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (session.dirty) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = t("返回", "Back")) }
                },
                actions = {
                    IconButton(onClick = onOpenTools) {
                        Icon(Icons.Filled.Build, contentDescription = t("世界工具", "World tools"))
                    }
                    IconButton(onClick = onOpenStructure) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = t("结构工具", "Structure tools"))
                    }
                    IconButton(onClick = { vm.btrRawMode = true }) {
                        Icon(Icons.Filled.Code, contentDescription = t("BTR 原始模式", "BTR raw mode"))
                    }
                    IconButton(onClick = onOpenEntities) {
                        Icon(Icons.Filled.Groups, contentDescription = t("实体与方块实体", "Entities & block entities"))
                    }
                    IconButton(onClick = onOpenMap) {
                        Icon(Icons.Filled.Map, contentDescription = t("世界地图", "World map"))
                    }
                    IconButton(onClick = { vm.undo() }, enabled = vm.canUndo) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = t("撤销", "Undo"))
                    }
                    IconButton(onClick = { vm.saveWorld() }, enabled = !vm.busy) {
                        Icon(Icons.Filled.Save, contentDescription = t("保存并写回", "Save & write back"))
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            PrimaryTabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 },
                    text = { Text(t("背包", "Inventory")) }, icon = { ItemIcon("_ui_chest", Modifier.size(22.dp)) })
                Tab(selected = tab == 1, onClick = { tab = 1 },
                    text = { Text(t("玩家", "Players")) }, icon = { ItemIcon("_ui_player", Modifier.size(22.dp)) })
                Tab(selected = tab == 2, onClick = { tab = 2 },
                    text = { Text("原始 NBT") }, icon = { ItemIcon("_ui_book", Modifier.size(22.dp)) })
            }
            when (tab) {
                0 -> InventoryTab(vm)
                1 -> PlayerScreen(vm)
                2 -> NbtEditorScreen(
                    title = t("${session.activePlayerKey} · 原始 NBT", "${session.activePlayerKey} · Raw NBT"),
                    root = session.root,
                    onChanged = { vm.markNbtEdited() },
                    onBack = { tab = 0 }
                )
            }
        }
    }
}
