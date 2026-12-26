package com.easynbt.editor.ui.screens

import com.easynbt.editor.ui.i18n.t

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.easynbt.core.nbt.NbtCompound
import com.easynbt.core.nbt.NbtFloat
import com.easynbt.core.nbt.NbtDouble
import com.easynbt.core.nbt.NbtList
import com.easynbt.core.world.Dimension
import com.easynbt.editor.ui.EditorViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class EntityEntry(
    val chunkX: Int, val chunkZ: Int, val dimension: Int,
    val isBlockEntity: Boolean, val nbt: NbtCompound
) {
    val id: String get() = nbt.getString("id") ?: "?"
    val displayName: String get() = entityName(id)
    val posText: String get() = posText(nbt.getList("Pos"))
}

/** Lists entities and block entities near the player and opens their NBT for editing. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntityScreen(vm: EditorViewModel, onBack: () -> Unit) {
    val session = vm.session ?: run { LaunchedEffect(Unit) { onBack() }; return }
    var entries by remember { mutableStateOf<List<EntityEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var editing by remember { mutableStateOf<EntityEntry?>(null) }

    LaunchedEffect(session) {
        val loaded = withContext(Dispatchers.Default) {
            val playerPos = readPos(session.root.getList("Pos"))
            val cx = (playerPos?.get(0)?.toInt() ?: 0) shr 4
            val cz = (playerPos?.get(2)?.toInt() ?: 0) shr 4
            val result = ArrayList<EntityEntry>()
            for (dim in intArrayOf(Dimension.OVERWORLD, Dimension.NETHER, Dimension.END)) {
                for (dx in -2..2) for (dz in -2..2) {
                    val x = cx + dx
                    val z = cz + dz
                    session.chunkReader.getBlockEntities(x, z, dim).forEach { be ->
                        result.add(EntityEntry(x, z, dim, true, be))
                    }
                    session.chunkReader.getEntities(x, z, dim).forEach { e ->
                        result.add(EntityEntry(x, z, dim, false, e))
                    }
                }
            }
            result
        }
        entries = loaded
        loading = false
    }

    val current = editing
    if (current != null) {
        NbtEditorScreen(
            title = (if (current.isBlockEntity) t("方块实体 · ", "Block entity · ") else t("实体 · ", "Entity · ")) + current.displayName,
            root = current.nbt,
            onChanged = {
                // Write the edited record back to its chunk.
                val s = vm.session ?: return@NbtEditorScreen
                if (current.isBlockEntity) {
                    s.writeBlockEntities(current.chunkX, current.chunkZ, current.dimension,
                        entries.filter { it.isBlockEntity && it.chunkX == current.chunkX && it.chunkZ == current.chunkZ && it.dimension == current.dimension }.map { it.nbt })
                } else {
                    s.writeEntities(current.chunkX, current.chunkZ, current.dimension,
                        entries.filter { !it.isBlockEntity && it.chunkX == current.chunkX && it.chunkZ == current.chunkZ && it.dimension == current.dimension }.map { it.nbt })
                }
            },
            onBack = { editing = null }
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(t("实体与方块实体", "Entities & block entities")) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, t("返回", "Back")) }
                }
            )
        }
    ) { padding ->
        if (loading) {
            Column(Modifier.fillMaxSize().padding(padding), verticalArrangement = Arrangement.Center,
                horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                Text(t("扫描实体中…", "Scanning entities…"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Scaffold
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val blockEntities = entries.filter { it.isBlockEntity }
            val entities = entries.filter { !it.isBlockEntity }
            item {
                Text(t("方块实体（${blockEntities.size}）", "Block entities (${blockEntities.size})"), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.padding(2.dp))
            }
            items(blockEntities) { e ->
                EntityRow(e) { editing = e }
            }
            item {
                Spacer(Modifier.padding(6.dp))
                Text(t("实体（${entities.size}）", "Entities (${entities.size})"), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.padding(2.dp))
            }
            items(entities) { e ->
                EntityRow(e) { editing = e }
            }
            if (entries.isEmpty()) {
                item { Text(t("附近没有发现实体或方块实体。", "No nearby entities or block entities found."), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

@Composable
private fun EntityRow(e: EntityEntry, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(e.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(e.posText, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(t("编辑 ›", "Edit ›"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    }
}

private fun readPos(list: NbtList?): DoubleArray? {
    list ?: return null
    if (list.items.size < 3) return null
    return DoubleArray(3) { i ->
        when (val v = list.items[i]) {
            is NbtFloat -> v.value.toDouble()
            is NbtDouble -> v.value
            else -> 0.0
        }
    }
}

private fun posText(list: NbtList?): String {
    val p = readPos(list) ?: return t("坐标未知", "Coordinates unknown")
    return "(${p[0].toInt()}, ${p[1].toInt()}, ${p[2].toInt()})"
}

private fun entityName(id: String): String {
    val base = id.removePrefix("minecraft:")
    if (com.easynbt.editor.ui.i18n.I18n.isEnglish) {
        return base.replace('_', ' ').split(' ')
            .joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
    }
    return when (base) {
        "zombie" -> "僵尸"; "skeleton" -> "骷髅"; "creeper" -> "苦力怕"
        "spider" -> "蜘蛛"; "cave_spider" -> "洞穴蜘蛛"; "enderman" -> "末影人"
        "villager", "villager_v2" -> "村民"; "cow" -> "牛"; "pig" -> "猪"
        "sheep" -> "羊"; "chicken" -> "鸡"; "horse" -> "马"; "wolf" -> "狼"
        "cat" -> "猫"; "bat" -> "蝙蝠"; "bee" -> "蜜蜂"; "fish" -> "鱼"
        "salmon" -> "鲑鱼"; "squid" -> "鱿鱼"; "dolphin" -> "海豚"
        "item" -> "掉落物"; "xp_orb" -> "经验球"; "arrow" -> "箭"
        "chest_minecart" -> "箱子矿车"; "minecart" -> "矿车"; "boat" -> "船"
        "tnt" -> "TNT"; "falling_block" -> t("掉落方块", "Dropped block"); "player" -> t("玩家", "Players")
        "slime" -> "史莱姆"; "ghast" -> "恶魂"; "blaze" -> "烈焰人"
        "wither_skeleton" -> "凋灵骷髅"; "zombie_pigman" -> "僵尸猪灵"
        "piglin" -> "猪灵"; "hoglin" -> "疣猪兽"; "ender_dragon" -> "末影龙"
        "wither" -> "凋灵"; "iron_golem" -> "铁傀儡"; "snow_golem" -> "雪傀儡"
        "shulker" -> "潜影贝"; "guardian" -> "守卫者"; "elder_guardian" -> "远古守卫者"
        "camel" -> "骆驼"; "sniffer" -> "嗅探兽"; "armadillo" -> "犰狳"
        "Chest" -> "箱子"; "Furnace" -> "熔炉"; "Sign" -> "告示牌"
        "ShulkerBox" -> "潜影盒"; "Barrel" -> "木桶"; "Hopper" -> "漏斗"
        "EnderChest" -> "末影箱"; "EnchantTable" -> "附魔台"; "Bed" -> "床"
        "MobSpawner" -> "刷怪笼"; "Beacon" -> "信标"; "BrewingStand" -> "酿造台"
        "EndPortal" -> "末地传送门"; "PistonArm" -> "活塞臂"; "Dropper" -> "投掷器"
        "Dispenser" -> "发射器"; "Campfire" -> "营火"; "Lectern" -> "讲台"
        "Jukebox" -> "唱片机"; "NoteBlock" -> "音符盒"; "TrappedChest" -> "陷阱箱"
        else -> base
    }
}
