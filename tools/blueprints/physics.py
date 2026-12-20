"""CONTRACT §5 の崩れる判定を Python で簡易に再現した検査（設計図を順に置いて確かめる用）。

前提: 配列の順に底の y3 が増えていく（下から上へ置く）こと。そのとき新しい部品 P は
下向きの接続しか持たないので、各高さ h での「P を含む浮いた塊」だけを調べれば足りる。
地面は y3==0 の全面 CLUTCH。
使い方: python3 physics.py <blueprint.json>
"""
import sys

import numpy as np

from lib import load_json, piece_box, cells, piece_weight, type_dims

K = 30.0


def _hull(pts):
    pts = sorted(set(pts))
    if len(pts) <= 2:
        return pts

    def cross(o, a, b):
        return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0])

    lo, up = [], []
    for p in pts:
        while len(lo) >= 2 and cross(lo[-2], lo[-1], p) <= 0:
            lo.pop()
        lo.append(p)
    for p in reversed(pts):
        while len(up) >= 2 and cross(up[-2], up[-1], p) <= 0:
            up.pop()
        up.append(p)
    return lo[:-1] + up[:-1]


def _seg_dist(p, a, b):
    ax, az = a
    bx, bz = b
    dx, dz = bx - ax, bz - az
    L = dx * dx + dz * dz
    t = 0.0 if L == 0 else max(0.0, min(1.0, ((p[0] - ax) * dx + (p[1] - az) * dz) / L))
    qx, qz = ax + t * dx, az + t * dz
    return ((p[0] - qx) ** 2 + (p[1] - qz) ** 2) ** 0.5


def hull_dist(p, pts):
    h = _hull(pts)
    if len(h) == 1:
        return ((p[0] - h[0][0]) ** 2 + (p[1] - h[0][1]) ** 2) ** 0.5
    if len(h) == 2:
        return _seg_dist(p, h[0], h[1])
    inside = True
    n = len(h)
    for i in range(n):
        a, b = h[i], h[(i + 1) % n]
        if (b[0] - a[0]) * (p[1] - a[1]) - (b[1] - a[1]) * (p[0] - a[0]) < -1e-12:
            inside = False
            break
    if inside:
        return 0.0
    return min(_seg_dist(p, h[i], h[(i + 1) % n]) for i in range(n))


class UF:
    def __init__(self, src=None):
        if src is None:
            self.p = [0]
            self.W = [0.0]
            self.Sx = [0.0]
            self.Sz = [0.0]
            self.gnd = [True]
        else:
            self.p = src.p[:]
            self.W = src.W[:]
            self.Sx = src.Sx[:]
            self.Sz = src.Sz[:]
            self.gnd = src.gnd[:]

    def add(self, w, cx, cz):
        self.p.append(len(self.p))
        self.W.append(w)
        self.Sx.append(w * cx)
        self.Sz.append(w * cz)
        self.gnd.append(False)

    def find(self, a):
        p = self.p
        r = a
        while p[r] != r:
            r = p[r]
        while p[a] != r:
            p[a], a = r, p[a]
        return r

    def union(self, a, b):
        ra, rb = self.find(a), self.find(b)
        if ra == rb:
            return
        if ra == 0:
            ra, rb = rb, ra
        # rb を根に（地面 0 は常に根）
        self.p[ra] = rb
        self.W[rb] += self.W[ra]
        self.Sx[rb] += self.Sx[ra]
        self.Sz[rb] += self.Sz[ra]
        self.gnd[rb] = self.gnd[rb] or self.gnd[ra]


