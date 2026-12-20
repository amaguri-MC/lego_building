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
SY3 = 120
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


def ctr(cx, cz, ax, az):
    """中心のマス (cx, cz) から左右 ax・前後 az マスずつ広げた奇数幅の四角"""
    return Rect(cx - ax, cz - az, cx + ax + 1, cz + az + 1)


def slope_run(fixed, side, r, y3, color=ROOF):
    """四角 r の 1 辺（外側 2 列）にスロープを並べる。隅の 2x2 は除く。side: -z/+z/-x/+x"""
    if side in ("-z", "+z"):
        lo, hi = r.x0 + 2, r.x1 - 2
    else:
        lo, hi = r.z0 + 2, r.z1 - 2
    u = lo
    while u < hi:
        n = 4 if hi - u >= 4 else (2 if hi - u >= 2 else 1)
        tid = f"slope_{n}x2"
        if side == "-z":
            fixed.append([tid, color, u, y3, r.z0, 0])
        elif side == "+z":
            fixed.append([tid, color, u, y3, r.z1 - 2, 2])
        elif side == "-x":
            fixed.append([tid, color, r.x0, y3, u, 3])
        else:
            fixed.append([tid, color, r.x1 - 2, y3, u, 1])
        u += n


def roof_slope(v, fixed, base, y3, top, E=4):
    """スロープ屋根の案: 軒（プレート）は同じ。本体はスロープを 1 段ごとに 2 マス内へ。"""
    fill_shape(v, base, y3, lambda ox, oz: ox <= 1 and oz <= 1)
    fill_shape(v, base, y3 + 1, lambda ox, oz: (ox <= E and oz <= 1) or (ox <= 0 and oz <= E))
    fill_shape(v, base, y3 + 2, lambda ox, oz: (ox <= E and oz <= 2) or (ox <= 2 and oz <= E))
    fill_shape(v, base, y3 + 3, lambda ox, oz: 2 <= ox <= E and 2 <= oz <= E and min(ox, oz) <= 3)
    fill_shape(v, base, y3 + 4, lambda ox, oz: E - 1 <= ox <= E and E - 1 <= oz <= E)
    fill_shape(v, base, y3 + 5, lambda ox, oz: ox == E and oz == E)
    fill(v, base.grow(E - 2), y3 + 2, ROOF)
    y = y3 + 3
    cur = base.grow(E - 2)
    while (cur.x0, cur.z0, cur.x1, cur.z1) != (top.x0, top.z0, top.x1, top.z1):
        nx0 = min(cur.x0 + 2, top.x0)
        nz0 = min(cur.z0 + 2, top.z0)
        nxt = Rect(nx0, nz0, cur.x1 - (nx0 - cur.x0), cur.z1 - (nz0 - cur.z0))
        sx_ = nx0 - cur.x0
        sz_ = nz0 - cur.z0
        # 縮む辺はスロープ、縮まない辺はふつうのブロック
        for x, z in cur.cells():
            ox = min(x - cur.x0, cur.x1 - 1 - x)
            oz = min(z - cur.z0, cur.z1 - 1 - z)
            edge_x = ox < 2 and sx_ > 0
            edge_z = oz < 2 and sz_ > 0
            if (edge_x and oz >= 2) or (edge_z and ox >= 2):
                continue  # スロープの場所
            last = (nxt.x0, nxt.z0, nxt.x1, nxt.z1) == (top.x0, top.z0, top.x1, top.z1)
            if not last and min(ox, oz) >= 6:
                continue  # 中は空ける（次の段の外周 4 列だけ支える）
            v.set(x, y, z, ROOF, 3)
        if sz_ > 0:
            slope_run(fixed, "-z", cur, y)
            slope_run(fixed, "+z", cur, y)
        if sx_ > 0:
            slope_run(fixed, "-x", cur, y)
            slope_run(fixed, "+x", cur, y)
        # スロープの低い側の上は空ける
        y += 3
        cur = nxt
    return y


