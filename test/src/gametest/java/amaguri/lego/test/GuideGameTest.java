package amaguri.lego.test;

import amaguri.lego.api.LegoApi;
import amaguri.lego.core.Blueprint;
import amaguri.lego.core.LegoColor;
import amaguri.lego.core.Piece;
import amaguri.lego.core.PieceType;
import amaguri.lego.core.Structure;
import amaguri.lego.guide.Blueprints;
import amaguri.lego.guide.Site;
import amaguri.lego.guide.SiteGeom;
import amaguri.lego.guide.Sites;
import amaguri.lego.guide.TerrainJob;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** guide の gametest: 回転・整地・進み具合。WORLD が無いブランチでは仮の WORLD（FakeWorld）を入れる。 */
public class GuideGameTest {

	// ---------------- 仮の WORLD ----------------

	/** 仮の LegoApi.WORLD。部品は Structure に持ち、見た目はコンクリートなどで代用する。基礎板は緑のコンクリート。 */
	public static final class FakeWorld implements LegoApi.World {
		private final Map<ServerLevel, Structure> structs = new HashMap<>();
		private long nextId = 1;
		public static final BlockState BASEPLATE = Blocks.CONCRETE.asList().get(13).defaultBlockState();

		/** WORLD が無いときだけ入れる。 */
		public static void install() {
			if (LegoApi.WORLD == null) LegoApi.WORLD = new FakeWorld();
		}

		@Override
		public synchronized Structure structure(ServerLevel level) {
			return structs.computeIfAbsent(level, l -> new Structure());
		}

		@Override
		public synchronized Piece pieceAt(ServerLevel level, int x, int y3, int z) {
			return structure(level).occupied(x, y3, z);
		}

		@Override
		public Piece place(ServerLevel level, ServerPlayer by, PieceType type, LegoColor color, int x, int y3, int z, int rot) {
			Piece p;
			synchronized (this) {
				p = new Piece(nextId++, type, color, x, y3, z, rot);
				if (!structure(level).add(p)) return null;
			}
			BlockState s = look(color);
			for (int bx = p.x(); bx < p.x() + p.sx(); bx++) {
				for (int bz = p.z(); bz < p.z() + p.sz(); bz++) {
					for (int yy = Math.floorDiv(p.y3(), 3); yy <= Math.floorDiv(p.topY3() - 1, 3); yy++) {
						level.setBlock(new BlockPos(bx, yy, bz), s, Block.UPDATE_CLIENTS);
					}
				}
			}
			LegoApi.GUIDE.onChanged(level, List.of(p), List.of());
			return p;
		}

		@Override
		public void remove(ServerLevel level, Piece piece) {
			synchronized (this) {
				if (!structure(level).remove(piece)) return;
			}
			LegoApi.GUIDE.onChanged(level, List.of(), List.of(piece));
		}

		@Override
		public synchronized List<Piece> piecesIn(ServerLevel level, int x0, int y30, int z0, int x1, int y31, int z1) {
			return structure(level).inBox(x0, y30, z0, x1, y31, z1);
		}

		@Override
		public void placeBaseplate(ServerLevel level, BlockPos pos) {
			level.setBlock(pos, BASEPLATE, Block.UPDATE_CLIENTS);
		}

		@Override
		public boolean isBaseplate(ServerLevel level, BlockPos pos) {
			return level.getBlockState(pos) == BASEPLATE;
		}

		static BlockState look(LegoColor c) {
			int dye = switch (c) {
				case WHITE, TAN -> 0;
				case ORANGE -> 1;
				case LIGHT_BLUE -> 3;
				case YELLOW -> 4;
				case SAND_GREEN -> 5;
				case DARK_GRAY -> 7;
				case LIGHT_GRAY -> 8;
				case WATER -> 9;
				case BLUE -> 11;
				case BROWN, DARK_BROWN -> 12;
				case GREEN, DARK_GREEN -> 13;
				case RED, DARK_RED -> 14;
				case BLACK -> 15;
				case GOLD -> -1;
			};
			if (c == LegoColor.TAN) return Blocks.SANDSTONE.defaultBlockState();
			if (dye < 0) return Blocks.GOLD_BLOCK.defaultBlockState();
			return Blocks.CONCRETE.asList().get(dye).defaultBlockState();
		}
	}

