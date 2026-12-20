package amaguri.lego.cell.client;

import amaguri.lego.api.CellRenderData;
import amaguri.lego.cell.CellInit;
import amaguri.lego.core.LegoColor;
import java.util.List;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.blockgetter.v2.FabricBlockGetter;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.model.FabricBlockStateModel;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

/**
 * レゴのマスの描画（チャンクに焼く）。BlockEntity の描画データ（CellRenderData）から、
 * 段ごとの色の箱・別の部品との継ぎ目の溝・上面のポッチを作る。
 */
public final class CellModel implements BlockStateModel, FabricBlockStateModel {
	/** 継ぎ目の溝の幅（片側。隣の部品の分と合わせて 2 倍の線になる）。 */
	private static final float SEAM = 0.022f;
	/** 継ぎ目の暗さ（色に掛ける）。 */
	private static final float SEAM_DARK = 0.55f;
	private static final float STUD_R = 0.3f;
	private static final float STUD_H = 0.17f;
	private static final int STUD_SIDES = 12;
	private static final float SUB = 1f / 3f;

	private static final float[] COS = new float[STUD_SIDES];
	private static final float[] SIN = new float[STUD_SIDES];

	static {
		for (int i = 0; i < STUD_SIDES; i++) {
			double a = Math.PI * 2 * (i + 0.5) / STUD_SIDES;
			COS[i] = (float) Math.cos(a);
			SIN[i] = (float) Math.sin(a);
		}
	}

	private final Material.Baked material;

	public CellModel(Material.Baked material) {
		this.material = material;
	}

	// ---- vanilla の口（使わない。描画は emitQuads で行う） ----
	@Override
	public void collectParts(RandomSource random, List<BlockStateModelPart> parts) {}

	@Override
	public Material.Baked particleMaterial() {
		return material;
	}

	@Override
	public int materialFlags() {
		return 0;
	}

