"""エッフェル塔の設計図を作る（決定的）。

骨組み（トラス）で組む:
- 脚・塔は「区間」を積み重ねる。区間 = 四隅の柱（1x1 の積み重ね）＋各面の斜めの筋かい（1xN を 1 段ずつずらす）。
  区間の上に薄い枠（プレート）を置き、次の区間は 1〜2 マス内側へずらして載せる → 上に行くほど細くなる。
- 第1展望台の下の 4 面にアーチ（プレートで段々に弧を描く）。
- 展望台の床はプレート 2 枚（2 枚目が外へ 1 マス張り出す）＋手すり。
- 第2展望台より上は、柱 4 本＋X 筋かいの四角錐の骨組みが段ごとに細くなり、最上部の展望台・小屋・アンテナへ。
座標: 32x32、中心はマス 15 と 16 の間。「象限座標」(a, b) は左手前の 1/4 で、4 隅へ鏡写しにする。
"""
import math
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from lib import Voxels, pack, order, write_json, size_of  # noqa: E402

N = 32
H3 = 66 * 3
BR = "brown"


class Tower:
    def __init__(self):
        self.v = Voxels(N, H3, N)

    def put(self, x, y3, z, h=1, color=BR):
        self.v.set(x, y3, z, color, h)

    def putq(self, a, b, y3, h=1, color=BR):
        """象限座標 (a, b) を 4 隅へ鏡写しで置く"""
        for x in (a, N - 1 - a):
            for z in (b, N - 1 - b):
                self.put(x, y3, z, h, color)

    def putq8(self, a, b, y3, h=1, color=BR):
        """さらに対角線でも鏡写し（4 面とも同じ形）"""
        self.putq(a, b, y3, h, color)
        self.putq(b, a, y3, h, color)


def segs(L, Hs):
    """長さ L の面を Hs 段で斜めに渡る筋かい。段 j で覆う u の区間 [a, b]（上下で 1 マス以上重なる）"""
    out = []
    for j in range(Hs):
        a = math.floor(j * (L - 1) / Hs)
        b = math.ceil((j + 1) * (L - 1) / Hs)
        out.append((a, min(b, L - 1)))
    return out


def leg_section(t, o, L, y3, Hs, flip=False):
    """象限の脚 1 区間（正方形 [o, o+L)^2）。柱 4 本＋4 面に斜めの筋かい 1 本（区間ごとに向きを変える＝ジグザグ）。"""
    sg = segs(L, Hs)
    for j in range(Hs):
        y = y3 + 3 * j
        for (a, b) in ((o, o), (o + L - 1, o), (o, o + L - 1), (o + L - 1, o + L - 1)):
            t.putq(a, b, y, 3)
        a0, b0 = sg[j]
        for u in range(a0, b0 + 1):
            uu = (L - 1 - u) if flip else u
            vv = u if flip else (L - 1 - u)
            t.putq(o + uu, o, y, 3)              # 外側の面（Z 側）
            t.putq(o, o + uu, y, 3)              # 外側の面（X 側）
            t.putq(o + vv, o + L - 1, y, 3)      # 内側の面
            t.putq(o + L - 1, o + vv, y, 3)
    return y3 + 3 * Hs


def frame_union(t, sq1, sq2, y3):
    """2 つの正方形（象限）を覆う枠プレート"""
    for (o, L) in (sq1, sq2):
        for a in range(o, o + L):
            for b in range(o, o + L):
                t.putq(a, b, y3, 1)


def tower_section(t, r, y3, Hs, flip=False):
    """四角錐の塔 1 区間: 外周 r..N-1-r、柱 4 本＋4 面に斜めの筋かい（面の半分ずつ V 字、区間ごとに上下反転）"""
    W = N - 2 * r
    half = W // 2
    sg = segs(half, Hs)
    for j in range(Hs):
        y = y3 + 3 * j
        a0, b0 = sg[Hs - 1 - j] if flip else sg[j]
        cells = {0, W - 1}
        for u in range(a0, b0 + 1):
            cells.add(u)
            cells.add(W - 1 - u)
        for u in cells:
            for (x, z) in ((r + u, r), (r + u, N - 1 - r), (r, r + u), (N - 1 - r, r + u)):
                t.put(x, y, z, 3)
    return y3 + 3 * Hs


