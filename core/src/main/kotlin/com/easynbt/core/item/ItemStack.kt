package com.easynbt.core.item

import com.easynbt.core.nbt.NbtByte
import com.easynbt.core.nbt.NbtCompound
import com.easynbt.core.nbt.NbtList
import com.easynbt.core.nbt.NbtShort
import com.easynbt.core.nbt.NbtString
import com.easynbt.core.nbt.NbtTag
import com.easynbt.core.nbt.NbtType
import com.easynbt.core.nbt.asIntOrNull

/**
 * Thin, defensive wrapper around one Bedrock item compound, e.g.
 *
 * ```
 * { Name: "minecraft:diamond_sword", Count: 1b, Damage: 0s, Slot: 0b, WasPickedUp: 0b,
 *   tag: { ench: [ { id: 9s, lvl: 5s } ], display: { Name: "..." }, Unbreakable: 1b } }
 * ```
 *
 * All edits mutate [nbt] in place and preserve the original numeric tag types
 * (Byte/Short/Int) so the game keeps accepting the save. Unknown keys are left
 * untouched.
 */
class ItemStack(val nbt: NbtCompound) {

    companion object {
        const val KEY_NAME = "Name"
        const val KEY_COUNT = "Count"
        const val KEY_DAMAGE = "Damage"
        const val KEY_SLOT = "Slot"
        const val KEY_TAG = "tag"
        const val KEY_ENCH = "ench"
        const val KEY_DISPLAY = "display"
        const val KEY_LORE = "Lore"

        const val MAX_COUNT = 127 // stored as a signed byte
        const val MAX_LEVEL = 32767 // stored as a signed short — the classic "32k"

        const val KEY_UNBREAKABLE = "Unbreakable"
        const val KEY_KEEP_ON_DEATH_MODERN = "minecraft:keep_on_death"
        const val KEY_KEEP_ON_DEATH_LEGACY = "KeepOnDeath"
        const val KEY_ITEM_LOCK_MODERN = "minecraft:item_lock"
        const val KEY_ITEM_LOCK_LEGACY = "ItemLock"

        /** Builds a fresh item compound. [slot] is included only when non-null. */
        fun create(id: String, count: Int = 1, data: Int = 0, slot: Int? = null): ItemStack {
            val c = NbtCompound()
            c.putString(KEY_NAME, id)
            c.putByte(KEY_COUNT, count.coerceIn(0, MAX_COUNT))
            c.putShort(KEY_DAMAGE, data)
            if (slot != null) c.putByte(KEY_SLOT, slot)
            c.putByte("WasPickedUp", 0)
            return ItemStack(c)
        }

        /** Empty slot in the exact shape the game writes for unused slots. */
        fun empty(slot: Int? = null): ItemStack {
            val c = NbtCompound()
            c.putString(KEY_NAME, "")
            c.putByte(KEY_COUNT, 0)
            c.putShort(KEY_DAMAGE, 0)
            if (slot != null) c.putByte(KEY_SLOT, slot)
            c.putByte("WasPickedUp", 0)
            return ItemStack(c)
        }

        /** Extracts the text out of a Bedrock JSON display name when possible. */
        fun plainName(raw: String): String {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("{")) return raw
            val m = Regex("\"text\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"").find(trimmed) ?: return raw
            return m.groupValues[1]
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
                .replace("\\n", "\n")
        }
    }

    /** Item identifier (`minecraft:diamond_sword`), empty for an empty slot. */
    val itemId: String
        get() {
            val name = nbt.getString(KEY_NAME)
            if (!name.isNullOrEmpty()) return name
            val legacy = nbt["id"]?.asIntOrNull()
            return if (legacy != null) "legacy:$legacy" else ""
        }

    val isPresent: Boolean get() = itemId.isNotEmpty() && count > 0

    var count: Int
        get() = ((nbt[KEY_COUNT]?.asIntOrNull() ?: 0) and 0xFF).coerceIn(0, MAX_COUNT)
        set(value) {
            nbt.putNumberPreservingType(KEY_COUNT, value.coerceIn(0, MAX_COUNT), NbtType.BYTE)
        }

    /** Metadata / data value (e.g. wool colour). Sometimes called "Damage". */
    var dataValue: Int
        get() = (nbt[KEY_DAMAGE]?.asIntOrNull() ?: 0) and 0xFFFF
        set(value) {
            nbt.putNumberPreservingType(KEY_DAMAGE, value.coerceIn(0, 0xFFFF), NbtType.SHORT)
        }

    val tag: NbtCompound? get() = nbt.getCompound(KEY_TAG)

