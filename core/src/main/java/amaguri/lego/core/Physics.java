package amaguri.lego.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/**
 * 崩れる判定（CONTRACT §5）。MC に依存しない。
 *
 * <p>速度のための作り: 接続は Structure が置く・消すときに持っておく。高さごとの「その高さの接続だけを切った」
 * つながりは、高さの範囲を半分に割りながら接続を足していき（巻き戻せる union-find、配列だけ）、
 * 1 回ずつの全探索をしない。結果は全計算（test の PhysicsRef）と同じ。
 */
public final class Physics {
    private Physics() {}

    /** 接続 1 つあたりのポッチ 1 マスの耐える力。 */
    public static final int K = 30;
    private static final double EPS = 1e-6;

    /**
     * 置いた・消した後の落下を解決する。落ちた部品は s から取り除かれ、落ちた順のグループで返る。
     * touched: 変化に関係した部品（置いた部品、または消した部品）。その部品と接続でつながる範囲だけを計算する。
     * null か空なら構造全体。消した部品を渡すと、その上下に接していた部品から計算する。
     * 地面だけが変わった（足場を消した）ときは、その上に乗っていた部品を渡す。
     * 地面への接続は「底の接続マスのうち真下に部品が無いマス」だけ GroundQuery に尋ねる。
     */
    public static List<List<Piece>> settle(Structure s, GroundQuery g, Collection<Piece> touched) {
        List<List<Piece>> out = new ArrayList<>();
        Structure.Node[] work = collectWork(s, touched);
        while (work.length > 0) {
            List<List<Piece>> drop = analyze(s, g, work);
            if (drop.isEmpty()) break;
            for (List<Piece> grp : drop) {
                for (Piece p : grp) s.remove(p);
                out.add(grp);
            }
            int k = 0;
            Structure.Node[] next = new Structure.Node[work.length];
            for (Structure.Node nd : work) if (!nd.dead) next[k++] = nd;
            work = Arrays.copyOf(next, k);
        }
        return out;
    }

    // ---- 計算範囲 ----

    private static Structure.Node[] collectWork(Structure s, Collection<Piece> touched) {
        if (touched == null || touched.isEmpty()) return s.allNodes().toArray(new Structure.Node[0]);
        int ep = ++s.epoch;
        ArrayList<Structure.Node> list = new ArrayList<>();
        for (Piece t : touched) {
            Structure.Node nd = s.node(t.id());
            if (nd != null) {
                if (nd.mark != ep) { nd.mark = ep; list.add(nd); }
            } else {
                for (Piece q : s.piecesAbove(t)) addSeed(s, q, ep, list);
                for (Piece q : s.piecesBelow(t)) addSeed(s, q, ep, list);
            }
        }
        for (int i = 0; i < list.size(); i++) {
            Structure.Node nd = list.get(i);
            for (Structure.Link l : nd.down) if (l.lower.mark != ep) { l.lower.mark = ep; list.add(l.lower); }
            for (Structure.Link l : nd.up) if (l.upper.mark != ep) { l.upper.mark = ep; list.add(l.upper); }
        }
        return list.toArray(new Structure.Node[0]);
    }

    private static void addSeed(Structure s, Piece q, int ep, ArrayList<Structure.Node> list) {
        Structure.Node nd = s.node(q.id());
        if (nd != null && nd.mark != ep) { nd.mark = ep; list.add(nd); }
    }

    // ---- 1 ラウンドの解析 ----

