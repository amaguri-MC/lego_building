package amaguri.lego.world.client;

import amaguri.lego.core.PieceType;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 色つきの箱を四角形で並べて出す（RenderTypes.debugFilledBox 用。表裏両方）。
 * 座標はカメラ基準。面ごとに明るさを変えて立体に見せる。
 */
public final class BoxDraw {
	private BoxDraw() {}

	private static final int[][] FACES = {
		{0, 4, 6, 2}, {1, 3, 7, 5}, // -X +X
		{0, 1, 5, 4}, {2, 6, 7, 3}, // -Y +Y
		{0, 2, 3, 1}, {4, 5, 7, 6}, // -Z +Z
	};
	private static final float[] SHADE = {0.78f, 0.78f, 0.5f, 1.0f, 0.64f, 0.64f};

	/** 中心 (cx,cy,cz)、半分の大きさ (hx,hy,hz)、回転 q（null なら回さない）。argb の a が透明度。 */
	public static void box(VertexConsumer vc, PoseStack.Pose pose, float cx, float cy, float cz,
			Quaternionf q, float hx, float hy, float hz, int argb) {
		float[] px = new float[8], py = new float[8], pz = new float[8];
		Vector3f v = new Vector3f();
		for (int i = 0; i < 8; i++) {
			v.set((i & 1) != 0 ? hx : -hx, (i & 2) != 0 ? hy : -hy, (i & 4) != 0 ? hz : -hz);
			if (q != null) q.transform(v);
			px[i] = cx + v.x;
			py[i] = cy + v.y;
			pz[i] = cz + v.z;
		}
		int a = (argb >>> 24) & 0xFF;
		int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
		for (int f = 0; f < 6; f++) {
			float s = SHADE[f];
			int col = (a << 24) | (Math.min(255, (int) (r * s)) << 16) | (Math.min(255, (int) (g * s)) << 8) | Math.min(255, (int) (b * s));
			int[] k = FACES[f];
			for (int j = 0; j < 4; j++) vc.addVertex(pose, px[k[j]], py[k[j]], pz[k[j]]).setColor(col);
			for (int j = 3; j >= 0; j--) vc.addVertex(pose, px[k[j]], py[k[j]], pz[k[j]]).setColor(col);
		}
	}

	/**
	 * レゴ部品の形（占めるマスを列ごとの箱にまとめて出す＋上面のポッチ）。中心 (cx,cy,cz) は足あと×高さの箱の中心。
	 * scale を掛けた大きさで描く（1 = 実寸）。スロープの斜めは段々で表す。
	 */
	public static void piece(VertexConsumer vc, PoseStack.Pose pose, float cx, float cy, float cz, Quaternionf q,
			PieceType t, int rot, float scale, int argb) {
		int sx = (rot & 1) == 0 ? t.w() : t.d(), sz = (rot & 1) == 0 ? t.d() : t.w(), h = t.h();
		int[] occ = t.occupiedCells();
		// 列 (u,v) ごとに占める段のビット
		long[][] cols = new long[t.w()][t.d()];
		for (int i = 0; i < occ.length; i += 3) cols[occ[i]][occ[i + 1]] |= 1L << occ[i + 2];
		Vector3f off = new Vector3f();
		for (int u = 0; u < t.w(); u++) {
			for (int v = 0; v < t.d(); v++) {
				long bits = cols[u][v];
				int dx = t.rx(rot, u, v), dz = t.rz(rot, u, v);
				int s = 0;
				while (s < h) {
					if ((bits >> s & 1) == 0) { s++; continue; }
					int e = s;
					while (e + 1 < h && (bits >> (e + 1) & 1) != 0) e++;
					float ly = ((s + e + 1) / 2f) / 3f - h / 6f;
					off.set((dx + 0.5f - sx / 2f) * scale, ly * scale, (dz + 0.5f - sz / 2f) * scale);
					if (q != null) q.transform(off);
					box(vc, pose, cx + off.x, cy + off.y, cz + off.z, q, 0.5f * scale, (e - s + 1) / 6f * scale, 0.5f * scale, argb);
					s = e + 1;
				}
			}
		}
		float sh = 0.177f * scale, sr = 0.3f * scale;
		int a = argb & 0xFF000000;
		int r = Math.min(255, ((argb >> 16) & 0xFF) + 12), g = Math.min(255, ((argb >> 8) & 0xFF) + 12), b = Math.min(255, (argb & 0xFF) + 12);
		int studCol = a | (r << 16) | (g << 8) | b;
		int[] st = t.studCells();
		for (int i = 0; i < st.length; i += 2) {
			int dx = t.rx(rot, st[i], st[i + 1]), dz = t.rz(rot, st[i], st[i + 1]);
			off.set((dx + 0.5f - sx / 2f) * scale, (h / 6f) * scale + sh / 2f, (dz + 0.5f - sz / 2f) * scale);
			if (q != null) q.transform(off);
			box(vc, pose, cx + off.x, cy + off.y, cz + off.z, q, sr, sh / 2f, sr, studCol);
		}
	}
}
