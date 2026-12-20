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

from lib import RGB, load_json, piece_box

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

    def quad(self, O, A, B, color=None, edge=True, mask=None, edge_col=None, lw=None, lit=True):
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
            dist = np.minimum.reduce([s * hb, (1 - s) * hb, t * ha, (1 - t) * ha])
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
            occ = ld < sc.z[iy, ix] - 0.06
            f = np.where(occ, SHADOW, 1.0).astype(np.float32)
            sub = col[m]
            col[m] = sub * f[:, None]
        self.img[y0:y1 + 1, x0:x1 + 1][m] = col[m]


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


def draw_box(cv, x, y, z, sx, sy, sz, base, L):
    for O, A, B, n in box_faces(x, y, z, sx, sy, sz):
        if cv.P.facing(n) <= 1e-6:
            continue
        col = shade(np.array(n, float), L, base)
        cv.quad(O, A, B, col, edge=True, edge_col=edge_of(col), lit=float(np.dot(n, L)) > 0)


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
        res = 14.0  # 1 ブロックあたりの影の解像度
        lsc, lox, loy = _fit(LP, bp, 1, 1, 0.0)
        # 解像度を決め直す
        span = max(SX, SZ, SY3 * PH) * 2.2 + 6
        n = int(span * res)
        lsc = res
        c = LP.proj((SX / 2, SY3 * PH / 2, SZ / 2))
        lox, loy = n / 2 - c[0] * lsc, n / 2 + c[1] * lsc
        sm = Canvas(n, n, LP, lsc, lox, loy, 1, color=False)
        for (x, y, z, sx, h, sz) in boxes:
            for O, A, B, nn in box_faces(x, y * PH, z, sx, h * PH, sz):
                if LP.facing(nn) > 1e-6:
                    sm.quad(O, A, B, edge=False)
        cv.shadow = (sm, LP)
    plate = np.array([88, 160, 82], dtype=np.float32)  # 基礎板（緑）
    if el > 0:
        cv.quad((-pad, 0, -pad), (SX + 2 * pad, 0, 0), (0, 0, SZ + 2 * pad), plate, edge=True,
                edge_col=plate * 0.6, lw=2 * ss)
    occ = set()
    for (x, y, z, sx, h, sz) in boxes:
        for i in range(x, x + sx):
            for k in range(z, z + sz):
                occ.add((i, y, k))
    for p, (x, y, z, sx, h, sz) in zip(pcs, boxes):
        base = rgb(p[1])
        draw_box(cv, x, y * PH, z, sx, h * PH, sz, base, L)
        yt = y + h
        for i in range(x, x + sx):
            for k in range(z, z + sz):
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
