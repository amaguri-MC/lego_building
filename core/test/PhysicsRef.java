package amaguri.lego.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;

/**
 * 崩れる判定（CONTRACT §5）。MC に依存しない。
 */
/** 全計算の参照実装（速度は気にしない）。Physics の結果と一致するかをテストで確かめる。 */
final class PhysicsRef {
    private PhysicsRef() {}

    /** 接続 1 つあたりのポッチ 1 マスの耐える力。 */
    public static final int K = 30;
    private static final double EPS = 1e-6;

    /** 接続（ジョイント）。b == n（ノード数）は地面。 */
    private static final class Joint {
        int a, b, h, n, cap;
        int[] rects; // x0,z0,x1,z1 を並べたもの（接続面）
    }

    /** 折れる候補。 */
    private static final class Candidate {
        double ratio, moment;
        long minId;
        int[] nodes;
    }

    /**
     * 置いた・消した後の落下を解決する。落ちた部品は s から取り除かれ、落ちた順のグループで返る。
     * touched: 変化に関係した部品（置いた部品、または消した部品）。その部品と接続でつながる範囲だけを計算する。
     * null か空なら構造全体。消した部品を渡すと、その上下に接していた部品から計算する。
     * 地面だけが変わった（足場を消した）ときは、その上に乗っていた部品を渡す。
     */
    public static List<List<Piece>> settle(Structure s, GroundQuery g, Collection<Piece> touched) {
        List<List<Piece>> out = new ArrayList<>();
        List<Piece> work = collectWork(s, touched);
        while (!work.isEmpty()) {
            List<List<Piece>> drop = analyze(s, g, work);
            if (drop.isEmpty()) break;
            Set<Long> gone = new HashSet<>();
            for (List<Piece> grp : drop) {
                for (Piece p : grp) {
                    s.remove(p);
                    gone.add(p.id());
                }
                out.add(grp);
            }
            List<Piece> next = new ArrayList<>(work.size());
            for (Piece p : work) if (!gone.contains(p.id())) next.add(p);
            work = next;
        }
        return out;
    }

    // ---- 計算範囲 ----

    private static List<Piece> collectWork(Structure s, Collection<Piece> touched) {
        if (touched == null || touched.isEmpty()) return new ArrayList<>(s.pieces());
        HashMap<Long, Piece> seen = new HashMap<>();
        ArrayDeque<Piece> queue = new ArrayDeque<>();
        for (Piece t : touched) {
            Piece in = s.get(t.id());
            if (in != null) {
                if (seen.putIfAbsent(in.id(), in) == null) queue.add(in);
            } else {
                for (Piece q : s.piecesAbove(t)) if (seen.putIfAbsent(q.id(), q) == null) queue.add(q);
                for (Piece q : s.piecesBelow(t)) if (seen.putIfAbsent(q.id(), q) == null) queue.add(q);
            }
        }
        while (!queue.isEmpty()) {
            Piece p = queue.poll();
            for (Piece q : s.piecesAbove(p)) if (seen.putIfAbsent(q.id(), q) == null) queue.add(q);
            for (Piece q : s.piecesBelow(p)) if (seen.putIfAbsent(q.id(), q) == null) queue.add(q);
        }
        return new ArrayList<>(seen.values());
    }

    // ---- 1 ラウンドの解析 ----

