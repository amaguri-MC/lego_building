package amaguri.lego.guide;

import amaguri.lego.core.Blueprint;
import amaguri.lego.core.LegoColor;
import amaguri.lego.core.Piece;
import amaguri.lego.core.PieceType;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 1 つの次元の建設地（MC 非依存の部分）。設計図・置き方・進み具合。
 * 部品 i が「済み」= 世界に同じ種類・色・場所・向き（正方形は向き不問）の部品がある。
 */
public final class Site {
	public static final int PHASE_FLATTEN = 0;
	public static final int PHASE_GUIDE = 1;
	/** 「次の 1 個」の目印（黄色の太枠・矢印・光の柱・壁越しの透け）を出すか。建設地ごと、全員に効く。 */
	public boolean arrow = true;

	public final Blueprint bp;
	public final SiteGeom geom;
	public int phase;
	/** 世界の座標に直したガイドの部品（id = 設計図の番号）。 */
	public final List<Piece> pieces;
	private final HashMap<Long, Integer> byOrigin = new HashMap<>();
	private final BitSet done = new BitSet();
	private int doneCount;
	private int next;
	/** 設計図の範囲内にある、設計図に無い部品（世界の部品 id → 部品）。 */
	private final LinkedHashMap<Long, Piece> foreign = new LinkedHashMap<>();
	/** まだ送っていない変化（番号 → 済みか）。 */
	private final LinkedHashMap<Integer, Boolean> pendingDone = new LinkedHashMap<>();
	private boolean foreignDirty;
	/** 整地の進み（0〜100）。 */
	public int flattenPercent;

	public Site(Blueprint bp, SiteGeom geom, int phase) {
		this.bp = bp;
		this.geom = geom;
		this.phase = phase;
		this.pieces = geom.toWorld(bp.pieces());
		for (int i = 0; i < pieces.size(); i++) {
			Piece p = pieces.get(i);
			byOrigin.put(key(p.x(), p.y3(), p.z()), i);
		}
	}

	static long key(int x, int y3, int z) {
		return ((long) (x + (1 << 25)) << 38) | ((long) (y3 + (1 << 12)) << 25) | (long) (z + (1 << 24));
	}

	public int total() { return pieces.size(); }
	public int doneCount() { return doneCount; }
	public boolean isDone(int i) { return done.get(i); }
	public BitSet doneBits() { return (BitSet) done.clone(); }
	/** 次の番号（済みでない最小の番号）。全部済みなら total()。 */
	public int next() { return next; }
	public Collection<Piece> foreign() { return foreign.values(); }

	/** 範囲（y3 込み）。 */
	public boolean inBox(Piece p) {
		int x1 = p.x() + p.sx() - 1, z1 = p.z() + p.sz() - 1, y31 = p.topY3() - 1;
		return x1 >= geom.minX() && p.x() <= geom.maxX() && z1 >= geom.minZ() && p.z() <= geom.maxZ()
				&& y31 >= geom.oy3() && p.y3() < geom.oy3() + Math.max(bp.sizeY3(), 1);
	}

	/** 世界の部品 w が設計図の部品 i に合うか（左右対称な部品は rot2=rot0、スロープ等は向きも一致）。 */
	public boolean matches(int i, Piece w) {
		Piece g = pieces.get(i);
		return w.type() == g.type() && w.color() == g.color() && w.x() == g.x() && w.y3() == g.y3() && w.z() == g.z()
				&& SiteGeom.normRot(w.type(), w.rot()) == g.rot();
	}

	/** 世界の部品に合う設計図の番号。無ければ -1。 */
	public int indexOf(Piece w) {
		Integer i = byOrigin.get(key(w.x(), w.y3(), w.z()));
		return i != null && matches(i, w) ? i : -1;
	}

	/** 世界の部品を全部数え直す。 */
	public void recompute(Collection<Piece> worldPieces) {
		done.clear();
		doneCount = 0;
		foreign.clear();
		for (Piece w : worldPieces) added(w);
		next = done.nextClearBit(0);
		pendingDone.clear();
		foreignDirty = true;
	}

	/** 部品が置かれた・消えた。変化があれば true。 */
	public boolean onChanged(List<Piece> added, List<Piece> removed) {
		boolean changed = false;
		if (removed != null) for (Piece w : removed) changed |= removed(w);
		if (added != null) for (Piece w : added) changed |= added(w);
		if (changed) next = done.nextClearBit(0);
		return changed;
	}

	private boolean added(Piece w) {
		int i = indexOf(w);
		if (i >= 0) {
			if (!done.get(i)) {
				done.set(i);
				doneCount++;
				pendingDone.put(i, true);
				return true;
			}
			return false;
		}
		if (inBox(w)) {
			foreign.put(w.id(), w);
			foreignDirty = true;
			return true;
		}
		return false;
	}

	private boolean removed(Piece w) {
		boolean changed = false;
		if (foreign.remove(w.id()) != null) {
			foreignDirty = true;
			changed = true;
		}
		int i = indexOf(w);
		if (i >= 0 && done.get(i)) {
			done.clear(i);
			doneCount--;
			pendingDone.put(i, false);
			changed = true;
		}
		return changed;
	}

	/** まだ送っていない変化を取り出す（番号*2 + 済み）。 */
	public int[] takePendingDone() {
		int[] a = new int[pendingDone.size()];
		int k = 0;
		for (Map.Entry<Integer, Boolean> e : pendingDone.entrySet()) a[k++] = e.getKey() * 2 + (e.getValue() ? 1 : 0);
		pendingDone.clear();
		return a;
	}

