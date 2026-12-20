package amaguri.lego.guide.client;

import amaguri.lego.core.Piece;
import amaguri.lego.guide.GuideNet;
import amaguri.lego.guide.SiteGeom;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * ガイドの半透明表示（ワールド内）。
 * 次の部品と同じ段の未完了の部品をその色で半透明＋輪郭、次の 1 個は明るく点滅、上の段は薄く 1 段だけ。
 * 設計図に無い部品は赤い輪郭。表示は自分から 48 ブロック以内。/lego site の候補は整地の範囲を枠で出す。
 */
final class GuideRenderer {
	private GuideRenderer() {}

	/** 表示する距離。遠いほど少し濃く・線を太くして、引きの絵でも次の段が分かるように。 */
	static final double RANGE = 96;
	/** 面 1 枚の不透明度（箱は表と裏の面が重なって見えるので、見た目はおよそ 0.35）。 */
	private static final float FILL_A = 0.2f;
	private static final float UPPER_A = 0.07f;
	private static final float EDGE = 0.03f;

	/** カメラ基準の頂点を出す小道具。 */
	private static final class Out {
		final PoseStack.Pose pose;
		final VertexConsumer vc;
		final double cx, cy, cz;
		/** 輪郭の太さの倍率。 */
		float thick = 1;

		Out(PoseStack.Pose pose, VertexConsumer vc, double cx, double cy, double cz) {
			this.pose = pose;
			this.vc = vc;
			this.cx = cx;
			this.cy = cy;
			this.cz = cz;
		}

		void v(double x, double y, double z, int argb) {
			vc.addVertex(pose, (float) (x - cx), (float) (y - cy), (float) (z - cz)).setColor(argb);
		}

		/** 四角形（表裏両方）。 */
		void quad(double[] a, double[] b, double[] c, double[] d, int argb) {
			v(a[0], a[1], a[2], argb); v(b[0], b[1], b[2], argb); v(c[0], c[1], c[2], argb); v(d[0], d[1], d[2], argb);
			v(d[0], d[1], d[2], argb); v(c[0], c[1], c[2], argb); v(b[0], b[1], b[2], argb); v(a[0], a[1], a[2], argb);
		}

		void box(double x0, double y0, double z0, double x1, double y1, double z1, int argb) {
			double[] p000 = {x0, y0, z0}, p100 = {x1, y0, z0}, p110 = {x1, y1, z0}, p010 = {x0, y1, z0};
			double[] p001 = {x0, y0, z1}, p101 = {x1, y0, z1}, p111 = {x1, y1, z1}, p011 = {x0, y1, z1};
			quad(p000, p100, p110, p010, argb); // z0
			quad(p101, p001, p011, p111, argb); // z1
			quad(p001, p000, p010, p011, argb); // x0
			quad(p100, p101, p111, p110, argb); // x1
			quad(p010, p110, p111, p011, argb); // 上
			quad(p001, p101, p100, p000, argb); // 下
		}

		/** 箱の 12 本の辺を細い棒で。 */
		void edges(double x0, double y0, double z0, double x1, double y1, double z1, float t, int argb) {
			double[] xs = {x0, x1}, ys = {y0, y1}, zs = {z0, z1};
			for (double y : ys) for (double z : zs) box(x0 - t, y - t, z - t, x1 + t, y + t, z + t, argb);
			for (double x : xs) for (double z : zs) box(x - t, y0 + t, z - t, x + t, y1 - t, z + t, argb);
			for (double x : xs) for (double y : ys) box(x - t, y - t, z0 + t, x + t, y + t, z1 - t, argb);
		}

		/** 細い線（a→b）。向きによらず見えるよう、直交する 2 枚の細い四角形。 */
		void line(double[] a, double[] b, double t, int argb) {
			double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
			double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (len < 1e-9) return;
			dx /= len; dy /= len; dz /= len;
			// p1 = d × 上（d が縦なら X 軸）
			double px = -dz, py = 0, pz = dx;
			double pl = Math.sqrt(px * px + pz * pz);
			if (pl < 1e-6) { px = 1; py = 0; pz = 0; pl = 1; }
			px /= pl; pz /= pl;
			double qx = dy * pz - dz * py, qy = dz * px - dx * pz, qz = dx * py - dy * px;
			for (int k = 0; k < 2; k++) {
				double ox = (k == 0 ? px : qx) * t, oy = (k == 0 ? py : qy) * t, oz = (k == 0 ? pz : qz) * t;
				quad(new double[] {a[0] - ox, a[1] - oy, a[2] - oz}, new double[] {b[0] - ox, b[1] - oy, b[2] - oz},
						new double[] {b[0] + ox, b[1] + oy, b[2] + oz}, new double[] {a[0] + ox, a[1] + oy, a[2] + oz}, argb);
			}
		}

