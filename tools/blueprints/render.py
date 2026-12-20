"""設計図 JSON を斜め上からの等角図（平行投影）で PNG にする。

- 部品ごとに面を描き、面の縁（＝部品の境目）にだけ線を入れる。
- 上が空いているマスにはポッチ（円柱）を描く。
- 面ごとの陰影＋影（光の向きから見た深さ地図 = シャドウマップ）。z バッファで前後を決める。
使い方:
  python3 render.py <blueprint.json> <out_prefix> [both|sheet|hero]
    -> <out_prefix>_sheet.png（4 方向＋真正面）と <out_prefix>_hero.png
"""
import math
import sys

import numpy as np
from PIL import Image, ImageDraw

from lib import RGB, load_json, piece_box, shape, rot_cont, cells

STUD_R = 0.30
STUD_H = 0.18
PH = 1.0 / 3.0   # プレート 1 枚の高さ（ブロック = 1）
SHADOW = 0.58    # 影の中の明るさ


def rgb(c):
    v = RGB[c]
    return np.array([(v >> 16) & 255, (v >> 8) & 255, v & 255], dtype=np.float32)


def _norm(v):
    v = np.asarray(v, dtype=float)
    return v / np.linalg.norm(v)


class Proj:
    """平行投影。画面 x = p·ex、画面の上 = p·ey、手前さ = p·ez（大きいほど手前）。"""

    def __init__(self, ez, up=(0, 1, 0)):
        ez = _norm(ez)
        ex = np.cross(np.asarray(up, float), ez)
        if np.linalg.norm(ex) < 1e-6:
            ex = np.cross((1.0, 0, 0), ez)
        ex = _norm(ex)
        ey = np.cross(ez, ex)
        self.ex, self.ey, self.ez = ex, ey, ez

    def proj(self, p):
        p = np.asarray(p, float)
        return float(p @ self.ex), float(p @ self.ey), float(p @ self.ez)

    def facing(self, n):
        return float(np.asarray(n, float) @ self.ez)


def view_proj(az, el):
    a, e = math.radians(az), math.radians(el)
    # カメラは方位 az（+Z から時計回り）、仰角 el の方向にいる
    ez = (math.sin(a) * math.cos(e), math.sin(e), math.cos(a) * math.cos(e))
    return Proj(ez)


def light_dir(az):
    """光はカメラから見て左上やや手前（どの向きの絵でも同じ見え方にする）"""
    a = math.radians(az - 50)
    return _norm((math.sin(a) * 0.62, 0.78, math.cos(a) * 0.62))


