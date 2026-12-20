package amaguri.lego.world.client;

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
	 * レゴ部品の形（本体＋上のポッチ）。中心 (cx,cy,cz) は本体の中心。sx,sz はポッチ数、h はプレート単位の高さ。
	 * scale を掛けた大きさで描く（1 = 実寸）。
	 */
	public static void piece(VertexConsumer vc, PoseStack.Pose pose, float cx, float cy, float cz, Quaternionf q,
			int sx, int h, int sz, float scale, int argb) {
		float hx = sx * scale / 2f, hy = h / 3f * scale / 2f, hz = sz * scale / 2f;
		box(vc, pose, cx, cy, cz, q, hx, hy, hz, argb);
		float sh = 0.177f * scale, sr = 0.3f * scale;
		// ポッチは少し明るく
		int a = argb & 0xFF000000;
		int r = Math.min(255, ((argb >> 16) & 0xFF) + 12), g = Math.min(255, ((argb >> 8) & 0xFF) + 12), b = Math.min(255, (argb & 0xFF) + 12);
		int studCol = a | (r << 16) | (g << 8) | b;
		Vector3f off = new Vector3f();
		for (int i = 0; i < sx; i++) {
			for (int j = 0; j < sz; j++) {
				off.set(-hx + (i + 0.5f) * scale, hy + sh / 2f, -hz + (j + 0.5f) * scale);
				if (q != null) q.transform(off);
				box(vc, pose, cx + off.x, cy + off.y, cz + off.z, q, sr, sh / 2f, sr, studCol);
			}
		}
	}
}
