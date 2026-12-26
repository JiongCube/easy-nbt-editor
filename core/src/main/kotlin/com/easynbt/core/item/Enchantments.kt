package com.easynbt.core.item

/**
 * Bedrock enchantment ids as written into an item's `tag.ench[].id` 16-bit field.
 *
 * These ids come from the Bedrock protocol enum `Enchant::Type` (0-based) and
 * were verified against a real Bedrock world: a Netherite helmet stored
 * `id: 0` (Protection), `id: 5` (Thorns), `id: 8` (Aqua Affinity) and so on.
 * 32767 (`Short.MAX_VALUE`) is the maximum the 16-bit field can hold and the
 * classic "32k" level written by BTR-style editors.
 */
enum class EnchantTarget {
    ARMOR, HELMET, BOOTS, LEGGINGS,
    WEAPON, MELEE, DIG_TOOL, SHEARS, BOW, CROSSBOW, TRIDENT, FISHING_ROD, MACE, SPEAR,
    DAMAGEABLE, ANY
}

data class EnchantDef(
    val id: Int,
    val key: String,
    val zhName: String,
    val enName: String,
    val maxLevel: Int,
    val targets: Set<EnchantTarget>,
    val curse: Boolean = false
)

/** What kind of item an id refers to; drives which enchantments are offered. */
enum class ItemKind {
    HELMET, CHESTPLATE, LEGGINGS, BOOTS, ELYTRA, SHIELD,
    SWORD, AXE, PICKAXE, SHOVEL, HOE, SPEAR, MACE,
    BOW, CROSSBOW, TRIDENT, FISHING_ROD,
    SHEARS, FLINT_AND_STEEL, BRUSH,
    BOOK, COMPASS, OTHER
}

object ItemKinds {

    /** Classifies a namespaced item id (`minecraft:diamond_sword`). */
    fun classify(itemId: String): ItemKind {
        val id = itemId.substringAfter(':').lowercase()
        return when {
            id == "elytra" -> ItemKind.ELYTRA
            id == "shield" -> ItemKind.SHIELD
            id == "bow" -> ItemKind.BOW
            id == "crossbow" -> ItemKind.CROSSBOW
            id == "trident" -> ItemKind.TRIDENT
            id == "mace" -> ItemKind.MACE
            id == "fishing_rod" -> ItemKind.FISHING_ROD
            id == "shears" -> ItemKind.SHEARS
            id == "flint_and_steel" -> ItemKind.FLINT_AND_STEEL
            id == "brush" -> ItemKind.BRUSH
            id == "book" || id == "enchanted_book" -> ItemKind.BOOK
            id == "compass" || id == "recovery_compass" -> ItemKind.COMPASS
            id.endsWith("_helmet") || id == "turtle_helmet" -> ItemKind.HELMET
            id.endsWith("_chestplate") -> ItemKind.CHESTPLATE
            id.endsWith("_leggings") -> ItemKind.LEGGINGS
            id.endsWith("_boots") -> ItemKind.BOOTS
            id.endsWith("_sword") -> ItemKind.SWORD
            id.endsWith("_axe") -> ItemKind.AXE
            id.endsWith("_pickaxe") -> ItemKind.PICKAXE
            id.endsWith("_shovel") -> ItemKind.SHOVEL
            id.endsWith("_hoe") -> ItemKind.HOE
            id.endsWith("_spear") -> ItemKind.SPEAR
            id.contains("rail") || id.contains("boat") || id.contains("minecart") ||
                id.contains("bucket") || id.contains("egg") && id != "dragon_egg" -> ItemKind.OTHER
            else -> ItemKind.OTHER
        }
    }

    fun isArmor(kind: ItemKind): Boolean =
        kind == ItemKind.HELMET || kind == ItemKind.CHESTPLATE || kind == ItemKind.LEGGINGS ||
            kind == ItemKind.BOOTS || kind == ItemKind.ELYTRA

    fun isTool(kind: ItemKind): Boolean =
        kind == ItemKind.PICKAXE || kind == ItemKind.AXE || kind == ItemKind.SHOVEL ||
            kind == ItemKind.HOE || kind == ItemKind.SHEARS
}