    private fun ensureTag(): NbtCompound {
        val existing = tag
        if (existing != null) return existing
        val created = NbtCompound()
        nbt[KEY_TAG] = created
        return created
    }

    /** Removes `tag` only when it became completely empty. */
    private fun cleanupTag() {
        val t = tag ?: return
        if (t.isEmpty()) nbt.remove(KEY_TAG)
    }

    // ---- display name & lore ------------------------------------------------

    /** Raw `tag.display.Name` (may be a JSON text component or plain text). */
    val rawCustomName: String?
        get() = (tag?.getCompound(KEY_DISPLAY))?.getString(KEY_NAME)?.takeIf { it.isNotEmpty() }

    val customName: String?
        get() = rawCustomName?.let { plainName(it) }?.takeIf { it.isNotEmpty() }

    fun setCustomName(name: String?) {
        val display = tag?.getCompound(KEY_DISPLAY)
        if (name.isNullOrEmpty()) {
            display?.remove(KEY_NAME)
            if (display != null && display.isEmpty()) tag?.remove(KEY_DISPLAY)
            cleanupTag()
            return
        }
        ensureTag().let { t ->
            val d = t.getCompound(KEY_DISPLAY) ?: NbtCompound().also { t[KEY_DISPLAY] = it }
            d.putString(KEY_NAME, name)
        }
    }

    fun lore(): List<String> {
        val list = (tag?.getCompound(KEY_DISPLAY))?.getList(KEY_LORE) ?: return emptyList()
        return list.items.mapNotNull { (it as? NbtString)?.value }
    }

