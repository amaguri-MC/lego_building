package amaguri.lego.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 部品の集合。マス単位の占有表を持つ。重なりは許さない。 */
public final class Structure {
    private static final int OFF = 1 << 20;
    private static final long MASK = (1L << 21) - 1;

    private final HashMap<Long, Piece> cells = new HashMap<>();
    private final LinkedHashMap<Long, Piece> byId = new LinkedHashMap<>();
    private final HashMap<Long, Node> nodes = new HashMap<>();
    int epoch = 0;

    /** 物理用の索引: 部品 1 個ぶん。接続（上下の隣）は add/remove のときに更新する。 */
    static final class Node {
        final Piece p;
        final ArrayList<Link> down = new ArrayList<>(4);
        final ArrayList<Link> up = new ArrayList<>(4);
        int[] free; // 底の接続マスのうち、真下に部品が無いマスの (x,z) の並び（遅延計算）
        int mark;
        int idx;
        boolean dead;

        Node(Piece p) { this.p = p; }
    }

    /** 上の部品の底の接続マスと下の部品のポッチが重なる所。xz は重なったマスの (x,z) の並び。 */
    static final class Link {
        final Node upper, lower;
        final int[] xz;

        Link(Node upper, Node lower, int[] xz) {
            this.upper = upper;
            this.lower = lower;
            this.xz = xz;
        }
    }

    Node node(long id) { return nodes.get(id); }

    Collection<Node> allNodes() { return nodes.values(); }

    /** 底の接続マスのうち真下に部品が無いマス (x,z) の並び。 */
    int[] freeBottom(Node nd) {
        int[] f = nd.free;
        if (f != null) return f;
        Piece p = nd.p;
        int[] bc = p.worldBottomCells();
        int[] r = new int[bc.length / 3 * 2];
        int k = 0;
        for (int i = 0; i < bc.length; i += 3) {
            if (cells.get(key(bc[i], p.y3() - 1, bc[i + 2])) != null) continue;
            r[k++] = bc[i];
            r[k++] = bc[i + 2];
        }
        nd.free = k == r.length ? r : Arrays.copyOf(r, k);
        return nd.free;
    }

    /** q の占めるマスの真上にある部品の freeBottom を作り直させる。 */
    private void invalidateAbove(Piece q) {
        int[] c = q.worldCells();
        for (int i = 0; i < c.length; i += 3) {
            Piece r = cells.get(key(c[i], c[i + 1] + 1, c[i + 2]));
            if (r != null && r != q) {
                Node nr = nodes.get(r.id());
                if (nr != null) nr.free = null;
            }
        }
    }

    /** 下 (below=true: 自分の底の接続マス ∩ 下のポッチ) または上 (自分のポッチ ∩ 上の底) の接続を作る。 */
    private void linkRun(Node nd, boolean below) {
        Piece p = nd.p;
        int[] c = below ? p.worldBottomCells() : p.worldStudCells();
        Node[] others = null;
        int[][] lists = null;
        int[] counts = null;
        int no = 0;
        for (int i = 0; i < c.length; i += 3) {
            Piece q = cells.get(key(c[i], below ? p.y3() - 1 : p.topY3(), c[i + 2]));
            if (q == null) continue;
            if (below ? (q.topY3() != p.y3() || !q.hasStudAt(c[i], c[i + 2]))
                      : (q.y3() != p.topY3() || !q.hasBottomAt(c[i], c[i + 2]))) continue;
            Node nq = nodes.get(q.id());
            if (others == null) {
                int cap = c.length / 3;
                others = new Node[cap];
                lists = new int[cap][];
                counts = new int[cap];
            }
            int slot = -1;
            for (int k = 0; k < no; k++) if (others[k] == nq) { slot = k; break; }
            if (slot < 0) {
                slot = no++;
                others[slot] = nq;
                lists[slot] = new int[c.length / 3 * 2];
            }
            lists[slot][counts[slot]++] = c[i];
            lists[slot][counts[slot]++] = c[i + 2];
        }
        for (int k = 0; k < no; k++) {
            int[] xz = Arrays.copyOf(lists[k], counts[k]);
            Link l = below ? new Link(nd, others[k], xz) : new Link(others[k], nd, xz);
            l.upper.down.add(l);
            l.lower.up.add(l);
        }
    }

