package com.easynbt.editor.ui.screens

import com.easynbt.editor.ui.i18n.t

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.easynbt.core.nbt.NbtByte
import com.easynbt.core.nbt.NbtCompound
import com.easynbt.core.nbt.NbtDouble
import com.easynbt.core.nbt.NbtFloat
import com.easynbt.core.nbt.NbtInt
import com.easynbt.core.nbt.NbtList
import com.easynbt.core.nbt.NbtLong
import com.easynbt.core.nbt.NbtShort
import com.easynbt.core.nbt.NbtString
import com.easynbt.core.nbt.NbtTag
import com.easynbt.core.nbt.NbtType
import com.easynbt.core.nbt.Snbt

/**
 * A fully editable NBT tree — the "no-frills / BTR-style" editor. Values can be
 * edited inline, entries added or deleted, and compounds/lists expanded. This is
 * the fallback surface for anything the visual editors don't cover (and is also
 * used for entity and block-entity NBT).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NbtEditorScreen(
    title: String,
    root: NbtCompound,
    onChanged: () -> Unit,
    onBack: () -> Unit,
    footer: (@Composable () -> Unit)? = null
) {
    var revision by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<EditTarget?>(null) }
    @Suppress("UNUSED_VARIABLE") val rev = revision

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, t("返回", "Back")) }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp)
        ) {
            item {
                Text(t("原始 NBT（可编辑）", "Raw NBT (editable)"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(t("${root.size} 个顶层键。点击值编辑，＋ 添加，🗑 删除。", "${root.size} top-level keys. Tap a value to edit, + to add, 🗑 to delete."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.padding(4.dp))
            }
            items(root.entries.entries.sortedBy { it.key }, key = { it.key }) { (k, v) ->
                EditableNode(
                    name = k, tag = v, depth = 0,
                    parentCompound = root, parentList = null, listIndex = -1,
                    onEdit = { editing = it },
                    onChange = { revision++; onChanged() }
                )
            }
            item {
                TextButton(onClick = { editing = EditTarget.AddCompound(root) }) {
                    Icon(Icons.Filled.Add, null, Modifier.width(18.dp))
                    Text(t(" 添加顶层键", " Add top-level key"))
                }
            }
            if (footer != null) item { footer() }
        }
    }

    editing?.let { target ->
        EditValueDialog(target, onDismiss = { editing = null }, onApply = {
            revision++; onChanged(); editing = null
        })
    }
}

sealed class EditTarget {
    data class Leaf(val parent: NbtCompound, val key: String, val tag: NbtTag) : EditTarget()
    data class ListLeaf(val list: NbtList, val index: Int, val tag: NbtTag) : EditTarget()
    data class AddCompound(val parent: NbtCompound) : EditTarget()
    data class AddList(val list: NbtList) : EditTarget()
}

@Composable
private fun EditableNode(
    name: String, tag: NbtTag, depth: Int,
    parentCompound: NbtCompound?, parentList: NbtList?, listIndex: Int,
    onEdit: (EditTarget) -> Unit,
    onChange: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val indent = (depth * 14).dp

    if (tag is NbtCompound || tag is NbtList) {
        Column {
            Row(
                Modifier.fillMaxWidth().padding(start = indent, top = 3.dp, bottom = 3.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(if (expanded) "▾" else "▸",
                    Modifier.clickable { expanded = !expanded }.width(18.dp))
                Text(name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.width(6.dp))
                val count = if (tag is NbtCompound) tag.size else (tag as NbtList).items.size
                Text(if (tag is NbtCompound) "{$count}" else "[$count]",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = {
                    when (tag) {
                        is NbtCompound -> onEdit(EditTarget.AddCompound(tag))
                        is NbtList -> onEdit(EditTarget.AddList(tag))
                    }
                }) { Icon(Icons.Filled.Add, t("添加", "Add"), Modifier.width(16.dp)) }
                IconButton(onClick = {
                    when {
                        parentCompound != null -> { parentCompound.remove(name); onChange() }
                        parentList != null -> { parentList.removeAt(listIndex); onChange() }
                    }
                }) { Icon(Icons.Filled.Delete, t("删除", "Delete"), Modifier.width(16.dp)) }
            }
            if (expanded) {
                when (tag) {
                    is NbtCompound -> tag.entries.entries.sortedBy { it.key }.forEach { (k, v) ->
                        EditableNode(k, v, depth + 1, tag, null, -1, onEdit, onChange)
                    }
                    is NbtList -> tag.items.forEachIndexed { index, v ->
                        EditableNode("[$index]", v, depth + 1, null, tag, index, onEdit, onChange)
                    }
                }
            }
        }
    } else {
        Row(
            Modifier.fillMaxWidth().padding(start = indent, top = 3.dp, bottom = 3.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("  ", Modifier.width(18.dp))
            Text("$name = ", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
            Text(
                Snbt.preview(tag),
                Modifier.clickable {
                    val target = when {
                        parentCompound != null -> EditTarget.Leaf(parentCompound, name, tag)
                        parentList != null -> EditTarget.ListLeaf(parentList, listIndex, tag)
                        else -> null
                    }
                    target?.let(onEdit)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.weight(1f))
            IconButton(onClick = {
                when {
                    parentCompound != null -> { parentCompound.remove(name); onChange() }
                    parentList != null -> { parentList.removeAt(listIndex); onChange() }
                }
            }) { Icon(Icons.Filled.Delete, t("删除", "Delete"), Modifier.width(16.dp)) }
        }
    }
}

@Composable
private fun EditValueDialog(target: EditTarget, onDismiss: () -> Unit, onApply: () -> Unit) {
    val existing = (target as? EditTarget.Leaf)?.tag ?: (target as? EditTarget.ListLeaf)?.tag
    val isAdd = target is EditTarget.AddCompound || target is EditTarget.AddList
    var name by remember(target) { mutableStateOf(if (target is EditTarget.Leaf) target.key else "") }
    var value by remember(target) { mutableStateOf(existing?.let { Snbt.preview(it, 2048) } ?: "") }
    var error by remember(target) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isAdd) t("添加节点", "Add node") else t("编辑值", "Edit value")) },
        text = {
            Column {
                if (isAdd) {
                    OutlinedTextField(value = name, onValueChange = { name = it },
                        label = { Text(t("键名", "Key")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.padding(4.dp))
                }
                OutlinedTextField(value = value, onValueChange = { value = it; error = null },
                    label = { Text(t("值", "Value")) }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.padding(4.dp))
                if (!isAdd && existing != null) {
                    Text(t("类型：${NbtType.name(existing.typeId)}（值会保持该类型）", "Type: ${NbtType.name(existing.typeId)} (value keeps this type)"),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text(t("新节点按文本推断类型（整数→Int，小数→Double，其余→String）", "New nodes infer type from text (integer→Int, decimal→Double, else String)"),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val err = applyEdit(target, name, value)
                if (err == null) onApply() else error = err
            }) { Text(t("确定", "OK")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("取消", "Cancel")) } }
    )
}

private fun applyEdit(target: EditTarget, name: String, valueText: String): String? {
    when (target) {
        is EditTarget.Leaf -> {
            val parsed = parseValue(valueText, target.tag.typeId)
                ?: return t("无法解析为 ${NbtType.name(target.tag.typeId)}", "Cannot parse as ${NbtType.name(target.tag.typeId)}")
            target.parent[target.key] = parsed
        }
        is EditTarget.ListLeaf -> {
            val parsed = parseValue(valueText, target.tag.typeId)
                ?: return t("无法解析为 ${NbtType.name(target.tag.typeId)}", "Cannot parse as ${NbtType.name(target.tag.typeId)}")
            if (target.index in target.list.items.indices) {
                target.list.items[target.index] = parsed
            }
        }
        is EditTarget.AddCompound -> {
            val key = name.trim()
            if (key.isEmpty()) return t("键名不能为空", "Key name cannot be empty")
            target.parent[key] = inferValue(valueText) ?: return t("无法解析值", "Cannot parse value")
        }
        is EditTarget.AddList -> {
            target.list.add(inferValue(valueText) ?: return t("无法解析值", "Cannot parse value"))
        }
    }
    return null
}

private fun parseValue(text: String, type: Int): NbtTag? = runCatching {
    when (type) {
        NbtType.BYTE -> NbtByte(text.trim().toInt().toByte())
        NbtType.SHORT -> NbtShort(text.trim().toInt().toShort())
        NbtType.INT -> NbtInt(text.trim().toInt())
        NbtType.LONG -> NbtLong(text.trim().removeSuffix("L").toLong())
        NbtType.FLOAT -> NbtFloat(text.trim().removeSuffix("f").toFloat())
        NbtType.DOUBLE -> NbtDouble(text.trim().removeSuffix("d").toDouble())
        NbtType.STRING -> NbtString(text)
        else -> null
    }
}.getOrNull()

private fun inferValue(text: String): NbtTag? {
    val t = text.trim()
    if (t.isEmpty()) return NbtString("")
    return runCatching { NbtInt(t.toInt()) }.getOrNull()
        ?: runCatching { NbtLong(t.removeSuffix("L").toLong()) }.getOrNull()
        ?: runCatching { NbtDouble(t.removeSuffix("d").toDouble()) }.getOrNull()
        ?: runCatching { NbtFloat(t.removeSuffix("f").toFloat()) }.getOrNull()
        ?: NbtString(t)
}