    private static List<List<Piece>> analyze(Structure s, GroundQuery g, Structure.Node[] work) {
        int n = work.length;
        int m = 0;
        for (int i = 0; i < n; i++) {
            work[i].idx = i;
            m += work[i].down.size() + 1;
        }
        int[] ja = new int[m], jb = new int[m], jh = new int[m];
        long[] jcap = new long[m];
        int[][] jxz = new int[m][];
        m = 0;
        for (int i = 0; i < n; i++) {
            Structure.Node nd = work[i];
            Piece p = nd.p;
            for (Structure.Link l : nd.down) {
                ja[m] = i;
                jb[m] = l.lower.idx;
                jh[m] = p.y3();
                jxz[m] = l.xz;
                jcap[m] = (long) K * (l.xz.length / 2);
                m++;
            }
            int[] fr = s.freeBottom(nd);
            if (fr.length > 0) {
                int[] gx = null;
                int gc = 0, clutch = 0;
                for (int k = 0; k < fr.length; k += 2) {
                    GroundQuery.Ground gr = g.at(fr[k], p.y3(), fr[k + 1]);
                    if (gr == null || gr == GroundQuery.Ground.NONE) continue;
                    if (gx == null) gx = new int[fr.length];
                    gx[2 * gc] = fr[k];
                    gx[2 * gc + 1] = fr[k + 1];
                    gc++;
                    if (gr == GroundQuery.Ground.CLUTCH) clutch++;
                }
                if (gc > 0) {
                    ja[m] = i;
                    jb[m] = n;
                    jh[m] = p.y3();
                    jxz[m] = Arrays.copyOf(gx, 2 * gc);
                    jcap[m] = (long) K * clutch;
                    m++;
                }
            }
        }
        final int fm = m;

        // 1. 地面とまったくつながらない塊
        int[] par = new int[n + 1];
        for (int i = 0; i <= n; i++) par[i] = i;
        for (int j = 0; j < fm; j++) {
            int a = find(par, ja[j]), b = find(par, jb[j]);
            if (a != b) par[a] = b;
        }
        int gr0 = find(par, n);
        boolean anyLoose = false;
        for (int i = 0; i < n; i++) if (find(par, i) != gr0) { anyLoose = true; break; }
        if (anyLoose) {
            java.util.HashMap<Integer, List<Piece>> by = new java.util.HashMap<>();
            for (int i = 0; i < n; i++) {
                int r = find(par, i);
                if (r != gr0) by.computeIfAbsent(r, k -> new ArrayList<>()).add(work[i].p);
            }
            List<List<Piece>> groups = new ArrayList<>(by.values());
            groups.sort(Comparator.comparingLong(gp -> gp.stream().mapToLong(Piece::id).min().getAsLong()));
            return groups;
        }

        // 2. 高さごとに切る（高さの範囲を割りながら接続を足す）
        int[] hs = Arrays.copyOf(jh, fm);
        Arrays.sort(hs);
        int k = 0;
        for (int i = 0; i < fm; i++) if (i == 0 || hs[i] != hs[i - 1]) hs[k++] = hs[i];
        if (k == 0) return List.of();
        int[] heights = Arrays.copyOf(hs, k);
        int[] hIdx = new int[fm];
        int[] bStart = new int[k + 1];
        for (int j = 0; j < fm; j++) {
            hIdx[j] = Arrays.binarySearch(heights, jh[j]);
            bStart[hIdx[j] + 1]++;
        }
        for (int i = 0; i < k; i++) bStart[i + 1] += bStart[i];
        int[] bOrder = new int[fm];
        int[] fill = Arrays.copyOf(bStart, k);
        for (int j = 0; j < fm; j++) bOrder[fill[hIdx[j]]++] = j;

        Solver sv = new Solver(n, work, ja, jb, jxz, jcap, bStart, bOrder);
        sv.solve(0, k - 1);
        if (sv.bestRep < 0) return List.of();

        // 折れる塊の中身
        int h = heights[sv.bestH];
        return List.of(blobPieces(work, n, fm, ja, jb, jh, h, sv.bestRep));
    }

    /** 高さ h を切ったとき rep を含む浮いた塊の部品。 */
    private static List<Piece> blobPieces(Structure.Node[] work, int n, int m, int[] ja, int[] jb, int[] jh,
                                          int h, int rep) {
        int[] start = new int[n + 2];
        for (int j = 0; j < m; j++) {
            start[ja[j] + 1]++;
            start[jb[j] + 1]++;
        }
        for (int i = 0; i <= n; i++) start[i + 1] += start[i];
        int[] fill = Arrays.copyOf(start, n + 1);
        int[] adj = new int[2 * m];
        for (int j = 0; j < m; j++) {
            adj[fill[ja[j]]++] = j;
            adj[fill[jb[j]]++] = j;
        }
        boolean[] vis = new boolean[n + 1];
        int[] stack = new int[n + 1];
        int sp = 0;
        stack[sp++] = n;
        vis[n] = true;
        while (sp > 0) {
            int u = stack[--sp];
            for (int q = start[u]; q < start[u + 1]; q++) {
                int j = adj[q];
                if (jh[j] == h) continue;
                int v = ja[j] == u ? jb[j] : ja[j];
                if (!vis[v]) { vis[v] = true; stack[sp++] = v; }
            }
        }
        boolean[] in = new boolean[n];
        sp = 0;
        stack[sp++] = rep;
        in[rep] = true;
        while (sp > 0) {
            int u = stack[--sp];
            for (int q = start[u]; q < start[u + 1]; q++) {
                int j = adj[q];
                int v = ja[j] == u ? jb[j] : ja[j];
                if (v < n && !vis[v] && !in[v]) { in[v] = true; stack[sp++] = v; }
            }
        }
        List<Piece> grp = new ArrayList<>();
        for (int i = 0; i < n; i++) if (in[i]) grp.add(work[i].p);
        return grp;
    }

