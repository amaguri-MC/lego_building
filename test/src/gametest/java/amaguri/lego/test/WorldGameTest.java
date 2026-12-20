package amaguri.lego.test;

import amaguri.lego.api.CellRenderData;
import amaguri.lego.api.LegoApi;
import amaguri.lego.core.LegoColor;
import amaguri.lego.core.Piece;
import amaguri.lego.core.PieceType;
import amaguri.lego.world.LegoWorldImpl;
import amaguri.lego.world.PieceItem;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** world 担当: 置く→物理→崩れる、壊す・崩れるでアイテムが正しい数だけ戻る。 */
public class WorldGameTest {
	private static final LegoWorldImpl W = LegoWorldImpl.INSTANCE;

	/** cell 担当の実装がこのブランチには無いので、無ければ仮のマス（メモリだけ）を入れる。 */
	static void ensureCells() {
		if (LegoApi.CELLS != null) return;
		LegoApi.CELLS = new LegoApi.Cells() {
			final Map<String, CellRenderData> map = new ConcurrentHashMap<>();

			private String key(ServerLevel level, BlockPos pos) {
				return level.dimension().identifier() + "|" + pos.asLong();
			}

			@Override
			public boolean write(ServerLevel level, BlockPos pos, CellRenderData data) {
				var s = level.getBlockState(pos);
				if (!(s.isAir() || s.canBeReplaced() || LegoWorldImpl.isLegoCell(s))) return false;
				boolean empty = true;
				for (int i = 0; i < 3; i++) if (!data.empty(i)) empty = false;
				if (empty) map.remove(key(level, pos));
				else map.put(key(level, pos), data);
				return true;
			}

			@Override
			public CellRenderData read(ServerLevel level, BlockPos pos) {
				return map.getOrDefault(key(level, pos), CellRenderData.EMPTY);
			}
		};
	}

	private static PieceType T(String id) {
		return PieceType.byId(id);
	}

	/** 場所を空気にして、底に基礎板やブロックを敷く用意。 */
	private static void clear(ServerLevel level, BlockPos o, int sx, int sy, int sz) {
		for (int x = 0; x < sx; x++)
			for (int y = 0; y < sy; y++)
				for (int z = 0; z < sz; z++) level.setBlock(o.offset(x, y, z), Blocks.AIR.defaultBlockState(), 3);
	}

	private static boolean alive(ServerLevel level, Piece p) {
		return p != null && W.byId(level, p.id()) != null;
	}