    /** 落とすグループ（無ければ空）。地面とつながらない塊は全部、なければ折れる塊を 1 つ。 */
    private static List<List<Piece>> analyze(Structure s, GroundQuery g, List<Piece> work) {
        int n = work.size();
        Piece[] ps = work.toArray(new Piece[0]);
        HashMap<Long, Integer> idx = new HashMap<>(n * 2);
        for (int i = 0; i < n; i++) idx.put(ps[i].id(), i);

        ArrayList<Joint> joints = new ArrayList<>(n * 3);
        buildJoints(s, g, ps, idx, joints);
        int m = joints.size();
        int[] ja = new int[m], jb = new int[m], jh = new int[m];
        int[] deg = new int[n + 2];
        for (int j = 0; j < m; j++) {
            Joint t = joints.get(j);
            ja[j] = t.a;
            jb[j] = t.b;
            jh[j] = t.h;
            deg[t.a + 1]++;
            deg[t.b + 1]++;
        }
        int[] start = new int[n + 2];
        for (int i = 0; i <= n; i++) start[i + 1] = start[i] + deg[i + 1];
        int[] fill = Arrays.copyOf(start, n + 1);
        int[] adj = new int[2 * m];
        for (int j = 0; j < m; j++) {
            adj[fill[ja[j]]++] = j;
            adj[fill[jb[j]]++] = j;
        }

        boolean[] vis = new boolean[n + 1];
        int[] stack = new int[n + 1];

        // 1. 地面とまったくつながらない塊
        reach(n, start, adj, ja, jb, jh, false, 0, vis, stack);
        boolean anyLoose = false;
        for (int i = 0; i < n; i++) if (!vis[i]) { anyLoose = true; break; }
        if (anyLoose) {
            List<List<Piece>> groups = new ArrayList<>();
            boolean[] done = new boolean[n];
            for (int i = 0; i < n; i++) {
                if (vis[i] || done[i]) continue;
                List<Piece> grp = new ArrayList<>();
                int sp = 0;
                stack[sp++] = i;
                done[i] = true;
                while (sp > 0) {
                    int u = stack[--sp];
                    grp.add(ps[u]);
                    for (int k = start[u]; k < start[u + 1]; k++) {
                        int j = adj[k];
                        int v = ja[j] == u ? jb[j] : ja[j];
                        if (v < n && !done[v]) { done[v] = true; stack[sp++] = v; }
                    }
                }
                groups.add(grp);
            }
            groups.sort(java.util.Comparator.comparingLong(gr -> gr.stream().mapToLong(Piece::id).min().getAsLong()));
            return groups;
        }

        // 2. 高さごとに切って、浮いた塊を調べる
        TreeMap<Integer, ArrayList<Integer>> byH = new TreeMap<>();
        for (int j = 0; j < m; j++) byH.computeIfAbsent(jh[j], k -> new ArrayList<>()).add(j);

        Candidate best = null;
        int[] label = new int[n];
        for (var e : byH.entrySet()) {
            int h = e.getKey();
            reach(n, start, adj, ja, jb, jh, true, h, vis, stack);
            boolean any = false;
            for (int i = 0; i < n; i++) if (!vis[i]) { any = true; break; }
            if (!any) continue;

            // 浮いた塊（浮いたもの同士は全接続でまとめる。高さ h の接続で浮き同士もここでまとまる）
            Arrays.fill(label, -1);
            int blobs = 0;
            for (int i = 0; i < n; i++) {
                if (vis[i] || label[i] >= 0) continue;
                int sp = 0;
                stack[sp++] = i;
                label[i] = blobs;
                while (sp > 0) {
                    int u = stack[--sp];
                    for (int k = start[u]; k < start[u + 1]; k++) {
                        int j = adj[k];
                        int v = ja[j] == u ? jb[j] : ja[j];
                        if (v < n && !vis[v] && label[v] < 0) { label[v] = blobs; stack[sp++] = v; }
                    }
                }
                blobs++;
            }
            double[] bw = new double[blobs], bx = new double[blobs], bz = new double[blobs];
            int[] bn = new int[blobs];
            long[] bmin = new long[blobs];
            Arrays.fill(bmin, Long.MAX_VALUE);
            for (int i = 0; i < n; i++) {
                int b = label[i];
                if (b < 0) continue;
                Piece p = ps[i];
                double w = p.weight();
                bw[b] += w;
                bx[b] += w * (p.x() + p.sx() / 2.0);
                bz[b] += w * (p.z() + p.sz() / 2.0);
                bn[b]++;
                if (p.id() < bmin[b]) bmin[b] = p.id();
            }
            int[] supCount = new int[blobs];
            long[] cap = new long[blobs];
            @SuppressWarnings({"unchecked", "rawtypes"})
            ArrayList<int[]>[] rects = new ArrayList[blobs];
            for (int j : e.getValue()) {
                int la = label[ja[j]];
                int lb = jb[j] < n ? label[jb[j]] : -1;
                int blob;
                if (la >= 0 && lb < 0) blob = la;
                else if (lb >= 0 && la < 0) blob = lb;
                else continue;
                Joint t = joints.get(j);
                supCount[blob]++;
                cap[blob] += t.cap;
                if (rects[blob] == null) rects[blob] = new ArrayList<>();
                rects[blob].add(t.rects);
            }
            for (int b = 0; b < blobs; b++) {
                double ratio, moment;
                if (supCount[b] == 0) {
                    ratio = Double.POSITIVE_INFINITY;
                    moment = bw[b];
                } else {
                    double cx = bx[b] / bw[b], cz = bz[b] / bw[b];
                    double d = distanceToHull(rects[b], cx, cz);
                    moment = bw[b] * d;
                    if (moment <= cap[b] + EPS) continue;
                    ratio = cap[b] == 0 ? Double.POSITIVE_INFINITY : moment / cap[b];
                }
                if (best == null || better(ratio, moment, bmin[b], best)) {
                    Candidate c = new Candidate();
                    c.ratio = ratio;
                    c.moment = moment;
                    c.minId = bmin[b];
                    c.nodes = new int[bn[b]];
                    int k = 0;
                    for (int i = 0; i < n; i++) if (label[i] == b) c.nodes[k++] = i;
                    best = c;
                }
            }
        }
        if (best == null) return List.of();
        List<Piece> grp = new ArrayList<>(best.nodes.length);
        for (int i : best.nodes) grp.add(ps[i]);
        return List.of(grp);
    }

