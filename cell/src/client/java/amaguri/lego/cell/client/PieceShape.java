package amaguri.lego.cell.client;

import amaguri.lego.core.PieceType;
import java.util.List;

/** 描画用の部品の形（PieceType から作る）。占めるマス・ポッチのマス・斜面やアーチの種類。 */
final class PieceShape {
	static final int SOLID = 0, SLOPE = 1, SLOPE_INV = 2, ARCH = 3;

	final int a, b, h;
	final boolean[][][] occ;
	final boolean[][] stud;
	final int kind;
	/** アーチの弧（部品の中の v 方向の中心・半幅、高さはプレート単位）。 */
	final float archC, archA, archB;

	private static final PieceShape[] ALL;

	static {
		List<PieceType> types = PieceType.all();
		ALL = new PieceShape[types.size()];
		for (int i = 0; i < ALL.length; i++) ALL[i] = new PieceShape(types.get(i));
	}

	/** meta の種類番号から。範囲外なら null。 */
	static PieceShape of(int typeIndex) {
		return typeIndex >= 0 && typeIndex < ALL.length ? ALL[typeIndex] : null;
	}

	private PieceShape(PieceType t) {
		a = t.w();
		b = t.d();
		h = t.h();
		occ = new boolean[a][b][h];
		int[] o = t.occupiedCells();
		for (int i = 0; i + 2 < o.length; i += 3) occ[o[i]][o[i + 1]][o[i + 2]] = true;
		stud = new boolean[a][b];
		int[] s = t.studCells();
		for (int i = 0; i + 1 < s.length; i += 2) stud[s[i]][s[i + 1]] = true;
		String id = t.id();
		if (id.startsWith("slope_inv_")) kind = SLOPE_INV;
		else if (id.startsWith("slope_")) kind = SLOPE;
		else if (id.startsWith("arch_")) kind = ARCH;
		else kind = SOLID;
		if (kind == ARCH) {
			// 空洞の列の範囲と高さから楕円の弧を決める（1x4: 幅 2・高さ 2 プレート、1x6x2: 幅 4・高さ 4 プレート）
			int v0 = -1, v1 = -1, top = 0;
			for (int v = 0; v < b; v++) {
				if (!occ[0][v][0]) {
					if (v0 < 0) v0 = v;
					v1 = v;
					int k = 0;
					while (k < h && !occ[0][v][k]) k++;
					top = Math.max(top, k);
				}
			}
			archC = (v0 + v1 + 1) / 2f;
			archA = (v1 + 1 - v0) / 2f;
			archB = top;
		} else {
			archC = archA = archB = 0;
		}
	}

	boolean inside(int u, int v, int s) {
		return u >= 0 && u < a && v >= 0 && v < b && s >= 0 && s < h;
	}

	/** アーチの弧の高さ（プレート単位、部品の中の V の連続座標）。弧の外は 0。 */
	float curve(float vv) {
		float x = (vv - archC) / archA;
		if (x <= -1 || x >= 1) return 0;
		return archB * (float) Math.sqrt(1 - x * x);
	}

	/** 列 v の一番下の占める段。 */
	int lowest(int u, int v) {
		for (int s = 0; s < h; s++) if (occ[u][v][s]) return s;
		return h;
	}
}
