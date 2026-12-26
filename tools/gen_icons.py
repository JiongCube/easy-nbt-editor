#!/usr/bin/env python3
"""
从 Mojang/bedrock-samples 资源包提取物品原版图标，生成 app 内置的扁平图标库。

输入:
  - bedrock-samples 资源包目录 (textures/items/** , textures/blocks/** , textures/entity/**)
  - app/src/main/assets/items.json (物品目录, id 字段)

输出:
  - app/src/main/assets/item_icons/*.png   (统一放大到 48x48 的像素图标)
  - app/src/main/assets/item_icons.json    (物品 id -> 图标文件名 映射)
  - 未命中物品使用 unknown.png 占位图标
"""
import json
import os
import re
import sys
from pathlib import Path

try:
    from PIL import Image
except ImportError:
    print("需要 Pillow: pip3 install pillow", file=sys.stderr)
    sys.exit(1)

RP = Path(sys.argv[1]) if len(sys.argv) > 1 else Path("/tmp/bsrepo/resource_pack/textures")
ASSETS = Path(sys.argv[2]) if len(sys.argv) > 2 else Path(
    "/workspace/easy-nbt-editor/app/src/main/assets")

ITEMS_JSON = ASSETS / "items.json"
OUT_DIR = ASSETS / "item_icons"
OUT_JSON = ASSETS / "item_icons.json"
SCALE = 48  # 16x16 -> 48x48 最近邻放大


def collect(base: str):
    """返回 {basename: 相对 textures/ 的路径}"""
    out = {}
    root = RP / base
    if not root.is_dir():
        return out
    for dp, _, fs in os.walk(root):
        for f in fs:
            if f.endswith(".png"):
                rel = Path(dp) / f
                name = f[:-4]
                out.setdefault(name, str(rel.relative_to(RP)))
    return out


ITEMS = collect("items")
BLOCKS = collect("blocks")
ENTITY = collect("entity")