def check(bp, verbose=False):
    """順に置いて最初に崩れた番号と理由を返す。崩れなければ (None, info)。"""
    pcs = bp["pieces"]
    sx, sy, sz = bp["size"]
    owner = np.full((sx, sy, sz), -1, dtype=np.int32)
    full = UF()
    ufs = {}      # h -> UF（高さ h の接続だけ切ったもの）
    edges = {}    # h -> [(a, b, n, rect)]
    worst = (0.0, None)
    last_b = -1
    tops = {}
    for i, p in enumerate(pcs):
        x, y, z, w, h, d = piece_box(p)
        if y < last_b:
            return i, "底の y3 が前より低い（下から順になっていない）"
        last_b = y
        if x < 0 or z < 0 or y < 0 or x + w > sx or z + d > sz or y + h > sy:
            return i, "size の外"
        oc, bt, st = cells(p)
        for (cx_, cy_, cz_) in oc:
            if owner[cx_, cy_, cz_] >= 0:
                return i, "重なり"
        idx = i + 1  # UF 上の番号（0 は地面）
        for (cx_, cy_, cz_) in oc:
            owner[cx_, cy_, cz_] = idx
        tops[idx] = (y + h, st)
        wt = float(piece_weight(p))
        cx, cz = x + w / 2, z + d / 2
        # 下向きの接続（底の接続マス ∩ 下の部品のポッチ）
        js = []
        if y == 0:
            pts = sorted(bt)
            js.append((0, len(pts), pts))
        else:
            grp = {}
            for (bx, bz) in bt:
                q = int(owner[bx, y - 1, bz])
                if q > 0 and tops[q][0] == y and (bx, bz) in tops[q][1]:
                    grp.setdefault(q, []).append((bx, bz))
            for q, pts in grp.items():
                js.append((q, len(pts), pts))
        if not js:
            return i, "下に支えが無い（浮いている）"
        if y not in ufs:
            ufs[y] = UF(full)
            edges[y] = []
        for hh, u in ufs.items():
            u.add(wt, cx, cz)
            if hh != y:
                for (q, n, r) in js:
                    u.union(idx, q)
        full.add(wt, cx, cz)
        for (q, n, r) in js:
            full.union(idx, q)
            edges[y].append((idx, q, n, r))
        # 各高さで P を含む塊を調べる
        for hh, u in ufs.items():
            rp = u.find(idx)
            if u.gnd[rp]:
                continue
            # 浮いた塊どうしを h の接続でまとめる
            E = edges[hh]
            roots = [(u.find(a), u.find(b), n, r) for (a, b, n, r) in E]
            par = {}

            def f(a):
                while par.get(a, a) != a:
                    a = par[a]
                return a
            for (ra, rb, n, r) in roots:
                if not u.gnd[ra] and not u.gnd[rb] and ra != rb:
                    fa, fb = f(ra), f(rb)
                    if fa != fb:
                        par[fa] = fb
            blk = f(rp)
            members = set()
            W = Sx = Sz = 0.0
            for (ra, rb, n, r) in roots:
                for rr in (ra, rb):
                    if not u.gnd[rr] and f(rr) == blk and rr not in members:
                        members.add(rr)
            members.add(rp)
            for rr in members:
                W += u.W[rr]
                Sx += u.Sx[rr]
                Sz += u.Sz[rr]
            pts = []
            C = 0.0
            for (ra, rb, n, r) in roots:
                if (ra in members and u.gnd[rb]) or (rb in members and u.gnd[ra]):
                    C += K * n
                    for (px, pz) in r:
                        pts += [(px, pz), (px + 1, pz), (px, pz + 1), (px + 1, pz + 1)]
            if not pts:
                return i, f"h={hh} で支えが無い"
            c = (Sx / W, Sz / W)
            dd = hull_dist(c, pts)
            M = W * dd
            ratio = M / C
            if ratio > worst[0]:
                worst = (ratio, (i, hh, W, dd, C))
            if M > C + 1e-6:
                return i, f"h={hh} で折れる: W={W:.0f} d={dd:.2f} M={M:.0f} > C={C:.0f}"
    return None, worst


def main():
    bp = load_json(sys.argv[1])
    bad, info = check(bp)
    if bad is None:
        r, w = info
        print(f"OK 部品 {len(bp['pieces'])} 個。最も厳しい所 M/C={r:.3f} at {w}")
    else:
        print(f"NG #{bad} {bp['pieces'][bad]}: {info}")
        sys.exit(1)


if __name__ == "__main__":
    main()
