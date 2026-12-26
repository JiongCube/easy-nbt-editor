package com.easynbt.editor.ui.screens

import com.easynbt.editor.ui.i18n.t

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.easynbt.editor.data.VanillaIconRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Browses the full vanilla texture/icon library bundled in assets/vanilla_icons/. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IconGalleryScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(t("全部", "All")) }
    var total by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        total = withContext(Dispatchers.IO) {
            VanillaIconRegistry.ensureLoaded(context)
            VanillaIconRegistry.all().size
        }
    }

    val results = remember(query, category, total) {
        val filtered = if (category == t("全部", "All")) VanillaIconRegistry.all()
        else VanillaIconRegistry.all().filter { it.first.startsWith("$category/") }
        val q = query.trim().lowercase()
        (if (q.isEmpty()) filtered else filtered.filter { it.first.contains(q) }).take(1200)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(t("原版图标库 · $total", "Vanilla icon gallery · $total")) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, t("返回", "Back")) }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(t("搜索图标，例如 diamond / chest / steve", "Search icons, e.g. diamond / chest / steve")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)
            ) {
                listOf(t("全部", "All"), "items", "blocks", "ui", "entity", "gui", "particle", "trims", "models")
                    .forEach { cat ->
                        FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(cat) })
                    }
            }
            Text(
                t("显示 ${results.size} / $total 个原版图标（来自 Mojang/bedrock-samples）", "Showing ${results.size} / $total vanilla icons (from Mojang/bedrock-samples)"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 76.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp)
            ) {
                items(results, key = { it.first }) { (key, file) ->
                    VanillaIconCell(key, file)
                }
            }
        }
    }
}

@Composable
private fun VanillaIconCell(key: String, file: String) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = file) {
        value = withContext(Dispatchers.IO) {
            VanillaIconRegistry.load(context, file)?.asImageBitmap()
        }
    }
    Column(
        Modifier.fillMaxWidth().padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = key,
                modifier = Modifier.size(40.dp),
                contentScale = ContentScale.Fit,
                filterQuality = FilterQuality.None
            )
        } else {
            Spacer(Modifier.size(40.dp))
        }
        Spacer(Modifier.height(2.dp))
        Text(
            key.substringAfterLast('/'),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
