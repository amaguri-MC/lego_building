"""設計図づくりの共通部品。

- Voxels: y3（プレート単位）解像度の色ボクセル。
- pack(): ボクセルをレゴ部品に詰める（大きい部品優先・上下で継ぎ目をずらす・下に支えのある部品だけ）。
- order(): 下の段から上へ、同じ段は近いもの同士が続く順に並べる。
- write_json(): CONTRACT §4 形式で書き出す。
"""
import json
import math

import numpy as np

COLORS = ["white", "light_gray", "dark_gray", "black", "red", "dark_red", "orange", "yellow", "gold",
          "tan", "brown", "dark_brown", "green", "dark_green", "blue", "light_blue", "water", "sand_green"]
RGB = {
    "white": 0xF4F4F4, "light_gray": 0xA0A5A9, "dark_gray": 0x6C6E68, "black": 0x1B2A34, "red": 0xC91A09,
    "dark_red": 0x720E0F, "orange": 0xFE8A18, "yellow": 0xF2CD37, "gold": 0xD9A82E, "tan": 0xE4CD9E,
    "brown": 0x582A12, "dark_brown": 0x352100, "green": 0x237841, "dark_green": 0x184632, "blue": 0x0055BF,
    "light_blue": 0x5A93DB, "water": 0x7DBFDD, "sand_green": 0xA0BCAC,
}
CI = {c: i for i, c in enumerate(COLORS)}
SIZES = [(1, 1), (1, 2), (1, 3), (1, 4), (1, 6), (1, 8), (2, 2), (2, 3), (2, 4), (2, 6)]


def type_dims(tid):
    """'brick_2x4' -> (A, B, h)。スロープ・アーチも (A, B, h)。"""
    return shape(tid)[:3]


_SHAPES = {}


def shape(tid):
    """種類の形（CONTRACT §2 / core PieceType と同じ）。
    -> (A, B, h, occ{(u,v,s)}, bottom{(u,v)}, stud{(u,v)}, profile[(v, y)...])
    profile は v-高さ断面の多角形（u 方向に押し出すと部品の形。描画用、y はプレート単位）"""
    if tid in _SHAPES:
        return _SHAPES[tid]
    parts = tid.split("_")
    if parts[0] in ("brick", "plate"):
        a, b = map(int, parts[1].split("x"))
        h = 3 if parts[0] == "brick" else 1
        occ = {(u, v, k) for u in range(a) for v in range(b) for k in range(h)}
        al = {(u, v) for u in range(a) for v in range(b)}
        prof = [(0, 0), (b, 0), (b, h), (0, h)]
        r = (a, b, h, occ, al, al, prof)
    elif parts[0] == "slope" and parts[1] != "inv":
        n = int(parts[1].split("x")[0])
        occ = {(u, 1, k) for u in range(n) for k in range(3)} | {(u, 0, k) for u in range(n) for k in (0, 1)}
        r = (n, 2, 3, occ, {(u, v) for u in range(n) for v in (0, 1)}, {(u, 1) for u in range(n)},
             [(0, 0), (2, 0), (2, 3), (1, 3), (0, 1)])
    elif parts[0] == "slope":
        n = int(parts[2].split("x")[0])
        occ = {(u, 1, k) for u in range(n) for k in range(3)} | {(u, 0, k) for u in range(n) for k in (1, 2)}
        r = (n, 2, 3, occ, {(u, 1) for u in range(n)}, {(u, v) for u in range(n) for v in (0, 1)},
             [(1, 0), (2, 0), (2, 3), (0, 3), (0, 2)])
    elif tid == "arch_1x4":
        occ = {(0, v, 2) for v in range(4)} | {(0, v, k) for v in (0, 3) for k in range(3)}
        prof = [(0, 0), (1, 0), (1, 1)] + [(2 - math.cos(math.pi * i / 8), 1 + math.sin(math.pi * i / 8)) for i in range(1, 8)] \
            + [(3, 1), (3, 0), (4, 0), (4, 3), (0, 3)]
        r = (1, 4, 3, occ, {(0, 0), (0, 3)}, {(0, v) for v in range(4)}, prof)
    elif tid == "arch_1x6x2":
        hol = [0, 2, 4, 4, 2, 0]
        occ = {(0, v, k) for v in range(6) for k in range(hol[v], 6)}
        prof = [(0, 0), (1, 0)] + [(3 - 2 * math.cos(math.pi * i / 12), 4.2 * math.sin(math.pi * i / 12)) for i in range(1, 12)] \
            + [(5, 0), (6, 0), (6, 6), (0, 6)]
        r = (1, 6, 6, occ, {(0, 0), (0, 5)}, {(0, v) for v in range(6)}, prof)
    else:
        raise KeyError(tid)
    _SHAPES[tid] = r
    return r