	// ---------------- 小さな設計図 ----------------

	/** いろいろな部品（細長い部品の rot=0/1、正方形、プレート）を含む 10x7 の設計図。 */
	static Blueprint sample() {
		List<Piece> ps = new ArrayList<>();
		int id = 0;
		ps.add(new Piece(id++, PieceType.byId("brick_1x4"), LegoColor.RED, 0, 0, 0, 0));    // Z 方向に 4
		ps.add(new Piece(id++, PieceType.byId("brick_1x4"), LegoColor.BLUE, 1, 0, 0, 1));   // X 方向に 4
		ps.add(new Piece(id++, PieceType.byId("brick_2x3"), LegoColor.GOLD, 6, 0, 2, 0));
		ps.add(new Piece(id++, PieceType.byId("brick_2x2"), LegoColor.TAN, 6, 0, 5, 0));
		ps.add(new Piece(id++, PieceType.byId("plate_2x6"), LegoColor.BROWN, 2, 3, 0, 1));  // X 方向に 6
		ps.add(new Piece(id++, PieceType.byId("plate_1x6"), LegoColor.WHITE, 9, 0, 0, 0));
		ps.add(new Piece(id++, PieceType.byId("brick_1x1"), LegoColor.GREEN, 3, 3, 6, 0));
		return new Blueprint("guide_test", "テスト", 10, 6, 7, ps);
	}

	private static Set<Long> cells(List<Piece> ps, SiteGeom g) {
		Set<Long> s = new HashSet<>();
		for (Piece p : ps) {
			for (int x = p.x(); x < p.x() + p.sx(); x++)
				for (int z = p.z(); z < p.z() + p.sz(); z++)
					for (int y = p.y3(); y < p.topY3(); y++) s.add(pack(p.id(), x - g.minX(), y, z - g.minZ()));
		}
		return s;
	}

	private static long pack(long id, int x, int y, int z) {
		return (id << 40) | ((long) (x & 0xFFF) << 28) | ((long) (y & 0xFFF) << 12) | (z & 0xFFF);
	}

	// ---------------- 回転 ----------------

	/** 4 向きで同じ部品集合（重ならない・足あとの中・90° 回すと次の向きと一致・4 回で元に戻る）。 */
	@GameTest
	public void rotationFourWays(GameTestHelper helper) {
		List<Blueprint> bps = new ArrayList<>();
		bps.add(sample());
		for (String id : new String[] {"kinkakuji", "eiffel"}) {
			Blueprint b = Blueprints.get(id);
			if (b != null) bps.add(b);
		}
		for (Blueprint bp : bps) {
			List<Set<Long>> sets = new ArrayList<>();
			for (int f = 0; f < 4; f++) {
				SiteGeom g = SiteGeom.of(bp, f, 1000, 70, -500);
				List<Piece> w = g.toWorld(bp.pieces());
				Structure st = new Structure();
				for (Piece p : w) {
					helper.assertTrue(st.add(p), bp.id() + " 向き " + f + ": 部品が重なった #" + p.id());
					helper.assertTrue(p.x() >= g.minX() && p.x() + p.sx() - 1 <= g.maxX() && p.z() >= g.minZ() && p.z() + p.sz() - 1 <= g.maxZ(),
							bp.id() + " 向き " + f + ": 足あとの外 #" + p.id());
					Piece o = bp.pieces().get((int) p.id());
					helper.assertTrue(p.type() == o.type() && p.color() == o.color() && p.y3() == o.y3() + g.oy3(),
							bp.id() + " 向き " + f + ": 種類・色・高さが変わった #" + p.id());
				}
				sets.add(cells(w, g));
			}
			for (int f = 0; f < 4; f++) {
				// 向き f のマスを 90° 回す: (x, z) → (FZ-1-z, x)
				SiteGeom g = SiteGeom.of(bp, f, 1000, 70, -500);
				Set<Long> rot = new HashSet<>();
				for (long c : sets.get(f)) {
					long id = c >>> 40;
					int x = (int) ((c >>> 28) & 0xFFF), y = (int) ((c >>> 12) & 0xFFFF & 0xFFF), z = (int) (c & 0xFFF);
					rot.add(pack(id, g.fz() - 1 - z, y, x));
				}
				helper.assertTrue(rot.equals(sets.get((f + 1) % 4)), bp.id() + ": 向き " + f + " を 90° 回したものが向き " + (f + 1) % 4 + " と違う");
			}
		}
		// 具体例: 1x4 の rot=0 は Z 方向に伸びる → 向き 1 では X 方向（rot=1）
		Blueprint bp = sample();
		Piece p = SiteGeom.of(bp, 1, 0, 0, 0).toWorld(bp.pieces().get(0));
		helper.assertTrue(p.rot() == 1 && p.sx() == 4 && p.sz() == 1 && p.x() == 7 - 0 - 4 && p.z() == 0,
				"1x4 の向き 1 が違う: " + p);
		helper.succeed();
	}