	@Override
	public Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
		return null;
	}

	// ---- 描画 ----

	/** マスの周り 3x3x3 ブロック分の描画データ（中心が自分）。 */
	private static final class Around {
		final CellRenderData[] d = new CellRenderData[27];
		final BlockAndTintGetter level;
		final BlockPos pos;

		Around(BlockAndTintGetter level, BlockPos pos) {
			this.level = level;
			this.pos = pos;
		}

		CellRenderData get(int dx, int dy, int dz) {
			int i = (dx + 1) * 9 + (dy + 1) * 3 + (dz + 1);
			CellRenderData r = d[i];
			if (r == null) {
				r = CellRenderData.EMPTY;
				BlockPos p = pos.offset(dx, dy, dz);
				if (level.getBlockState(p).is(CellInit.LEGO_CELL)) {
					Object o = ((FabricBlockGetter) (Object) level).getBlockEntityRenderData(p);
					if (o instanceof CellRenderData c) r = c;
				}
				d[i] = r;
			}
			return r;
		}

		/** 自分のマスの段 sub から (dx, dsub, dz) ずれた段の部品 id（空なら 0）。 */
		long id(int dx, int sub, int dz) {
			int dy = Math.floorDiv(sub, 3);
			int s = Math.floorMod(sub, 3);
			return get(dx, dy, dz).ids()[s];
		}
	}

	@Override
	public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random,
			Predicate<Direction> cullTest) {
		Object o = ((FabricBlockGetter) (Object) level).getBlockEntityRenderData(pos);
		if (!(o instanceof CellRenderData data)) return;
		Around a = new Around(level, pos);
		a.d[13] = data;
		for (int sub = 0; sub < 3; sub++) {
			long id = data.ids()[sub];
			if (id == 0) continue;
			int ci = data.colors()[sub];
			LegoColor[] all = LegoColor.values();
			int rgb = ci >= 0 && ci < all.length ? all[ci].rgb() : 0xFF00FF;
			emitSub(emitter, a, sub, id, rgb, cullTest);
		}
	}

	private void emitSub(QuadEmitter e, Around a, int sub, long id, int rgb, Predicate<Direction> cullTest) {
		float y0 = sub * SUB;
		float y1 = (sub + 1) * SUB;
		int dark = scale(rgb, SEAM_DARK);
		for (Direction dir : Direction.values()) {
			int nx = dir.getStepX();
			int ny = dir.getStepY();
			int nz = dir.getStepZ();
			// 向こう側の段が埋まっていれば描かない
			if (a.id(nx, sub + ny, nz) != 0) continue;
			boolean onBoundary = dir.getAxis() != Direction.Axis.Y || (dir == Direction.UP ? sub == 2 : sub == 0);
			if (onBoundary && cullTest.test(dir)) continue;
			// 面の 2 つの接線方向（u, v）とその 4 辺の隣が別の部品かどうか
			Direction u;
			Direction v;
			switch (dir.getAxis()) {
				case X -> { u = Direction.SOUTH; v = Direction.UP; }
				case Z -> { u = Direction.EAST; v = Direction.UP; }
				default -> { u = Direction.EAST; v = Direction.SOUTH; }
			}
			boolean uNeg = other(a, sub, id, u.getOpposite());
			boolean uPos = other(a, sub, id, u);
			boolean vNeg = other(a, sub, id, v.getOpposite());
			boolean vPos = other(a, sub, id, v);
			emitFace(e, dir, y0, y1, rgb, dark, uNeg, uPos, vNeg, vPos, onBoundary ? dir : null);
		}
		// ポッチ: 上の段が空いていて、上がふさがっていなければ
		if (a.id(0, sub + 1, 0) == 0 && studRoom(a, sub)) {
			emitStud(e, y1, rgb);
		}
	}

	/** 段 sub の上にポッチを出す余地があるか（最上段なら、上のブロックが固いブロックでないか）。 */
	private static boolean studRoom(Around a, int sub) {
		if (sub < 2) return true;
		BlockPos up = a.pos.above();
		BlockState st = a.level.getBlockState(up);
		if (st.is(CellInit.LEGO_CELL) || st.isAir()) return true;
		return !st.canOcclude();
	}

	/** 面の中で dir 方向の隣の段が、自分と別の部品で埋まっているか。 */
	private static boolean other(Around a, int sub, long id, Direction dir) {
		long n = a.id(dir.getStepX(), sub + dir.getStepY(), dir.getStepZ());
		return n != 0 && n != id;
	}

	/**
	 * 1 つの面を出す。継ぎ目のある辺は細い暗い帯に分けて出す（溝に見える）。
	 * u, v は面の接線方向の 0..1 座標。面の範囲: 横は 0..1、縦（Y を含む面）は y0..y1。
	 */
	private void emitFace(QuadEmitter e, Direction dir, float y0, float y1, int rgb, int dark,
			boolean uNeg, boolean uPos, boolean vNeg, boolean vPos, Direction cull) {
		float u0 = 0, u1 = 1;
		float v0, v1;
		if (dir.getAxis() == Direction.Axis.Y) {
			v0 = 0;
			v1 = 1;
		} else {
			v0 = y0;
			v1 = y1;
		}
		float[] us = cuts(u0, u1, uNeg, uPos);
		float[] vs = cuts(v0, v1, vNeg, vPos);
		int nu = us.length - 1;
		int nv = vs.length - 1;
		for (int i = 0; i < nu; i++) {
			boolean du = (uNeg && i == 0) || (uPos && i == nu - 1);
			for (int j = 0; j < nv; j++) {
				boolean dv = (vNeg && j == 0) || (vPos && j == nv - 1);
				int col = du || dv ? dark : rgb;
				faceQuad(e, dir, y0, y1, us[i], us[i + 1], vs[j], vs[j + 1], col, cull);
			}
		}
	}

	private static float[] cuts(float a, float b, boolean neg, boolean pos) {
		float w = Math.min(SEAM, (b - a) / 3f);
		if (neg && pos) return new float[] {a, a + w, b - w, b};
		if (neg) return new float[] {a, a + w, b};
		if (pos) return new float[] {a, b - w, b};
		return new float[] {a, b};
	}

	/** 面 dir 上の長方形（u, v 範囲）を 1 枚出す。 */
	private void faceQuad(QuadEmitter e, Direction dir, float y0, float y1, float ua, float ub, float va, float vb, int col,
			Direction cull) {
		float[][] p = new float[4][];
		switch (dir) {
			case UP -> {
				// u = x, v = z
				p[0] = new float[] {ua, y1, va};
				p[1] = new float[] {ua, y1, vb};
				p[2] = new float[] {ub, y1, vb};
				p[3] = new float[] {ub, y1, va};
			}
			case DOWN -> {
				p[0] = new float[] {ua, y0, va};
				p[1] = new float[] {ub, y0, va};
				p[2] = new float[] {ub, y0, vb};
				p[3] = new float[] {ua, y0, vb};
			}
			case NORTH -> {
				// z = 0, u = x, v = y
				p[0] = new float[] {ub, vb, 0};
				p[1] = new float[] {ub, va, 0};
				p[2] = new float[] {ua, va, 0};
				p[3] = new float[] {ua, vb, 0};
			}
			case SOUTH -> {
				p[0] = new float[] {ua, vb, 1};
				p[1] = new float[] {ua, va, 1};
				p[2] = new float[] {ub, va, 1};
				p[3] = new float[] {ub, vb, 1};
			}
			case WEST -> {
				// x = 0, u = z, v = y
				p[0] = new float[] {0, vb, ua};
				p[1] = new float[] {0, va, ua};
				p[2] = new float[] {0, va, ub};
				p[3] = new float[] {0, vb, ub};
			}
			default -> {
				// EAST: x = 1
				p[0] = new float[] {1, vb, ub};
				p[1] = new float[] {1, va, ub};
				p[2] = new float[] {1, va, ua};
				p[3] = new float[] {1, vb, ua};
			}
		}
		quad(e, p, col, dir, cull);
	}

	/** ポッチ（多角柱）。上面は少し明るく。 */
	private void emitStud(QuadEmitter e, float yb, int rgb) {
		float yt = yb + STUD_H;
		int top = lighten(rgb, 0.10f);
		for (int i = 0; i < STUD_SIDES; i++) {
			int j = (i + 1) % STUD_SIDES;
			float xa = 0.5f + STUD_R * COS[i];
			float za = 0.5f + STUD_R * SIN[i];
			float xb = 0.5f + STUD_R * COS[j];
			float zb = 0.5f + STUD_R * SIN[j];
			// 側面（外向き: 角度が増える向きに回るので、外から見て反時計回りになるよう並べる）
			float[][] side = {{xa, yt, za}, {xa, yb, za}, {xb, yb, zb}, {xb, yt, zb}};
			quad(e, fixWinding(side, (COS[i] + COS[j]) * 0.5f, 0, (SIN[i] + SIN[j]) * 0.5f), rgb, null, null);
			// 上面は中心から扇形（3 角形を 4 頂点目重ねで出す）
			float[][] cap = {{0.5f, yt, 0.5f}, {xb, yt, zb}, {xa, yt, za}, {xa, yt, za}};
			quad(e, cap, top, Direction.UP, null);
		}
	}

	/** 法線 (nx,ny,nz) の外から見て反時計回りになるよう並びを直す。 */
	private static float[][] fixWinding(float[][] p, float nx, float ny, float nz) {
		float ax = p[1][0] - p[0][0], ay = p[1][1] - p[0][1], az = p[1][2] - p[0][2];
		float bx = p[2][0] - p[1][0], by = p[2][1] - p[1][1], bz = p[2][2] - p[1][2];
		float cx = ay * bz - az * by;
		float cy = az * bx - ax * bz;
		float cz = ax * by - ay * bx;
		if (cx * nx + cy * ny + cz * nz < 0) {
			return new float[][] {p[3], p[2], p[1], p[0]};
		}
		return p;
	}

	private void quad(QuadEmitter e, float[][] p, int rgb, Direction nominal, Direction cull) {
		int argb = 0xFF000000 | rgb;
		for (int i = 0; i < 4; i++) {
			e.pos(i, p[i][0], p[i][1], p[i][2]);
			e.uv(i, 0.5f, 0.5f);
			e.color(i, argb);
		}
		e.materialBake(material, MutableQuadView.BAKE_NORMALIZED);
		e.chunkLayer(ChunkSectionLayer.SOLID);
		if (nominal != null) e.nominalFace(nominal);
		e.cullFace(cull);
		e.emit();
	}

	static int scale(int rgb, float f) {
		int r = Math.round(((rgb >> 16) & 0xFF) * f);
		int g = Math.round(((rgb >> 8) & 0xFF) * f);
		int b = Math.round((rgb & 0xFF) * f);
		return (r << 16) | (g << 8) | b;
	}

	static int lighten(int rgb, float t) {
		int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
		r = Math.round(r + (255 - r) * t);
		g = Math.round(g + (255 - g) * t);
		b = Math.round(b + (255 - b) * t);
		return (r << 16) | (g << 8) | b;
	}
}