class Canvas:
    def __init__(self, W, H, P, scale, ox, oy, ss, color=True):
        self.W, self.H = W, H
        self.P = P
        self.s = scale
        self.ox, self.oy = ox, oy
        self.ss = ss
        self.z = np.full((H, W), -1e9, dtype=np.float32)
        self.img = None
        if color:
            yy = np.linspace(0, 1, H)[:, None, None]
            top = np.array([206, 220, 238], dtype=np.float32)
            bot = np.array([246, 247, 250], dtype=np.float32)
            self.img = np.broadcast_to(top * (1 - yy) + bot * yy, (H, W, 3)).copy()
        self.shadow = None  # (Canvas, Proj)

    def to_px(self, p):
        sx, su, cl = self.P.proj(p)
        return self.ox + sx * self.s, self.oy - su * self.s, cl

    def quad(self, O, A, B, color=None, edge=True, mask=None, edge_col=None, lw=None, lit=True, poly=None):
        """平行四辺形 O + s*A + t*B（s,t∈[0,1]）を描く。mask(s,t) で形を切る。"""
        P0 = self.to_px(O)
        PA = self.to_px((O[0] + A[0], O[1] + A[1], O[2] + A[2]))
        PB = self.to_px((O[0] + B[0], O[1] + B[1], O[2] + B[2]))
        ax, ay, az = PA[0] - P0[0], PA[1] - P0[1], PA[2] - P0[2]
        bx, by, bz = PB[0] - P0[0], PB[1] - P0[1], PB[2] - P0[2]
        det = ax * by - ay * bx
        if abs(det) < 1e-6:
            return
        xs = [P0[0], PA[0], PB[0], PA[0] + bx]
        ys = [P0[1], PA[1], PB[1], PA[1] + by]
        x0, x1 = max(0, int(math.floor(min(xs)))), min(self.W - 1, int(math.ceil(max(xs))))
        y0, y1 = max(0, int(math.floor(min(ys)))), min(self.H - 1, int(math.ceil(max(ys))))
        if x0 > x1 or y0 > y1:
            return
        X, Y = np.meshgrid(np.arange(x0, x1 + 1) + 0.5 - P0[0], np.arange(y0, y1 + 1) + 0.5 - P0[1])
        s = (X * by - Y * bx) / det
        t = (ax * Y - ay * X) / det
        m = (s >= -1e-3) & (s <= 1 + 1e-3) & (t >= -1e-3) & (t <= 1 + 1e-3)
        if mask is not None:
            m &= mask(s, t)
        if poly is not None:
            m &= _in_poly(s, t, poly)
        if not m.any():
            return
        depth = P0[2] + s * az + t * bz
        zb = self.z[y0:y1 + 1, x0:x1 + 1]
        m &= depth > zb + 1e-4
        if not m.any():
            return
        zb[m] = depth[m]
        if self.img is None:
            return
        col = np.broadcast_to(np.asarray(color, dtype=np.float32), X.shape + (3,)).copy()
        if edge:
            la = math.hypot(ax, ay)
            lb = math.hypot(bx, by)
            w = lw if lw is not None else 0.9 * self.ss
            ha = abs(det) / max(la, 1e-6)
            hb = abs(det) / max(lb, 1e-6)
            if poly is None:
                dist = np.minimum.reduce([s * hb, (1 - s) * hb, t * ha, (1 - t) * ha])
            else:
                dist = np.full(X.shape, 1e9)
                pp = [(ps * ax + pt * bx, ps * ay + pt * by) for (ps, pt) in poly]
                for i in range(len(pp)):
                    (x1_, y1_), (x2_, y2_) = pp[i], pp[(i + 1) % len(pp)]
                    dx_, dy_ = x2_ - x1_, y2_ - y1_
                    L2 = dx_ * dx_ + dy_ * dy_ + 1e-9
                    tt_ = np.clip(((X - x1_) * dx_ + (Y - y1_) * dy_) / L2, 0, 1)
                    dist = np.minimum(dist, np.hypot(X - x1_ - tt_ * dx_, Y - y1_ - tt_ * dy_))
            e = dist < w
            ec = edge_col if edge_col is not None else np.asarray(color) * 0.45
            col[e] = ec
        if lit and self.shadow is not None:
            sc, _ = self.shadow
            ss_, tt = s[m], t[m]
            wx = O[0] + ss_ * A[0] + tt * B[0]
            wy = O[1] + ss_ * A[1] + tt * B[1]
            wz = O[2] + ss_ * A[2] + tt * B[2]
            pts = np.stack([wx, wy, wz], -1)
            lx = sc.ox + (pts @ sc.P.ex) * sc.s
            ly = sc.oy - (pts @ sc.P.ey) * sc.s
            ld = pts @ sc.P.ez
            ix = np.clip(lx.astype(int), 0, sc.W - 1)
            iy = np.clip(ly.astype(int), 0, sc.H - 1)
            occ = ld < sc.z[iy, ix] - (1.6 / sc.s + 0.03)
            f = np.where(occ, SHADOW, 1.0).astype(np.float32)
            sub = col[m]
            col[m] = sub * f[:, None]
        self.img[y0:y1 + 1, x0:x1 + 1][m] = col[m]


def _in_poly(s, t, poly):
    inside = np.zeros(s.shape, dtype=bool)
    n = len(poly)
    for i in range(n):
        (x1, y1), (x2, y2) = poly[i], poly[(i + 1) % n]
        cond = (y1 > t) != (y2 > t)
        xi = x1 + (t - y1) * (x2 - x1) / ((y2 - y1) if y2 != y1 else 1e-12)
        inside ^= cond & (s < xi)
    return inside


