package amaguri.lego.guide.client;

import amaguri.lego.core.Piece;
import amaguri.lego.guide.GuideNet;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** クライアントが持つ建設地の写し（サーバーから受け取る）。 */
public final class ClientGuide {
	private ClientGuide() {}

	// 建設地
	static String dim;
	static String bpId = "", name = "";
	static int sizeY3, oy3, minX, minZ, fx, fz, y0, phase, flatten;
	static List<Piece> pieces = List.of();
	static BitSet done = new BitSet();
	static List<Piece> foreign = List.of();
	static int next, doneCount;
	/** 変化の通し番号（表示の作り直しに使う）。 */
	static int version;

	// ガイドの表示範囲（G）: 段ごと → 1個ずつ → 全部 → 非表示
	static final int SCOPE_LAYER = 0, SCOPE_SINGLE = 1, SCOPE_ALL = 2, SCOPE_HIDDEN = 3;
	static int scope = SCOPE_LAYER;
	/** ガイドの色（V）: false ふつう / true くっきり（水色）。 */
	static boolean vivid;
	/** 次の 1 個の目印を出すか（建設地の設定、サーバーから）。 */
	static boolean arrow = true;
	/** 候補の全体像（世界の座標）。 */
	static List<Piece> candPieces = List.of();

	// 候補
	static GuideNet.CandidatePayload candidate;

	// 表示用（version ごとに作り直す）
	private static int cachedVersion = -1;
	static List<Piece> layer = List.of(), upper = List.of();
	static int leftInLayer;

	static boolean has() {
		return dim != null;
	}

	static void clear() {
		dim = null;
		pieces = List.of();
		foreign = List.of();
		done = new BitSet();
		version++;
	}

	static void clearAll() {
		clear();
		candidate = null;
		candPieces = List.of();
	}

	static void onSite(GuideNet.SitePayload p) {
		dim = p.dim();
		bpId = p.bpId();
		name = p.name();
		sizeY3 = p.sizeY3();
		oy3 = p.oy3();
		minX = p.minX();
		minZ = p.minZ();
		fx = p.fx();
		fz = p.fz();
		y0 = p.y0();
		phase = p.phase();
		flatten = p.flatten();
		arrow = p.arrow();
		pieces = GuideNet.unpack(p.pieces());
		done = BitSet.valueOf(p.done());
		foreign = GuideNet.unpack(p.foreign());
		recount();
	}

	static void onProgress(GuideNet.ProgressPayload p) {
		if (dim == null || !dim.equals(p.dim())) return;
		phase = p.phase();
		flatten = p.flatten();
		for (int c : p.changes()) {
			int i = c >> 1;
			if (i >= 0 && i < pieces.size()) done.set(i, (c & 1) != 0);
		}
		if (p.hasForeign()) foreign = GuideNet.unpack(p.foreign());
		recount();
	}

	private static void recount() {
		doneCount = done.cardinality();
		next = done.nextClearBit(0);
		version++;
	}

	/** 表示する部品（次の部品と同じ段・その上の 1 段）を作り直す。 */
	static void refresh() {
		if (cachedVersion == version) return;
		cachedVersion = version;
		List<Piece> l = new ArrayList<>(), u = new ArrayList<>();
		if (next < pieces.size()) {
			int y = pieces.get(next).y3();
			int upY = Integer.MAX_VALUE;
			for (int i = done.nextClearBit(0); i < pieces.size(); i = done.nextClearBit(i + 1)) {
				int py = pieces.get(i).y3();
				if (py == y) l.add(pieces.get(i));
				else if (py > y && py < upY) upY = py;
			}
			if (upY != Integer.MAX_VALUE) {
				for (int i = done.nextClearBit(0); i < pieces.size(); i = done.nextClearBit(i + 1)) {
					if (pieces.get(i).y3() == upY) u.add(pieces.get(i));
				}
			}
		}
		layer = l;
		upper = u;
		leftInLayer = l.size();
	}

	static Piece nextPiece() {
		return next < pieces.size() ? pieces.get(next) : null;
	}
}