    private static boolean better(double ratio, double moment, long minId, Candidate c) {
        int r = Double.compare(ratio, c.ratio);
        if (r != 0) return r > 0;
        r = Double.compare(moment, c.moment);
        if (r != 0) return r > 0;
        return minId < c.minId;
    }

    /** 地面（節点 n）から全接続（skip なら高さ h の接続を除く）でたどれる節点に vis を立てる。 */
    private static void reach(int n, int[] start, int[] adj, int[] ja, int[] jb, int[] jh,
                              boolean skip, int h, boolean[] vis, int[] stack) {
        Arrays.fill(vis, false);
        int sp = 0;
        stack[sp++] = n;
        vis[n] = true;
        while (sp > 0) {
            int u = stack[--sp];
            // 地面の隣接は start に無い（地面ノードは u==n）。地面側は ja/jb から引く
            if (u == n) {
                for (int j = 0; j < ja.length; j++) {
                    if (jb[j] != n) continue;
                    if (skip && jh[j] == h) continue;
                    int v = ja[j];
                    if (!vis[v]) { vis[v] = true; stack[sp++] = v; }
                }
                continue;
            }
            for (int k = start[u]; k < start[u + 1]; k++) {
                int j = adj[k];
                if (skip && jh[j] == h) continue;
                int v = ja[j] == u ? jb[j] : ja[j];
                if (v == n) continue;
                if (!vis[v]) { vis[v] = true; stack[sp++] = v; }
            }
        }
    }

    // ---- 接続の組み立て ----

    private static void buildJoints(Structure s, GroundQuery g, Piece[] ps,
                                    HashMap<Long, Integer> idx, ArrayList<Joint> out) {
        int n = ps.length;
        Piece[] near = new Piece[16];
        int[][] nearCells = new int[16][];
        int[] nearCnt = new int[16];
        for (int i = 0; i < n; i++) {
            Piece p = ps[i];
            int[] bc = p.worldBottomCells();
            int cnt = 0;
            // 下の部品との接続: 自分の底の接続マス ∩ 下の部品のポッチのマス
            for (int k = 0; k < bc.length; k += 3) {
                Piece q = s.occupied(bc[k], p.y3() - 1, bc[k + 2]);
                if (q == null || q.topY3() != p.y3() || !q.hasStudAt(bc[k], bc[k + 2])) continue;
                int slot = -1;
                for (int m = 0; m < cnt; m++) if (near[m] == q) { slot = m; break; }
                if (slot < 0) {
                    if (cnt == near.length) {
                        near = Arrays.copyOf(near, cnt * 2);
                        nearCells = Arrays.copyOf(nearCells, cnt * 2);
                        nearCnt = Arrays.copyOf(nearCnt, cnt * 2);
                    }
                    slot = cnt++;
                    near[slot] = q;
                    nearCells[slot] = new int[bc.length / 3 * 2];
                    nearCnt[slot] = 0;
                }
                nearCells[slot][nearCnt[slot]++] = bc[k];
                nearCells[slot][nearCnt[slot]++] = bc[k + 2];
            }
            for (int m = 0; m < cnt; m++) {
                Integer qi = idx.get(near[m].id());
                if (qi == null) continue;
                Joint t = new Joint();
                t.a = i;
                t.b = qi;
                t.h = p.y3();
                t.n = nearCnt[m] / 2;
                t.cap = K * t.n;
                t.rects = cellRects(nearCells[m], nearCnt[m]);
                out.add(t);
            }
            // 地面との接続: 底の接続マスの真下
            int gc = 0, clutch = 0;
            int[] r = null;
            for (int k = 0; k < bc.length; k += 3) {
                if (s.occupied(bc[k], p.y3() - 1, bc[k + 2]) != null) continue; // 下に部品があるマスは地面ではない
                GroundQuery.Ground gr = g.at(bc[k], p.y3(), bc[k + 2]);
                if (gr == null || gr == GroundQuery.Ground.NONE) continue;
                if (r == null) r = new int[bc.length / 3 * 2];
                r[2 * gc] = bc[k];
                r[2 * gc + 1] = bc[k + 2];
                gc++;
                if (gr == GroundQuery.Ground.CLUTCH) clutch++;
            }
            if (gc > 0) {
                Joint t = new Joint();
                t.a = i;
                t.b = n;
                t.h = p.y3();
                t.n = gc;
                t.cap = K * clutch;
                t.rects = cellRects(r, 2 * gc);
                out.add(t);
            }
        }
    }