def rot_xz(tid, rot, u, v):
    """部品内 (u,v) -> 原点からの (dx, dz)（CONTRACT §2）"""
    a, b = shape(tid)[:2]
    rot &= 3
    if rot == 0:
        return u, v
    if rot == 1:
        return b - 1 - v, u
    if rot == 2:
        return a - 1 - u, b - 1 - v
    return v, a - 1 - u


def rot_cont(tid, rot, u, v):
    """部品内の連続座標 (u,v) -> (dx, dz)（描画用）"""
    a, b = shape(tid)[:2]
    rot &= 3
    if rot == 0:
        return u, v
    if rot == 1:
        return b - v, u
    if rot == 2:
        return a - u, b - v
    return v, a - u


def cells(p):
    """部品の世界のマス: (occ{(x,y3,z)}, bottom{(x,z)}, stud{(x,z)})。y3 は occ のみ。"""
    tid, _, x, y, z, rot = p
    a, b, h, occ, bot, stud, _ = shape(tid)
    o = {(x + rot_xz(tid, rot, u, v)[0], y + k, z + rot_xz(tid, rot, u, v)[1]) for (u, v, k) in occ}
    bt = {(x + rot_xz(tid, rot, u, v)[0], z + rot_xz(tid, rot, u, v)[1]) for (u, v) in bot}
    st = {(x + rot_xz(tid, rot, u, v)[0], z + rot_xz(tid, rot, u, v)[1]) for (u, v) in stud}
    return o, bt, st


def piece_box(p):
    """[type,color,x,y3,z,rot] -> (x, y3, z, sx, h, sz)（足あとの箱）"""
    a, b, h = type_dims(p[0])
    if p[5] & 1:
        a, b = b, a
    return p[2], p[3], p[4], a, h, b


def piece_weight(p):
    return len(shape(p[0])[3])


class Voxels:
    """色ボクセル。g[x, y3, z] = 色 index（-1 は空）。"""

    def __init__(self, sx, sy3, sz):
        self.g = np.full((sx, sy3, sz), -1, dtype=np.int16)

    @property
    def shape(self):
        return self.g.shape

    def set(self, x, y3, z, color, h=1):
        if 0 <= x < self.g.shape[0] and 0 <= z < self.g.shape[2]:
            self.g[x, y3:y3 + h, z] = CI[color] if isinstance(color, str) else color

    def clear(self, x, y3, z, h=1):
        if 0 <= x < self.g.shape[0] and 0 <= z < self.g.shape[2]:
            self.g[x, y3:y3 + h, z] = -1

    def setb(self, x, by, z, color):
        """ブロック 1 個分（3 プレート）を塗る"""
        self.set(x, by * 3, z, color, 3)


def _sat(mask):
    s = np.zeros((mask.shape[0] + 1, mask.shape[1] + 1), dtype=np.int32)
    s[1:, 1:] = mask.astype(np.int32).cumsum(0).cumsum(1)
    return s


def _rect(s, x, z, w, d):
    return s[x + w, z + d] - s[x, z + d] - s[x + w, z] + s[x, z]


