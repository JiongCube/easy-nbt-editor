package com.easynbt.core.inventory

import com.easynbt.core.item.ItemStack
import com.easynbt.core.nbt.NbtCompound
import com.easynbt.core.nbt.NbtList
import com.easynbt.core.nbt.NbtType
import com.easynbt.core.nbt.asIntOrNull

enum class InventoryArea(val key: String, val size: Int, val labelZh: String, val labelEn: String) {
    INVENTORY("Inventory", 36, "背包", "Inventory"),
    ENDER_CHEST("EnderChestInventory", 27, "末影箱", "Ender chest"),
    ARMOR("Armor", 4, "盔甲", "Armor"),
    OFFHAND("Offhand", 1, "副手", "Offhand")
}

/**
 * Visual inventory view over a player's NBT compound.
 *
 * Verified layout of a real Bedrock `~local_player`:
 *  - `Inventory`: 36 compounds, each with a `Slot` byte 0..35
 *    (0..8 = hotbar row, 9..35 = main backpack). Unused slots are kept as
 *    `{Name:"", Count:0b, Damage:0s, Slot:n, WasPickedUp:0b}`.
 *  - `Armor`: list without `Slot`, positional: 0 helmet, 1 chest/elytra,
 *    2 leggings, 3 boots, (an optional 5th entry is preserved and editable).
 *  - `Offhand`: 1 compound, positional.
 *  - `EnderChestInventory`: 27 compounds with `Slot` 0..26.
 *
 * Every mutation goes through this class so slot bookkeeping stays valid.
 */
class PlayerInventory(val root: NbtCompound) {

    fun slotCount(area: InventoryArea): Int =
        if (area == InventoryArea.ARMOR) maxOf(InventoryArea.ARMOR.size, rawList(area)?.size ?: 0).coerceAtMost(8)
        else area.size

    /** Returns the item in a slot, or null when the slot is empty. */
    fun item(area: InventoryArea, index: Int): ItemStack? {
        val compound = compoundAt(area, index) ?: return null
        val stack = ItemStack(compound)
        return if (stack.isPresent) stack else null
    }

    /** Non-empty items of an area keyed by slot index. */
    fun items(area: InventoryArea): Map<Int, ItemStack> {
        val result = LinkedHashMap<Int, ItemStack>()
        for (i in 0 until slotCount(area)) {
            val item = item(area, i)
            if (item != null) result[i] = item
        }
        return result
    }

    fun usedCount(area: InventoryArea): Int = items(area).size

    /**
     * Places [id] into a slot (creating it if empty). The stack size is clamped
     * to 0..127; callers usually pass 1 and let the user adjust the count.
     */
    fun setItem(area: InventoryArea, index: Int, id: String, count: Int = 1, data: Int = 0): ItemStack {
        require(index in 0 until slotCount(area)) { "Slot $index out of range for $area" }
        ensureComplete(area)
        val compound = compoundAt(area, index)
            ?: error("Internal error: slot $index/$area was not created")
        val stack = ItemStack(compound)
        stack.resetToEmpty(slotFor(area, index))
        compound.putString(ItemStack.KEY_NAME, id)
        stack.count = count
        stack.dataValue = data
        return stack
    }

    /** Clears a slot but keeps the placeholder compound the game expects. */
    fun clear(area: InventoryArea, index: Int) {
        require(index in 0 until slotCount(area)) { "Slot $index out of range for $area" }
        val compound = compoundAt(area, index) ?: return
        ItemStack(compound).resetToEmpty(slotFor(area, index))
    }

    fun clearAll() {
        for (area in InventoryArea.values()) {
            for (i in 0 until slotCount(area)) clear(area, i)
        }
    }

    // ------------------------------------------------------------- internals

    private fun slotFor(area: InventoryArea, index: Int): Int? =
        if (area == InventoryArea.INVENTORY || area == InventoryArea.ENDER_CHEST) index else null

    private fun rawList(area: InventoryArea): NbtList? = root.getList(area.key)

    private fun compoundAt(area: InventoryArea, index: Int): NbtCompound? {
        val list = rawList(area) ?: return null
        return when (area) {
            InventoryArea.ARMOR, InventoryArea.OFFHAND -> list.items.getOrNull(index) as? NbtCompound
            InventoryArea.INVENTORY, InventoryArea.ENDER_CHEST -> {
                // Prefer entries that explicitly carry a matching Slot byte.
                var bySlot: NbtCompound? = null
                var byPosition: NbtCompound? = null
                for ((pos, entry) in list.items.withIndex()) {
                    val c = entry as? NbtCompound ?: continue
                    val slot = c[ItemStack.KEY_SLOT]?.asIntOrNull()
                    if (slot == index) {
                        bySlot = c
                        break
                    }
                    if (slot == null && pos == index) byPosition = c
                }
                bySlot ?: byPosition
            }
        }
    }

    /**
     * Makes the backing list complete: every slot exists as a compound, in the
     * same shape Minecraft writes. Safe to call repeatedly.
     */
    fun ensureComplete(area: InventoryArea) {
        val list = ensureCompoundList(area)
        if (area == InventoryArea.INVENTORY || area == InventoryArea.ENDER_CHEST) {
            for (i in 0 until area.size) {
                if (compoundAt(area, i) == null) {
                    val created = ItemStack.empty(slot = i).nbt
                    list.add(created)
                }
            }
            sortBySlot(list)
        } else if (area == InventoryArea.ARMOR) {
            val target = maxOf(InventoryArea.ARMOR.size, list.items.size).coerceAtMost(8)
            while (list.items.size < target) list.add(ItemStack.empty().nbt)
        } else if (area == InventoryArea.OFFHAND) {
            if (list.items.isEmpty()) list.add(ItemStack.empty().nbt)
        }
    }

    private fun ensureCompoundList(area: InventoryArea): NbtList {
        val existing = rawList(area)
        if (existing != null) {
            if (existing.items.isEmpty()) {
                existing.elementType = NbtType.COMPOUND
                return existing
            }
            if (existing.elementType != NbtType.COMPOUND || existing.items.any { it !is NbtCompound }) {
                // Should not happen in a valid save; start a fresh well-typed list.
                val fresh = NbtList(NbtType.COMPOUND)
                root[area.key] = fresh
                return fresh
            }
            return existing
        }
        val fresh = NbtList(NbtType.COMPOUND)
        root[area.key] = fresh
        return fresh
    }

    private fun sortBySlot(list: NbtList) {
        val allHaveSlots = list.items.all { (it as? NbtCompound)?.get(ItemStack.KEY_SLOT)?.asIntOrNull() != null }
        if (!allHaveSlots) return
        val sorted = list.items.sortedBy { (it as NbtCompound).get(ItemStack.KEY_SLOT)?.asIntOrNull() ?: 0 }
        list.items.clear()
        list.items.addAll(sorted)
    }
}