    /** (x,z) の並び → 1 マスずつの長方形 (x0,z0,x1,z1) の並び。 */
    private static int[] cellRects(int[] xz, int len) {
        int[] r = new int[len * 2];
        for (int i = 0, k = 0; i < len; i += 2, k += 4) {
            r[k] = xz[i];
            r[k + 1] = xz[i + 1];
            r[k + 2] = xz[i] + 1;
            r[k + 3] = xz[i + 1] + 1;
        }
        return r;
    }

    // ---- 幾何 ----

    /** 接続面（長方形の列）の角すべての凸包と点 (cx,cz) の距離。中や縁なら 0。 */
    private static double distanceToHull(List<int[]> rects, double cx, double cz) {
        int total = 0;
        for (int[] r : rects) total += r.length;
        long[] pts = new long[total]; // 角: 1 長方形あたり 4 点
        int np = 0;
        for (int[] r : rects) {
            for (int k = 0; k < r.length; k += 4) {
                int x0 = r[k], z0 = r[k + 1], x1 = r[k + 2], z1 = r[k + 3];
                pts[np++] = pack(x0, z0);
                pts[np++] = pack(x1, z0);
                pts[np++] = pack(x1, z1);
                pts[np++] = pack(x0, z1);
            }
        }
        pts = Arrays.copyOf(pts, np);
        Arrays.sort(pts);
        // 重複除去
        int u = 0;
        for (int i = 0; i < np; i++) if (i == 0 || pts[i] != pts[i - 1]) pts[u++] = pts[i];
        int[] hx = new int[2 * u + 2], hz = new int[2 * u + 2];
        int hn = 0;
        for (int i = 0; i < u; i++) {
            int x = unx(pts[i]), z = unz(pts[i]);
            while (hn >= 2 && cross(hx[hn - 2], hz[hn - 2], hx[hn - 1], hz[hn - 1], x, z) <= 0) hn--;
            hx[hn] = x;
            hz[hn++] = z;
        }
        int lower = hn + 1;
        for (int i = u - 2; i >= 0; i--) {
            int x = unx(pts[i]), z = unz(pts[i]);
            while (hn >= lower && cross(hx[hn - 2], hz[hn - 2], hx[hn - 1], hz[hn - 1], x, z) <= 0) hn--;
            hx[hn] = x;
            hz[hn++] = z;
        }
        hn--; // 最後は最初と同じ点
        if (hn < 1) hn = 1;
        // 反時計回りの多角形 (hx,hz)[0..hn)
        boolean inside = true;
        double best = Double.POSITIVE_INFINITY;
        for (int i = 0; i < hn; i++) {
            int j = (i + 1) % hn;
            double ax = hx[i], az = hz[i], bx = hx[j], bz = hz[j];
            double c = (bx - ax) * (cz - az) - (bz - az) * (cx - ax);
            if (c < -1e-12) inside = false;
            best = Math.min(best, segDist(ax, az, bx, bz, cx, cz));
        }
        return inside ? 0.0 : best;
    }

    private static long pack(int x, int z) {
        return (((long) x + (1L << 30)) << 32) | ((long) z + (1L << 30));
    }

    private static int unx(long p) { return (int) (p >>> 32) - (1 << 30); }

    private static int unz(long p) { return (int) (p & 0xFFFFFFFFL) - (1 << 30); }

    private static long cross(int ox, int oz, int ax, int az, int bx, int bz) {
        return (long) (ax - ox) * (bz - oz) - (long) (az - oz) * (bx - ox);
    }

    private static double segDist(double ax, double az, double bx, double bz, double px, double pz) {
        double dx = bx - ax, dz = bz - az;
        double len2 = dx * dx + dz * dz;
        double t = len2 == 0 ? 0 : ((px - ax) * dx + (pz - az) * dz) / len2;
        t = Math.max(0, Math.min(1, t));
        double qx = ax + t * dx, qz = az + t * dz;
        return Math.hypot(px - qx, pz - qz);
    }
}
