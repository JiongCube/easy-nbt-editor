#!/usr/bin/env python3
"""
Generate the global block palette for the Easy NBT Editor.

Inputs (Mojang bedrock-samples resource pack + PrismarineJS minecraft-data):
  - mcdata blocks.json          : block name -> legacy id + English display name
  - zh_CN.lang / en_US.lang     : display names (best-effort Chinese)
  - terrain_texture.json        : texture key -> textures/blocks/* paths
  - textures/blocks/*.png       : 16x16 block textures

Outputs:
  - app/src/main/assets/blocks.json       : { name, id, displayName, color, texture }
  - app/src/main/assets/biomes.json       : { id, name, displayName, color }
  - app/src/main/assets/block_textures/   : representative textures copied as PNG

`color` is the average colour of the representative (top-most preferred) texture,
used by the 2D satellite map. `texture` is the texture base name (no extension)
used by the 3D renderer; both top and side faces share it for now.
"""
import json
import os
import re
import sys
from pathlib import Path

from PIL import Image

RP = Path('/tmp/bsrepo/resource_pack')
MCDATA = Path('/tmp/mcdata/data/bedrock/1.26.70')
OUT_ASSETS = Path('/workspace/easy-nbt-editor/app/src/main/assets')

SCALE = 32  # 16x16 -> 32x32 for crisp 3D texturing


def strip_comment_json(path: Path):
    text = path.read_text()
    text = re.sub(r'^\s*//.*$', '', text, flags=re.M)
    return json.loads(text)


def collect_textures(base: str) -> dict:
    """basename (no ext) -> absolute path, for every png under textures/<base>."""
    out = {}
    root = RP / 'textures' / base
    if not root.is_dir():
        return out
    for dp, _, fs in os.walk(root):
        for f in fs:
            if f.endswith('.png'):
                out.setdefault(f[:-4], str(Path(dp) / f))
    return out