def piece_faces(p):
    """部品の面: [(O, A, B, normal, poly, edge)]。断面（v-高さ）を u 方向へ押し出した形。"""
    tid, _, x, y3, z, rot = p
    a, b, h, _, _, _, prof = shape(tid)

    def P(u, v, yp):
        dx, dz = rot_cont(tid, rot, u, v)
        return (x + dx, (y3 + yp) * PH, z + dz)

    def vec(p1, p2):
        return (p2[0] - p1[0], p2[1] - p1[1], p2[2] - p1[2])
    o = P(0, 0, 0)
    du = vec(o, P(1, 0, 0))
    dv = vec(o, P(0, 1, 0))
    out = []
    # 両端（断面の形）
    poly = [(v / b, yp / h) for (v, yp) in prof]
    simple = len(prof) == 4
    for (u0, sgn) in ((0, -1), (a, 1)):
        O = P(u0, 0, 0)
        out.append((O, vec(O, P(u0, b, 0)), vec(O, P(u0, 0, h)), tuple(sgn * c for c in du),
                    None if simple else poly, True))
    # 断面の各辺を押し出した面
    n = len(prof)
    curved = n > 8
    for i in range(n):
        (v1, y1), (v2, y2) = prof[i], prof[(i + 1) % n]
        O = P(0, v1, y1)
        ev, ey = v2 - v1, (y2 - y1) * PH
        nv, ny = ey, -ev
        nrm = (nv * dv[0], ny, nv * dv[2])
        seg_curve = curved and 0 < v1 < b and 0 < v2 < b and y1 > 0.01 and y2 > 0.01 and (v1 not in (1, 3, 5) or v2 not in (1, 3, 5)) and abs(y2 - y1) + abs(v2 - v1) < 1.5 and not (y1 == y2 == h)
        out.append((O, vec(O, P(a, v1, y1)), vec(O, P(0, v2, y2)), nrm, None, not seg_curve))
    return out


def box_faces(x, y, z, sx, sy, sz):
    return [
        ((x, y + sy, z), (sx, 0, 0), (0, 0, sz), (0, 1, 0)),
        ((x, y, z), (sx, 0, 0), (0, 0, sz), (0, -1, 0)),
        ((x, y, z + sz), (sx, 0, 0), (0, sy, 0), (0, 0, 1)),
        ((x, y, z), (sx, 0, 0), (0, sy, 0), (0, 0, -1)),
        ((x + sx, y, z), (0, 0, sz), (0, sy, 0), (1, 0, 0)),
        ((x, y, z), (0, 0, sz), (0, sy, 0), (-1, 0, 0)),
    ]


def shade(n, L, color):
    d = max(0.0, float(np.dot(n, L)))
    k = 0.62 + 0.42 * d
    if n[1] > 0:
        k += 0.06
    c = color * k
    return np.minimum(c, 255)


def edge_of(col):
    return col * 0.5 if col.mean() > 70 else np.minimum(col * 1.8 + 30, 255)


def draw_piece(cv, p, base, L):
    for O, A, B, n, poly, edge in piece_faces(p):
        nn = np.array(n, float)
        nn = nn / (np.linalg.norm(nn) + 1e-12)
        if cv.P.facing(nn) <= 1e-6:
            continue
        col = shade(nn, L, base)
        cv.quad(O, A, B, col, edge=edge, edge_col=edge_of(col), lit=float(np.dot(nn, L)) > 0, poly=poly)


def draw_stud(cv, cx, yt, cz, base, L, seg=12):
    r = STUD_R
    for i in range(seg):
        a0 = 2 * math.pi * i / seg
        a1 = 2 * math.pi * (i + 1) / seg
        am = (a0 + a1) / 2
        n = (math.cos(am), 0, math.sin(am))
        if cv.P.facing(n) <= 0:
            continue
        p0 = (cx + r * math.cos(a0), yt, cz + r * math.sin(a0))
        p1 = (cx + r * math.cos(a1), yt, cz + r * math.sin(a1))
        cv.quad(p0, (p1[0] - p0[0], 0, p1[2] - p0[2]), (0, STUD_H, 0), shade(np.array(n), L, base) * 0.92,
                edge=False, lit=False)
    if cv.P.facing((0, 1, 0)) > 1e-3:
        O = (cx - r, yt + STUD_H, cz - r)
        col = np.minimum(shade(np.array((0, 1, 0.0)), L, base) * 1.08 + 8, 255)

        def disk(s, t):
            return (s - 0.5) ** 2 + (t - 0.5) ** 2 <= 0.25
        cv.quad(O, (2 * r, 0, 0), (0, 0, 2 * r), col, edge=False, mask=disk)