		/** 地面に沿った縦の帯（a→b、それぞれの高さから h 上まで）。 */
		void ribbon(double ax, double ay, double az, double bx, double by, double bz, double h, int argb) {
			quad(new double[] {ax, ay, az}, new double[] {bx, by, bz}, new double[] {bx, by + h, bz}, new double[] {ax, ay + h, az}, argb);
		}
	}

	static int argb(int rgb, float a) {
		return (Math.round(Math.max(0, Math.min(1, a)) * 255) << 24) | (rgb & 0xFFFFFF);
	}

	static int lighten(int rgb, float t) {
		int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
		r = Math.round(r + (255 - r) * t);
		g = Math.round(g + (255 - g) * t);
		b = Math.round(b + (255 - b) * t);
		return (r << 16) | (g << 8) | b;
	}

	static void render(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return;
		CameraRenderState cam = ctx.levelState().cameraRenderState;
		if (cam == null || cam.pos == null) return;
		String dim = mc.level.dimension().identifier().toString();
		double cx = cam.pos.x, cy = cam.pos.y, cz = cam.pos.z;

		boolean site = ClientGuide.has() && dim.equals(ClientGuide.dim) && ClientGuide.phase == 1;
		GuideNet.CandidatePayload cand = ClientGuide.candidate;
		boolean showCand = cand != null && cand.show() && dim.equals(cand.dim());
		if (!site && !showCand) return;

		List<Piece> layer = List.of(), upper = List.of(), foreign = List.of();
		Piece next = null;
		if (site) {
			ClientGuide.refresh();
			double px = mc.player.getX(), py = mc.player.getEyeY(), pz = mc.player.getZ();
			layer = near(ClientGuide.layer, px, py, pz);
			upper = near(ClientGuide.upper, px, py, pz);
			foreign = near(ClientGuide.foreign, px, py, pz);
			next = ClientGuide.nextPiece();
		}
		float[][] candLines = showCand ? candidateLines(mc, cand) : null;
		final List<Piece> fl = layer, fu = upper, ff = foreign;
		final Piece fn = next;
		double time = (System.currentTimeMillis() % 100000L) / 1000.0;
		float pulse = (float) (0.5 + 0.5 * Math.sin(time * Math.PI * 2 / 1.1));

		PoseStack ps = ctx.poseStack();
		ps.pushPose();
		ctx.submitNodeCollector().submitCustomGeometry(ps, RenderTypes.debugFilledBox(), (pose, vc) -> {
			Out o = new Out(pose, vc, cx, cy, cz);
			if (candLines != null) drawCandidate(o, candLines);
			for (Piece p : fu) drawPiece(o, p, argb(p.color().rgb(), UPPER_A * boost(p, cx, cy, cz)), 0, false);
			for (Piece p : fl) {
				if (fn != null && p.id() == fn.id()) continue;
				float b = boost(p, cx, cy, cz);
				o.thick = b;
				drawPiece(o, p, argb(p.color().rgb(), FILL_A * b), argb(lighten(p.color().rgb(), 0.45f), 0.9f), true);
				o.thick = 1;
			}
			if (fn != null) {
				int rgb = lighten(fn.color().rgb(), 0.2f + 0.3f * pulse);
				drawPiece(o, fn, argb(rgb, 0.16f + 0.14f * pulse), argb(0xFFFFFF, 0.55f + 0.45f * pulse), true);
				// 目印: 少し大きい白い枠と、上に立つ光の柱
				double e = 0.06;
				o.edges(fn.x() - e, fn.y3() / 3.0 - e, fn.z() - e, fn.x() + fn.sx() + e, fn.topY3() / 3.0 + e, fn.z() + fn.sz() + e,
						EDGE * 0.6f, argb(0xFFFFFF, 0.25f + 0.5f * pulse));
				double mx = fn.x() + fn.sx() / 2.0, mz = fn.z() + fn.sz() / 2.0, top = fn.topY3() / 3.0;
				double w = 0.07, lift = 0.25 + 0.2 * pulse;
				o.box(mx - w, top + lift, mz - w, mx + w, top + lift + 1.4, mz + w, argb(0xFFFFFF, 0.35f + 0.4f * pulse));
			}
			for (Piece p : ff) drawPiece(o, p, argb(0xFF2020, 0.12f), argb(0xFF3030, 0.95f), true);
		});
		ps.popPose();
	}