    fun setLore(lines: List<String>) {
        val display = tag?.getCompound(KEY_DISPLAY)
        val cleaned = lines.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) {
            display?.remove(KEY_LORE)
            if (display != null && display.isEmpty()) tag?.remove(KEY_DISPLAY)
            cleanupTag()
            return
        }
        ensureTag().let { t ->
            val d = t.getCompound(KEY_DISPLAY) ?: NbtCompound().also { t[KEY_DISPLAY] = it }
            val list = NbtList(NbtType.STRING)
            cleaned.forEach { list.add(NbtString(it)) }
            d[KEY_LORE] = list
        }
    }

    // ---- enchantments -------------------------------------------------------

    data class Enchant(val id: Int, val level: Int) {
        val def: EnchantDef? get() = Enchantments.byId(id)
    }

    private fun enchantList(): NbtList? = tag?.getList(KEY_ENCH)

    fun enchantments(): List<Enchant> {
        val list = enchantList() ?: return emptyList()
        val out = ArrayList<Enchant>()
        for (entry in list.items) {
            val c = entry as? NbtCompound ?: continue
            val id = c["id"]?.asIntOrNull() ?: continue
            val lvl = c["lvl"]?.asIntOrNull() ?: continue
            out.add(Enchant(id, lvl))
        }
        return out
    }

    fun enchantLevel(id: Int): Int? = enchantments().firstOrNull { it.id == id }?.level

    /**
     * Adds or updates an enchantment. Levels are clamped to `1..32767`.
     * Existing `id`/`lvl` tags keep their original numeric type; new ones are
     * written as Short because that is what Bedrock uses for `tag.ench`.
     */
    fun setEnchantment(id: Int, level: Int) {
        val safeLevel = level.coerceIn(1, MAX_LEVEL)
        val t = ensureTag()
        val existing = t.getList(KEY_ENCH)
        val list: NbtList = if (existing != null && (existing.items.isEmpty() || existing.elementType == NbtType.COMPOUND)) {
            existing
        } else {
            // Rebuild malformed / foreign-typed lists from what we could read.
            val rebuilt = NbtList(NbtType.COMPOUND)
            for (e in enchantments()) {
                val c = NbtCompound()
                c.putShort("id", e.id)
                c.putShort("lvl", e.level)
                rebuilt.add(c)
            }
            t[KEY_ENCH] = rebuilt
            rebuilt
        }
        val found = list.items.firstOrNull { entry ->
            (entry as? NbtCompound)?.get("id")?.asIntOrNull() == id
        } as? NbtCompound
        if (found != null) {
            found.putNumberPreservingType("lvl", safeLevel, NbtType.SHORT)
            return
        }
        val entry = NbtCompound()
        entry.putShort("id", id)
        entry.putShort("lvl", safeLevel)
        list.add(entry)
    }

    fun removeEnchantment(id: Int) {
        val t = tag ?: return
        val list = t.getList(KEY_ENCH) ?: return
        list.items.removeAll { (it as? NbtCompound)?.get("id")?.asIntOrNull() == id }
        if (list.items.isEmpty()) t.remove(KEY_ENCH)
        cleanupTag()
    }

    fun clearEnchantments() {
        val t = tag ?: return
        t.remove(KEY_ENCH)
        cleanupTag()
    }

    // ---- properties ("其它属性") -------------------------------------------

    var unbreakable: Boolean
        get() = tag?.get(KEY_UNBREAKABLE)?.let { asBool(it) } ?: false
        set(value) {
            if (!value) {
                tag?.remove(KEY_UNBREAKABLE)
                cleanupTag()
            } else {
                ensureTag().putByte(KEY_UNBREAKABLE, 1)
            }
        }

    val keepOnDeath: Boolean
        get() {
            val t = tag ?: return false
            return (t[KEY_KEEP_ON_DEATH_MODERN] ?: t[KEY_KEEP_ON_DEATH_LEGACY])?.let { asBool(it) } ?: false
        }

    fun setKeepOnDeath(value: Boolean) {
        if (!value) {
            tag?.remove(KEY_KEEP_ON_DEATH_MODERN)
            tag?.remove(KEY_KEEP_ON_DEATH_LEGACY)
            cleanupTag()
            return
        }
        val t = ensureTag()
        val key = when {
            t.contains(KEY_KEEP_ON_DEATH_LEGACY) && !t.contains(KEY_KEEP_ON_DEATH_MODERN) -> KEY_KEEP_ON_DEATH_LEGACY
            else -> KEY_KEEP_ON_DEATH_MODERN
        }
        t.putByte(key, 1)
    }

    /**
     * 0 = not locked, 1 = locked in slot (cannot be taken out),
     * 2 = locked in inventory (stays in the inventory).
     */
    val itemLock: Int
        get() {
            val t = tag ?: return 0
            val raw = t[KEY_ITEM_LOCK_MODERN] ?: t[KEY_ITEM_LOCK_LEGACY] ?: return 0
            return when (raw) {
                is NbtString -> when (raw.value) {
                    "lock_in_slot" -> 1
                    "lock_in_inventory" -> 2
                    else -> 0
                }
                else -> (raw.asIntOrNull() ?: 0).coerceIn(0, 2)
            }
        }

    fun setItemLock(mode: Int) {
        val safe = mode.coerceIn(0, 2)
        if (safe == 0) {
            tag?.remove(KEY_ITEM_LOCK_MODERN)
            tag?.remove(KEY_ITEM_LOCK_LEGACY)
            cleanupTag()
            return
        }
        val t = ensureTag()
        val key = if (t.contains(KEY_ITEM_LOCK_LEGACY) && !t.contains(KEY_ITEM_LOCK_MODERN)) {
            KEY_ITEM_LOCK_LEGACY
        } else {
            KEY_ITEM_LOCK_MODERN
        }
        t.putByte(key, safe)
    }

    /** Anvil repair cost accumulated in the item's own tag, if present. */
    val repairCost: Int?
        get() = tag?.get("RepairCost")?.asIntOrNull()

    fun setRepairCost(value: Int) {
        if (value <= 0) {
            tag?.remove("RepairCost")
            cleanupTag()
        } else {
            ensureTag().putNumberPreservingType("RepairCost", value, NbtType.INT)
        }
    }

    /** Durability damage stored in `tag.Damage` (tools/armour), if present. */
    val tagDamage: Int?
        get() = tag?.get(KEY_DAMAGE)?.asIntOrNull()

    fun setTagDamage(value: Int) {
        val t = ensureTag()
        if (t.contains(KEY_DAMAGE)) {
            t.putNumberPreservingType(KEY_DAMAGE, value.coerceAtLeast(0), NbtType.INT)
        } else if (value > 0) {
            t.putInt(KEY_DAMAGE, value)
        }
    }

    /** Empties this slot in place, keeping it as a valid placeholder entry. */
    fun resetToEmpty(slot: Int? = null) {
        val effectiveSlot = slot ?: nbt[KEY_SLOT]?.asIntOrNull()
        nbt.clear()
        nbt.putString(KEY_NAME, "")
        nbt.putByte(KEY_COUNT, 0)
        nbt.putShort(KEY_DAMAGE, 0)
        if (effectiveSlot != null) nbt.putByte(KEY_SLOT, effectiveSlot)
        nbt.putByte("WasPickedUp", 0)
    }

    private fun asBool(tag: NbtTag): Boolean = when (tag) {
        is NbtByte -> tag.value.toInt() != 0
        is NbtShort -> tag.value.toInt() != 0
        is NbtString -> tag.value == "true" || tag.value == "1"
        else -> (tag.asIntOrNull() ?: 0) != 0
    }

    fun deepCopy(): ItemStack = ItemStack(nbt.deepCopy() as NbtCompound)
}