	public boolean takeForeignDirty() {
		boolean b = foreignDirty;
		foreignDirty = false;
		return b;
	}

	public boolean hasPending() {
		return !pendingDone.isEmpty() || foreignDirty;
	}

	/** 次の部品と同じ段の、済みでない部品の数。 */
	public int leftInLayer() {
		if (next >= pieces.size()) return 0;
		int y = pieces.get(next).y3(), n = 0;
		for (int i = done.nextClearBit(0); i < pieces.size(); i = done.nextClearBit(i + 1)) {
			if (pieces.get(i).y3() == y) n++;
		}
		return n;
	}

	/** 残りの部品の数（種類×色、多い順）。 */
	public List<Map.Entry<String, Integer>> remainingMaterials() {
		Map<String, Integer> m = new HashMap<>();
		for (int i = done.nextClearBit(0); i < pieces.size(); i = done.nextClearBit(i + 1)) {
			Piece p = pieces.get(i);
			m.merge(p.type().id() + "|" + p.color().id(), 1, Integer::sum);
		}
		List<Map.Entry<String, Integer>> l = new ArrayList<>(m.entrySet());
		l.sort((a, b) -> b.getValue() != a.getValue().intValue() ? b.getValue() - a.getValue() : a.getKey().compareTo(b.getKey()));
		return l;
	}

	/**
	 * 視線（from → to）が当たる、済みでない部品の箱のうち一番近いもの（type が null でなければその種類だけ）。
	 * maxDist2: これより遠い当たりは無視（ブロックに当たった点までの距離の 2 乗）。無ければ -1。
	 */
	public int raycast(double fx, double fy, double fz, double tx, double ty, double tz, PieceType type, double maxDist2) {
		int best = -1;
		double bestD = maxDist2;
		double dx = tx - fx, dy = ty - fy, dz = tz - fz;
		for (int i = done.nextClearBit(0); i < pieces.size(); i = done.nextClearBit(i + 1)) {
			Piece p = pieces.get(i);
			if (type != null && p.type() != type) continue;
			double t = slab(fx, fy, fz, dx, dy, dz, p.x(), p.y3() / 3.0, p.z(), p.x() + p.sx(), p.topY3() / 3.0, p.z() + p.sz());
			if (t < 0) continue;
			double hx = dx * t, hy = dy * t, hz = dz * t;
			double d2 = hx * hx + hy * hy + hz * hz;
			if (d2 <= bestD) {
				bestD = d2;
				best = i;
			}
		}
		return best;
	}

	/** raycast と同じ判定で、当たった部品の番号を近い順に全部返す。 */
	public int[] raycastAll(double fx, double fy, double fz, double tx, double ty, double tz, PieceType type, double maxDist2) {
		java.util.ArrayList<double[]> hits = new java.util.ArrayList<>();
		double dx = tx - fx, dy = ty - fy, dz = tz - fz;
		for (int i = done.nextClearBit(0); i < pieces.size(); i = done.nextClearBit(i + 1)) {
			Piece p = pieces.get(i);
			if (type != null && p.type() != type) continue;
			double t = slab(fx, fy, fz, dx, dy, dz, p.x(), p.y3() / 3.0, p.z(), p.x() + p.sx(), p.topY3() / 3.0, p.z() + p.sz());
			if (t < 0) continue;
			double hx = dx * t, hy = dy * t, hz = dz * t;
			double d2 = hx * hx + hy * hy + hz * hz;
			if (d2 <= maxDist2) hits.add(new double[] {d2, i});
		}
		hits.sort((a, b) -> Double.compare(a[0], b[0]));
		int[] r = new int[hits.size()];
		for (int k = 0; k < r.length; k++) r[k] = (int) hits.get(k)[1];
		return r;
	}

	/** 設計図の一番下の段（基礎板の上面）の y3。 */
	public int floorY3() {
		int m = Integer.MAX_VALUE;
		for (Piece p : pieces) m = Math.min(m, p.y3());
		return m;
	}

	/** 線分と箱の交差（入る t、0〜1）。当たらなければ -1。始点が箱の中なら 0。 */
	static double slab(double ox, double oy, double oz, double dx, double dy, double dz,
			double x0, double y0, double z0, double x1, double y1, double z1) {
		double tmin = 0, tmax = 1;
		double[] o = {ox, oy, oz}, d = {dx, dy, dz}, lo = {x0, y0, z0}, hi = {x1, y1, z1};
		for (int a = 0; a < 3; a++) {
			if (Math.abs(d[a]) < 1e-12) {
				if (o[a] < lo[a] || o[a] > hi[a]) return -1;
			} else {
				double t1 = (lo[a] - o[a]) / d[a], t2 = (hi[a] - o[a]) / d[a];
				if (t1 > t2) { double t = t1; t1 = t2; t2 = t; }
				tmin = Math.max(tmin, t1);
				tmax = Math.min(tmax, t2);
				if (tmin > tmax) return -1;
			}
		}
		return tmin;
	}

	/** 部品の色が違うだけか（同じ種類の箱に当たったが色が違う）。 */
	public static boolean sameTypeOtherColor(Piece g, PieceType t, LegoColor c) {
		return g.type() == t && g.color() != c;
	}
}