    private static long key(int x, int y3, int z) {
        return (((x + OFF) & MASK) << 42) | (((y3 + OFF) & MASK) << 21) | ((z + OFF) & MASK);
    }

    /** 追加。重なり・id 重複なら false（何も変えない）。 */
    public boolean add(Piece p) {
        if (byId.containsKey(p.id())) return false;
        if (overlapping(p) != null) return false;
        int[] c = p.worldCells();
        for (int i = 0; i < c.length; i += 3) cells.put(key(c[i], c[i + 1], c[i + 2]), p);
        byId.put(p.id(), p);
        Node nd = new Node(p);
        nodes.put(p.id(), nd);
        linkRun(nd, true);
        linkRun(nd, false);
        invalidateAbove(p);
        return true;
    }

    /** p と重なる既存部品（なければ null）。 */
    public Piece overlapping(Piece p) {
        int[] c = p.worldCells();
        for (int i = 0; i < c.length; i += 3) {
            Piece q = cells.get(key(c[i], c[i + 1], c[i + 2]));
            if (q != null) return q;
        }
        return null;
    }

    /** id で消す。無ければ false。 */
    public boolean remove(Piece p) {
        Piece q = byId.remove(p.id());
        if (q == null) return false;
        int[] c = q.worldCells();
        for (int i = 0; i < c.length; i += 3) cells.remove(key(c[i], c[i + 1], c[i + 2]));
        Node nd = nodes.remove(q.id());
        nd.dead = true;
        for (Link l : nd.down) l.lower.up.remove(l);
        for (Link l : nd.up) l.upper.down.remove(l);
        invalidateAbove(q);
        return true;
    }

    /** そのマスを占める部品（なければ null）。 */
    public Piece occupied(int x, int y3, int z) {
        return cells.get(key(x, y3, z));
    }

    public Piece get(long id) { return byId.get(id); }
    public boolean contains(Piece p) { return byId.containsKey(p.id()); }
    public int size() { return byId.size(); }
    public Collection<Piece> pieces() { return Collections.unmodifiableCollection(byId.values()); }

    /** p の真上でつながる部品（p のポッチと相手の底の接続マスが重なる）。p が構造に入っていなくてもよい。 */
    public List<Piece> piecesAbove(Piece p) {
        List<Piece> out = new ArrayList<>(4);
        int[] c = p.worldStudCells();
        for (int i = 0; i < c.length; i += 3) {
            Piece q = cells.get(key(c[i], c[i + 1] + 1, c[i + 2]));
            if (q != null && q.y3() == p.topY3() && q.hasBottomAt(c[i], c[i + 2]) && !out.contains(q)) out.add(q);
        }
        return out;
    }

    /** p の真下でつながる部品（p の底の接続マスと相手のポッチが重なる）。 */
    public List<Piece> piecesBelow(Piece p) {
        List<Piece> out = new ArrayList<>(4);
        int[] c = p.worldBottomCells();
        for (int i = 0; i < c.length; i += 3) {
            Piece q = cells.get(key(c[i], c[i + 1] - 1, c[i + 2]));
            if (q != null && q.topY3() == p.y3() && q.hasStudAt(c[i], c[i + 2]) && !out.contains(q)) out.add(q);
        }
        return out;
    }

    /** 箱（両端含む）にマスが 1 つでもかかる部品。 */
    public List<Piece> inBox(int x0, int y0, int z0, int x1, int y1, int z1) {
        Map<Long, Piece> found = new LinkedHashMap<>();
        for (int y = y0; y <= y1; y++)
            for (int x = x0; x <= x1; x++)
                for (int z = z0; z <= z1; z++) {
                    Piece q = cells.get(key(x, y, z));
                    if (q != null) found.put(q.id(), q);
                }
        return new ArrayList<>(found.values());
    }
}