# ---------------------------------------------------------------
# 物品 id -> 纹理名 别名表 (Bedrock 存档/物品 id 与资源纹理名不一致处)
# ---------------------------------------------------------------
ALIAS = {
    # wooden_* 工具在纹理里叫 wood_*
    "wooden_sword": "wood_sword", "wooden_axe": "wood_axe",
    "wooden_pickaxe": "wood_pickaxe", "wooden_shovel": "wood_shovel",
    "wooden_hoe": "wood_hoe", "wooden_spear": "wood_spear",
    # 倒序食物
    "golden_apple": "apple_golden", "golden_carrot": "carrot_golden",
    "cooked_beef": "beef_cooked", "cooked_chicken": "chicken_cooked",
    "cooked_porkchop": "porkchop_cooked", "cooked_mutton": "mutton_cooked",
    "cooked_rabbit": "rabbit_cooked", "cooked_salmon": "fish_salmon_cooked",
    "cooked_cod": "fish_cooked", "cod": "fish_raw", "salmon": "fish_salmon_raw",
    "tropical_fish": "fish_clownfish_raw", "pufferfish": "fish_pufferfish_raw",
    "melon_slice": "melon", "glistering_melon_slice": "melon_speckled",
    "sugar_cane": "reeds", "wheat_seeds": "seeds_wheat",
    "beetroot_seeds": "seeds_beetroot", "pumpkin_seeds": "seeds_pumpkin",
    "melon_seeds": "seeds_melon", "baked_potato": "potato_baked",
    "poisonous_potato": "potato_poisonous",
    "popped_chorus_fruit": "chorus_fruit_popped",
    "fermented_spider_eye": "spider_eye_fermented",
    # 书
    "enchanted_book": "book_enchanted", "writable_book": "book_writable",
    "written_book": "book_written", "book": "book_normal",
    # 药水
    "potion": "potion_bottle_drinkable",
    "splash_potion": "potion_bottle_splash",
    "lingering_potion": "potion_bottle_lingering",
    # 桶
    "bucket": "bucket_empty", "water_bucket": "bucket_water",
    "lava_bucket": "bucket_lava", "milk_bucket": "bucket_milk",
    "cod_bucket": "bucket_cod", "salmon_bucket": "bucket_salmon",
    "pufferfish_bucket": "bucket_pufferfish",
    "tropical_fish_bucket": "bucket_tropical", "axolotl_bucket": "bucket_axolotl",
    "tadpole_bucket": "bucket_tadpole", "powder_snow_bucket": "bucket_powder_snow",
    # 材料
    "redstone": "redstone_dust", "slime_ball": "slimeball",
    "netherbrick": "netherbrick", "clay_ball": "clay_ball",
    # 工具/武器
    "flint_and_steel": "flint_and_steel", "fishing_rod": "fishing_rod_uncast",
    "bow": "bow_standby", "crossbow": "crossbow_standby",
    "shield": "shield",  # 在 entity/ 里
    "totem_of_undying": "totem", "golden_horse_armor": "gold_horse_armor",
    # 其它
    "firework_rocket": "fireworks", "compass": "compass_item",
    "recovery_compass": "recovery_compass_item", "clock": "clock_item",
    "map": "map_empty", "filled_map": "map_filled",
    # 音乐唱片 (旧唱片纹理叫 record_*)
    "music_disc_13": "record_13", "music_disc_cat": "record_cat",
    "music_disc_blocks": "record_blocks", "music_disc_chirp": "record_chirp",
    "music_disc_far": "record_far", "music_disc_mall": "record_mall",
    "music_disc_mellohi": "record_mellohi", "music_disc_stal": "record_stal",
    "music_disc_strad": "record_strad", "music_disc_ward": "record_ward",
    "music_disc_11": "record_11", "music_disc_wait": "record_wait",
    "music_disc_pigstep": "record_pigstep", "music_disc_otherside": "record_otherside",
    "music_disc_5": "record_5",
    # 新版唱片纹理名即 music_disc_*，无需别名
    # ---- 常见方块 (物品 id -> blocks 纹理名) ----
    "grass_block": "grass_top", "oak_planks": "planks_oak",
    "spruce_planks": "planks_spruce", "birch_planks": "planks_birch",
    "jungle_planks": "planks_jungle", "acacia_planks": "planks_acacia",
    "dark_oak_planks": "planks_big_oak", "mangrove_planks": "mangrove_planks",
    "bamboo_planks": "bamboo_planks", "crimson_planks": "crimson_planks",
    "warped_planks": "warped_planks", "cherry_planks": "cherry_planks",
    "oak_log": "log_oak", "spruce_log": "log_spruce", "birch_log": "log_birch",
    "jungle_log": "log_jungle", "acacia_log": "log_acacia",
    "dark_oak_log": "log_big_oak", "oak_wood": "log_oak",
    "crafting_table": "crafting_table_front", "furnace": "furnace_front_off",
    "torch": "torch_on", "tnt": "tnt_side", "stone_bricks": "stonebrick",
    "bookshelf": "bookshelf", "white_wool": "wool_colored_white",
    "obsidian": "obsidian", "netherrack": "netherrack", "end_stone": "end_stone",
    "gravel": "gravel", "ice": "ice", "soul_sand": "soul_sand",
    "glowstone": "glowstone", "sea_lantern": "sea_lantern",
    "diamond_block": "diamond_block", "iron_block": "iron_block",
    "gold_block": "gold_block", "emerald_block": "emerald_block",
    "lapis_block": "lapis_block", "redstone_block": "redstone_block",
    "coal_block": "coal_block", "netherite_block": "netherite_block",
    "quartz_block": "quartz_block_side", "copper_block": "copper_block",
    "amethyst_block": "amethyst_block", "dripstone_block": "dripstone_block",
    "raw_iron_block": "raw_iron_block", "raw_gold_block": "raw_gold_block",
    "raw_copper_block": "raw_copper_block", "melon": "melon_side",
    "pumpkin": "pumpkin_side", "hay_block": "hay_block_side",
    "cobblestone": "cobblestone", "mossy_cobblestone": "cobblestone_mossy",
    "melon_block": "melon_side", "barrel": "barrel_top",
    "shulker_box": "shulker_top_purple", "ender_chest": "ender_chest_top",
    "anvil": "anvil_top_damaged_0", "enchanting_table": "enchanting_table_top",
    "conduit": "conduit_cage",
}