/**
 * Complete Bedrock enchantment table (including 1.21's mace enchants and the
 * newer Lunge). Names follow the in-game Simplified Chinese / English strings.
 */
object Enchantments {

    private val A = EnchantTarget.ARMOR
    private val H = EnchantTarget.HELMET
    private val B = EnchantTarget.BOOTS
    private val L = EnchantTarget.LEGGINGS
    private val W = EnchantTarget.WEAPON
    private val M = EnchantTarget.MELEE
    private val T = EnchantTarget.DIG_TOOL
    private val S = EnchantTarget.SHEARS
    private val BOW = EnchantTarget.BOW
    private val CB = EnchantTarget.CROSSBOW
    private val TR = EnchantTarget.TRIDENT
    private val FR = EnchantTarget.FISHING_ROD
    private val MC = EnchantTarget.MACE
    private val SP = EnchantTarget.SPEAR
    private val D = EnchantTarget.DAMAGEABLE
    private val ANY = EnchantTarget.ANY

    val all: List<EnchantDef> = listOf(
        EnchantDef(0, "protection", "保护", "Protection", 4, setOf(A)),
        EnchantDef(1, "fire_protection", "火焰保护", "Fire Protection", 4, setOf(A)),
        EnchantDef(2, "feather_falling", "摔落缓冲", "Feather Falling", 4, setOf(B)),
        EnchantDef(3, "blast_protection", "爆炸保护", "Blast Protection", 4, setOf(A)),
        EnchantDef(4, "projectile_protection", "弹射物保护", "Projectile Protection", 4, setOf(A)),
        EnchantDef(5, "thorns", "荆棘", "Thorns", 3, setOf(A)),
        EnchantDef(6, "respiration", "水下呼吸", "Respiration", 3, setOf(H)),
        EnchantDef(7, "depth_strider", "深海探索者", "Depth Strider", 3, setOf(B)),
        EnchantDef(8, "aqua_affinity", "水下速掘", "Aqua Affinity", 1, setOf(H)),
        EnchantDef(9, "sharpness", "锋利", "Sharpness", 5, setOf(W, MC)),
        EnchantDef(10, "smite", "亡灵杀手", "Smite", 5, setOf(W)),
        EnchantDef(11, "bane_of_arthropods", "节肢杀手", "Bane of Arthropods", 5, setOf(W)),
        EnchantDef(12, "knockback", "击退", "Knockback", 2, setOf(W, MC)),
        EnchantDef(13, "fire_aspect", "火焰附加", "Fire Aspect", 2, setOf(W, MC)),
        EnchantDef(14, "looting", "抢夺", "Looting", 3, setOf(W)),
        EnchantDef(15, "efficiency", "效率", "Efficiency", 5, setOf(T, S, SP)),
        EnchantDef(16, "silk_touch", "精准采集", "Silk Touch", 1, setOf(T, S)),
        EnchantDef(17, "unbreaking", "耐久", "Unbreaking", 3, setOf(D)),
        EnchantDef(18, "fortune", "时运", "Fortune", 3, setOf(T)),
        EnchantDef(19, "power", "力量", "Power", 5, setOf(BOW)),
        EnchantDef(20, "punch", "冲击", "Punch", 2, setOf(BOW)),
        EnchantDef(21, "flame", "火矢", "Flame", 1, setOf(BOW)),
        EnchantDef(22, "infinity", "无限", "Infinity", 1, setOf(BOW)),
        EnchantDef(23, "luck_of_the_sea", "海之眷顾", "Luck of the Sea", 3, setOf(FR)),
        EnchantDef(24, "lure", "饵钓", "Lure", 3, setOf(FR)),
        EnchantDef(25, "frost_walker", "冰霜行者", "Frost Walker", 2, setOf(B)),
        EnchantDef(26, "mending", "经验修补", "Mending", 1, setOf(D)),
        EnchantDef(27, "curse_of_binding", "绑定诅咒", "Curse of Binding", 1, setOf(A), curse = true),
        EnchantDef(28, "curse_of_vanishing", "消失诅咒", "Curse of Vanishing", 1, setOf(ANY), curse = true),
        EnchantDef(29, "impaling", "穿刺", "Impaling", 5, setOf(TR)),
        EnchantDef(30, "riptide", "激流", "Riptide", 3, setOf(TR)),
        EnchantDef(31, "loyalty", "忠诚", "Loyalty", 3, setOf(TR)),
        EnchantDef(32, "channeling", "引雷", "Channeling", 1, setOf(TR)),
        EnchantDef(33, "multishot", "多重射击", "Multishot", 1, setOf(CB)),
        EnchantDef(34, "piercing", "穿透", "Piercing", 4, setOf(CB)),
        EnchantDef(35, "quick_charge", "快速装填", "Quick Charge", 3, setOf(CB)),
        EnchantDef(36, "soul_speed", "灵魂疾行", "Soul Speed", 3, setOf(B)),
        EnchantDef(37, "swift_sneak", "迅捷潜行", "Swift Sneak", 3, setOf(L)),
        EnchantDef(38, "wind_burst", "风爆", "Wind Burst", 3, setOf(MC)),
        EnchantDef(39, "density", "致密", "Density", 5, setOf(MC)),
        EnchantDef(40, "breach", "破甲", "Breach", 4, setOf(MC)),
        EnchantDef(41, "lunge", "突进", "Lunge", 3, setOf(SP))
    )

