#!/usr/bin/env python3
"""部品アイテム 28 種・基礎板のモデル JSON とテクスチャを作る。

使い方: python3 cell/tools/gen_models.py （リポのどこからでも可）
出力先: cell/src/client/resources/assets/legobuild/
"""
import json
import math
import os
import struct
import zlib

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "client", "resources", "assets", "legobuild")
SIZES = [(1, 1), (1, 2), (1, 3), (1, 4), (1, 6), (1, 8), (2, 2), (2, 3), (2, 4), (2, 6)]
STUD_H = 0.17  # ポッチの高さ（ポッチ間隔に対して）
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


def stud_elements(cx, cz, y, s, tint, tex_uv_full=False, strips=8):
    """ポッチ 1 個 = lego_cell と同じ円柱（半径 0.3・高さ 0.17）を、重ならない細い箱を並べて近似する（基礎板と同じ作り）。"""
    rad = 0.3 * s
    h = STUD_H * s
    out = []
    for i in range(strips):
        za = -rad + 2 * rad * i / strips
        zb = -rad + 2 * rad * (i + 1) / strips
        zm = (za + zb) / 2
        hw = math.sqrt(max(0.0, rad * rad - zm * zm))
        fs = {}
        for d in ("north", "south", "east", "west", "up"):
            face = {"texture": "#all", "uv": [0, 0, 16, 16] if tex_uv_full else [5, 5, 11, 11]}
            if tint:
                face["tintindex"] = 0
            fs[d] = face
        out.append({"from": [r(cx - hw), r(y), r(cz + za)], "to": [r(cx + hw), r(y + h), r(cz + zb)], "faces": fs})
    return out


def round_stud(cx, cz, y, s, strips=8):
    """ポッチ 1 個 = lego_cell と同じ円柱（半径 0.3・高さ 0.17）を、Z 方向に切った細い箱を並べて近似する。
    箱どうしは重ならない（上面が同じ高さで重なるとちらついて、ひび割れたように見えるため）。
    上面の uv は位置そのまま（無地の所）、横は無地の帯。"""
    rad = 0.3 * s
    h = STUD_H * s
    out = []
    for i in range(strips):
        za = -rad + 2 * rad * i / strips
        zb = -rad + 2 * rad * (i + 1) / strips
        zm = (za + zb) / 2
        hw = math.sqrt(max(0.0, rad * rad - zm * zm))
        x0, x1, z0, z1 = cx - hw, cx + hw, cz + za, cz + zb
        fs = {
            "up": {"texture": "#all", "uv": [r(x0), r(z0), r(x1), r(z1)]},
            "north": {"texture": "#all", "uv": [r(x0), 5, r(x1), r(5 + h)]},
            "south": {"texture": "#all", "uv": [r(x0), 5, r(x1), r(5 + h)]},
            "east": {"texture": "#all", "uv": [r(z0), 5, r(z1), r(5 + h)]},
            "west": {"texture": "#all", "uv": [r(z0), 5, r(z1), r(5 + h)]},
        }
        out.append({"from": [r(x0), r(y), r(z0)], "to": [r(x1), r(y + h), r(z1)], "faces": fs})
    return out


def box(x0, y0, z0, x1, y1, z1, uv_full=True):
    return {"from": [r(x0), r(y0), r(z0)], "to": [r(x1), r(y1), r(z1)], "faces": faces(True, uv_full)}


def model_json(elems):
    return {
        "parent": "minecraft:block/block",
        "textures": {"all": "legobuild:block/lego_item", "particle": "legobuild:block/lego_item"},
        "elements": elems,
        "display": {
            "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 1, 0], "scale": [0.3, 0.3, 0.3]},
            "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 1, 0], "scale": [0.3, 0.3, 0.3]},
        },
    }


def frame(a, b, h_plates):
    """ポッチ間隔 s と原点。長い辺が 16 に収まるように（1x1 は 8）。高さ方向も中央に。"""
    s = 16.0 / max(a, b, 2)
    total = s * h_plates / 3 + STUD_H * s
    return s, 8 - a * s / 2, 8 - total / 2, 8 - b * s / 2


def piece_model(plate, a, b):
    s, x0, y0, z0 = frame(a, b, 1 if plate else 3)
    body_h = s / 3 if plate else s
    elems = [box(x0, y0, z0, x0 + a * s, y0 + body_h, z0 + b * s)]
    for i in range(a):
        for j in range(b):
            elems += stud_elements(x0 + (i + 0.5) * s, z0 + (j + 0.5) * s, y0 + body_h, s, True)
    return model_json(elems)


STEPS = 6


