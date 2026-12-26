#!/usr/bin/env python3
"""
把 Mojang/bedrock-samples 资源包 textures/ 下的全部原版纹理（PNG/TGA）转成
统一的 32x32 像素图标，并生成索引 vanilla_icons.json。

输出:
  - app/src/main/assets/vanilla_icons/*.png
  - app/src/main/assets/vanilla_icons.json
"""
import json
import os
import sys
from pathlib import Path

from PIL import Image

RP = Path(sys.argv[1]) if len(sys.argv) > 1 else Path("/tmp/bsrepo/resource_pack/textures")
ASSETS = Path(sys.argv[2]) if len(sys.argv) > 2 else Path(
    "/workspace/easy-nbt-editor/app/src/main/assets")
OUT_DIR = ASSETS / "vanilla_icons"
OUT_JSON = ASSETS / "vanilla_icons.json"
SIZE = 32


def main():
    if not RP.is_dir():
        print(f"资源包目录不存在: {RP}", file=sys.stderr)
        sys.exit(1)
    OUT_DIR.mkdir(parents=True, exist_ok=True)

    files = []
    for dp, _, fs in os.walk(RP):
        for f in fs:
            low = f.lower()
            if low.endswith((".png", ".tga")):
                files.append(Path(dp) / f)
    files.sort()

    mapping = {}
    written = 0
    skipped = 0
    for src in files:
        rel = src.relative_to(RP)
        key = rel.with_suffix("").as_posix()
        flat = (rel.with_suffix("").as_posix().replace("/", "__")) + ".png"
        dst = OUT_DIR / flat
        if key in mapping:
            skipped += 1
            continue
        try:
            with Image.open(src) as img:
                img = img.convert("RGBA")
                if img.size != (SIZE, SIZE):
                    img = img.resize((SIZE, SIZE), Image.NEAREST)
                img.save(dst, format="PNG", optimize=True)
            mapping[key] = flat
            written += 1
        except Exception as exc:
            print(f"跳过 {rel}: {exc}", file=sys.stderr)
            skipped += 1

    with open(OUT_JSON, "w", encoding="utf-8") as fh:
        json.dump({"size": SIZE, "count": written, "icons": mapping},
                  fh, ensure_ascii=False, separators=(",", ":"))

    total_bytes = sum(p.stat().st_size for p in OUT_DIR.glob("*.png"))
    print(f"源纹理: {len(files)}")
    print(f"生成图标: {written}，跳过: {skipped}")
    print(f"总大小: {total_bytes / 1048576:.2f} MB")
    print(f"输出: {OUT_DIR} 和 {OUT_JSON}")


if __name__ == "__main__":
    main()