    private val byId = all.associateBy { it.id }
    private val byKey = all.associateBy { it.key }

    /** Legacy alias: "curse_of_binding" may also be written as "binding". */
    fun byId(id: Int): EnchantDef? = byId[id]
    fun byKey(key: String): EnchantDef? = byKey[key] ?: when (key) {
        "binding" -> byKey["curse_of_binding"]
        "vanishing" -> byKey["curse_of_vanishing"]
        else -> null
    }

    fun displayName(def: EnchantDef, chinese: Boolean): String = if (chinese) def.zhName else def.enName

    /** Enchantments that the given item can normally carry, in table order. */
    fun compatibleWith(itemId: String): List<EnchantDef> {
        val kind = ItemKinds.classify(itemId)
        return all.filter { appliesTo(it, kind) }
    }

    fun appliesTo(def: EnchantDef, kind: ItemKind): Boolean {
        if (kind == ItemKind.OTHER) return false
        if (kind == ItemKind.BOOK) return true
        return def.targets.any { target ->
            when (target) {
                EnchantTarget.ARMOR -> ItemKinds.isArmor(kind)
                EnchantTarget.HELMET -> kind == ItemKind.HELMET
                EnchantTarget.BOOTS -> kind == ItemKind.BOOTS
                EnchantTarget.LEGGINGS -> kind == ItemKind.LEGGINGS
                EnchantTarget.WEAPON -> kind == ItemKind.SWORD || kind == ItemKind.AXE || kind == ItemKind.SPEAR
                EnchantTarget.MELEE -> kind == ItemKind.SWORD || kind == ItemKind.AXE || kind == ItemKind.SPEAR || kind == ItemKind.MACE
                EnchantTarget.DIG_TOOL -> kind == ItemKind.PICKAXE || kind == ItemKind.AXE || kind == ItemKind.SHOVEL || kind == ItemKind.HOE
                EnchantTarget.SHEARS -> kind == ItemKind.SHEARS
                EnchantTarget.BOW -> kind == ItemKind.BOW
                EnchantTarget.CROSSBOW -> kind == ItemKind.CROSSBOW
                EnchantTarget.TRIDENT -> kind == ItemKind.TRIDENT
                EnchantTarget.FISHING_ROD -> kind == ItemKind.FISHING_ROD
                EnchantTarget.MACE -> kind == ItemKind.MACE
                EnchantTarget.SPEAR -> kind == ItemKind.SPEAR
                EnchantTarget.DAMAGEABLE -> isDamageable(kind)
                EnchantTarget.ANY -> isCursable(kind)
            }
        }
    }

    private fun isDamageable(kind: ItemKind): Boolean = when (kind) {
        ItemKind.OTHER, ItemKind.BOOK, ItemKind.COMPASS -> false
        else -> true
    }

    private fun isCursable(kind: ItemKind): Boolean = kind != ItemKind.OTHER && kind != ItemKind.BOOK
}
