"""エッフェル塔の設計図を作る（決定的）。LEGO Architecture 風に高く細く。

形:
- 外形の半幅 R(y) = 1.1 + 14.9*exp(-y/21)（y はブロックの高さ）。下が大きく広がり、上で寄る反った曲線。
- 脚 4 本は 1 マス厚の四角い筒（面に市松の窓＝格子）。段ごとに外形が 1 マス内へ寄るとき、
  外側の面は「スロープ」、内側の面は「逆スロープ」で段差を消す（反った曲線がなめらかに見える）。
- 第1展望台の下の 4 面: 脚の内側から逆スロープで持ち送り、真ん中に arch_1x6x2 → 大きな弧。
- 展望台の床はプレート 2 枚（2 枚目が外へ 1 張り出し）＋手すり。
- 第2展望台より上は 1 本の四角い筒（窓つき）。幅 8→6→4→2 へ、段差はスロープで消す。
- 最上部は小さな展望台（6x6）と細いアンテナ。
座標: 32x32、中心はマス 15 と 16 の間。
"""
import math
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from lib import Voxels, pack, order, write_json, size_of, cells, piece_box  # noqa: E402

N = 32
H3 = 96 * 3
BR = "brown"


def R(y):
    return 1.1 + 14.9 * math.exp(-y / 21.0)


def outer_row(y):
    """象限での外側の行（0..15）"""
    return int(round(16 - R(y)))


class B:
    """ボクセル（あとで詰める）と、先に決める部品（スロープ・アーチ）を持つ"""

    def __init__(self):
        self.v = Voxels(N, H3, N)
        self.fixed = []
        self.claimed = np.zeros((N, H3, N), dtype=bool)
        self.studs = set()

    def free(self, x, y3, z, h=3):
        return 0 <= x < N and 0 <= z < N and not self.claimed[x, y3:y3 + h, z].any() \
            and (self.v.g[x, y3:y3 + h, z] < 0).all()

    def add(self, p):
        """固定の部品を置く（足あとの箱が空いていなければ置かない）。空洞も他に使わせない。"""
        bx, by, bz, sx, h, sz = piece_box(p)
        if bx < 0 or bz < 0 or bx + sx > N or bz + sz > N:
            return False
        if self.claimed[bx:bx + sx, by:by + h, bz:bz + sz].any() or (self.v.g[bx:bx + sx, by:by + h, bz:bz + sz] >= 0).any():
            return False
        self.fixed.append(p)
        self.claimed[bx:bx + sx, by:by + h, bz:bz + sz] = True
        for (x, z) in cells(p)[2]:
            self.studs.add((x, by + h, z))
        return True

    def supported(self, x, y3, z):
        return y3 == 0 or (self.v.g[x, y3 - 1, z] >= 0) or (x, y3, z) in self.studs

    def vox(self, x, y3, z, h=3, color=BR):
        if 0 <= x < N and 0 <= z < N and not self.claimed[x, y3:y3 + h, z].any():
            self.v.set(x, y3, z, color, h)


def slope_piece(kind, n, low_dir, line, start, y3, color=BR):
    """low_dir の向きに低い（逆スロープなら張り出す）辺を向けた n 幅のスロープ。
    line: 低い側（v=0）の列/行の座標、start: 並ぶ向きの始まり。"""
    tid = f"{kind}_{n}x2"
    if low_dir == "-z":
        return [tid, color, start, y3, line, 0]
    if low_dir == "+z":
        return [tid, color, start, y3, line - 1, 2]
    if low_dir == "-x":
        return [tid, color, line, y3, start, 3]
    return [tid, color, line - 1, y3, start, 1]


def face_cells(sq, face):
    """四角 sq=(x0,z0,x1,z1) の面 face の (行の座標, 並び方向の範囲, 内向きの差)"""
    x0, z0, x1, z1 = sq
    if face == "-z":
        return z0, range(x0, x1), 1
    if face == "+z":
        return z1 - 1, range(x0, x1), -1
    if face == "-x":
        return x0, range(z0, z1), 1
    return x1 - 1, range(z0, z1), -1


def cell_of(face, line, u):
    return (u, line) if face in ("-z", "+z") else (line, u)


