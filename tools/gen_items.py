#!/usr/bin/env python3
"""Generate app/src/main/assets/items.json.

Sources:
  * item ids / English names / stack sizes: PrismarineJS/minecraft-data (MIT),
    data/bedrock/<version>/items.json  (pinned below, 2109 items at 1.26.70)
  * Simplified Chinese names: Mojang/bedrock-samples locale files (zh_CN.lang),
    matched by translation key first and by exact English display name second.

Only id/zh/en/stack/category are kept. See docs/DATA_SOURCES.md for licenses.

Usage:
  python3 tools/gen_items.py [--mcdata-items FILE] [--lang-dir DIR] [--out PATH]
"""
import argparse
import json
import os
import re
import urllib.request

MCDATA_VERSION = "1.26.70"
MCDATA_URL = f"https://raw.githubusercontent.com/PrismarineJS/minecraft-data/master/data/bedrock/{MCDATA_VERSION}/items.json"
LANG_URL = "https://raw.githubusercontent.com/Mojang/bedrock-samples/main/resource_pack/texts/"

WEAPON_SUFFIX = ("_sword", "_spear", "_bow", "_crossbow", "_trident", "_mace")
TOOL_SUFFIX = ("_pickaxe", "_axe", "_shovel", "_hoe", "_shears", "_fishing_rod", "_brush")
ARMOR_SUFFIX = ("_helmet", "_chestplate", "_leggings", "_boots", "_horse_armor")
FOOD_WORDS = (
    "apple", "bread", "beef", "porkchop", "chicken", "mutton", "rabbit", "cod", "salmon",
    "tropical_fish", "pufferfish", "stew", "soup", "carrot", "potato", "beetroot", "melon",
    "cookie", "cake", "pie", "berries", "chorus_fruit", "honey_bottle", "milk_bucket",
    "dried_kelp", "rotten_flesh", "spider_eye",
)


def fetch(url: str) -> bytes:
    with urllib.request.urlopen(url, timeout=60) as r:
        return r.read()


def parse_lang(text: str):
    out = {}
    pat = re.compile(r"^(item|tile)\.([^=]+?)\.name=(.*)$")
    for line in text.splitlines():
        m = pat.match(line.strip())
        if m:
            out[(m.group(1), m.group(2))] = m.group(3).strip()
    return out


def classify(ident: str, stack: int) -> str:
    if ident in ("enchanted_book", "book", "writable_book", "written_book", "knowledge_book"):
        return "book"
    if ident == "elytra" or ident.endswith(ARMOR_SUFFIX) or ident == "shield":
        return "armor"
    if ident.endswith(WEAPON_SUFFIX):
        return "combat"
    if ident.endswith(TOOL_SUFFIX) or ident in ("flint_and_steel", "shears", "fishing_rod", "brush"):
        return "tool"
    if "potion" in ident or ident.endswith("_arrow") or ident == "arrow":
        return "potion" if "potion" in ident else "combat"
    if ident.endswith("_spawn_egg") or ident == "spawn_egg":
        return "misc"
    if any(w in ident for w in FOOD_WORDS):
        return "food"
    if stack == 64 and any(w in ident for w in (
        "wool", "concrete", "terracotta", "planks", "log", "stone", "dirt", "sand", "ore",
        "bricks", "glass", "slab", "stairs", "fence", "door", "trapdoor", "carpet", "leaves",
        "copper", "deepslate", "wood", "cobblestone", "granite", "diorite", "andesite",
    )):
        return "block"
    return "misc"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--mcdata-items", help="Path to minecraft-data bedrock items.json")
    ap.add_argument("--lang-dir", help="Directory with zh_CN.lang and en_US.lang")
    ap.add_argument("--out", default="app/src/main/assets/items.json")
    args = ap.parse_args()

    if args.mcdata_items:
        raw = json.load(open(args.mcdata_items, encoding="utf-8"))
    else:
        raw = json.loads(fetch(MCDATA_URL).decode("utf-8"))

    if args.lang_dir:
        zh_text = open(os.path.join(args.lang_dir, "zh_CN.lang"), encoding="utf-8", errors="replace").read()
        en_text = open(os.path.join(args.lang_dir, "en_US.lang"), encoding="utf-8", errors="replace").read()
    else:
        zh_text = fetch(LANG_URL + "zh_CN.lang").decode("utf-8", "replace")
        en_text = fetch(LANG_URL + "en_US.lang").decode("utf-8", "replace")
    zh = parse_lang(zh_text)
    en = parse_lang(en_text)

    en2zh = {}
    for (kind, ident), en_value in en.items():
        z = zh.get((kind, ident))
        if z:
            en2zh.setdefault(en_value, set()).add(z)

    items = []
    direct = reverse = fallback = 0
    seen = set()
    for it in raw:
        ident = it["name"]
        if ident in seen:
            continue
        seen.add(ident)
        english = it.get("displayName") or ident.replace("_", " ").title()
        chinese = zh.get(("item", ident)) or zh.get(("tile", ident))
        if chinese:
            direct += 1
        else:
            candidates = en2zh.get(english)
            if candidates:
                chinese = sorted(candidates)[0]
                reverse += 1
            else:
                chinese = english
                fallback += 1
        stack = int(it.get("stackSize") or 64)
        items.append({
            "id": ident,
            "zh": chinese,
            "en": english,
            "stack": stack,
            "cat": classify(ident, stack),
        })

    payload = {
        "version": f"minecraft-data bedrock {MCDATA_VERSION} + bedrock-samples locale",
        "source": "https://github.com/PrismarineJS/minecraft-data",
        "items": items,
    }
    os.makedirs(os.path.dirname(args.out), exist_ok=True)
    with open(args.out, "w", encoding="utf-8") as f:
        json.dump(payload, f, ensure_ascii=False, separators=(",", ":"))
    cats = {}
    for it in items:
        cats[it["cat"]] = cats.get(it["cat"], 0) + 1
    print(f"wrote {len(items)} items, direct={direct}, reverse={reverse}, fallback={fallback}, "
          f"bytes={os.path.getsize(args.out)}, categories={cats}")


if __name__ == "__main__":
    main()
