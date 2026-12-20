#!/usr/bin/env python3
"""部品アイテム 20 種・基礎板のモデル JSON とテクスチャを作る。

使い方: python3 cell/tools/gen_models.py （リポのどこからでも可）
出力先: cell/src/client/resources/assets/legobuild/
"""
import json
import os
import struct
import zlib

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "client", "resources", "assets", "legobuild")
SIZES = [(1, 1), (1, 2), (1, 3), (1, 4), (1, 6), (1, 8), (2, 2), (2, 3), (2, 4), (2, 6)]
STUD_H = 0.17  # ポッチの高さ（ポッチ間隔に対して）
STUD_W = 0.47  # ポッチの四角の一辺（45° 回したものと重ねて八角形ふうにする）
GREEN = (0x23, 0x78, 0x41)


def write(path, obj):
    full = os.path.join(ROOT, path)
    os.makedirs(os.path.dirname(full), exist_ok=True)
    with open(full, "w", encoding="utf-8") as f:
        json.dump(obj, f, ensure_ascii=False, separators=(",", ":"))
        f.write("\n")


def png(path, pixels, w=16, h=16):
    raw = b"".join(b"\x00" + bytes(c for px in pixels[y * w:(y + 1) * w] for c in px) for y in range(h))

    def chunk(t, d):
        c = struct.pack(">I", len(d)) + t + d
        return c + struct.pack(">I", zlib.crc32(t + d) & 0xFFFFFFFF)

    data = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)) \
        + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")
    full = os.path.join(ROOT, path)
    os.makedirs(os.path.dirname(full), exist_ok=True)
    with open(full, "wb") as f:
        f.write(data)


def bordered(base, edge):
    px = []
    for y in range(16):
        for x in range(16):
            e = x in (0, 15) or y in (0, 15)
            c = edge if e else base
            px.append((c[0], c[1], c[2], 255))
    return px


def r(v):
    return round(v, 4)


def faces(tint, uv_full=True):
    f = {}
    for d in ("north", "south", "east", "west", "up", "down"):
        face = {"texture": "#all"}
        face["uv"] = [0, 0, 16, 16] if uv_full else [5, 5, 11, 11]
        if tint:
            face["tintindex"] = 0
        f[d] = face
    return f


def stud_elements(cx, cz, y, s, tint, tex_uv_full=False):
    """ポッチ 1 個 = 四角 + 45° 回した四角。"""
    w = STUD_W * s / 2
    h = STUD_H * s
    out = []
    for rot in (0, 45):
        e = {
            "from": [r(cx - w), r(y), r(cz - w)],
            "to": [r(cx + w), r(y + h), r(cz + w)],
            "faces": faces(tint, tex_uv_full),
        }
        if rot:
            e["rotation"] = {"origin": [r(cx), r(y), r(cz)], "axis": "y", "angle": 45}
        out.append(e)
    return out


def piece_model(plate, a, b):
    # ポッチ間隔 s（モデル単位）。長い辺が 16 に収まるように。1x1 は 8。
    s = 16.0 / max(a, b, 2)
    body_h = s / 3 if plate else s
    total = body_h + STUD_H * s
    x0 = 8 - a * s / 2
    z0 = 8 - b * s / 2
    y0 = 8 - total / 2
    elems = [{
        "from": [r(x0), r(y0), r(z0)],
        "to": [r(x0 + a * s), r(y0 + body_h), r(z0 + b * s)],
        "faces": faces(True, True),
    }]
    for i in range(a):
        for j in range(b):
            elems += stud_elements(x0 + (i + 0.5) * s, z0 + (j + 0.5) * s, y0 + body_h, s, True)
    return {
        "parent": "minecraft:block/block",
        "textures": {"all": "legobuild:block/lego_item", "particle": "legobuild:block/lego_item"},
        "elements": elems,
        "display": {
            "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 1, 0], "scale": [0.3, 0.3, 0.3]},
            "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 1, 0], "scale": [0.3, 0.3, 0.3]},
        },
    }


def main():
    # テクスチャ
    png("textures/block/lego_white.png", [(255, 255, 255, 255)] * 256)
    png("textures/block/lego_item.png", bordered((255, 255, 255), (206, 206, 206)))
    dark = tuple(int(c * 0.82) for c in GREEN)
    png("textures/block/baseplate.png", bordered(GREEN, dark))

    # 部品アイテム 20 種
    for plate in (False, True):
        for a, b in SIZES:
            pid = ("plate_" if plate else "brick_") + f"{a}x{b}"
            write(f"models/item/{pid}.json", piece_model(plate, a, b))
            write(f"items/{pid}.json", {
                "model": {
                    "type": "minecraft:model",
                    "model": f"legobuild:item/{pid}",
                    "tints": [{"type": "minecraft:dye", "default": -1}],
                }
            })

    # 基礎板（緑の板 + 上面のポッチ 1 個）
    s = 16.0
    elems = [{"from": [0, 0, 0], "to": [16, 16, 16], "faces": {
        d: {"texture": "#all", "uv": [0, 0, 16, 16], "cullface": d} for d in ("north", "south", "east", "west", "up", "down")}}]
    for e in stud_elements(8, 8, 16, s, False):
        for f in e["faces"].values():
            f["uv"] = [5, 5, 11, 11]
        del e["faces"]["down"]
        elems.append(e)
    write("models/block/baseplate.json", {
        "parent": "minecraft:block/block",
        "textures": {"all": "legobuild:block/baseplate", "particle": "legobuild:block/baseplate"},
        "elements": elems,
    })
    write("blockstates/baseplate.json", {"variants": {"": {"model": "legobuild:block/baseplate"}}})
    write("items/baseplate.json", {"model": {"type": "minecraft:model", "model": "legobuild:block/baseplate"}})


if __name__ == "__main__":
    main()