    private static int find(int[] par, int x) {
        while (par[x] != x) {
            par[x] = par[par[x]];
            x = par[x];
        }
        return x;
    }

    /** 高さを割りながら接続を足す巻き戻せる union-find。葉（高さ 1 つ）でその高さの浮いた塊を調べる。 */
    private static final class Solver {
        final int n;
        final Structure.Node[] work;
        final int[] ja, jb, bStart, bOrder;
        final int[][] jxz;
        final long[] jcap;
        // union-find（巻き戻し付き。経路圧縮なし）
        final int[] par, size;
        final long[] wt, sx2, sz2, minId;
        final int[] hist;
        final long[] histMin;
        int top = 0;
        // 葉の作業領域
        final long[] pairs;
        final int[] extra;
        final int[] stamp;
        int stampNo = 0;
        int[] buf = new int[64];
        long[] ptsBuf = new long[256];
        // 一番折れる候補
        int bestH = -1, bestRep = -1;
        double bestRatio, bestMoment;
        long bestMinId;

        Solver(int n, Structure.Node[] work, int[] ja, int[] jb, int[][] jxz, long[] jcap, int[] bStart, int[] bOrder) {
            this.n = n;
            this.work = work;
            this.ja = ja;
            this.jb = jb;
            this.jxz = jxz;
            this.jcap = jcap;
            this.bStart = bStart;
            this.bOrder = bOrder;
            par = new int[n + 1];
            size = new int[n + 1];
            wt = new long[n + 1];
            sx2 = new long[n + 1];
            sz2 = new long[n + 1];
            minId = new long[n + 1];
            hist = new int[n + 1];
            histMin = new long[n + 1];
            int maxB = 0;
            for (int i = 0; i + 1 < bStart.length; i++) maxB = Math.max(maxB, bStart[i + 1] - bStart[i]);
            pairs = new long[maxB];
            extra = new int[maxB];
            stamp = new int[n + 1];
            for (int i = 0; i < n; i++) {
                Piece p = work[i].p;
                long w = p.weight();
                par[i] = i;
                size[i] = 1;
                wt[i] = w;
                sx2[i] = w * (2L * p.x() + p.sx());
                sz2[i] = w * (2L * p.z() + p.sz());
                minId[i] = p.id();
            }
            par[n] = n;
            size[n] = 1;
            minId[n] = Long.MAX_VALUE;
        }

        int root(int x) {
            while (par[x] != x) x = par[x];
            return x;
        }

        void union(int a, int b) {
            a = root(a);
            b = root(b);
            if (a == b) return;
            if (size[a] < size[b]) { int t = a; a = b; b = t; }
            // b を a にぶら下げる
            par[b] = a;
            size[a] += size[b];
            wt[a] += wt[b];
            sx2[a] += sx2[b];
            sz2[a] += sz2[b];
            hist[top] = b;
            histMin[top] = minId[a];
            top++;
            if (minId[b] < minId[a]) minId[a] = minId[b];
        }

        void rollback(int to) {
            while (top > to) {
                top--;
                int b = hist[top];
                int a = par[b];
                par[b] = b;
                size[a] -= size[b];
                wt[a] -= wt[b];
                sx2[a] -= sx2[b];
                sz2[a] -= sz2[b];
                minId[a] = histMin[top];
            }
        }

        void solve(int lo, int hi) {
            if (lo == hi) { leaf(lo); return; }
            int mid = (lo + hi) >>> 1;
            int mark = top;
            for (int k = bStart[mid + 1]; k < bStart[hi + 1]; k++) { int j = bOrder[k]; union(ja[j], jb[j]); }
            solve(lo, mid);
            rollback(mark);
            for (int k = bStart[lo]; k < bStart[mid + 1]; k++) { int j = bOrder[k]; union(ja[j], jb[j]); }
            solve(mid + 1, hi);
            rollback(mark);
        }