	/** 遠さに応じた濃さの倍率（20 ブロックまで 1、80 ブロックで 2.2）。 */
	private static float boost(Piece p, double cx, double cy, double cz) {
		double dx = p.x() + p.sx() / 2.0 - cx, dy = (p.y3() + p.h() / 2.0) / 3.0 - cy, dz = p.z() + p.sz() / 2.0 - cz;
		double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
		return (float) (1 + 1.2 * Math.max(0, Math.min(1, (d - 20) / 60)));
	}

	private static List<Piece> near(List<Piece> src, double px, double py, double pz) {
		List<Piece> out = new ArrayList<>();
		double r2 = RANGE * RANGE;
		for (Piece p : src) {
			double dx = p.x() + p.sx() / 2.0 - px, dy = (p.y3() + p.h() / 2.0) / 3.0 - py, dz = p.z() + p.sz() / 2.0 - pz;
			if (dx * dx + dy * dy + dz * dz <= r2) out.add(p);
		}
		return out;
	}

	private static void drawPiece(Out o, Piece p, int fill, int edge, boolean outline) {
		String id = p.type().id();
		if (id.startsWith("slope_")) {
			drawSlope(o, p, id.startsWith("slope_inv_"), fill, edge, outline);
			return;
		}
		double e = 0.004;
		double x0 = p.x() + e, y0 = p.y3() / 3.0 + e, z0 = p.z() + e;
		double x1 = p.x() + p.sx() - e, y1 = p.topY3() / 3.0 - e, z1 = p.z() + p.sz() - e;
		o.box(x0, y0, z0, x1, y1, z1, fill);
		if (outline) o.edges(x0, y0, z0, x1, y1, z1, EDGE * 0.5f * o.thick, edge);
	}

	/**
	 * スロープ（向きが分かる斜めの形）。部品の中の座標 (u, v, 高さ) の断面（v-高さ）を u 方向に押し出す。
	 * スロープ: v=0 の列の上が斜め（−v 側へ下る、下にプレート 1 枚分）。逆スロープ: v=0 の列の下が斜め。
	 */
	private static void drawSlope(Out o, Piece p, boolean inverted, int fill, int edge, boolean outline) {
		int a = p.type().w(), b = p.type().d();
		double h = p.h() / 3.0, t = 1 / 3.0, e = 0.004;
		double[][] prof = inverted
				? new double[][] {{1, 0}, {b, 0}, {b, h}, {0, h}, {0, h - t}}
				: new double[][] {{0, 0}, {b, 0}, {b, h}, {1, h}, {0, t}};
		int n = prof.length;
		double[][] p0 = new double[n][], p1 = new double[n][];
		for (int i = 0; i < n; i++) {
			p0[i] = local(p, a, b, e, prof[i][0], prof[i][1]);
			p1[i] = local(p, a, b, a - e, prof[i][0], prof[i][1]);
		}
		// 両端の断面（凸なので扇形に三角形へ）
		for (int i = 1; i + 1 < n; i++) {
			o.quad(p0[0], p0[i], p0[i + 1], p0[i + 1], fill);
			o.quad(p1[0], p1[i], p1[i + 1], p1[i + 1], fill);
		}
		// 押し出した面
		for (int i = 0; i < n; i++) {
			int j = (i + 1) % n;
			o.quad(p0[i], p0[j], p1[j], p1[i], fill);
		}
		if (outline) {
			double lt = EDGE * 0.5 * o.thick;
			for (int i = 0; i < n; i++) {
				int j = (i + 1) % n;
				o.line(p0[i], p0[j], lt, edge);
				o.line(p1[i], p1[j], lt, edge);
				o.line(p0[i], p1[i], lt, edge);
			}
		}
	}