def slope_run(b, kind, face, sq, y3, win=None):
    """面に沿ってスロープ（2 列）を並べる（4・2・1 幅を組み合わせる）。
    win=(kidx, period) なら、面の窓の位置（角を除く）は空けて格子にする。"""
    line, rng, inward = face_cells(sq, face)
    us = list(rng)
    if win is not None and len(us) >= 5:
        kk, per = win
        us = [u for i_, u in enumerate(us) if not (1 < i_ < len(us) - 2 and (i_ + kk // 2) % per == 0)]
    i = 0
    while i < len(us):
        ok = []
        j = i
        while j < len(us):
            c0 = cell_of(face, line, us[j])
            c1 = cell_of(face, line + inward, us[j])
            if not b.free(c0[0], y3, c0[1]) or not b.free(c1[0], y3, c1[1]):
                break
            if ok and us[j] != ok[-1] + 1:
                break
            ok.append(us[j])
            j += 1
        def sup_ok(k0, n, ok=ok):
            # 下に支え: スロープは 2 列のどれか、逆スロープは内側の列（v=1）のどれか
            for t in range(n):
                c0 = cell_of(face, line, ok[k0 + t])
                c1 = cell_of(face, line + inward, ok[k0 + t])
                if b.supported(c1[0], y3, c1[1]) or (kind == "slope" and b.supported(c0[0], y3, c0[1])):
                    return True
            return False
        def tiling(seq):
            out, k = [], 0
            while k < len(seq):
                for n in (4, 2, 1):
                    if len(seq) - k >= n and sup_ok(k, n, seq):
                        out.append((min(seq[k], seq[k + n - 1]), n))
                        break
                else:
                    n = 1
                k += n
            return out
        t1 = tiling(ok)
        t2 = tiling(ok[::-1])
        best = t1 if sum(n for _, n in t1) >= sum(n for _, n in t2) else t2
        for (st, n) in best:
            b.add(slope_piece(kind, n, face, line, st, y3))
        i = j + 1 if j == i else j


def ring_layer(b, sq, y3, out_faces, in_faces, windows=True, kidx=0, nowin=(), period=3, tall=2):
    """1 マス厚の四角い筒の 1 段。out_faces はスロープ、in_faces は逆スロープで段差を消す。"""
    x0, z0, x1, z1 = sq
    for f in sorted(out_faces, key=lambda f: f[1], reverse=True):    # z の面を先に
        slope_run(b, "slope", f, sq, y3, win=(kidx // tall * 2, period) if windows else None)
    for f in sorted(in_faces, key=lambda f: f[1], reverse=True):
        slope_run(b, "slope_inv", f, sq, y3)
    W, D = x1 - x0, z1 - z0
    for x in range(x0, x1):
        for z in range(z0, z1):
            if not (x in (x0, x1 - 1) or z in (z0, z1 - 1)):
                continue
            if windows and min(W, D) >= 4:
                # 面の上の位置 u（角は除く）で市松の窓
                if z in (z0, z1 - 1) and x0 < x < x1 - 1:
                    u, face, ln = x - x0, ("-z" if z == z0 else "+z"), W
                elif x in (x0, x1 - 1) and z0 < z < z1 - 1:
                    u, face, ln = z - z0, ("-x" if x == x0 else "+x"), D
                else:
                    u, face, ln = None, None, 0
                if u is not None and face not in out_faces and face not in in_faces and face not in nowin:
                    if (u + kidx // tall) % period == 0 and 1 <= u <= ln - 2 and (tall == 2 or kidx % 2 == 0):
                        continue
            b.vox(x, y3, z)


def frame_layer(b, r, y3, step, band):
    """上の塔の 1 段（外周 r..N-1-r）。角は 2x2 の稜線、band なら外周を一周つなぐ帯、
    step なら 4 面にスロープを並べて次の段で 1 マス内へ絞る。それ以外の段は面を抜く（透ける窓）。"""
    W = N - 2 * r
    sq = (r, r, N - r, N - r)
    if step:
        for f in ("-z", "+z", "-x", "+x"):
            slope_run(b, "slope", f, sq, y3)
    for x in range(r, N - r):
        for z in range(r, N - r):
            ex = min(x - r, N - r - 1 - x)
            ez = min(z - r, N - r - 1 - z)
            cw = 1 if W <= 4 else 2          # 角の稜線の太さ（細い所は 1）
            corner = ex < cw and ez < cw
            perim = ex == 0 or ez == 0
            if corner or (perim and (band or step)) or W <= 2:
                b.vox(x, y3, z)


def legs_sq(o, L):
    """4 本の脚の四角（全体の座標）と、外向きの面・内向きの面"""
    out = []
    for sx in (0, 1):
        for sz in (0, 1):
            x0 = o if sx == 0 else N - o - L
            z0 = o if sz == 0 else N - o - L
            outs = ("-x" if sx == 0 else "+x", "-z" if sz == 0 else "+z")
            ins = ("+x" if sx == 0 else "-x", "+z" if sz == 0 else "-z")
            out.append(((x0, z0, x0 + L, z0 + L), outs, ins))
    return out


def deck(b, rin, rout, y3, h=1, color=BR, solid=False):
    """象限で外の行 rout から内の行 rin までの四角い帯（solid なら中まで）"""
    for x in range(N):
        for z in range(N):
            m = min(min(x, N - 1 - x), min(z, N - 1 - z))
            if m >= rout and (solid or m <= rin):
                b.vox(x, y3, z, h, color)


def railing(b, row, y3):
    for x in range(N):
        for z in range(N):
            a, c = min(x, N - 1 - x), min(z, N - 1 - z)
            if min(a, c) == row:
                along = max(a, c)
                if (along - row) % 2 == 0 or along == 15:
                    b.vox(x, y3, z, 3)
                b.vox(x, y3 + 3, z, 1)


def arch_face_cells(row, a, face, mirror):
    """アーチの行 row（象限）で、中央へ向かう位置 a（象限 0..15）の全体の座標"""
    aa = (N - 1 - a) if mirror else a
    rr = row
    return (aa, rr) if face == "z" else (rr, aa)


def build():
    b = B()
    y3 = 0
    P1, P2 = 16, 31

    def leg_ol(k):
        yc = k + 0.5
        o = outer_row(yc)
        if k < P1:
            L = int(round(7.5 - 3.5 * yc / P1))
        else:
            L = int(round(4 - 1.0 * (yc - P1) / (P2 - P1)))
        return o, max(L, 3)

    arow = outer_row(P1 - 0.5)          # アーチの行（第1展望台の直下の脚の外側の行）
    arch_k = P1 - 2                     # arch_1x6x2 は P1-2, P1-1 の 2 段
    rows = [arow, N - 1 - arow]

    def arch_layer(k, o, L, yy):
        e = o + L - 1
        j = k - (arch_k - 3)            # 0,1,2 が持ち送り、3,4 がアーチ
        for face in ("z", "x"):
            for rw in rows:
                for mirror in (False, True):
                    if j <= 2:
                        tip = 11 + j
                        # 逆スロープ 1x2: v=1 が tip-1、v=0 が tip（中央へ張り出す）
                        cx, cz = arch_face_cells(rw, tip, face, mirror)
                        if face == "z":
                            d = "-x" if mirror else "+x"
                            b.add(slope_piece("slope_inv", 1, d, cx, cz, yy))
                        else:
                            d = "-z" if mirror else "+z"
                            b.add(slope_piece("slope_inv", 1, d, cz, cx, yy))
                        lim = tip - 1
                    else:
                        lim = 13
                    for a in range(e + 1, lim):
                        cx, cz = arch_face_cells(rw, a, face, mirror)
                        b.vox(cx, yy, cz)
                if j == 3:
                    if face == "z":
                        b.add(["arch_1x6x2", BR, 13, yy, rw, 1])
                    else:
                        b.add(["arch_1x6x2", BR, rw, yy, 13, 0])

    def leg_layers(k0, k1):
        nonlocal y3
        for k in range(k0, k1):
            o, L = leg_ol(k)
            o2, L2 = leg_ol(k + 1)
            op, Lp = leg_ol(k - 1) if k > k0 else (o, L)
            out_step = o2 == o + 1 and k + 1 < k1
            in_step = (op + Lp - 1) + 1 == (o + L - 1) and k > k0
            in_retreat = (o2 + L2 - 1) == (o + L - 1) - 1 and k + 1 < k1   # 内側の面が外へ下がる
            o3, L3 = leg_ol(k + 2)
            out_next = o3 == o2 + 1 and k + 2 < k1        # 次の段にスロープが載る
            in_next = ((o + L - 1) + 1 == (o2 + L2 - 1) and k + 1 < k1) or \
                ((o3 + L3 - 1) == (o2 + L2 - 1) - 1 and k + 2 < k1)   # 次の段に（逆）スロープが載る
            arch_zone = k1 == P1 and k >= arch_k - 3
            if arch_zone:
                arch_layer(k, o, L, y3)
            for (sq, outs, ins) in legs_sq(o, L):
                nw = (outs if out_next else ()) + (ins if in_next else ())
                if in_retreat:
                    for f in ins:
                        slope_run(b, "slope", f, sq, y3)
                ring_layer(b, sq, y3, outs if out_step else (), ins if in_step else (), kidx=k,
                           windows=not arch_zone, nowin=nw)
            y3 += 3

    leg_layers(0, P1)
    # ---- 第1展望台（プレート 2 枚＋手すり）
    o, L = leg_ol(P1 - 1)
    deck(b, o + L - 1, o, y3)
    deck(b, o + L - 1, o - 1, y3 + 1)
    y3 += 2
    railing(b, o - 1, y3)
    leg_layers(P1, P2)
    # ---- 第2展望台（脚が寄って 1 本に）
    o, L = leg_ol(P2 - 1)
    deck(b, 13, o, y3)
    deck(b, 13, o - 1, y3 + 1)
    y3 += 2
    railing(b, o - 1, y3)
    # ---- 上の塔: 4 本の角の稜線（2x2）が寄っていく骨組み。数段おきに水平の帯、段差はスロープで絞る
    k = P2
    TOP = 71

    def up_r(kk):
        if kk >= TOP:
            kk = TOP - 1
        return 12 if kk < 38 else (13 if kk < 50 else (14 if kk < 63 else 15))
    allf = ("-z", "+z", "-x", "+x")
    while k < TOP:
        r, r2 = up_r(k), up_r(k + 1)
        step = r2 == r + 1
        before_step = up_r(k + 2) == r2 + 1
        band = (k - P2) % (2 if r >= 14 else 3) == 0 or before_step or k == TOP - 1
        frame_layer(b, r, y3, step, band)
        y3 += 3
        k += 1
    # ---- 最上部の展望台: プレート 4x4 → 6x6（張り出したデッキ）＋手すり
    deck(b, 15, 14, y3, solid=True)
    deck(b, 15, 13, y3 + 1, solid=True)
    y3 += 2
    railing(b, 13, y3)
    # 塔屋（窓付きの小部屋 4x4、2 段）
    frame_layer(b, 14, y3, False, True)
    for x in range(14, 18):
        for z in range(14, 18):
            if (x in (14, 17) or z in (14, 17)) and (x in (14, 17) and z in (14, 17)):
                b.vox(x, y3 + 3, z)          # 2 段目は角だけ（窓）
    y3 += 6
    deck(b, 15, 14, y3, solid=True)          # 塔屋の天井
    y3 += 1
    b.add(slope_piece("slope", 4, "-z", 14, 14, y3))   # 塔屋の屋根
    b.add(slope_piece("slope", 4, "+z", 17, 14, y3))
    y3 += 3
    # 灯台部分: 2x2 → 小さな張り出し（4x4 プレート）→ 2x2
    for x in (15, 16):
        for z in (15, 16):
            b.vox(x, y3, z)
    y3 += 3
    deck(b, 15, 14, y3, solid=True)
    y3 += 1
    for x in (15, 16):
        for z in (15, 16):
            b.vox(x, y3, z)
    y3 += 3
    deck(b, 15, 15, y3, solid=True)          # 2x2 プレート
    y3 += 1
    # アンテナ: 1x1 → 途中に 2x2 の小さな鍔 → 1x1（先は light_gray → white）
    b.vox(15, y3, 15)
    b.vox(15, y3 + 3, 15)
    y3 += 6
    b.add(["plate_2x2", BR, 15, y3, 15, 0])
    y3 += 1
    b.vox(15, y3, 15)
    y3 += 3
    for c in ("light_gray", "light_gray", "light_gray"):
        b.vox(15, y3, 15, 3, c)
        y3 += 3
    b.vox(15, y3, 15, 1, "white")
    y3 += 1
    return b


def main():
    b = build()
    log = []
    pieces, dropped = pack(b.v, log, plate_bond=8.0, fixed=b.fixed)
    pieces = order(pieces)
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.join(
        os.path.dirname(__file__), "../../src/main/resources/data/legobuild/blueprints/eiffel.json")
    sz = size_of(pieces)
    write_json(out, "eiffel", "エッフェル塔", pieces, [N, sz[1], N])
    print(f"部品 {len(pieces)} 個 / 大きさ {sz} (高さ {sz[1] / 3:.1f}) / 取りこぼし {dropped}")
    for l in log[:30]:
        print("  ", l)


if __name__ == "__main__":
    main()