def pack(vox, log=None, prefer_long=True, plate_bond=2.5, fixed=()):
    """ボクセルを部品に詰める。返り値: pieces（[type,color,x,y3,z,rot]）, 取りこぼしたマス数。
    plate_bond: プレートが下の別々の部品をまたぐときの加点（大きいほど結びが強く、部品数は増える）。
    fixed: 先に決めた部品（スロープ・アーチなど）。そのマスは vox に入れないこと（空洞も空のまま）。"""
    g = vox.g
    SX, SY, SZ = g.shape
    owner = np.full(g.shape, -1, dtype=np.int32)  # 部品番号
    boxes = []  # (x,y3,z,sx,h,sz)
    pieces = []
    fixed_occ = np.zeros(g.shape, dtype=bool)
    nostud = np.zeros((SX, SY + 1, SZ), dtype=bool)  # 上にポッチの無い面（スロープの斜面など）
    for p in fixed:
        pid = len(boxes)
        boxes.append(piece_box(p))
        pieces.append(list(p))
        oc, bt, st = cells(p)
        for (x, y, z) in oc:
            owner[x, y, z] = pid
            fixed_occ[x, y, z] = True
            if (x, y + 1, z) not in oc and not ((x, z) in st and y + 1 == p[3] + type_dims(p[0])[2]):
                nostud[x, y + 1, z] = True
    dropped = 0
    cand = []
    for (a, b) in SIZES:
        for rot in (0, 1):
            if a == b and rot == 1:
                continue
            w, d = (a, b) if rot == 0 else (b, a)
            cand.append((a, b, rot, w, d))
    rng = np.random.RandomState(12345)
    # 張り出し（真下が空）のマスとその隣: ここを下からのブロックで先に埋めると張り出しが支えを失う
    need_free = np.zeros(g.shape, dtype=bool)
    for y in range(1, SY):
        ov = (g[:, y, :] >= 0) & (g[:, y - 1, :] < 0) & ~fixed_occ[:, y - 1, :]
        d = ov.copy()
        d[1:, :] |= ov[:-1, :]
        d[:-1, :] |= ov[1:, :]
        d[:, 1:] |= ov[:, :-1]
        d[:, :-1] |= ov[:, 1:]
        need_free[:, y, :] = d
    for y in range(SY):
        start = len(boxes)
        best_try = None
        for attempt in range(40):
            if attempt > 0:
                owner[owner >= start] = -1
                del boxes[start:]
                del pieces[start:]
            noise = rng.rand(SX, SZ) * (0 if attempt == 0 else 3.0)
            jit = 0.0 if attempt == 0 else 0.5 * attempt
            alpha = [0.0, 1.5, 4.0][attempt % 3]
            free = (g[:, y, :] >= 0) & (owner[:, y, :] < 0)
            if not free.any():
                break
            if y == 0:
                sup = np.ones((SX, SZ), dtype=bool)
            else:
                sup = (owner[:, y - 1, :] >= 0) & ~nostud[:, y, :]
            below = owner[:, y - 1, :] if y > 0 else np.full((SX, SZ), -2, dtype=np.int32)
            sup_s = _sat(sup)
            # 走査順: 段ごとに向きを変える（継ぎ目をずらす効果）
            layer_no = y
            xs = range(SX) if layer_no % 2 == 0 else range(SX - 1, -1, -1)
            zs = range(SZ) if (layer_no // 2) % 2 == 0 else range(SZ - 1, -1, -1)
            order_cells = [(x, z) for x in xs for z in zs] if layer_no % 2 == 0 else [(x, z) for z in zs for x in xs]
            # 支えの無いマス（張り出し）を先に詰める: 支えのあるマスと一緒の部品にするため
            # 支えからの距離（同じ段の空きマスを伝って）が遠いマスほど先に
            dist = np.where(sup & free, 0, 999).astype(np.int32)
            for _ in range(10):
                nd = dist.copy()
                nd[1:, :] = np.minimum(nd[1:, :], dist[:-1, :] + 1)
                nd[:-1, :] = np.minimum(nd[:-1, :], dist[1:, :] + 1)
                nd[:, 1:] = np.minimum(nd[:, 1:], dist[:, :-1] + 1)
                nd[:, :-1] = np.minimum(nd[:, :-1], dist[:, 1:] + 1)
                nd[~free] = 999
                nd[sup & free] = 0
                dist = nd
            order_cells.sort(key=lambda c: -min(int(dist[c[0], c[1]]), 50) - noise[c[0], c[1]] if not sup[c[0], c[1]] else 100)
            avail_cache = {}

            def evaluate(x, z, want_all=False):
                c = int(g[x, y, z])
                best = None
                nvalid = [0]
                for h in (3, 1):
                    if y + h > SY:
                        continue
                    key = (c, h)
                    if key not in avail_cache:
                        m = np.ones((SX, SZ), dtype=bool)
                        for k in range(h):
                            m &= (g[:, y + k, :] == c) & (owner[:, y + k, :] < 0)
                            if k > 0:
                                m &= ~need_free[:, y + k, :]
                        avail_cache[key] = (m, _sat(m))
                    m, ms = avail_cache[key]
                    if not m[x, z]:
                        continue
                    for (a, b, rot, w, d) in cand:
                        for ox in range(x - w + 1, x + 1):
                            if ox < 0 or ox + w > SX:
                                continue
                            for oz in range(z - d + 1, z + 1):
                                if oz < 0 or oz + d > SZ:
                                    continue
                                if _rect(ms, ox, oz, w, d) != w * d:
                                    continue
                                ns = _rect(sup_s, ox, oz, w, d)
                                if ns == 0:
                                    continue
                                area = w * d
                                if ns < area:
                                    # 自分の重さを支えの接続面で持てるか（§5 の 1 部品版、余裕 0.7）
                                    ssub = sup[ox:ox + w, oz:oz + d]
                                    pts = []
                                    for (i2, k2) in zip(*np.nonzero(ssub)):
                                        pts += [(ox + i2, oz + k2), (ox + i2 + 1, oz + k2), (ox + i2, oz + k2 + 1), (ox + i2 + 1, oz + k2 + 1)]
                                    from physics import hull_dist
                                    dd = hull_dist((ox + w / 2, oz + d / 2), pts)
                                    if area * h * dd > 0.7 * 30 * ns:
                                        continue
                                sc = area * h * 1.0
                                # 下の部品との結び（継ぎ目ずらし）
                                if y > 0:
                                    bl = below[ox:ox + w, oz:oz + d]
                                    ids = np.unique(bl[bl >= 0])
                                    nb = len(ids)
                                    if nb >= 2:
                                        sc += (2.5 if h == 3 else plate_bond) * min(nb - 1, 3)
                                    elif nb == 1:
                                        bx = boxes[ids[0]]
                                        if bx[0] == ox and bx[2] == oz and bx[3] == w and bx[5] == d:
                                            sc -= 0.6 * area * h + 2
                                    sc += 1.5 * ns / area
                                else:
                                    sc += 0.0
                                # 細長い部品は向きの多様性で少し加点
                                if prefer_long and (w >= 4 or d >= 4):
                                    sc += 0.3
                                if jit:
                                    sc += jit * rng.rand()
                                if not sup[x, z]:
                                    sc -= alpha * (ns - 1)
                                nvalid[0] += 1
                                if best is None or sc > best[0]:
                                    best = (sc, a, b, rot, w, d, h, ox, oz)
                return best, nvalid[0], c

            def place(best, c):
                _, a, b, rot, w, d, h, ox, oz = best
                pid = len(boxes)
                boxes.append((ox, y, oz, w, h, d))
                kind = "brick" if h == 3 else "plate"
                pieces.append([f"{kind}_{a}x{b}", COLORS[c], ox, y, oz, rot])
                owner[ox:ox + w, y:y + h, oz:oz + d] = pid
                avail_cache.clear()

            if attempt % 2 == 1:
                # いちばん置き方の少ない張り出しマスから決める（選択肢が尽きる前に）
                ecache = {}
                while True:
                    pend = [(x, z) for (x, z) in order_cells if not sup[x, z] and g[x, y, z] >= 0 and owner[x, y, z] < 0]
                    bestc = None
                    for (x, z) in pend:
                        if (x, z) not in ecache:
                            ecache[(x, z)] = evaluate(x, z)
                        bst, nv, c = ecache[(x, z)]
                        if bst is None:
                            continue
                        key = (nv, -noise[x, z])
                        if bestc is None or key < bestc[0]:
                            bestc = (key, bst, c)
                    if bestc is None:
                        break
                    place(bestc[1], bestc[2])
                    _, _, _, _, pw, pd, _, px, pz = bestc[1]
                    for kk in list(ecache):
                        if px - 8 <= kk[0] < px + pw + 8 and pz - 8 <= kk[1] < pz + pd + 8:
                            del ecache[kk]
            for (x, z) in order_cells:
                if g[x, y, z] < 0 or owner[x, y, z] >= 0:
                    continue
                best, nv, c = evaluate(x, z)
                if best is None:
                    continue
                place(best, c)
            nleft = int(((g[:, y, :] >= 0) & (owner[:, y, :] < 0)).sum())
            res = (nleft, len(boxes) - start)
            if best_try is None or res < best_try[0]:
                best_try = (res, list(boxes[start:]), [p[:] for p in pieces[start:]])
            if nleft == 0:
                break
        if best_try is not None and len(boxes) - start != len(best_try[1]) or (best_try is not None and boxes[start:] != best_try[1]):
            owner[owner >= start] = -1
            del boxes[start:]
            del pieces[start:]
            for bx, p in zip(best_try[1], best_try[2]):
                pid = len(boxes)
                boxes.append(bx)
                pieces.append(p)
                owner[bx[0]:bx[0] + bx[3], bx[1]:bx[1] + bx[4], bx[2]:bx[2] + bx[5]] = pid
        if ((g[:, y, :] >= 0) & (owner[:, y, :] < 0)).any():
            _repair(g, owner, boxes, pieces, start, y, cand, nostud)
        left = (g[:, y, :] >= 0) & (owner[:, y, :] < 0)
        n = int(left.sum())
        if n:
            dropped += n
            if log is not None:
                log.append((y, n, [tuple(map(int, c)) for c in np.argwhere(left)][:6]))
            g[:, y, :][left] = -1  # 支えのないマスは捨てる（上の段も支えを失う）
    return pieces, dropped


def _repair(g, owner, boxes, pieces, start, y, cand, nostud=None, limit=40000):
    """取りこぼしの周りのプレートを外して、総当たり（選択肢の少ないマスから）で詰め直す。"""
    from physics import hull_dist
    SX, SY, SZ = g.shape
    sup = np.ones((SX, SZ), dtype=bool) if y == 0 else (owner[:, y - 1, :] >= 0) & ~nostud[:, y, :]
    left = list(zip(*np.nonzero((g[:, y, :] >= 0) & (owner[:, y, :] < 0))))
    for (lx, lz) in left:
        if owner[lx, y, lz] >= 0:
            continue
        rem = set()
        for i in range(start, len(boxes)):
            bx = boxes[i]
            if bx[4] != 1 or bx[1] != y:
                continue
            if bx[0] - 3 <= lx < bx[0] + bx[3] + 3 and bx[2] - 3 <= lz < bx[2] + bx[5] + 3:
                rem.add(i)
        region = {(int(lx), int(lz))}
        for i in rem:
            bx = boxes[i]
            for a in range(bx[0], bx[0] + bx[3]):
                for b in range(bx[2], bx[2] + bx[5]):
                    region.add((a, b))
        # 近くの空きマス（取りこぼし）も入れる
        for (ax, az) in left:
            if owner[ax, y, az] < 0 and abs(ax - lx) <= 4 and abs(az - lz) <= 4:
                region.add((int(ax), int(az)))
        nodes = [0]

        def cands(cell, unc):
            x, z = cell
            c = g[x, y, z]
            out = []
            for (a, b, rot, w, d) in cand:
                for ox in range(x - w + 1, x + 1):
                    for oz in range(z - d + 1, z + 1):
                        cells = [(ox + i, oz + k) for i in range(w) for k in range(d)]
                        if not all(cc in unc and g[cc[0], y, cc[1]] == c for cc in cells):
                            continue
                        sp = [cc for cc in cells if sup[cc[0], cc[1]]]
                        if not sp:
                            continue
                        if len(sp) < w * d:
                            pts = []
                            for (i2, k2) in sp:
                                pts += [(i2, k2), (i2 + 1, k2), (i2, k2 + 1), (i2 + 1, k2 + 1)]
                            if w * d * hull_dist((ox + w / 2, oz + d / 2), pts) > 0.7 * 30 * len(sp):
                                continue
                        out.append((w * d, a, b, rot, w, d, ox, oz, cells))
            out.sort(key=lambda t: -t[0])
            return out

        def dfs(unc, acc):
            nodes[0] += 1
            if nodes[0] > limit:
                return None
            if not unc:
                return acc
            best = None
            for cell in unc:
                cs = cands(cell, unc)
                if best is None or len(cs) < len(best[1]):
                    best = (cell, cs)
                    if len(cs) <= 1:
                        break
            if not best[1]:
                return None
            for cd in best[1]:
                r = dfs(unc - set(cd[8]), acc + [cd])
                if r is not None:
                    return r
            return None
        sol = dfs(frozenset(region), [])
        if sol is None:
            continue
        keep_b = [bx for i, bx in enumerate(boxes) if i >= start and i not in rem]
        keep_p = [p for i, p in enumerate(pieces) if i >= start and i not in rem]
        del boxes[start:]
        del pieces[start:]
        boxes.extend(keep_b)
        pieces.extend(keep_p)
        for (_, a, b, rot, w, d, ox, oz, cells) in sol:
            boxes.append((ox, y, oz, w, 1, d))
            pieces.append([f"plate_{a}x{b}", COLORS[int(g[ox, y, oz])], ox, y, oz, rot])
        owner[owner >= start] = -1
        for i in range(start, len(boxes)):
            bx = boxes[i]
            owner[bx[0]:bx[0] + bx[3], bx[1]:bx[1] + bx[4], bx[2]:bx[2] + bx[5]] = i


def order(pieces):
    """下の段から上へ。同じ段（底の y3 が同じ）では近いもの同士が続くよう貪欲につなぐ。"""
    by = {}
    for p in pieces:
        by.setdefault(p[3], []).append(p)
    out = []
    cur = None
    for y in sorted(by):
        rest = by[y][:]
        cen = []
        for p in rest:
            x, _, z, sx, _, sz = piece_box(p)
            cen.append((x + sx / 2, z + sz / 2))
        used = [False] * len(rest)
        if cur is None:
            cur = (0.0, 0.0)
        for _ in range(len(rest)):
            bi, bd = -1, 1e18
            for i, (cx, cz) in enumerate(cen):
                if used[i]:
                    continue
                dd = (cx - cur[0]) ** 2 + (cz - cur[1]) ** 2
                if dd < bd:
                    bi, bd = i, dd
            used[bi] = True
            out.append(rest[bi])
            cur = cen[bi]
    return out


def size_of(pieces):
    mx = my = mz = 0
    for p in pieces:
        x, y, z, sx, h, sz = piece_box(p)
        mx, my, mz = max(mx, x + sx), max(my, y + h), max(mz, z + sz)
    return [mx, my, mz]


def write_json(path, bid, name, pieces, size=None):
    size = size or size_of(pieces)
    lines = ",\n".join("  " + json.dumps(p, ensure_ascii=False, separators=(",", ":")) for p in pieces)
    txt = ('{"format":1,"id":%s,"name":%s,"size":%s,\n "pieces":[\n%s\n]}\n'
           % (json.dumps(bid), json.dumps(name, ensure_ascii=False), json.dumps(size, separators=(",", ":")), lines))
    with open(path, "w", encoding="utf-8") as f:
        f.write(txt)


def load_json(path):
    with open(path, encoding="utf-8") as f:
        return json.load(f)


def stats(bp):
    ps = bp["pieces"]
    from collections import Counter
    t = Counter(p[0] for p in ps)
    c = Counter(p[1] for p in ps)
    lines = [f"[{bp['id']}] {bp['name']}  size={bp['size']} (高さ {bp['size'][1] / 3:.1f} ブロック)  部品数={len(ps)}"]
    lines.append("  種類別: " + ", ".join(f"{k}={v}" for k, v in sorted(t.items(), key=lambda kv: -kv[1])))
    lines.append("  色別:   " + ", ".join(f"{k}={v}" for k, v in sorted(c.items(), key=lambda kv: -kv[1])))
    return "\n".join(lines)
