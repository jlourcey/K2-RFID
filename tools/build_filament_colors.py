#!/usr/bin/env python3
"""
build_filament_colors.py - build the Android app's colour library from SpoolmanDB.

SpoolmanDB (https://github.com/Donkie/SpoolmanDB, MIT licence) is a community list of
filaments with each manufacturer's colour names and hex codes. This script squeezes it
into one small JSON file that the app ships with, so the colour list works offline.

Usage (re-run whenever you want newer colours):
    git clone --depth 1 https://github.com/Donkie/SpoolmanDB /tmp/SpoolmanDB
    python3 tools/build_filament_colors.py /tmp/SpoolmanDB

Output: Android/SpoolID/app/src/main/assets/filament_colors.json
    {
      "source": "...",
      "basic":  [["White", "FFFFFF"], ...],
      "brands": [{"name": "JAYO", "colors": [["Mint Green", "7FFFD4", "PLA"], ...]}, ...]
    }
"""

from __future__ import annotations

import glob
import json
import os
import re
import subprocess
import sys

OUT = os.path.join(os.path.dirname(__file__), "..", "Android", "SpoolID", "app", "src", "main",
                   "assets", "filament_colors.json")

# Plain colour names everybody knows, shown first in the app ("Basic colours").
BASIC = [
    ("White", "FFFFFF"), ("Black", "000000"), ("Light Grey", "C0C0C0"), ("Grey", "808080"),
    ("Dark Grey", "404040"), ("Silver", "A8A9AD"), ("Red", "E00000"), ("Dark Red", "8B0000"),
    ("Orange", "FF7F00"), ("Yellow", "FFE000"), ("Gold", "D4AF37"), ("Beige", "E8D8B0"),
    ("Brown", "7B4A2A"), ("Lime Green", "7FE000"), ("Green", "00A000"), ("Dark Green", "006400"),
    ("Mint Green", "98FFCC"), ("Teal", "008080"), ("Cyan", "00C8FF"), ("Light Blue", "87CEEB"),
    ("Blue", "0050E0"), ("Navy Blue", "001F5B"), ("Purple", "7F00C0"), ("Lavender", "C8A2E0"),
    ("Pink", "FF8FC0"), ("Magenta", "E000A0"), ("Transparent / Natural", "F2F2EE"),
]

HEX6 = re.compile(r"^[0-9A-Fa-f]{6}$")


def first_hex(c: dict) -> str | None:
    h = c.get("hex")
    if not h and c.get("hexes"):
        h = c["hexes"][0]              # multi-colour filament: use the first colour
    if not h:
        return None
    h = h.strip().lstrip("#")[:6]
    return h.upper() if HEX6.match(h) else None


def main(src: str) -> int:
    brands: dict[str, dict[tuple[str, str], list]] = {}
    for path in sorted(glob.glob(os.path.join(src, "filaments", "*.json"))):
        with open(path, encoding="utf-8") as f:
            data = json.load(f)
        brand = data["manufacturer"].strip()
        colors = brands.setdefault(brand, {})
        for fil in data.get("filaments", []):
            material = (fil.get("material") or "").strip()
            for c in fil.get("colors", []):
                name = (c.get("name") or "").strip()
                hx = first_hex(c)
                if not name or not hx:
                    continue
                key = (name.lower(), hx)
                entry = colors.setdefault(key, [name, hx, []])
                if material and material not in entry[2]:
                    entry[2].append(material)

    out_brands = []
    for brand in sorted(brands, key=str.lower):
        cols = sorted(brands[brand].values(), key=lambda e: (e[0].lower(), e[1]))
        if cols:
            out_brands.append({"name": brand,
                               "colors": [[n, h, ", ".join(m)] for n, h, m in cols]})

    try:
        rev = subprocess.run(["git", "-C", src, "rev-parse", "--short", "HEAD"],
                             capture_output=True, text=True, check=True).stdout.strip()
    except Exception:
        rev = "unknown"

    out = {
        "source": f"SpoolmanDB https://github.com/Donkie/SpoolmanDB (MIT licence, commit {rev})",
        "basic": [list(b) for b in BASIC],
        "brands": out_brands,
    }
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", encoding="utf-8") as f:
        json.dump(out, f, ensure_ascii=False, separators=(",", ":"))
    total = sum(len(b["colors"]) for b in out_brands)
    print(f"wrote {os.path.normpath(OUT)}: {len(out_brands)} brands, {total} colours, "
          f"{os.path.getsize(OUT) // 1024} KB")
    return 0


if __name__ == "__main__":
    if len(sys.argv) != 2:
        print(__doc__)
        sys.exit(1)
    sys.exit(main(sys.argv[1]))
