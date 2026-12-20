"""テスト用：小さな家（1 人で 10 分ほど）。遊びの確認用。

敷地 12x12。灰色の基礎板の上に、白い壁（1 マス厚、4 段）、正面にアーチの入口と窓、
茶色の軒のプレートを 1 マス張り出し、赤いスロープの切妻屋根。煙突つき。
ブロック・プレート・スロープ・アーチをすべて使う。軒は張り出しているので、壁より先に置くと落ちる。
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from lib import Voxels, pack, order, write_json, size_of, piece_weight  # noqa: E402

S = 12
WALL, ROOF, BASE, TRIM = "white", "red", "light_gray", "brown"


def build():
    v = Voxels(S, 40, S)
    fixed = []
    # 基礎板（プレート 1 枚）と玄関の段
    for x in range(1, 11):
        for z in range(1, 11):
            v.set(x, 0, z, BASE, 1)
    for x in (5, 6):
        v.set(x, 0, 11, BASE, 1)
    y = 1
    # 柵: 基礎板の外周に茶色の柱（1 マスおき）と白い横木（正面の真ん中は門）
    for x in range(1, 11):
        for z in range(1, 11):
            if not (x in (1, 10) or z in (1, 10)):
                continue
            if z == 10 and x in (5, 6):
                continue
            along = x if z in (1, 10) else z
            if (x in (1, 10) and z in (1, 10)) or along % 2 == 1:
                v.set(x, 1, z, TRIM, 3)
            v.set(x, 4, z, WALL, 1)
    # 壁: x 2..9、z 3..8 の外周（白）。角は茶色の柱
    x0, x1, z0, z1 = 2, 10, 3, 9
    for by in range(5):
        for x in range(x0, x1):
            for z in range(z0, z1):
                if not (x in (x0, x1 - 1) or z in (z0, z1 - 1)):
                    continue
                corner = x in (x0, x1 - 1) and z in (z0, z1 - 1)
                # 入口: 正面（z=8）の x=5,6 を下 2 段あけ、3 段目はアーチ
                if z == z1 - 1 and x in (5, 6) and by <= 1:
                    continue
                if z == z1 - 1 and 4 <= x <= 7 and by == 2:
                    continue
                # 窓: 横（x の面）の z=5 と、裏（z=3）の x=4,7 を 2 段目だけあける
                if by in (1, 2) and ((x in (x0, x1 - 1) and z == 5) or (z == z0 and x in (4, 7))):
                    continue
                v.set(x, y + 3 * by, z, TRIM if corner else WALL, 3)
    fixed.append(["arch_1x4", WALL, 4, y + 6, z1 - 1, 1])       # 入口のアーチ（x 4..7）
    y += 15
    # 軒: 茶色のプレートを 1 マス張り出す（x 1..10, z 2..9）
    for x in range(1, 11):
        for z in range(2, 10):
            v.set(x, y, z, TRIM, 1)
    y += 1
    # 切妻屋根: 前後（±z）にスロープ、1 段ごとに 1 マス内へ
    for k in range(3):
        za, zb = 2 + k, 9 - k
        x = 1
        for n in (4, 4, 2):
            fixed.append([f"slope_{n}x2", ROOF, x, y, za, 0])      # 手前が低い（-z）
            fixed.append([f"slope_{n}x2", ROOF, x, y, zb - 1, 2])  # 奥が低い（+z）
            x += n
        for xx in range(1, 11):
            for z in range(za + 2, zb - 1):
                v.set(xx, y, z, ROOF, 3)
        y += 3
    # 棟: 2 列をプレートで閉じる（z 5..6）
    for xx in range(1, 11):
        for z in (5, 6):
            v.set(xx, y, z, ROOF, 1)
    y += 1
    # 煙突（白）: 棟の上に 1x1 を 2 段
    for k in range(2):
        v.set(7, y + 3 * k, 5, WALL, 3)
    return v, fixed, y + 6


def main():
    v, fixed, top = build()
    log = []
    pieces, dropped = pack(v, log, fixed=fixed)
    pieces = order(pieces)
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.join(
        os.path.dirname(__file__), "../../src/main/resources/data/legobuild/blueprints/test_house.json")
    sz = size_of(pieces)
    write_json(out, "test_house", "テスト用：小さな家", pieces, [S, sz[1], S])
    units = sum(piece_weight(p) for p in pieces)
    print(f"部品 {len(pieces)} 個 / 大きさ {sz} / 取りこぼし {dropped} / 素材 {units} 単位 = {units / 24:.1f} ブロック")
    for l in log:
        print("  ", l)


if __name__ == "__main__":
    main()