def slope_model(n, inv):
    """スロープ（v=0 の列が斜め。逆スロープは下が斜め）。斜面は細い段で近似する。"""
    s, x0, y0, z0 = frame(n, 2, 3)
    p = s / 3  # 1 プレート
    elems = [box(x0, y0, z0 + s, x0 + n * s, y0 + s, z0 + 2 * s)]  # v=1 の列
    if not inv:
        elems.append(box(x0, y0, z0, x0 + n * s, y0 + p, z0 + s))  # 下の 1 プレートの縁
        for k in range(STEPS):
            ya = y0 + p + 2 * p * k / STEPS
            yb = y0 + p + 2 * p * (k + 1) / STEPS
            zf = z0 + s * (k + 0.5) / STEPS
            elems.append(box(x0, ya, zf, x0 + n * s, yb, z0 + s))
        studs = [(i, 1) for i in range(n)]
    else:
        elems.append(box(x0, y0 + 2 * p, z0, x0 + n * s, y0 + s, z0 + s))  # 上の 1 プレートの縁
        for k in range(STEPS):
            yb = y0 + 2 * p - 2 * p * k / STEPS
            ya = y0 + 2 * p - 2 * p * (k + 1) / STEPS
            zf = z0 + s * (k + 0.5) / STEPS
            elems.append(box(x0, ya, zf, x0 + n * s, yb, z0 + s))
        studs = [(i, j) for i in range(n) for j in range(2)]
    for i, j in studs:
        elems += stud_elements(x0 + (i + 0.5) * s, z0 + (j + 0.5) * s, y0 + s, s, True)
    return model_json(elems)


def arch_model(b, h_plates, hollow_top, c, half):
    """アーチ（1 x b、下が楕円にくり抜かれる）。弧は細い柱で近似する。"""
    s, x0, y0, z0 = frame(1, b, h_plates)
    p = s / 3
    top = y0 + h_plates * p
    elems = [box(x0, y0 + hollow_top * p, z0, x0 + s, top, z0 + b * s)]  # 上の帯
    v0, v1 = c - half, c + half
    elems.append(box(x0, y0, z0, x0 + s, y0 + hollow_top * p, z0 + v0 * s))  # 両端の柱
    elems.append(box(x0, y0, z0 + v1 * s, x0 + s, y0 + hollow_top * p, z0 + b * s))
    k_all = int(round(2 * half * 4))
    for k in range(k_all):
        va = v0 + 2 * half * k / k_all
        vb = v0 + 2 * half * (k + 1) / k_all
        vm = (va + vb) / 2
        x = (vm - c) / half
        yc = hollow_top * math.sqrt(max(0.0, 1 - x * x))
        if yc < hollow_top - 0.01:
            elems.append(box(x0, y0 + yc * p, z0 + va * s, x0 + s, y0 + hollow_top * p, z0 + vb * s))
    for j in range(b):
        elems += stud_elements(x0 + 0.5 * s, z0 + (j + 0.5) * s, top, s, True)
    return model_json(elems)


def all_pieces():
    out = []
    for plate in (False, True):
        for a, b in SIZES:
            out.append((("plate_" if plate else "brick_") + f"{a}x{b}", piece_model(plate, a, b)))
    for inv in (False, True):
        for n in (1, 2, 4):
            out.append((("slope_inv_" if inv else "slope_") + f"{n}x2", slope_model(n, inv)))
    out.append(("arch_1x4", arch_model(4, 3, 2, 2.0, 1.0)))
    out.append(("arch_1x6x2", arch_model(6, 6, 4, 3.0, 2.0)))
    return out


def main():
    # テクスチャ
    png("textures/block/lego_white.png", [(255, 255, 255, 255)] * 256)
    png("textures/block/lego_item.png", bordered((255, 255, 255), (206, 206, 206)))
    dark = tuple(int(c * 0.82) for c in GREEN)
    png("textures/block/baseplate.png", bordered(GREEN, dark))

    # 部品アイテム 28 種
    for pid, model in all_pieces():
        write(f"models/item/{pid}.json", model)
        write(f"items/{pid}.json", {
            "model": {
                "type": "minecraft:model",
                "model": f"legobuild:item/{pid}",
                "tints": [{"type": "minecraft:dye", "default": -1}],
            }
        })

    # 基礎板（緑の板 + 上面のポッチ 1 個。lego_cell と同じ円柱）
    s = 16.0
    elems = [{"from": [0, 0, 0], "to": [16, 16, 16], "faces": {
        d: {"texture": "#all", "uv": [0, 0, 16, 16], "cullface": d} for d in ("north", "south", "east", "west", "up", "down")}}]
    elems += round_stud(8, 8, 16, s)
    write("models/block/baseplate.json", {
        "parent": "minecraft:block/block",
        "textures": {"all": "legobuild:block/baseplate", "particle": "legobuild:block/baseplate"},
        "elements": elems,
    })
    write("blockstates/baseplate.json", {"variants": {"": {"model": "legobuild:block/baseplate"}}})
    write("items/baseplate.json", {"model": {"type": "minecraft:model", "model": "legobuild:block/baseplate"}})


if __name__ == "__main__":
    main()