# UI 导航图标（特殊 key -> 资源纹理路径），随物品图标一起打包进 app
UI_EXTRAS = {
    "_ui_player": "entity/steve.png",       # 玩家头像
    "_ui_chest": "blocks/chest_top.png",    # 背包
    "_ui_book": "items/book_normal.png",    # NBT / 文档
    "_ui_heart": "items/experience_bottle.png",  # 玩家状态（暂用经验瓶）
}


def resolve(item_id: str):
    # 1. 别名
    a = ALIAS.get(item_id)
    if a:
        if a in ITEMS:
            return ITEMS[a], "items"
        if a in ENTITY:
            return ENTITY[a], "entity"
        if a in BLOCKS:
            return BLOCKS[a], "blocks"
    # 2. items 直接命中
    if item_id in ITEMS:
        return ITEMS[item_id], "items"
    # 3. blocks 直接命中 (方块物品)
    if item_id in BLOCKS:
        return BLOCKS[item_id], "blocks"
    # 4. 常见方块命名变体 (grass_block -> grass_top / dirt -> dirt 等)
    for cand in (f"{item_id}_top", f"{item_id}_side", f"{item_id}_carried"):
        if cand in BLOCKS:
            return BLOCKS[cand], "blocks"
    return None, None


def main():
    items = json.load(open(ITEMS_JSON))["items"]
    OUT_DIR.mkdir(parents=True, exist_ok=True)

    # 占位图标
    unknown = Image.new("RGBA", (16, 16), (60, 60, 60, 255))
    px = unknown.load()
    for x in range(2, 6):
        for y in range(2, 4):
            px[x, y] = (255, 255, 255, 255)  # 问号上横
    for y in range(4, 9):
        px[4, y] = (255, 255, 255, 255)      # 问号竖
    for y in range(9, 11):
        px[4, y] = (255, 255, 255, 255)
    for x in range(3, 6):
        px[x, 12] = (255, 255, 255, 255)     # 问号点
    unknown = unknown.resize((SCALE, SCALE), Image.NEAREST)
    unknown.save(OUT_DIR / "unknown.png")

    mapping = {}
    used = {}  # 扁平文件名 -> 源路径
    hit = 0
    for it in items:
        iid = it["id"]
        rel, src = resolve(iid)
        if rel is None:
            mapping[iid] = "unknown.png"
            continue
        name = Path(rel).name
        flat = name
        # items/entity/blocks 同名冲突时加后缀
        if flat in used and used[flat] != rel:
            flat = f"{name}~{src}.png"
        if flat not in used:
            used[flat] = rel
            src_path = RP / rel
            img = Image.open(src_path).convert("RGBA")
            img = img.resize((SCALE, SCALE), Image.NEAREST)
            img.save(OUT_DIR / flat)
        mapping[iid] = flat
        hit += 1

    # 追加 UI 导航图标
    for key, rel in UI_EXTRAS.items():
        src_path = RP / rel
        if not src_path.is_file():
            continue
        flat = Path(rel).name
        img = Image.open(src_path).convert("RGBA")
        img = img.resize((SCALE, SCALE), Image.NEAREST)
        img.save(OUT_DIR / flat)
        mapping[key] = flat

    json.dump({"scale": SCALE, "icons": mapping},
              open(OUT_JSON, "w"), ensure_ascii=False, separators=(",", ":"))
    total = len(items)
    print(f"物品总数: {total}")
    print(f"命中图标: {hit} ({hit * 100 // total}%)")
    print(f"图标文件数: {len(used) + 1} (含 unknown)")
    print(f"输出: {OUT_DIR} 和 {OUT_JSON}")


if __name__ == "__main__":
    main()
