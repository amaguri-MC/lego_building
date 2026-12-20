package amaguri.lego.core;

import java.util.ArrayList;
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
