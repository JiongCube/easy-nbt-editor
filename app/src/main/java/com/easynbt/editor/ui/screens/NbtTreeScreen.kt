package com.easynbt.editor.ui.screens

import com.easynbt.editor.ui.i18n.t

import androidx.compose.foundation.clickable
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.easynbt.core.nbt.NbtByte
import com.easynbt.core.nbt.NbtByteArray
import com.easynbt.core.nbt.NbtCompound
import com.easynbt.core.nbt.NbtDouble
import com.easynbt.core.nbt.NbtFloat
import com.easynbt.core.nbt.NbtInt
import com.easynbt.core.nbt.NbtIntArray
import com.easynbt.core.nbt.NbtList
import com.easynbt.core.nbt.NbtLong
import com.easynbt.core.nbt.NbtLongArray
import com.easynbt.core.nbt.NbtShort
import com.easynbt.core.nbt.NbtString
import com.easynbt.core.nbt.NbtTag
import com.easynbt.core.nbt.NbtType
import com.easynbt.core.nbt.Snbt
import com.easynbt.editor.ui.EditorViewModel

/** Read-only NBT tree for inspection and troubleshooting. */
@Composable
fun NbtTreeScreen(vm: EditorViewModel) {
    val session = vm.session ?: return
    @Suppress("UNUSED_VARIABLE") val rev = vm.revision
    var query by remember { mutableStateOf("") }
    val entries = session.root.entries.entries
        .filter { query.isBlank() || it.key.contains(query.trim(), ignoreCase = true) }
        .sortedBy { it.key }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        item {
            Text(t("~local_player 原始 NBT（只读）", "~local_player raw NBT (read-only)"), style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold)
            Text(t("共 ${session.root.size} 个顶层键。可视化编辑请回到「背包」和「玩家」页。", "${session.root.size} top-level keys. Return to Inventory / Player tabs for visual editing."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(t("筛选顶层键", "Filter top-level keys")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
        }
        items(entries, key = { it.key }) { (key, tag) ->
            NbtNode(name = key, tag = tag, depth = 0)
        }
    }
}

@Composable
private fun NbtNode(name: String, tag: NbtTag, depth: Int) {
    var expanded by remember { mutableStateOf(false) }
    val indent = (depth * 14).dp

    if (tag is NbtCompound || tag is NbtList) {
        val count = when (tag) {
            is NbtCompound -> tag.size
            else -> (tag as NbtList).items.size
        }
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(start = indent, top = 4.dp, bottom = 4.dp, end = 4.dp)
            ) {
                Text(if (expanded) "▾" else "▸", modifier = Modifier.width(18.dp))
                Text("$name ", fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodySmall)
                Text(if (tag is NbtCompound) "{compound · $count}" else "[list · $count]",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary)
            }
            if (expanded) {
                when (tag) {
                    is NbtCompound -> tag.entries.entries.sortedBy { it.key }.forEach { (k, v) ->
                        NbtNode(k, v, depth + 1)
                    }
                    is NbtList -> tag.items.forEachIndexed { index, v ->
                        NbtNode("[$index]", v, depth + 1)
                    }
                }
            }
        }
    } else {
        Row(modifier = Modifier.fillMaxWidth().padding(start = indent, top = 3.dp, bottom = 3.dp, end = 4.dp)) {
            Text("  ", modifier = Modifier.width(18.dp))
            Text("$name = ", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
            Text(Snbt.preview(tag), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(6.dp))
            Text(typeLabel(tag), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary)
        }
    }
}

private fun typeLabel(tag: NbtTag): String = when (tag) {
    is NbtByte -> "Byte"
    is NbtShort -> "Short"
    is NbtInt -> "Int"
    is NbtLong -> "Long"
    is NbtFloat -> "Float"
    is NbtDouble -> "Double"
    is NbtString -> "String"
    is NbtByteArray -> "ByteArray"
    is NbtIntArray -> "IntArray"
    is NbtLongArray -> "LongArray"
    else -> NbtType.name(tag.typeId)
}
