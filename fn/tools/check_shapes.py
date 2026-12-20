#!/usr/bin/env python3
"""レゴ版のチェスト・作業台・かまどの外形が、互いに・lego_cell の 1x1 ブロックと同じかを数値で確かめる。
lego_cell の 1x1 ブロック: 本体 0..16（全面）、ポッチは半径 0.3・高さ 0.17（ブロック単位）= 半径 4.8px・高さ 2.72px（CellModel.STUD_R/STUD_H）。"""
import json, os, sys

M = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets', 'legobuild', 'models', 'block')
CELL = {"body": ((0, 0, 0), (16, 16, 16)), "stud_r": 0.3 * 16, "stud_h": 0.17 * 16}

def shape(name):
    els = json.load(open(os.path.join(M, name + '.json')))['elements']
    body = [e for e in els if e['from'][1] < 16]
    studs = [e for e in els if e['from'][1] >= 16]
    bb = lambda es: (tuple(min(e['from'][i] for e in es) for i in range(3)), tuple(max(e['to'][i] for e in es) for i in range(3)))
    sb = bb(studs)
    return {"body": bb(body), "all": bb(els), "stud_r": round((sb[1][0] - sb[0][0]) / 2, 3),
            "stud_d_z": round(sb[1][2] - sb[0][2], 3), "stud_h": round(sb[1][1] - sb[0][1], 3),
            "stud_center": (round((sb[0][0] + sb[1][0]) / 2, 3), round((sb[0][2] + sb[1][2]) / 2, 3)), "n": len(els)}

ok = True
names = ['lego_chest', 'lego_crafting_table', 'lego_furnace', 'lego_furnace_on']
shapes = {n: shape(n) for n in names}
for n, s in shapes.items():
    print(f"{n:22s} 本体 {s['body']} 全体 {s['all']} ポッチ 半径 {s['stud_r']} 奥行き {s['stud_d_z']} 高さ {s['stud_h']} 中心 {s['stud_center']} 要素 {s['n']}")
ref = shapes[names[0]]
for n, s in shapes.items():
    if s != ref:
        ok = False; print("NG: 外形が違う:", n)
if ref['body'] != CELL['body']: ok = False; print("NG: 本体が 1x1 ブロックと違う")
# lego_cell は 12 角形（辺の中点まで 4.64、角まで 4.8）、こちらは細い箱 8 本（4.76 と 4.8）。0.2px までの差は同じとみなす
if abs(ref['stud_r'] - CELL['stud_r']) > 0.2 or abs(ref['stud_d_z'] / 2 - CELL['stud_r']) > 0.2: ok = False; print("NG: ポッチの半径")
if abs(ref['stud_h'] - CELL['stud_h']) > 0.01: ok = False; print("NG: ポッチの高さ")
if ref['stud_center'] != (8, 8): ok = False; print("NG: ポッチの中心")
print("OK: 3 種とも同じ外形で、lego_cell の 1x1 ブロックと同じ" if ok else "NG")
sys.exit(0 if ok else 1)