def _fit(P, bp, W, H, margin):
    SX, SY3, SZ = bp["size"]
    pad = 1.5
    pts = []
    for X in (-pad, SX + pad):
        for Z in (-pad, SZ + pad):
            for Y in (0, SY3 * PH + 0.3):
                pts.append(P.proj((X, Y, Z)))
    xs = [c[0] for c in pts]
    ys = [c[1] for c in pts]
    sc = min(W * (1 - 2 * margin) / (max(xs) - min(xs)), H * (1 - 2 * margin) / (max(ys) - min(ys)))
    ox = W / 2 - sc * (max(xs) + min(xs)) / 2
    oy = H / 2 + sc * (max(ys) + min(ys)) / 2
    return sc, ox, oy


def render(bp, az, el, W, H, ss=2, margin=0.05, shadows=True):
    pcs = bp["pieces"]
    SX, SY3, SZ = bp["size"]
    P = view_proj(az, el)
    L = light_dir(az)
    boxes = [piece_box(p) for p in pcs]
    Wp, Hp = W * ss, H * ss
    sc, ox, oy = _fit(P, bp, Wp, Hp, margin)
    cv = Canvas(Wp, Hp, P, sc, ox, oy, ss)
    pad = 1.5
    if shadows:
        LP = Proj(L)
        res = float(min(max(14.0, sc * 0.5), 28.0))  # 1 ブロックあたりの影の解像度
        lsc, lox, loy = _fit(LP, bp, 1, 1, 0.0)
        # 解像度を決め直す
        span = max(SX, SZ, SY3 * PH) * 2.2 + 6
        n = int(span * res)
        lsc = res
        c = LP.proj((SX / 2, SY3 * PH / 2, SZ / 2))
        lox, loy = n / 2 - c[0] * lsc, n / 2 + c[1] * lsc
        sm = Canvas(n, n, LP, lsc, lox, loy, 1, color=False)
        for p in pcs:
            for O, A, B, nn, poly, _ in piece_faces(p):
                if LP.facing(np.array(nn, float)) > 1e-9:
                    sm.quad(O, A, B, edge=False, poly=poly)
        cv.shadow = (sm, LP)
    plate = np.array([88, 160, 82], dtype=np.float32)  # 基礎板（緑）
    if el > 0:
        cv.quad((-pad, 0, -pad), (SX + 2 * pad, 0, 0), (0, 0, SZ + 2 * pad), plate, edge=True,
                edge_col=plate * 0.6, lw=2 * ss)
    occ = set()
    cl = [cells(p) for p in pcs]
    for c in cl:
        occ |= c[0]
    for p, (x, y, z, sx, h, sz), c in zip(pcs, boxes, cl):
        base = rgb(p[1])
        draw_piece(cv, p, base, L)
        yt = y + h
        for (i, k) in c[2]:
            if (i, yt, k) not in occ:
                draw_stud(cv, i + 0.5, yt * PH, k + 0.5, base, L)
    img = Image.fromarray(np.clip(cv.img, 0, 255).astype(np.uint8))
    if ss > 1:
        img = img.resize((W, H), Image.LANCZOS)
    return img


def _tall(bp):
    SX, SY3, SZ = bp["size"]
    return SY3 * PH > max(SX, SZ) * 1.2


def sheet(bp, out, panel=520):
    views = [(35, 30), (125, 30), (215, 30), (305, 30), (0, 0)]
    pw, ph = (panel, int(panel * 1.6)) if _tall(bp) else (int(panel * 1.2), panel)
    im = Image.new("RGB", (pw * 5, ph + 24), (255, 255, 255))
    d = ImageDraw.Draw(im)
    for n, (az, el) in enumerate(views):
        im.paste(render(bp, az, el, pw, ph, ss=2), (n * pw, 24))
        d.text((n * pw + 8, 6), f"{bp['id']}  az={az} el={el}" + ("  (front)" if el == 0 else ""), fill=(40, 40, 40))
    im.save(out)


def hero(bp, out, W=1300):
    H = int(W * 1.5) if _tall(bp) else int(W * 0.8)
    render(bp, 35, 24 if _tall(bp) else 20, W, H, ss=2).save(out)


if __name__ == "__main__":
    bp = load_json(sys.argv[1])
    pre = sys.argv[2]
    which = sys.argv[3] if len(sys.argv) > 3 else "both"
    if which in ("both", "sheet"):
        sheet(bp, pre + "_sheet.png")
    if which in ("both", "hero"):
        hero(bp, pre + "_hero.png")