	/** 部品の中の座標 (u, v, 高さ) → 世界（CONTRACT §2 の rot の式を連続座標にしたもの）。 */
	private static double[] local(Piece p, int a, int b, double u, double v, double y) {
		double e = 0.004;
		v = Math.max(e, Math.min(b - e, v));
		y = Math.max(e, Math.min(p.h() / 3.0 - e, y));
		double x, z;
		switch (Math.floorMod(p.rot(), 4)) {
			case 1 -> { x = b - v; z = u; }
			case 2 -> { x = a - u; z = b - v; }
			case 3 -> { x = v; z = a - u; }
			default -> { x = u; z = v; }
		}
		return new double[] {p.x() + x, p.y3() / 3.0 + y, p.z() + z};
	}

	// ---- 候補の枠 ----

	/** 枠の線（x, y, z の点列）: 0 足あと、1 床、2 帯の外側。 */
	private static float[][] candidateLines(Minecraft mc, GuideNet.CandidatePayload c) {
		int m = SiteGeom.FLOOR_MARGIN, b = SiteGeom.BAND;
		return new float[][] {
			rect(mc, c.minX(), c.minZ(), c.minX() + c.fx(), c.minZ() + c.fz(), 0),
			rect(mc, c.minX() - m, c.minZ() - m, c.minX() + c.fx() + m, c.minZ() + c.fz() + m, 0),
			rect(mc, c.minX() - m, c.minZ() - m, c.minX() + c.fx() + m, c.minZ() + c.fz() + m, b + 0.5),
		};
	}

	/** 角を半径 r で丸めた長方形の周の点列（ブロックの境界の座標）。高さは地表。 */
	private static float[] rect(Minecraft mc, double x0, double z0, double x1, double z1, double r) {
		List<double[]> pts = new ArrayList<>();
		// 4 辺 + 角の弧
		double[][] corners = {{x1, z0, -Math.PI / 2}, {x1, z1, 0}, {x0, z1, Math.PI / 2}, {x0, z0, Math.PI}};
		for (int k = 0; k < 4; k++) {
			double ccx = corners[k][0], ccz = corners[k][1], a0 = corners[k][2];
			if (r > 0) {
				for (int s = 0; s <= 6; s++) {
					double a = a0 + Math.PI / 2 * s / 6.0;
					pts.add(new double[] {ccx + Math.cos(a) * r, ccz + Math.sin(a) * r});
				}
			} else {
				pts.add(new double[] {ccx, ccz});
			}
		}
		pts.add(pts.get(0));
		// 1 ブロックごとに分けて地表の高さを付ける
		List<Float> out = new ArrayList<>();
		for (int i = 0; i + 1 < pts.size(); i++) {
			double[] a = pts.get(i), bb = pts.get(i + 1);
			double len = Math.hypot(bb[0] - a[0], bb[1] - a[1]);
			int n = Math.max(1, (int) Math.ceil(len));
			for (int s = 0; s < n; s++) {
				double t = s / (double) n;
				double x = a[0] + (bb[0] - a[0]) * t, z = a[1] + (bb[1] - a[1]) * t;
				out.add((float) x);
				out.add((float) surface(mc, x, z));
				out.add((float) z);
			}
		}
		out.add(out.get(0));
		out.add(out.get(1));
		out.add(out.get(2));
		float[] f = new float[out.size()];
		for (int i = 0; i < f.length; i++) f[i] = out.get(i);
		return f;
	}

	private static double surface(Minecraft mc, double x, double z) {
		int bx = (int) Math.floor(x - 0.001), bz = (int) Math.floor(z - 0.001);
		return mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz) + 0.02;
	}

	private static void drawCandidate(Out o, float[][] lines) {
		int[] lineColor = {argb(0xFFD84A, 0.95f), argb(0xFFFFFF, 0.9f), argb(0xFFB060, 0.7f)};
		int[] curtain = {argb(0xFFD84A, 0.22f), argb(0xFFFFFF, 0.14f), argb(0xFFB060, 0.07f)};
		double[] hs = {3.0, 1.5, 1.0};
		for (int k = 0; k < lines.length; k++) {
			float[] f = lines[k];
			for (int i = 0; i + 5 < f.length; i += 3) {
				o.ribbon(f[i], f[i + 1], f[i + 2], f[i + 3], f[i + 4], f[i + 5], hs[k], curtain[k]);
				o.ribbon(f[i], f[i + 1], f[i + 2], f[i + 3], f[i + 4], f[i + 5], 0.12, lineColor[k]);
				o.ribbon(f[i], f[i + 1] + hs[k] - 0.08, f[i + 2], f[i + 3], f[i + 4] + hs[k] - 0.08, f[i + 5], 0.08, lineColor[k]);
			}
		}
	}
}