def ring(t, rin, rout, y3, h=1, color=BR):
    """象限で min(a,b) が [rout, rin] の帯（rout が外側の行）"""
    for a in range(0, 16):
        for b in range(0, 16):
            m = min(a, b)
            if rout <= m <= rin:
                t.putq(a, b, y3, h, color)


def railing(t, row, y3, color=BR):
    """行 row の外周に 1x1 の柱（1 マスおき）と上の横木（プレート）"""
    for a in range(row, 16):
        if (a - row) % 2 == 0 or a == 15:
            t.putq8(a, row, y3, 3, color)
        t.putq8(a, row, y3 + 3, 1, color)
    return y3 + 4


def posts_u(L, par=0):
    """面の上で柱を立てる位置: 両端＋1 マスおき。区間ごとに par を変えて穴を市松にずらす（斜めの格子に見える）"""
    us = {0, L - 1}
    for u in range(1, L - 1):
        if u % 3 == par and L - 1 - u >= 2 and u >= 2:
            us.add(u)
    if L >= 6 and len(us) == 2:
        us.add(L // 2)
    return us


def leg_posts(t, o, L, y3, Hs, par=0):
    """象限の脚 1 区間: 正方形 [o, o+L)^2 の外周に柱（1x1 の積み重ね）だけ。間は抜く。"""
    for j in range(Hs):
        for u in posts_u(L, par):
            for (a, b) in ((o + u, o), (o, o + u), (o + u, o + L - 1), (o + L - 1, o + u)):
                t.putq(a, b, y3 + 3 * j, 3)
    return y3 + 3 * Hs


def leg_ring(t, sqs, y3):
    """正方形たちを覆う枠のプレート（どちらの正方形でも内側 1 マス以上のマスは抜く）"""
    for a in range(0, 16):
        for b in range(0, 16):
            inn = all(o < a < o + L - 1 and o < b < o + L - 1 for (o, L) in sqs)
            if not inn and any(o <= a < o + L and o <= b < o + L for (o, L) in sqs):
                t.putq(a, b, y3, 1)


def leg_ring2(t, old, new, y3):
    """ずらす枠は 2 枚: 1 枚目は古い正方形の外周（柱どうしを結ぶ）、2 枚目で新しい正方形へ広げる。返り値: 次の y3"""
    if old == new:
        leg_ring(t, [old], y3)
        return y3 + 1
    leg_ring(t, [old], y3)
    leg_ring(t, [old, new], y3 + 1)
    if abs(new[0] - old[0]) >= 2:
        leg_ring(t, [old, new], y3 + 2)   # 2 マスずらすときは 3 枚で結ぶ
        return y3 + 3
    return y3 + 2


def tower_posts(t, r, y3, Hs, par=0):
    W = N - 2 * r
    for j in range(Hs):
        for u in posts_u(W, par):
            for (x, z) in ((r + u, r), (r + u, N - 1 - r), (r, r + u), (N - 1 - r, r + u)):
                t.put(x, y3 + 3 * j, z, 3)
    return y3 + 3 * Hs


def tower_ring(t, rs, y3):
    for r in rs:
        for a in range(r, 16):
            t.putq8(a, r, y3, 1)


def build():
    t = Tower()
    # ---- 脚（地面〜第1展望台）: 柱＋枠のはしご状、1 区間ごとに 1 マス内へ
    lower = [(0, 7), (2, 6), (4, 5)]
    for a in range(0, 7):
        for b in range(0, 7):
            if a in (0, 6) or b in (0, 6) or a == b:
                t.putq(a, b, 0, 1)        # 足もとの枠
    y = 1
    seq = lower + [(6, 4)]
    for k, (o, L) in enumerate(lower):
        y = leg_posts(t, o, L, y, 2, par=(k % 2) * 2)
        y = leg_ring2(t, (o, L), seq[k + 1], y)
    # 最後の区間（アーチ付き）
    o, L = 6, 4
    ystart = y
    y = leg_posts(t, o, L, y, 2, par=0)
    leg_ring(t, [(o, L)], y)
    y += 1
    y = leg_posts(t, o, L, y, 2, par=1)
    OPEN = [6, 6, 6, 6, 5.6, 5.2, 4.8, 4.3, 3.7, 3.0, 2.1, 0.0, 0.0]
    for tt in range(13):
        for a in range(o + L, 16):
            dcen = 15.5 - a
            # 弧の帯（厚さ 3 プレート）だけを置く。脚に接する列は常に置いて結ぶ
            if dcen >= OPEN[tt] and (a == o + L or dcen < OPEN[max(tt - 3, 0)] or tt < 3):
                t.putq8(a, o, ystart + tt, 1)
    # ---- 第1展望台: 床 A（行 6..9）、床 B（行 5..10、外へ 1 張り出し）、手すり
    ring(t, 9, 6, y)
    ring(t, 10, 5, y + 1)
    y += 2
    railing(t, 5, y)
    # ---- 脚（第1〜第2展望台）
    mid = [(7, 4), (7, 5), (8, 5), (8, 5)]
    for k, (o, L) in enumerate(mid):
        y = leg_posts(t, o, L, y, 2, par=(k % 2) * 2)
        nxt = mid[k + 1] if k + 1 < len(mid) else (8, 5)
        y = leg_ring2(t, (o, L), nxt, y)
    # ---- 第2展望台: 床 A（行 8..12、脚の間は 1x8 で渡す）、床 B（行 7..12）、手すり
    for k in (1, 2):   # 脚の間を 1 マスずつ張り出して渡す（持ち送り）
        for a in range(0, 16):
            for b in range(0, 16):
                if 8 <= min(a, b) <= 12 and max(a, b) <= 12 + k:
                    t.putq(a, b, y, 1)
        y += 1
    ring(t, 12, 8, y)
    ring(t, 12, 7, y + 1)
    y += 2
    railing(t, 7, y)
    # ---- 上の塔（柱 4〜8 本＋枠、区間ごとに細く）
    ups = [11, 11, 12, 12, 13, 13, 13, 14, 14, 14, 15, 15]
    for k, r in enumerate(ups):
        y = tower_posts(t, r, y, 2, par=(k % 2) * 2)
        r2 = ups[k + 1] if k + 1 < len(ups) else 15
        tower_ring(t, sorted({r, r2}), y)
        y += 1
    # ---- 細い先（2x2 の柱 → 最上部の展望台）
    top_platform = 54 * 3
    while y + 3 <= top_platform:
        t.putq(15, 15, y, 3)
        y += 3
    while y < top_platform:
        t.putq(15, 15, y, 1)
        y += 1
    # ---- 最上部の展望台（プレートで段々に広げる）と小屋、アンテナ
    ring(t, 15, 14, y)
    ring(t, 15, 13, y + 1)
    ring(t, 15, 12, y + 2)
    y += 3
    railing(t, 12, y)
    for a in (14, 15):
        for b in (14, 15):
            t.putq(a, b, y, 3)
            t.putq(a, b, y + 3, 3)
    y += 6
    ring(t, 15, 13, y)        # 小屋の屋根
    y += 1
    t.putq(15, 15, y, 3)
    y += 3
    t.put(15, y, 15, 3)
    t.put(15, y + 3, 15, 3)
    y += 6
    while y + 3 <= H3:
        t.put(15, y, 15, 3, "light_gray")   # アンテナ
        y += 3
    return t.v


def main():
    v = build()
    log = []
    pieces, dropped = pack(v, log, plate_bond=8.0)
    pieces = order(pieces)
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.join(
        os.path.dirname(__file__), "../../src/main/resources/data/legobuild/blueprints/eiffel.json")
    sz = size_of(pieces)
    write_json(out, "eiffel", "エッフェル塔", pieces, [N, sz[1], N])
    print(f"部品 {len(pieces)} 個 / 大きさ {sz} (高さ {sz[1] / 3:.1f}) / 取りこぼし {dropped}")
    for l in log:
        print("  ", l)


if __name__ == "__main__":
    main()
