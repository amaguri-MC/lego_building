"""金閣寺の設計図を作る（決定的）。

敷地 40x32（X×Z）。建物は奥（Z の小さい側）、手前（Z の大きい側）に池。
- 石段（light_gray）
- 1 層目: tan/white の壁、brown の柱と梁
- 2 層目・3 層目: gold
- 各層の屋根: dark_brown のプレートを段々に外へずらして軒を張り出し、角を 1 段反り上げる。上は寄棟で内へ。
- 屋根のてっぺんに金の鳳凰
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from lib import Voxels, pack, order, write_json, size_of  # noqa: E402

SX, SZ = 40, 32
SY3 = 90
ROOF = "dark_brown"


class Rect:
    def __init__(self, x0, z0, x1, z1):  # x1, z1 は含まない
        self.x0, self.z0, self.x1, self.z1 = x0, z0, x1, z1

    def grow(self, e, ez=None):
        ez = e if ez is None else ez
        return Rect(self.x0 - e, self.z0 - ez, self.x1 + e, self.z1 + ez)

    def cells(self):
        for x in range(self.x0, self.x1):
            for z in range(self.z0, self.z1):
                yield x, z


def fill(v, r, y3, color, h=1):
    for x, z in r.cells():
        v.set(x, y3, z, color, h)


def off(base, x, z):
    """base の外へどれだけはみ出しているか（X, Z 別々）"""
    return (max(base.x0 - x, x - (base.x1 - 1), 0), max(base.z0 - z, z - (base.z1 - 1), 0))


def fill_shape(v, base, y3, pred, color=None):
    big = base.grow(8)
    for x, z in big.cells():
        ox, oz = off(base, x, z)
        if pred(ox, oz):
            v.set(x, y3, z, color or ROOF)


def roof(v, base, y3, top, E=4, steep_after=99):
    """薄い軒（プレート 2 枚）を E マス張り出し、四隅を 2 プレート反り上げ、上は寄棟で top へ。
    隅は 1 枚ごとに斜めへ 1 マスしか伸ばせない（2 幅の部品で支えるため）ので、隅だけ後から上の段で伸ばす＝反り。
    返り値: 次の y3。"""
    fill_shape(v, base, y3, lambda ox, oz: ox <= 1 and oz <= 1)                                   # 桁
    fill_shape(v, base, y3 + 1, lambda ox, oz: (ox <= E and oz <= 1) or (ox <= 0 and oz <= E))       # 軒 1 枚目（隅のマスを取り合わないよう Z 側は 1 列細く）
    fill_shape(v, base, y3 + 2, lambda ox, oz: (ox <= E and oz <= 2) or (ox <= 2 and oz <= E))       # 軒 2 枚目
    fill_shape(v, base, y3 + 3, lambda ox, oz: 2 <= ox <= E and 2 <= oz <= E and min(ox, oz) <= 3)  # 反り 1
    fill_shape(v, base, y3 + 4, lambda ox, oz: E - 1 <= ox <= E and E - 1 <= oz <= E)              # 反り 2
    fill_shape(v, base, y3 + 5, lambda ox, oz: ox == E and oz == E)                               # 反り 3（先端）
    y = y3 + 2
    # 寄棟（屋根の本体）: 軒より 2 マス内側から、1 枚ごとに 1 マスずつ内へ
    cur = base.grow(E - 2)
    n = 0
    while True:
        fill(v, cur, y, ROOF)
        y += 1
        n += 1
        if n > steep_after:  # 上の方は 2 枚ごとに内へ（急な勾配＝反りの曲線）
            fill(v, cur, y, ROOF)
            y += 1
        nx0 = min(cur.x0 + 1, top.x0)
        nz0 = min(cur.z0 + 1, top.z0)
        nx1 = max(cur.x1 - 1, top.x1)
        nz1 = max(cur.z1 - 1, top.z1)
        if (nx0, nz0, nx1, nz1) == (cur.x0, cur.z0, cur.x1, cur.z1):
            break
        cur = Rect(nx0, nz0, nx1, nz1)
    return y


def walls(v, r, y3, nblocks, pillar, panel, beam, inner, step=3, low_panel=None, window=None, win_rows=()):
    """外周に柱（pillar）と壁（panel）、最上段は梁（beam）。中は inner で埋める。"""
    for by in range(nblocks):
        y = y3 + by * 3
        top = by == nblocks - 1
        for x, z in r.cells():
            edge_x = x in (r.x0, r.x1 - 1)
            edge_z = z in (r.z0, r.z1 - 1)
            if not (edge_x or edge_z):
                v.set(x, y, z, inner, 3)
                continue
            if top:
                c = beam
            else:
                corner = edge_x and edge_z
                along = (z - r.z0) if edge_x else (x - r.x0)
                is_p = corner or along % step == 0
                c = pillar if is_p else (low_panel if (low_panel and by == 0) else panel)
                if window and by in win_rows and not corner and along % step == step // 2 + 1:
                    c = window
            v.set(x, y, z, c, 3)
    return y3 + nblocks * 3


def build():
    v = Voxels(SX, SY3, SZ)
    cx = SX // 2
    # --- 池（手前）: 水のプレートと小島
    for x in range(1, SX - 1):
        for z in range(22, SZ - 1):
            dx = (x + 0.5 - cx) / 19.0
            dz = (z + 0.5 - 26.5) / 5.6
            if dx * dx + dz * dz <= 1.0:
                v.set(x, 0, z, "water")
    for (ix, iz, rr) in ((9, 27, 1.6), (29, 26, 2.1)):
        for x in range(ix - 3, ix + 4):
            for z in range(iz - 3, iz + 4):
                if (x + 0.5 - ix) ** 2 + (z + 0.5 - iz) ** 2 <= rr * rr:
                    v.set(x, 0, z, "dark_gray", 3)
                    v.set(x, 3, z, "green", 1)
        v.set(ix, 4, iz, "dark_green", 3)  # 松
    # --- 石段
    stone = Rect(cx - 13, 2, cx + 13, 22)
    fill(v, stone, 0, "light_gray", 3)
    y = 3
    # --- 1 層目（4 ブロック）
    f1 = Rect(cx - 11, 4, cx + 11, 20)
    y = walls(v, f1, y, 4, "brown", "white", "brown", "tan", step=3, low_panel="tan")
    # --- 屋根 1（裳階）→ 2 層目（縁側の床まで）
    f2 = Rect(cx - 10, 5, cx + 10, 19)
    veranda = f2.grow(1)
    y = roof(v, f1, y, veranda)
    # 縁側の床（brown）と手すり（gold の柱＋上の横木）
    fill(v, veranda, y, "brown")
    y += 1
    for x, z in veranda.cells():
        ex = x in (veranda.x0, veranda.x1 - 1)
        ez = z in (veranda.z0, veranda.z1 - 1)
        if ex or ez:
            along = (z - veranda.z0) if ex else (x - veranda.x0)
            if (ex and ez) or along % 2 == 0:
                v.set(x, y, z, "gold", 3)
            v.set(x, y + 3, z, "gold", 1)
    # --- 2 層目（4 ブロック、金）
    y = walls(v, f2, y, 4, "gold", "gold", "gold", "gold", step=3)
    # --- 屋根 2 → 3 層目
    f3 = Rect(cx - 5, 7, cx + 5, 17)
    y = roof(v, f2, y, f3, steep_after=6)
    # --- 3 層目（金の壁に黒い縦の窓）
    y = walls(v, f3, y, 3, "gold", "gold", "gold", "gold", step=3, window="black", win_rows=(0, 1))
    # --- 屋根 3（宝形）→ てっぺん
    apex = Rect(cx - 1, 11, cx + 1, 13)
    y = roof(v, f3, y, apex, E=3, steep_after=3)
    # --- 鳳凰（金）
    v.set(cx - 1, y, 11, "gold", 3)       # 台（1x2 ブロック, Z 方向）
    v.set(cx - 1, y, 12, "gold", 3)
    y += 3
    for x in range(cx - 3, cx + 1):           # 翼（1x4 プレート, X 方向）
        v.set(x, y, 12, "gold", 1)
    v.set(cx - 1, y, 11, "gold", 1)           # 尾
    y += 1
    v.set(cx - 1, y, 12, "gold", 3)           # 胴と頭（1x1 ブロック）
    y += 3
    return v, y


def main():
    v, top = build()
    log = []
    pieces, dropped = pack(v, log)
    pieces = order(pieces)
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.join(
        os.path.dirname(__file__), "../../src/main/resources/data/legobuild/blueprints/kinkakuji.json")
    sz = size_of(pieces)
    write_json(out, "kinkakuji", "金閣寺", pieces, [SX, sz[1], SZ])
    print(f"部品 {len(pieces)} 個 / 大きさ {size_of(pieces)} (高さ {sz[1] / 3:.1f}) / 取りこぼし {dropped}")
    for l in log:
        print("  ", l)


if __name__ == "__main__":
    main()