        /** この高さの接続だけが切れた状態で、浮いた塊を調べる。 */
        void leaf(int hi) {
            int mark = top;
            int gr = root(n);
            int s0 = bStart[hi], s1 = bStart[hi + 1];
            for (int k = s0; k < s1; k++) {
                int j = bOrder[k];
                int ra = root(ja[j]), rb = root(jb[j]);
                if (ra != gr && rb != gr && ra != rb) union(ra, rb);
            }
            int pc = 0, ec = 0;
            for (int k = s0; k < s1; k++) {
                int j = bOrder[k];
                int ra = root(ja[j]), rb = root(jb[j]);
                boolean fa = ra != gr, fb = rb != gr;
                if (fa && !fb) pairs[pc++] = ((long) ra << 32) | j;
                else if (fb && !fa) pairs[pc++] = ((long) rb << 32) | j;
                else if (fa) extra[ec++] = ra;
            }
            if (pc > 1) Arrays.sort(pairs, 0, pc);
            int sno = ++stampNo;
            int i = 0;
            while (i < pc) {
                int r = (int) (pairs[i] >>> 32);
                int e = i;
                while (e < pc && (int) (pairs[e] >>> 32) == r) e++;
                stamp[r] = sno;
                evaluate(r, i, e, hi);
                i = e;
            }
            // 支えが 1 本も無い浮いた塊（地面とつながっていれば起こらない）
            for (int q = 0; q < ec; q++) {
                int r = root(extra[q]);
                if (stamp[r] == sno) continue;
                stamp[r] = sno;
                consider(Double.POSITIVE_INFINITY, wt[r], minId[r], hi, r);
            }
            rollback(mark);
        }

        void evaluate(int r, int from, int to, int hi) {
            long cap = 0;
            int cells = 0;
            for (int q = from; q < to; q++) {
                int j = (int) (pairs[q] & 0xFFFFFFFFL);
                cap += jcap[j];
                cells += jxz[j].length / 2;
            }
            double bw = wt[r];
            double cx = (sx2[r] / 2.0) / bw, cz = (sz2[r] / 2.0) / bw;
            // 支えのマスの外接箱
            int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
            for (int q = from; q < to; q++) {
                int[] xz = jxz[(int) (pairs[q] & 0xFFFFFFFFL)];
                for (int t = 0; t < xz.length; t += 2) {
                    if (xz[t] < minX) minX = xz[t];
                    if (xz[t] > maxX) maxX = xz[t];
                    if (xz[t + 1] < minZ) minZ = xz[t + 1];
                    if (xz[t + 1] > maxZ) maxZ = xz[t + 1];
                }
            }
            maxX++;
            maxZ++;
            // 重心が箱の中なら、距離は箱の対角以下。それで容量に収まるなら折れない
            if (cx >= minX && cx <= maxX && cz >= minZ && cz <= maxZ) {
                double diag = Math.hypot(maxX - minX, maxZ - minZ);
                if (bw * diag <= cap) return;
            }
            if (buf.length < cells * 2) buf = new int[cells * 2];
            int c = 0;
            for (int q = from; q < to; q++) {
                int[] xz = jxz[(int) (pairs[q] & 0xFFFFFFFFL)];
                System.arraycopy(xz, 0, buf, c, xz.length);
                c += xz.length;
            }
            double d = distanceToHull(buf, c, cx, cz);
            double moment = bw * d;
            if (moment <= cap + EPS) return;
            double ratio = cap == 0 ? Double.POSITIVE_INFINITY : moment / cap;
            consider(ratio, moment, minId[r], hi, r);
        }

        void consider(double ratio, double moment, long mid, int hi, int rep) {
            if (bestRep >= 0) {
                int c = Double.compare(ratio, bestRatio);
                if (c == 0) c = Double.compare(moment, bestMoment);
                if (c == 0) c = mid < bestMinId ? 1 : -1;
                if (c <= 0) return;
            }
            bestRatio = ratio;
            bestMoment = moment;
            bestMinId = mid;
            bestH = hi;
            bestRep = rep;
        }

        /** マス (x,z) の並びの角すべての凸包と点の距離。中や縁なら 0。 */
        double distanceToHull(int[] xz, int len, double cx, double cz) {
            int np = 0;
            if (ptsBuf.length < len * 2) ptsBuf = new long[len * 2];
            long[] pts = ptsBuf;
            for (int i = 0; i < len; i += 2) {
                int x0 = xz[i], z0 = xz[i + 1], x1 = x0 + 1, z1 = z0 + 1;
                pts[np++] = pack(x0, z0);
                pts[np++] = pack(x1, z0);
                pts[np++] = pack(x1, z1);
                pts[np++] = pack(x0, z1);
            }
            Arrays.sort(pts, 0, np);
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
            hn--;
            if (hn < 1) hn = 1;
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