	/** 範囲内の、その種類×色の部品アイテムの合計個数。 */
	private static int countItems(ServerLevel level, BlockPos center, PieceType t, LegoColor c) {
		AABB box = new AABB(center).inflate(24, 48, 24);
		int n = 0;
		for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, box)) {
			ItemStack s = e.getItem();
			if (LegoApi.PIECES.type(s) == t && LegoApi.PIECES.color(s) == c) n += s.getCount();
		}
		return n;
	}

	@GameTest(maxTicks = 100)
	public void sideBySideFalls(GameTestHelper helper) {
		ensureCells();
		ServerLevel level = helper.getLevel();
		BlockPos o = helper.absolutePos(new BlockPos(1, 1, 1));
		clear(level, o, 4, 4, 2);
		W.placeBaseplate(level, o);
		int y3 = (o.getY() + 1) * 3;
		Piece a = W.place(level, null, T("brick_1x1"), LegoColor.RED, o.getX(), y3, o.getZ(), 0);
		Piece b = W.place(level, null, T("brick_1x1"), LegoColor.BLUE, o.getX() + 1, y3, o.getZ(), 0);
		helper.assertTrue(a != null && b != null, "置けるはず");
		helper.assertTrue(W.place(level, null, T("brick_1x1"), LegoColor.BLUE, o.getX(), y3, o.getZ(), 0) == null, "重なりは置けない");
		helper.runAfterDelay(3, () -> {
			helper.assertTrue(alive(level, a), "基礎板の上の部品は残る");
			helper.assertTrue(!alive(level, b), "横に並べただけの部品は落ちる");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 100)
	public void bridgeStaysCantileverBreaks(GameTestHelper helper) {
		ensureCells();
		ServerLevel level = helper.getLevel();
		BlockPos o = helper.absolutePos(new BlockPos(0, 1, 0));
		clear(level, o, 9, 4, 6);
		int y3 = (o.getY() + 1) * 3;
		// 橋: 両側の柱に 1x8 ブロックを渡す
		W.placeBaseplate(level, o);
		W.placeBaseplate(level, o.offset(7, 0, 0));
		Piece t1 = W.place(level, null, T("brick_1x1"), LegoColor.WHITE, o.getX(), y3, o.getZ(), 0);
		Piece t2 = W.place(level, null, T("brick_1x1"), LegoColor.WHITE, o.getX() + 7, y3, o.getZ(), 0);
		Piece bridge = W.place(level, null, T("brick_1x8"), LegoColor.RED, o.getX(), y3 + 3, o.getZ(), 1);
		// 片持ち: 片側の柱だけに 1x8 ブロック（約 7 ポッチ張り出す → 折れる）
		W.placeBaseplate(level, o.offset(0, 0, 2));
		Piece t3 = W.place(level, null, T("brick_1x1"), LegoColor.WHITE, o.getX(), y3, o.getZ() + 2, 0);
		Piece longArm = W.place(level, null, T("brick_1x8"), LegoColor.BLUE, o.getX(), y3 + 3, o.getZ() + 2, 1);
		// 短い片持ち: 1x4 ブロック（3 ポッチ張り出す → 残る）
		W.placeBaseplate(level, o.offset(0, 0, 4));
		Piece t4 = W.place(level, null, T("brick_1x1"), LegoColor.WHITE, o.getX(), y3, o.getZ() + 4, 0);
		Piece shortArm = W.place(level, null, T("brick_1x4"), LegoColor.GREEN, o.getX(), y3 + 3, o.getZ() + 4, 1);
		helper.assertTrue(t1 != null && t2 != null && bridge != null && t3 != null && longArm != null && t4 != null && shortArm != null, "全部置けるはず");
		helper.runAfterDelay(3, () -> {
			helper.assertTrue(alive(level, bridge) && alive(level, t1) && alive(level, t2), "両側から支えた橋は残る");
			helper.assertTrue(!alive(level, longArm), "片側だけで長く張り出すと折れる");
			helper.assertTrue(alive(level, t3), "折れても柱は残る");
			helper.assertTrue(alive(level, shortArm), "短い張り出しは残る");
			// 橋の片方の柱を消すと、橋は片持ちになって折れる
			W.remove(level, t2);
			helper.runAfterDelay(3, () -> {
				helper.assertTrue(!alive(level, bridge), "柱を消すと橋が折れる");
				helper.assertTrue(alive(level, t1), "残った柱はそのまま");
				helper.succeed();
			});
		});
	}

	@GameTest(maxTicks = 100)
	public void scaffoldRemovedFalls(GameTestHelper helper) {
		ensureCells();
		ServerLevel level = helper.getLevel();
		BlockPos o = helper.absolutePos(new BlockPos(1, 1, 1));
		clear(level, o, 3, 4, 3);
		level.setBlock(o, Blocks.STONE.defaultBlockState(), 3);
		int y3 = (o.getY() + 1) * 3;
		Piece p = W.place(level, null, T("brick_1x1"), LegoColor.YELLOW, o.getX(), y3, o.getZ(), 0);
		Piece q = W.place(level, null, T("plate_1x1"), LegoColor.YELLOW, o.getX(), y3 + 3, o.getZ(), 0);
		helper.assertTrue(p != null && q != null, "置けるはず");
		helper.runAfterDelay(3, () -> {
			helper.assertTrue(alive(level, p) && alive(level, q), "ふつうのブロックの上に乗っていれば残る");
			level.setBlock(o, Blocks.AIR.defaultBlockState(), 3);
			helper.runAfterDelay(3, () -> {
				helper.assertTrue(!alive(level, p) && !alive(level, q), "足場を壊すと落ちる");
				helper.succeed();
			});
		});
	}

	@GameTest(maxTicks = 100)
	public void useItemAndBreakReturnsOne(GameTestHelper helper) {
		ensureCells();
		ServerLevel level = helper.getLevel();
		BlockPos o = helper.absolutePos(new BlockPos(1, 1, 1));
		clear(level, o, 4, 4, 4);
		for (int x = 0; x < 4; x++) for (int z = 0; z < 4; z++) W.placeBaseplate(level, o.offset(x, 0, z));
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		PieceType t = T("plate_2x2");
		ItemStack stack = LegoApi.PIECES.stack(t, LegoColor.GOLD, 5);
		player.setItemInHand(InteractionHand.MAIN_HAND, stack);
		BlockPos clicked = o.offset(1, 0, 1);
		Vec3 hit = new Vec3(clicked.getX() + 0.5, clicked.getY() + 1.0, clicked.getZ() + 0.5);
		var res = ((PieceItem) stack.getItem()).useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
				new BlockHitResult(hit, Direction.UP, clicked, false)));
		helper.assertTrue(res.consumesAction(), "部品アイテムで置ける: " + res);
		ItemStack held = player.getItemInHand(InteractionHand.MAIN_HAND);
		helper.assertValueEqual(held.getCount(), 4, "サバイバルでは 1 個減る");
		int y3 = (o.getY() + 1) * 3;
		Piece placed = W.pieceAt(level, clicked.getX(), y3, clicked.getZ());
		helper.assertTrue(placed != null && placed.type() == t && placed.color() == LegoColor.GOLD, "狙った基礎板の上に置かれる");
		helper.assertTrue(W.isPaid(level, placed), "払った部品の印");
		// 置いた部品を壊す → 同じアイテムが 1 個戻る
		helper.assertTrue(W.breakPiece(level, player, placed), "壊せる");
		helper.assertTrue(!W.breakPiece(level, player, placed), "2 回は壊せない（増えない）");
		// 払っていない部品（クリエ・コマンドで置いた）は壊してもアイテムが出ない
		Piece free = W.place(level, null, T("brick_1x2"), LegoColor.LIGHT_BLUE, o.getX() + 3, y3, o.getZ(), 0);
		helper.assertTrue(free != null, "置けるはず");
		W.breakPiece(level, player, free);
		helper.runAfterDelay(2, () -> {
			helper.assertValueEqual(countItems(level, o, t, LegoColor.GOLD), 1, "壊すと同じアイテムが 1 個戻る");
			helper.assertValueEqual(countItems(level, o, T("brick_1x2"), LegoColor.LIGHT_BLUE), 0, "払っていない部品はアイテムにならない");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 200)
	public void collapseDropsExactItems(GameTestHelper helper) {
		ensureCells();
		ServerLevel level = helper.getLevel();
		BlockPos o = helper.absolutePos(new BlockPos(2, 2, 2));
		clear(level, o, 2, 6, 2);
		for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) level.setBlock(o.offset(x, 0, z), Blocks.STONE.defaultBlockState(), 3);
		int y = (o.getY() + 1) * 3;
		int x = o.getX(), z = o.getZ();
		Map<String, Integer> expect = new HashMap<>();
		Object[][] plan = {
			{"brick_2x2", LegoColor.RED, 0, 0, 0}, {"plate_2x2", LegoColor.YELLOW, 3, 0, 0}, {"brick_2x2", LegoColor.RED, 4, 0, 0},
			{"plate_2x2", LegoColor.YELLOW, 7, 0, 0}, {"brick_2x2", LegoColor.RED, 8, 0, 0}, {"brick_1x2", LegoColor.ORANGE, 11, 0, 0},
		};
		for (Object[] e : plan) {
			Piece p = W.placeInternal(level, null, T((String) e[0]), (LegoColor) e[1], x + (int) e[3], y + (int) e[2], z + (int) e[4], 0, true);
			helper.assertTrue(p != null, "置けるはず: " + e[0]);
			expect.merge(e[0] + "/" + ((LegoColor) e[1]).id(), 1, Integer::sum);
		}
		// 払っていない部品も 1 個（アイテムは出ない）
		Piece free = W.place(level, null, T("brick_1x1"), LegoColor.GREEN, x + 1, y + 11, z, 0);
		helper.assertTrue(free != null, "置けるはず");
		helper.runAfterDelay(3, () -> {
			helper.assertValueEqual(W.piecesIn(level, x, y, z, x + 1, y + 20, z + 1).size(), 7, "足場の上の塔は残る");
			for (int dx = 0; dx < 2; dx++) for (int dz = 0; dz < 2; dz++) level.setBlock(o.offset(dx, 0, dz), Blocks.AIR.defaultBlockState(), 3);
			helper.runAfterDelay(3, () -> {
				helper.assertValueEqual(W.piecesIn(level, x, y, z, x + 1, y + 20, z + 1).size(), 0, "足場を壊すと全部落ちる");
				helper.assertValueEqual(countItems(level, o, T("brick_2x2"), LegoColor.RED), 0, "アイテムは約 1.5 秒後に出る");
				helper.runAfterDelay(40, () -> {
					helper.assertValueEqual(countItems(level, o, T("brick_2x2"), LegoColor.RED), expect.get("brick_2x2/red"), "2x2ブロック（赤）");
					helper.assertValueEqual(countItems(level, o, T("plate_2x2"), LegoColor.YELLOW), expect.get("plate_2x2/yellow"), "2x2プレート（黄）");
					helper.assertValueEqual(countItems(level, o, T("brick_1x2"), LegoColor.ORANGE), expect.get("brick_1x2/orange"), "1x2ブロック（オレンジ）");
					helper.assertValueEqual(countItems(level, o, T("brick_1x1"), LegoColor.GREEN), 0, "払っていない部品は出ない");
					helper.succeed();
				});
			});
		});
	}

	@GameTest(maxTicks = 100)
	public void archAndSlope(GameTestHelper helper) {
		ensureCells();
		ServerLevel level = helper.getLevel();
		BlockPos o = helper.absolutePos(new BlockPos(1, 1, 1));
		clear(level, o, 5, 4, 3);
		for (int dx = 0; dx < 4; dx++) W.placeBaseplate(level, o.offset(dx, 0, 0));
		int y3 = (o.getY() + 1) * 3;
		// アーチ（rot1 で X 方向に 4）: 両端の足だけが基礎板につながる
		Piece arch = W.place(level, null, T("arch_1x4"), LegoColor.DARK_RED, o.getX(), y3, o.getZ(), 1);
		helper.assertTrue(arch != null, "アーチを置ける");
		// アーチの下の空洞には部品を置ける
		Piece under = W.place(level, null, T("plate_1x1"), LegoColor.WHITE, o.getX() + 1, y3, o.getZ(), 0);
		helper.assertTrue(under != null, "アーチの空洞に置ける");
		helper.assertTrue(W.place(level, null, T("plate_1x1"), LegoColor.WHITE, o.getX() + 1, y3 + 2, o.getZ(), 0) == null, "アーチの上の段とは重なる");
		// 上にスロープ（rot3: X 方向に 2）
		Piece slope = W.place(level, null, T("slope_1x2"), LegoColor.RED, o.getX(), y3 + 3, o.getZ(), 3);
		helper.assertTrue(slope != null && slope.sx() == 2, "スロープを rot3 で置ける");
		// マスの見た目データ: アーチの上の段に種類・向き・段が入る
		var cell = LegoApi.CELLS.read(level, new BlockPos(o.getX() + 1, o.getY() + 1, o.getZ()));
		int m = cell.meta()[2];
		helper.assertValueEqual(cell.ids()[2], arch.id(), "アーチの上の段");
		helper.assertValueEqual(CellRenderData.typeIndex(m), PieceType.all().indexOf(T("arch_1x4")), "meta の種類");
		helper.assertValueEqual(CellRenderData.rot(m), 1, "meta の向き");
		helper.assertValueEqual(CellRenderData.layer(m), 2, "meta の段");
		helper.assertValueEqual(cell.ids()[0], under.id(), "空洞の段には下の部品");
		helper.runAfterDelay(3, () -> {
			helper.assertTrue(alive(level, arch), "両足で立つアーチは残る");
			helper.assertTrue(alive(level, under), "空洞の中の部品も残る");
			helper.assertTrue(alive(level, slope), "アーチの上のスロープも残る");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 200, padding = 16)
	public void perf2000(GameTestHelper helper) {
		ensureCells();
		ServerLevel level = helper.getLevel();
		BlockPos o = helper.absolutePos(new BlockPos(0, 1, 0));
		clear(level, o, 10, 36, 10);
		for (int dx = 0; dx < 10; dx++) for (int dz = 0; dz < 10; dz++) W.placeBaseplate(level, o.offset(dx, 0, dz));
		int base = (o.getY() + 1) * 3;
		PieceType t = T("plate_2x2");
		LegoColor[] cols = LegoColor.values();
		int n = 0, layer = 0;
		while (n < 2000) {
			boolean even = layer % 2 == 0;
			int k = even ? 5 : 4, off = even ? 0 : 1;
			for (int i = 0; i < k && n < 2000; i++)
				for (int j = 0; j < k && n < 2000; j++) {
					int px = o.getX() + off + 2 * i, pz = o.getZ() + off + 2 * j, py = base + layer;
					Piece p = W.place(level, null, t, cols[(layer + i + j) % cols.length], px, py, pz, 0);
					if (p == null) {
						BlockPos bp = new BlockPos(px, Math.floorDiv(py, 3), pz);
						helper.fail("置けるはず（層 " + layer + "） " + bp + " " + level.getBlockState(bp) + " loaded=" + level.isLoaded(bp)
								+ " occ=" + W.pieceAt(level, px, py, pz));
					}
					n++;
				}
			layer++;
		}
		final int layers = layer;
		helper.runAfterDelay(2, () -> {
			helper.assertValueEqual(W.piecesIn(level, o.getX(), base, o.getZ(), o.getX() + 10, base + layers, o.getZ() + 10).size(), 2000, "2000 部品が残る");
			double first = LegoWorldImpl.lastSettleMs;
			// 1 tick に 1 個ずつ上に積んで、そのたびの物理の時間を測る（最初の数回は JIT が温まっていない）
			double[] ms = new double[12];
			stackOne(helper, level, o, base + layers, 0, ms, () -> {
				// 後片付け（判定の前にやる。失敗しても次の回に残さない）
				for (Piece p : W.piecesIn(level, o.getX(), base, o.getZ(), o.getX() + 10, base + layers + ms.length, o.getZ() + 10)) W.remove(level, p);
				double best = Double.MAX_VALUE;
				for (int i = ms.length - 5; i < ms.length; i++) best = Math.min(best, ms[i]);
				StringBuilder sb = new StringBuilder();
				for (double v : ms) sb.append(String.format("%.1f ", v));
				LegoWorldImpl.LOG.info("[world-test] 2000 部品の構造: 最初の物理 {} ms / 1 個ずつ置いた後の物理 [{}] ms / 温まった後の最小 {} ms",
						String.format("%.1f", first), sb.toString().trim(), String.format("%.1f", best));
				helper.assertTrue(best < 50, "1 個置いた後の物理が重い: " + best + " ms");
				helper.succeed();
			});
		});
	}

	private static void stackOne(GameTestHelper helper, ServerLevel level, BlockPos o, int y3, int i, double[] ms, Runnable done) {
		if (i >= ms.length) {
			done.run();
			return;
		}
		Piece one = W.place(level, null, T("plate_1x1"), LegoColor.RED, o.getX() + 4, y3 + i, o.getZ() + 4, 0);
		helper.assertTrue(one != null, "上に 1 個置ける");
		helper.runAfterDelay(1, () -> {
			ms[i] = LegoWorldImpl.lastSettleMs;
			helper.assertTrue(alive(level, one), "置いた部品は残る");
			stackOne(helper, level, o, y3, i + 1, ms, done);
		});
	}
}
