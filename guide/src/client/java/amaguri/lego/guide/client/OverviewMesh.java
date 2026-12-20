package amaguri.lego.guide.client;

import amaguri.lego.core.Piece;
import java.util.BitSet;
import java.util.HashSet;
import java.util.List;

/**
 * 全体像（設計図の全部品を薄く）。部品の箱の面のうち、隣が別の部品で埋まっている面は出さない（中の面を間引く）。
 * 作るのは部品の一覧か済みの印が変わったときだけで、毎フレームは頂点を出すだけ。
 */
final class OverviewMesh {
	/** 四角形ごとに 4 頂点 × (x, y, z)。 */
	final float[] pos;
	final int[] col;
	final int quads;
	final int pieceCount;

	private OverviewMesh(float[] pos, int[] col, int quads, int pieceCount) {
		this.pos = pos;
		this.col = col;
		this.quads = quads;
		this.pieceCount = pieceCount;
	}

	private static long key(int x, int y3, int z) {
		return ((long) (x + (1 << 25)) << 38) | ((long) (y3 + (1 << 12)) << 25) | (long) (z + (1 << 24));
	}

	/** skip が null でなければ、その番号（済み）の部品は出さない。exceptY3 の段（今の段）も出さない（Integer.MIN_VALUE なら全部）。
	 * col は不透明度なしの色（不透明度は出すときに付ける）。vivid なら色は水色に統一。 */
	static OverviewMesh build(List<Piece> ps, BitSet skip, int exceptY3, boolean vivid) {
		HashSet<Long> occ = new HashSet<>();
		int n = 0;
		for (Piece p : ps) {
			if (skip != null && skip.get((int) p.id())) continue;
			if (p.y3() == exceptY3) continue;
			n++;
			for (int x = p.x(); x < p.x() + p.sx(); x++)
				for (int z = p.z(); z < p.z() + p.sz(); z++)
					for (int y = p.y3(); y < p.topY3(); y++) occ.add(key(x, y, z));
		}
		float[] pos = new float[n * 6 * 12];
		int[] col = new int[n * 6];
		int q = 0;
		for (Piece p : ps) {
			if (skip != null && skip.get((int) p.id())) continue;
			if (p.y3() == exceptY3) continue;
			int x0 = p.x(), x1 = p.x() + p.sx(), z0 = p.z(), z1 = p.z() + p.sz(), b = p.y3(), t = p.topY3();
			float fy0 = b / 3f, fy1 = t / 3f;
			int base = vivid ? GuideRenderer.VIVID_RGB : GuideRenderer.lighten(p.color().rgb(), 0.35f);
			int a = 0;
			// 上
			if (!covered(occ, x0, x1, t, t + 1, z0, z1)) q = quad(pos, col, q, a | base,
					x0, fy1, z0, x1, fy1, z0, x1, fy1, z1, x0, fy1, z1);
			// 下
			if (!covered(occ, x0, x1, b - 1, b, z0, z1)) q = quad(pos, col, q, a | shade(base, 0.6f),
					x0, fy0, z1, x1, fy0, z1, x1, fy0, z0, x0, fy0, z0);
			// 西・東
			if (!covered(occ, x0 - 1, x0, b, t, z0, z1)) q = quad(pos, col, q, a | shade(base, 0.8f),
					x0, fy0, z0, x0, fy0, z1, x0, fy1, z1, x0, fy1, z0);
			if (!covered(occ, x1, x1 + 1, b, t, z0, z1)) q = quad(pos, col, q, a | shade(base, 0.8f),
					x1, fy0, z1, x1, fy0, z0, x1, fy1, z0, x1, fy1, z1);
			// 北・南
			if (!covered(occ, x0, x1, b, t, z0 - 1, z0)) q = quad(pos, col, q, a | shade(base, 0.9f),
					x1, fy0, z0, x0, fy0, z0, x0, fy1, z0, x1, fy1, z0);
			if (!covered(occ, x0, x1, b, t, z1, z1 + 1)) q = quad(pos, col, q, a | shade(base, 0.9f),
					x0, fy0, z1, x1, fy0, z1, x1, fy1, z1, x0, fy1, z1);
		}
		return new OverviewMesh(pos, col, q, n);
	}

	private static boolean covered(HashSet<Long> occ, int xa, int xb, int ya, int yb, int za, int zb) {
		for (int x = xa; x < xb; x++)
			for (int z = za; z < zb; z++)
				for (int y = ya; y < yb; y++) if (!occ.contains(key(x, y, z))) return false;
		return true;
	}

	private static int shade(int rgb, float f) {
		int r = Math.round(((rgb >> 16) & 255) * f), g = Math.round(((rgb >> 8) & 255) * f), b = Math.round((rgb & 255) * f);
		return (r << 16) | (g << 8) | b;
	}

	private static int quad(float[] pos, int[] col, int q, int c, float... v) {
		System.arraycopy(v, 0, pos, q * 12, 12);
		col[q] = c;
		return q + 1;
	}
}