	// ---------------- 整地 ----------------

	private static final int TX = 4000, TZ = 4000, BASE = 100;

	/** 元の地形: 東へ上る坂＋北東の台地（6 高い）。 */
	private static int origHeight(int x, int z) {
		int dx = x - TX, dz = z - TZ;
		int h = BASE + Math.floorDiv(dx, 5);
		if (dx > 13 && dz < -3) h += 6;
		return h;
	}

	@GameTest(maxTicks = 400)
	public void flattenIsNatural(GameTestHelper helper) {
		FakeWorld.install();
		if (!(LegoApi.WORLD instanceof FakeWorld)) {
			// 本物の world が入った統合ビルドでは、遠くの未読み込みチャンクに置けないので省く（統合の流れは IntegrationGameTest で見る）
			helper.succeed();
			return;
		}
		ServerLevel level = helper.getLevel();
		Blueprint bp = sample();
		// 足あと (TX..TX+9, TZ..TZ+6)、床は ±2、帯は さらに 6
		SiteGeom g0 = SiteGeom.of(bp, 0, TX, 0, TZ);
		int ax0 = g0.floorMinX() - 12, ax1 = g0.floorMaxX() + 12, az0 = g0.floorMinZ() - 12, az1 = g0.floorMaxZ() + 12;
		BlockState grass = Blocks.GRASS_BLOCK.defaultBlockState(), dirt = Blocks.DIRT.defaultBlockState(), stone = Blocks.STONE.defaultBlockState();
		BlockState air = Blocks.AIR.defaultBlockState();
		for (int x = ax0; x <= ax1; x++) {
			for (int z = az0; z <= az1; z++) {
				int h = origHeight(x, z);
				for (int y = BASE - 12; y <= BASE + 40; y++) {
					BlockState s = y > h ? air : y == h ? grass : y >= h - 3 ? dirt : stone;
					level.setBlock(new BlockPos(x, y, z), s, Block.UPDATE_CLIENTS);
				}
				if ((x * 7 + z * 13) % 5 == 0) level.setBlock(new BlockPos(x, h + 1, z), Blocks.POPPY.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
		// 床の中の小さな池
		for (int x = TX + 2; x <= TX + 3; x++) for (int z = TZ + 2; z <= TZ + 3; z++) {
			int h = origHeight(x, z);
			level.setBlock(new BlockPos(x, h, z), Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		// 木: 根元は帯の外寄り（床から 5）、葉は範囲の外へはみ出す
		int treeX = g0.floorMinX() - 5, treeZ = TZ + 3;
		int th = origHeight(treeX, treeZ);
		List<BlockPos> tree = new ArrayList<>();
		for (int y = 1; y <= 5; y++) tree.add(new BlockPos(treeX, th + y, treeZ));
		for (BlockPos p : tree) level.setBlock(p, Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_CLIENTS);
		for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = 3; dy <= 6; dy++) {
			BlockPos p = new BlockPos(treeX + dx, th + dy, treeZ + dz);
			if (dx == 0 && dz == 0 && dy <= 5) continue;
			if (Math.abs(dx) + Math.abs(dz) > 3) continue;
			level.setBlock(p, Blocks.OAK_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, false), Block.UPDATE_CLIENTS);
			tree.add(p);
		}
		// 範囲外（床から 8 以上）の様子を覚える
		Map<BlockPos, BlockState> outside = new HashMap<>();
		for (int x = ax0; x <= ax1; x++) for (int z = az0; z <= az1; z++) {
			if (g0.distFromFloor(x, z) < SiteGeom.BAND + 1.5) continue;
			int h = origHeight(x, z);
			for (int y = h - 4; y <= h + 8; y++) {
				BlockPos p = new BlockPos(x, y, z);
				boolean treePart = false;
				for (BlockPos t : tree) if (t.equals(p)) treePart = true;
				if (!treePart) outside.put(p, level.getBlockState(p));
			}
		}

		int y0 = TerrainJob.estimateY0(level, g0);
		SiteGeom g = g0.withY0(y0);
		TerrainJob job = new TerrainJob(level, g, false);
		job.runAll();

		// 床: y0 で平ら（足あとは基礎板、外周は草）、下 3 段は土、水が残らない
		for (int x = g.floorMinX(); x <= g.floorMaxX(); x++) {
			for (int z = g.floorMinZ(); z <= g.floorMaxZ(); z++) {
				BlockState top = level.getBlockState(new BlockPos(x, y0, z));
				BlockState above = level.getBlockState(new BlockPos(x, y0 + 1, z));
				helper.assertTrue(above.isAir(), "床の上が空いていない: " + x + "," + z + " " + above);
				if (g.inFootprint(x, z)) {
					helper.assertTrue(LegoApi.WORLD.isBaseplate(level, new BlockPos(x, y0, z)), "基礎板が無い: " + x + "," + z);
				} else {
					helper.assertTrue(top.is(Blocks.GRASS_BLOCK), "床の上が草でない: " + x + "," + z + " " + top);
				}
				for (int k = 1; k <= 3; k++) {
					BlockState s = level.getBlockState(new BlockPos(x, y0 - k, z));
					helper.assertTrue(s.is(Blocks.DIRT), "床の下が土でない: " + x + "," + (y0 - k) + "," + z + " " + s);
				}
				for (int y = y0 - 6; y <= y0; y++) {
					helper.assertTrue(level.getBlockState(new BlockPos(x, y, z)).getFluidState().isEmpty(), "床に水が残った: " + x + "," + y + "," + z);
				}
			}
		}
		// 帯: 計画どおりの高さ・素材、外へ向かって元の地形へ単調に（±1 の手ならしまで）つながる、段差が 2 を超えない
		for (int x = g.floorMinX() - SiteGeom.BAND; x <= g.floorMaxX() + SiteGeom.BAND; x++) {
			for (int z = g.floorMinZ() - SiteGeom.BAND; z <= g.floorMaxZ() + SiteGeom.BAND; z++) {
				int ph = job.plannedHeight(x, z);
				if (ph == Integer.MIN_VALUE || g.inFloor(x, z)) continue;
				int h = surface(level, x, z);
				helper.assertTrue(h == ph, "帯の高さが計画と違う: " + x + "," + z + " " + h + " != " + ph);
				helper.assertTrue(level.getBlockState(new BlockPos(x, h, z)).is(Blocks.GRASS_BLOCK), "帯の上が草でない: " + x + "," + z);
				int orig = origHeight(x, z);
				int lo = Math.min(orig, y0) - 1, hi = Math.max(orig, y0) + 1;
				helper.assertTrue(h >= lo && h <= hi, "帯の高さが床と元の間に無い: " + x + "," + z + " " + h);
			}
		}
		// 床の辺から外へまっすぐ: 単調（許し 1）
		for (int z = g.floorMinZ(); z <= g.floorMaxZ(); z++) {
			checkMonotone(helper, level, g, y0, g.floorMaxX(), z, 1, 0);
			checkMonotone(helper, level, g, y0, g.floorMinX(), z, -1, 0);
		}
		for (int x = g.floorMinX(); x <= g.floorMaxX(); x++) {
			checkMonotone(helper, level, g, y0, x, g.floorMinZ(), 0, -1);
			checkMonotone(helper, level, g, y0, x, g.floorMaxZ(), 0, 1);
		}
		// 隣どうしの段差（範囲＋1 マス外まで）が 2 以下（四角い崖が無い）
		for (int x = g.floorMinX() - SiteGeom.BAND; x < g.floorMaxX() + SiteGeom.BAND; x++) {
			for (int z = g.floorMinZ() - SiteGeom.BAND; z <= g.floorMaxZ() + SiteGeom.BAND; z++) {
				if (!g.inRegion(x, z) && !g.inRegion(x + 1, z)) continue;
				int a = surface(level, x, z), b = surface(level, x + 1, z);
				int lim = Math.max(2, Math.abs(origHeight(x, z) - origHeight(x + 1, z)) + 1);
				helper.assertTrue(Math.abs(a - b) <= lim, "段差が大きい: " + x + "," + z + " " + a + " / " + b);
			}
		}
		// 木は丸ごと消える（範囲の外にはみ出た葉も）。草花も残らない
		for (BlockPos p : tree) {
			BlockState s = level.getBlockState(p);
			helper.assertFalse(s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES), "木が残った: " + p + " " + s);
		}
		for (int x = g.floorMinX() - SiteGeom.BAND; x <= g.floorMaxX() + SiteGeom.BAND; x++) {
			for (int z = g.floorMinZ() - SiteGeom.BAND; z <= g.floorMaxZ() + SiteGeom.BAND; z++) {
				if (!g.inRegion(x, z)) continue;
				int h = surface(level, x, z);
				BlockState s = level.getBlockState(new BlockPos(x, h + 1, z));
				helper.assertTrue(s.isAir(), "範囲に草花が残った: " + x + "," + z + " " + s);
			}
		}
		// 範囲外は変わらない
		for (Map.Entry<BlockPos, BlockState> e : outside.entrySet()) {
			helper.assertTrue(level.getBlockState(e.getKey()) == e.getValue(), "範囲外が変わった: " + e.getKey());
		}
		System.out.printf("[guide-test] 整地: 書き換え %d、%d tick、最大 %.2f ms/tick%n", job.writes(), job.ticks(), job.maxMsPerTick());
		helper.assertTrue(job.ticks() > 1, "整地が 1 tick で全部終わった（分けていない）");
		helper.assertTrue(job.maxMsPerTick() < 60, "1 tick が重い: " + job.maxMsPerTick() + " ms");
		helper.succeed();
	}

	private static int surface(ServerLevel level, int x, int z) {
		for (int y = BASE + 40; y > BASE - 12; y--) {
			BlockState s = level.getBlockState(new BlockPos(x, y, z));
			if (!s.isAir() && s.getFluidState().isEmpty() && s.blocksMotion()) return y;
		}
		return BASE - 12;
	}

	private static void checkMonotone(GameTestHelper helper, ServerLevel level, SiteGeom g, int y0, int x, int z, int dx, int dz) {
		int prev = y0;
		for (int d = 1; d <= SiteGeom.BAND + 1; d++) {
			int cx = x + dx * d, cz = z + dz * d;
			int h = surface(level, cx, cz);
			int orig = origHeight(cx, cz);
			int sign = Integer.signum(orig - y0);
			if (sign != 0) helper.assertTrue((h - prev) * sign >= -1, "外へ向かって単調でない: " + cx + "," + cz + " " + prev + " → " + h);
			prev = h;
		}
	}

	// ---------------- 進み具合 ----------------

	@GameTest
	public void progressCounts(GameTestHelper helper) {
		Blueprint bp = sample();
		SiteGeom g = SiteGeom.of(bp, 1, 100, 60, 200);
		Site s = new Site(bp, g, Site.PHASE_GUIDE);
		s.recompute(List.of());
		helper.assertTrue(s.next() == 0 && s.doneCount() == 0, "最初は 0 番");
		List<Piece> w = g.toWorld(bp.pieces());
		long id = 1000;
		// 順番どおりでなくても数える（2 番を先に）
		Piece p2 = w.get(2);
		s.onChanged(List.of(new Piece(id++, p2.type(), p2.color(), p2.x(), p2.y3(), p2.z(), p2.rot())), List.of());
		helper.assertTrue(s.doneCount() == 1 && s.next() == 0 && s.isDone(2), "2 番だけ済み");
		// 色違いは済みにならない（設計図に無い部品）
		Piece p0 = w.get(0);
		Piece wrong = new Piece(id++, p0.type(), LegoColor.BLACK, p0.x(), p0.y3(), p0.z(), p0.rot());
		s.onChanged(List.of(wrong), List.of());
		helper.assertTrue(!s.isDone(0) && s.foreign().size() == 1, "色違いは赤い輪郭の方");
		s.onChanged(List.of(), List.of(wrong));
		helper.assertTrue(s.foreign().isEmpty(), "色違いを消したら赤い輪郭も消える");
		// 向き違い（細長い部品）は済みにならない
		Piece rotWrong = new Piece(id++, p0.type(), p0.color(), p0.x(), p0.y3(), p0.z(), 1 - p0.rot());
		helper.assertTrue(s.indexOf(rotWrong) < 0, "向き違いは合わない");
		// 正方形は向き不問
		Piece p3 = w.get(3);
		helper.assertTrue(s.indexOf(new Piece(id++, p3.type(), p3.color(), p3.x(), p3.y3(), p3.z(), 1)) == 3, "正方形は向き不問");
		// 0, 1 番を置く → 次は 3 番
		Piece p1 = w.get(1);
		Piece a0 = new Piece(id++, p0.type(), p0.color(), p0.x(), p0.y3(), p0.z(), p0.rot());
		s.onChanged(List.of(a0, new Piece(id++, p1.type(), p1.color(), p1.x(), p1.y3(), p1.z(), p1.rot())), List.of());
		helper.assertTrue(s.next() == 3 && s.doneCount() == 3, "次は 3 番: " + s.next());
		// 0 番が崩れたら次は 0 番に戻る
		s.onChanged(List.of(), List.of(a0));
		helper.assertTrue(s.next() == 0 && s.doneCount() == 2, "崩れたら戻る");
		int[] pend = s.takePendingDone();
		helper.assertTrue(pend.length > 0, "差分がたまる");
		// 視線: 部品 3 の箱の真上から下を見ると当たる
		Piece q = w.get(3);
		double cx = q.x() + q.sx() / 2.0, cz = q.z() + q.sz() / 2.0;
		int hit = s.raycast(cx, q.topY3() / 3.0 + 3, cz, cx, q.y3() / 3.0 - 1, cz, q.type(), 100);
		helper.assertTrue(hit == 3, "視線の当たり: " + hit);
		helper.assertTrue(s.raycast(cx, q.topY3() / 3.0 + 3, cz, cx, q.y3() / 3.0 - 1, cz, PieceType.byId("plate_1x1"), 100) < 0, "種類違いは当たらない");

		// LegoApi.GUIDE を通した流れ（仮の WORLD）
		FakeWorld.install();
		if (!(LegoApi.WORLD instanceof FakeWorld)) {
			// 本物の world が入った統合ビルドでは、遠くの未読み込みチャンクに置けないので省く（統合の流れは IntegrationGameTest で見る）
			helper.succeed();
			return;
		}
		ServerLevel level = helper.getLevel();
		Sites.remove(level);
		SiteGeom g2 = SiteGeom.of(bp, 2, helper.absolutePos(BlockPos.ZERO).getX() + 2000, 80, helper.absolutePos(BlockPos.ZERO).getZ());
		Site site = Sites.startWithoutFlatten(level, bp, g2);
		int before = site.doneCount();
		Piece t = site.pieces.get(5);
		Piece placed = LegoApi.WORLD.place(level, null, t.type(), t.color(), t.x(), t.y3(), t.z(), t.rot());
		helper.assertTrue(placed != null, "置けなかった");
		helper.assertTrue(Sites.site(level).doneCount() == before + 1 && Sites.site(level).isDone(5), "onChanged で進まない");
		LegoApi.WORLD.remove(level, placed);
		helper.assertTrue(!Sites.site(level).isDone(5), "消したら戻る");
		Sites.remove(level);
		helper.succeed();
	}

	// ---------------- 保存 ----------------

	/** 大きな設計図（JSON が 65535 バイトを超える）でも建設地が保存→読み直しで戻り、進み具合も数え直せる。 */
	@GameTest
	public void saveAndReload(GameTestHelper helper) throws Exception {
		Blueprint bp = Blueprints.get("kinkakuji");
		if (bp == null || bp.toJson().getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 65535) {
			// 大きい設計図を作る（2x4 ブロックを並べて積む）
			List<Piece> ps = new ArrayList<>();
			int id = 0;
			for (int y = 0; y < 30; y++) for (int x = 0; x < 40; x += 2) for (int z = 0; z < 40; z += 4)
				ps.add(new Piece(id++, PieceType.byId("brick_2x4"), LegoColor.values()[(x + y) % 18], x + (y & 1), y * 3, z, 0));
			bp = new Blueprint("guide_big", "大きい", 41, 90, 40, ps);
		}
		int jsonBytes = bp.toJson().getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
		helper.assertTrue(jsonBytes > 65535, "設計図が小さすぎてテストにならない: " + jsonBytes);
		SiteGeom g = SiteGeom.of(bp, 3, -321, 70, 654);
		Site s = new Site(bp, g, Site.PHASE_GUIDE);
		int[] size = new int[1];
		Site r = amaguri.lego.guide.GuideData.saveAndLoad(s, size);
		helper.assertTrue(r != null, "読み直せない");
		helper.assertTrue(r.geom.equals(s.geom) && r.phase == s.phase && r.bp.id().equals(bp.id()) && r.bp.name().equals(bp.name()),
				"置き方・名前が戻らない: " + r.geom + " / " + s.geom);
		helper.assertTrue(r.pieces.equals(s.pieces), "部品が戻らない");
		// 進み具合: 同じ世界の部品から数え直すと同じ
		List<Piece> world = new ArrayList<>();
		for (int i = 0; i < s.total(); i += 3) {
			Piece p = s.pieces.get(i);
			world.add(new Piece(100000 + i, p.type(), p.color(), p.x(), p.y3(), p.z(), p.rot()));
		}
		s.recompute(world);
		r.recompute(world);
		helper.assertTrue(r.doneCount() == s.doneCount() && r.next() == s.next() && r.doneCount() > 0,
				"進み具合が戻らない: " + r.doneCount() + " / " + s.doneCount());
		System.out.printf("[guide-test] 保存: 設計図 JSON %d バイト → 保存 %d バイト（圧縮）、部品 %d%n", jsonBytes, size[0], s.total());
		helper.succeed();
	}

	// ---------------- 組み方モード ----------------

	/** 自由 / 段ごと / 1個ずつ で、置ける・置けないが正しい。 */
	@GameTest
	public void buildModes(GameTestHelper helper) {
		Blueprint bp = sample();
		Site s = new Site(bp, SiteGeom.of(bp, 0, 500, 60, 500), Site.PHASE_GUIDE);
		s.recompute(List.of());
		List<Piece> w = s.pieces;
		// 0〜3 番は y3=0 の段、4 番以降に上の段がある
		Piece p0 = w.get(0), p2 = w.get(2), p4 = w.get(4);
		helper.assertTrue(p0.y3() == p2.y3() && p4.y3() > p0.y3(), "見本の段の前提が違う");
		long id = 1;
		// 自由: どれでも置ける（色ちがいだけ止める）。範囲内の設計図に無い部品も置ける
		s.buildMode = Site.MODE_FREE;
		helper.assertTrue(Sites.verdict(s, 4, p4.type(), p4.color(), true) == null, "自由: 上の段も置ける");
		helper.assertTrue(Sites.verdict(s, 2, p2.type(), p2.color(), true) == null, "自由: 2 番も置ける");
		helper.assertTrue(Sites.verdict(s, 2, p2.type(), LegoColor.BLACK, true) != null, "自由: 色ちがいは止める");
		helper.assertTrue(Sites.verdict(s, -1, p2.type(), LegoColor.BLACK, true) == null, "自由: 範囲内の設計図に無い部品も置ける");
		// 段ごと: 今の段（0 番の段）ならどれでも、上の段はだめ、範囲内の設計図に無い部品はだめ、範囲外は自由
		s.buildMode = Site.MODE_LAYER;
		helper.assertTrue(Sites.verdict(s, 2, p2.type(), p2.color(), true) == null, "段ごと: 今の段の 2 番は置ける");
		helper.assertTrue(Sites.verdict(s, 4, p4.type(), p4.color(), true) != null, "段ごと: 上の段は置けない");
		helper.assertTrue(Sites.verdict(s, -1, p2.type(), p2.color(), true) != null, "段ごと: 範囲内の設計図に無い部品は置けない");
		helper.assertTrue(Sites.verdict(s, -1, p2.type(), p2.color(), false) == null, "段ごと: 範囲外は自由");
		// 1個ずつ: 次（0 番）だけ
		s.buildMode = Site.MODE_SINGLE;
		helper.assertTrue(Sites.verdict(s, 0, p0.type(), p0.color(), true) == null, "1個ずつ: 次の 0 番は置ける");
		helper.assertTrue(Sites.verdict(s, 2, p2.type(), p2.color(), true) != null, "1個ずつ: 2 番は置けない");
		helper.assertTrue(Sites.verdict(s, -1, p0.type(), p0.color(), false) == null, "1個ずつ: 範囲外は自由");
		// 段がそろうと次の段へ（段ごと）。崩れたら戻る
		List<Piece> placed = new ArrayList<>();
		for (int i = 0; i < w.size(); i++) {
			if (w.get(i).y3() != p0.y3()) continue;
			Piece g = w.get(i);
			Piece q = new Piece(id++, g.type(), g.color(), g.x(), g.y3(), g.z(), g.rot());
			placed.add(q);
			s.onChanged(List.of(q), List.of());
		}
		s.buildMode = Site.MODE_LAYER;
		helper.assertTrue(Sites.verdict(s, 4, p4.type(), p4.color(), true) == null, "段ごと: 下の段がそろえば上の段へ");
		s.onChanged(List.of(), List.of(placed.get(0)));
		helper.assertTrue(Sites.verdict(s, 4, p4.type(), p4.color(), true) != null, "段ごと: 崩れたら下の段に戻る");
		helper.assertTrue(s.next() == 0, "次が戻る: " + s.next());
		// 保存で組み方も戻る
		s.buildMode = Site.MODE_SINGLE;
		try {
			Site r = amaguri.lego.guide.GuideData.saveAndLoad(s, null);
			helper.assertTrue(r.buildMode == Site.MODE_SINGLE, "組み方が保存されない");
		} catch (java.io.IOException e) {
			throw new RuntimeException(e);
		}
		helper.succeed();
	}
}