def avg_color(path: str) -> int:
    try:
        img = Image.open(path).convert('RGBA')
        px = list(img.getdata())
        r = g = b = n = 0
        for pr, pg, pb, pa in px:
            if pa < 16:
                continue
            r += pr
            g += pg
            b += pb
            n += 1
        if n == 0:
            return 0xFF808080
        return (0xFF << 24) | ((r // n) << 16) | ((g // n) << 8) | (b // n)
    except Exception:
        return 0xFF808080


def main():
    blocks = json.loads((MCDATA / 'blocks.json').read_text())
    zh = {}
    en = {}
    for p in [RP / 'texts' / 'zh_CN.lang', RP / 'texts' / 'en_US.lang']:
        if not p.exists():
            continue
        target = zh if p.name.startswith('zh') else en
        for line in p.read_text(encoding='utf-8').splitlines():
            line = line.strip()
            if not line or line.startswith('#') or '=' not in line:
                continue
            k, v = line.split('=', 1)
            target[k.strip()] = v.strip()

    block_tex = collect_textures('blocks')
    terrain = strip_comment_json(RP / 'textures' / 'terrain_texture.json')['texture_data']

    def terrain_first_paths(key: str):
        v = terrain.get(key)
        if v is None:
            return []
        t = v.get('textures')
        if isinstance(t, str):
            return [t]
        paths = []
        for item in (t or []):
            if isinstance(item, str):
                paths.append(item)
            elif isinstance(item, dict) and 'path' in item:
                paths.append(item['path'])
        return paths

    def zh_for(name: str, display_name: str) -> str:
        # name is e.g. "stone", "grass_block", "oak_planks"
        candidates = [
            f'tile.{name}.name',
            f'tile.{name}.default.name',
            f'block.{name}.name',
        ]
        for c in candidates:
            if c in zh:
                return zh[c]
        # Known rename aliases (new id -> old lang key)
        alias = {
            'grass_block': 'grass', 'dirt': 'dirt', 'coarse_dirt': 'dirt.coarse',
            'oak_planks': 'planks.oak', 'spruce_planks': 'planks.spruce',
            'birch_planks': 'planks.birch', 'jungle_planks': 'planks.jungle',
            'acacia_planks': 'planks.acacia', 'dark_oak_planks': 'planks.big_oak',
            'stone_bricks': 'stonebrick', 'cobblestone': 'cobblestone',
            'crafting_table': 'workbench', 'furnace': 'furnace',
            'iron_ore': 'iron_ore', 'gold_ore': 'gold_ore',
            'diamond_ore': 'diamond_ore', 'redstone_ore': 'redstone_ore',
            'sandstone': 'sandstone', 'netherrack': 'netherrack',
            'obsidian': 'obsidian', 'bookshelf': 'bookshelf',
            'white_wool': 'wool.white', 'glass': 'glass',
            'oak_log': 'log.oak', 'birch_log': 'log.birch',
            'oak_leaves': 'leaves.oak', 'snow': 'snow',
            'water': 'water', 'flowing_water': 'water',
            'lava': 'lava', 'flowing_lava': 'lava',
            'bedrock': 'bedrock', 'sand': 'sand', 'gravel': 'gravel',
            'clay': 'clay', 'mossy_cobblestone': 'cobblestone.mossy',
        }
        if name in alias and f'tile.{alias[name]}.name' in zh:
            return zh[f'tile.{alias[name]}.name']
        return display_name

    out = []
    matched = 0
    for b in blocks:
        name = b['name']
        full = 'minecraft:' + name
        disp_en = b.get('displayName', name)
        disp = zh_for(name, disp_en)

        # Resolve a representative texture base name.
        tex = None
        # 1. direct filename
        if name in block_tex:
            tex = name
        # 2. top texture (preferred for the satellite map)
        elif f'{name}_top' in block_tex:
            tex = f'{name}_top'
        # 3. terrain_texture.json by the block name
        else:
            for pth in terrain_first_paths(name):
                base = os.path.basename(pth)
                if base in block_tex:
                    tex = base
                    break
        # 4. a few known top-texture aliases
        if tex is None:
            alias_tex = {
                'grass_block': 'grass_top', 'podzol': 'podzol_top',
                'mycelium': 'mycelium_top', 'stone': 'stone',
                'deepslate': 'deepslate', 'sand': 'sand', 'dirt': 'dirt',
                'farmland': 'farmland', 'oak_leaves': 'leaves_oak_opaque',
                'spruce_leaves': 'leaves_spruce_opaque',
                'birch_leaves': 'leaves_birch_opaque',
                'jungle_leaves': 'leaves_jungle_opaque',
                'acacia_leaves': 'leaves_acacia_opaque',
                'dark_oak_leaves': 'leaves_big_oak_opaque',
                'snow_block': 'snow', 'grass_path': 'grass_path_top',
                'dirt_path': 'grass_path_top',
                'water': 'water_still', 'flowing_water': 'water_flow',
                'lava': 'lava_still', 'flowing_lava': 'lava_flow',
                'oak_log': 'log_oak_top', 'spruce_log': 'log_spruce_top',
                'birch_log': 'log_birch_top', 'jungle_log': 'log_jungle_top',
                'acacia_log': 'log_acacia_top', 'dark_oak_log': 'log_big_oak_top',
                'crimson_stem': 'crimson_stem_top', 'warped_stem': 'warped_stem_top',
                'melon': 'melon_top', 'pumpkin': 'pumpkin_top',
                'grass': 'tallgrass', 'tall_grass': 'double_plant_grass_bottom',
                'fern': 'tallgrass', 'vine': 'vine',
                'snow_layer': 'snow', 'ice': 'ice',
            }
            t = alias_tex.get(name)
            if t and t in block_tex:
                tex = t

        # Tinted / special blocks: use a fixed representative colour instead of
        # the (greyscale) texture average. Grass and leaves are greyscale in the
        # resource pack and are tinted by the biome at runtime.
        tint = {
            'grass_block': 0xFF7CBD6B, 'grass': 0xFF7CBD6B, 'tall_grass': 0xFF7CBD6B,
            'fern': 0xFF6DAF5A, 'large_fern': 0xFF6DAF5A,
            'oak_leaves': 0xFF4A8B3F, 'spruce_leaves': 0xFF2F5D3A,
            'birch_leaves': 0xFF6B9B4A, 'jungle_leaves': 0xFF3F8B3F,
            'acacia_leaves': 0xFF5D8B3F, 'dark_oak_leaves': 0xFF4A7B3F,
            'mangrove_leaves': 0xFF5D8B3F, 'azalea_leaves': 0xFF6B9B4A,
            'cherry_leaves': 0xFFE8A0B8,
            'water': 0xFF3F76E4, 'flowing_water': 0xFF3F76E4,
            'lava': 0xFFD45A12, 'flowing_lava': 0xFFD45A12,
            'vine': 0xFF4A8B3F, 'sugar_cane': 0xFF8BC34A,
            'cactus': 0xFF5D8B3F, 'lily_pad': 0xFF3F8B3F,
        }
        if name in tint:
            color = tint[name]
        else:
            color = avg_color(block_tex[tex]) if tex else 0xFF808080
        if tex:
            matched += 1
        out.append({
            'name': full,
            'id': b.get('id', -1),
            'displayName': disp,
            'color': color,
            'texture': tex or '',
        })

    out.sort(key=lambda x: x['name'])
    (OUT_ASSETS / 'blocks.json').write_text(
        json.dumps({'blocks': out}, ensure_ascii=False), encoding='utf-8')

    # Copy representative textures (resized) into the assets.
    tex_dir = OUT_ASSETS / 'block_textures'
    if tex_dir.exists():
        import shutil
        shutil.rmtree(tex_dir)
    tex_dir.mkdir(parents=True, exist_ok=True)
    used = set()
    for o in out:
        if o['texture']:
            used.add(o['texture'])
    copied = 0
    for base in sorted(used):
        src = block_tex.get(base)
        if not src:
            continue
        img = Image.open(src).convert('RGBA')
        img = img.resize((SCALE, SCALE), Image.NEAREST)
        img.save(tex_dir / f'{base}.png')
        copied += 1

    print(f'blocks: {len(out)}, texture matched: {matched}/{len(out)}, copied: {copied}')

    # ---- biomes (from minecraft-data, which has numeric ids + colors) ----
    biome_src = MCDATA / 'biomes.json'
    if not biome_src.exists():
        biome_src = Path('/tmp/mcdata/data/bedrock/1.21.60/biomes.json')
    biomes = json.loads(biome_src.read_text())
    biome_out = []
    for b in biomes:
        color = b.get('color', 0x7FA05A)
        if isinstance(color, int):
            color = (0xFF << 24) | (color & 0xFFFFFF)
        else:
            color = 0xFF7FA05A
        name = b.get('name', f'biome_{b.get("id", 0)}')
        biome_out.append({
            'id': b.get('id', 0),
            'name': name,
            'displayName': name,
            'color': color,
        })
    biome_out.sort(key=lambda x: x['id'])
    (OUT_ASSETS / 'biomes.json').write_text(
        json.dumps({'biomes': biome_out}, ensure_ascii=False), encoding='utf-8')
    print(f'biomes: {len(biome_out)}')


if __name__ == '__main__':
    main()