def phoenix(fixed, cx, cz, y):
    """金の鳳凰。前は +Z（池の側）。翼を左右に広げて先を上げ、首を立て、長い尾を後ろへ。返り値: 一番上の y3"""
    G = "gold"
    fixed.append(["brick_1x1", G, cx, y, cz, 0])                 # 台
    fixed.append(["plate_1x6", G, cx, y + 3, cz - 3, 0])        # 胴（後ろ 3・前 2）
    fixed.append(["plate_1x3", G, cx - 1, y + 4, cz, 1])        # 翼の付け根
    fixed.append(["plate_1x3", G, cx, y + 4, cz - 4, 0])        # 尾の付け根
    fixed.append(["brick_1x1", G, cx, y + 4, cz + 2, 0])        # 首
    fixed.append(["plate_1x2", G, cx - 2, y + 5, cz, 1])        # 左の翼
    fixed.append(["plate_1x2", G, cx + 1, y + 5, cz, 1])        # 右の翼
    fixed.append(["slope_1x2", G, cx, y + 5, cz - 5, 0])        # 尾の先（後ろへとがる）
    fixed.append(["brick_1x1", G, cx, y + 5, cz, 0])            # 背
    fixed.append(["slope_1x2", G, cx - 3, y + 6, cz, 1])        # 左の翼先（外へ上がる）
    fixed.append(["slope_1x2", G, cx + 2, y + 6, cz, 3])        # 右の翼先
    fixed.append(["slope_1x2", G, cx, y + 7, cz + 2, 2])        # 頭とくちばし（前へ）
    return y + 10


def build(style="step"):
    v = Voxels(SX, SY3, SZ)
    fixed = []
    cx, cz = 19, 12
    # --- 池（手前）: 水のプレートと小島
    for x in range(1, SX - 1):
        for z in range(23, SZ - 1):
            dx = (x + 0.5 - (cx + 0.5)) / 19.0
            dz = (z + 0.5 - 27.0) / 5.0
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
    stone = ctr(cx, cz, 13, 10)
    fill(v, stone, 0, "light_gray", 3)
    y = 3
    rf = roof if style == "step" else (lambda v_, b_, y_, t_, **kw: roof_slope(v_, fixed, b_, y_, t_, E=kw.get("E", 4)))
    # --- 1 層目（4 ブロック）
    f1 = ctr(cx, cz, 11, 8)
    y = walls(v, f1, y, 4, "brown", "white", "brown", "tan", step=3, low_panel="tan")
    # --- 屋根 1（裳階）→ 2 層目（縁側の床まで）
    f2 = ctr(cx, cz, 10, 7)
    veranda = f2.grow(1)
    y = rf(v, f1, y, veranda)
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
    f3 = ctr(cx, cz, 5, 5)
    y = rf(v, f2, y, f3, steep_after=7)
    # --- 3 層目（金の壁に黒い縦の窓）
    y = walls(v, f3, y, 3, "gold", "gold", "gold", "gold", step=3, window="black", win_rows=(0, 1))
    # --- 屋根 3（宝形）→ てっぺん（3x3）
    apex = ctr(cx, cz, 1, 1)
    y = rf(v, f3, y, apex, E=3, steep_after=5)
    # --- 鳳凰（金）
    y = phoenix(fixed, cx, cz, y)
    return v, fixed, y


def main():
    style = sys.argv[1] if len(sys.argv) > 1 else "step"
    bid = "kinkakuji" if style == "step" else "kinkakuji_slope"
    name = "金閣寺" if style == "step" else "金閣寺（スロープ屋根）"
    v, fixed, top = build(style)
    log = []
    pieces, dropped = pack(v, log, fixed=fixed)
    pieces = order(pieces)
    out = sys.argv[2] if len(sys.argv) > 2 else os.path.join(
        os.path.dirname(__file__), f"../../src/main/resources/data/legobuild/blueprints/{bid}.json")
    sz = size_of(pieces)
    write_json(out, bid, name, pieces, [SX, sz[1], SZ])
    print(f"部品 {len(pieces)} 個 / 大きさ {size_of(pieces)} (高さ {sz[1] / 3:.1f}) / 取りこぼし {dropped}")
    for l in log:
        print("  ", l)


if __name__ == "__main__":
    main()
