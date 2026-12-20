package amaguri.lego.test;

import amaguri.lego.api.LegoApi;
import amaguri.lego.core.Blueprint;
import amaguri.lego.core.LegoColor;
import amaguri.lego.core.Piece;
import amaguri.lego.core.PieceType;
import amaguri.lego.guide.Blueprints;
import amaguri.lego.guide.Site;
import amaguri.lego.guide.SiteGeom;
import amaguri.lego.guide.Sites;
import amaguri.lego.world.LegoWorldImpl;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * 統合の通しテスト（本物の LegoApi）: 整地なしで建設地を開始 → 設計図の順に全部品を置く → 一度も崩れず 100%。
 * 順番を飛ばすと崩れる。吸着が次の部品の位置を返す。
 * 1 個置くごとに物理を回す（LegoWorldImpl.tick を直接呼ぶ）ので、「途中で一度も崩れない」を 1 個ずつ確かめられる。
 */
public class IntegrationGameTest {
	private static final int Y0 = 100;

	/** GUIDE の呼ばれ方を数える（自分の建設地の範囲だけ）。中身は元の GUIDE に渡す。 */
	private static final class Counter implements LegoApi.Guide {
		final LegoApi.Guide inner;
		final SiteGeom g;
		int added, removed;

		Counter(LegoApi.Guide inner, SiteGeom g) {
			this.inner = inner;
			this.g = g;
		}

		private boolean mine(Piece p) {
			return p.x() >= g.minX() && p.x() <= g.maxX() && p.z() >= g.minZ() && p.z() <= g.maxZ() && p.y3() >= g.oy3();
		}

		@Override
		public Piece snap(ServerPlayer player, PieceType type, LegoColor color, Vec3 hit, BlockPos clicked) {
			return inner.snap(player, type, color, hit, clicked);
		}

		@Override
		public void onChanged(ServerLevel level, List<Piece> a, List<Piece> r) {
			for (Piece p : a) if (mine(p)) added++;
			for (Piece p : r) if (mine(p)) removed++;
			inner.onChanged(level, a, r);
		}
	}

	private static Method tickMethod;

	/** 物理を今ここで回す（本来は tick の終わり）。 */
	private static void settle(ServerLevel level) {
		try {
			if (tickMethod == null) {
				tickMethod = LegoWorldImpl.class.getDeclaredMethod("tick", ServerLevel.class);
				tickMethod.setAccessible(true);
			}
			tickMethod.invoke(null, level);
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
	}

	/** 1 つの建設地の用意と後始末。 */
	private static final class Stage implements AutoCloseable {
		final ServerLevel level;
		final Blueprint bp;
		final SiteGeom g;
		final Site site;
		final Counter counter;
		final LegoApi.Guide saved;
		final List<int[]> chunks = new ArrayList<>();

		Stage(ServerLevel level, String bpId, int minX, int minZ) {
			this.level = level;
			this.bp = Blueprints.get(bpId);
			if (bp == null) throw new AssertionError("設計図が無い: " + bpId);
			this.g = SiteGeom.of(bp, 0, minX, Y0, minZ);
			// 範囲のチャンクを読み込んだままにする
			for (int cx = (g.floorMinX() - 2) >> 4; cx <= (g.floorMaxX() + 2) >> 4; cx++) {
				for (int cz = (g.floorMinZ() - 2) >> 4; cz <= (g.floorMaxZ() + 2) >> 4; cz++) {
					level.setChunkForced(cx, cz, true);
					level.getChunk(cx, cz);
					chunks.add(new int[] {cx, cz});
				}
			}
			// 空にして、足あとに基礎板を敷く（整地はしない）
			int top = Y0 + bp.sizeY3() / 3 + 3;
			for (int x = g.minX(); x <= g.maxX(); x++) {
				for (int z = g.minZ(); z <= g.maxZ(); z++) {
					for (int y = Y0; y <= top; y++) level.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 2);
					LegoApi.WORLD.placeBaseplate(level, new BlockPos(x, Y0, z));
				}
			}
			Sites.remove(level);
			this.site = Sites.startWithoutFlatten(level, bp, g);
			this.saved = LegoApi.GUIDE;
			this.counter = new Counter(saved, g);
			LegoApi.GUIDE = counter;
		}

		int piecesInRegion() {
			return LegoApi.WORLD.piecesIn(level, g.minX(), g.oy3(), g.minZ(), g.maxX(), g.oy3() + bp.sizeY3() + 6, g.maxZ()).size();
		}

		Piece place(int i) {
			Piece t = site.pieces.get(i);
			return LegoApi.WORLD.place(level, null, t.type(), t.color(), t.x(), t.y3(), t.z(), t.rot());
		}

		/** 設計図の順に [0, n) を 1 個ずつ置き、そのつど物理を回して、一度も崩れないことを確かめる。 */
		void buildInOrder(GameTestHelper helper, int n) {
			long t0 = System.nanoTime();
			for (int i = 0; i < n; i++) {
				Piece t = site.pieces.get(i);
				Piece p = place(i);
				helper.assertTrue(p != null, bp.id() + " の " + (i + 1) + " 番が置けない: " + t.type().id() + " " + t.color().id() + " (" + t.x() + "," + t.y3() + "," + t.z() + ") rot " + t.rot());
				settle(level);
				helper.assertTrue(counter.removed == 0, bp.id() + " の " + (i + 1) + " 番を置いたら崩れた（" + counter.removed + " 個）: " + t.type().id() + " (" + t.x() + "," + t.y3() + "," + t.z() + ")");
				helper.assertTrue(site.doneCount() == i + 1, bp.id() + " の " + (i + 1) + " 番: 進み具合が " + site.doneCount() + " のまま");
			}
			System.out.printf("[integ-test] %s: %d 個を 1 個ずつ置いた %.0f ms%n", bp.id(), n, (System.nanoTime() - t0) / 1e6);
		}

		@Override
		public void close() {
			LegoApi.GUIDE = saved;
			Sites.remove(level);
			for (Piece p : LegoApi.WORLD.piecesIn(level, g.minX(), g.oy3(), g.minZ(), g.maxX(), g.oy3() + bp.sizeY3() + 6, g.maxZ())) {
				LegoApi.WORLD.remove(level, p);
			}
			settle(level);
			for (int[] c : chunks) level.setChunkForced(c[0], c[1], false);
		}
	}

	private static int baseX(GameTestHelper helper, int k) {
		return helper.absolutePos(BlockPos.ZERO).getX() + 4000 + k * 200;
	}

	private static int baseZ(GameTestHelper helper) {
		return helper.absolutePos(BlockPos.ZERO).getZ() + 4000;
	}

	private static void fullRun(GameTestHelper helper, String id, int k) {
		helper.assertTrue(LegoApi.WORLD instanceof LegoWorldImpl, "本物の WORLD が入っていない: " + LegoApi.WORLD);
		try (Stage s = new Stage(helper.getLevel(), id, baseX(helper, k), baseZ(helper))) {
			int n = s.site.total();
			helper.assertTrue(n > 1000, id + " の部品数が少ない: " + n);
			helper.assertTrue(s.site.phase == Site.PHASE_GUIDE && s.site.doneCount() == 0 && s.site.next() == 0, "最初は 0 番");
			s.buildInOrder(helper, n);
			helper.assertTrue(s.site.doneCount() == n && s.site.next() == n, id + ": 進み具合が 100% でない " + s.site.doneCount() + " / " + n);
			helper.assertTrue(s.piecesInRegion() == n, id + ": 世界の部品数が違う " + s.piecesInRegion() + " / " + n);
			helper.assertTrue(s.counter.removed == 0, id + ": 崩れた部品がある");
			// 全部置いた後も、もう一度物理を回して崩れない
			settle(helper.getLevel());
			helper.assertTrue(s.counter.removed == 0 && s.piecesInRegion() == n, id + ": 完成後に崩れた");
		}
	}

	@GameTest(maxTicks = 200)
	public void kinkakujiInOrder(GameTestHelper helper) {
		fullRun(helper, "kinkakuji", 0);
		helper.succeed();
	}

	@GameTest(maxTicks = 200)
	public void eiffelInOrder(GameTestHelper helper) {
		fullRun(helper, "eiffel", 1);
		helper.succeed();
	}

	/** 順番を飛ばして上の段の部品を先に置くと崩れる。 */
	@GameTest(maxTicks = 200)
	public void eiffelOutOfOrderCollapses(GameTestHelper helper) {
		helper.assertTrue(LegoApi.WORLD instanceof LegoWorldImpl, "本物の WORLD が入っていない");
		try (Stage s = new Stage(helper.getLevel(), "eiffel", baseX(helper, 2), baseZ(helper))) {
			int n = s.site.total();
			int prefix = 300;
			s.buildInOrder(helper, prefix);
			// 途中を飛ばして、ずっと上の段の部品を 10 個（地面から遠く、下の支えが無い）
			int from = n * 3 / 4;
			List<Piece> placed = new ArrayList<>();
			for (int i = from; i < from + 10; i++) {
				Piece p = s.place(i);
				helper.assertTrue(p != null, "上の段の " + (i + 1) + " 番が置けない（重なり等）");
				placed.add(p);
			}
			helper.assertTrue(s.piecesInRegion() == prefix + 10, "置いた直後の数が違う: " + s.piecesInRegion());
			settle(helper.getLevel());
			helper.assertTrue(s.counter.removed > 0, "順番を飛ばしたのに落ちた部品が 0");
			for (Piece p : placed) {
				helper.assertTrue(LegoApi.WORLD.pieceAt(helper.getLevel(), p.x(), p.y3(), p.z()) == null, "支えの無い上の段の部品が残った: " + p);
			}
			helper.assertTrue(s.piecesInRegion() == prefix, "下の段の部品まで崩れた: " + s.piecesInRegion() + " / " + prefix);
			System.out.println("[integ-test] eiffel 順番飛ばし: 落ちた " + s.counter.removed + " 個");
		}
		helper.succeed();
	}

	/** 吸着: GUIDE.snap が次の部品の位置を返す。 */
	@GameTest(maxTicks = 200)
	public void snapReturnsNextPiece(GameTestHelper helper) {
		helper.assertTrue(LegoApi.WORLD instanceof LegoWorldImpl, "本物の WORLD が入っていない");
		ServerLevel level = helper.getLevel();
		try (Stage s = new Stage(level, "kinkakuji", baseX(helper, 3), baseZ(helper))) {
			s.buildInOrder(helper, 40);
			int next = s.site.next();
			helper.assertTrue(next == 40, "次は 40 番のはず: " + next);
			Piece g = s.site.pieces.get(next);
			ServerPlayer player = helper.makeMockServerPlayerInLevel();
			// 目をガイドの部品の箱の中心に置く（視線は水平）
			double cx = g.x() + g.sx() / 2.0, cy = (g.y3() + g.topY3()) / 6.0, cz = g.z() + g.sz() / 2.0;
			player.setPos(cx, cy, cz);
			player.setPos(cx, cy - (player.getEyeY() - player.getY()), cz);
			player.setXRot(0);
			player.setYRot(0);
			Vec3 hit = player.getEyePosition();
			BlockPos clicked = BlockPos.containing(cx, cy, cz);
			Piece snapped = LegoApi.GUIDE.snap(player, g.type(), g.color(), hit, clicked);
			helper.assertTrue(snapped != null, "吸着が返らない（" + g.type().id() + " " + g.color().id() + "）");
			helper.assertTrue(snapped.id() == 0 && snapped.type() == g.type() && snapped.color() == g.color()
					&& snapped.x() == g.x() && snapped.y3() == g.y3() && snapped.z() == g.z() && snapped.rot() == g.rot(),
					"吸着の位置が次の部品と違う: " + snapped + " / " + g);
			// 吸着の位置で置くと、設計図の次の番号が済みになる
			Piece placed = LegoApi.WORLD.place(level, player, snapped.type(), snapped.color(), snapped.x(), snapped.y3(), snapped.z(), snapped.rot());
			helper.assertTrue(placed != null, "吸着の位置に置けない");
			settle(level);
			helper.assertTrue(s.site.isDone(next) && s.site.next() == next + 1, "置いたら次に進むはず: " + s.site.next());
			// 種類が違えば吸着しない
			PieceType other = PieceType.byId(g.type().id().equals("plate_1x1") ? "plate_1x2" : "plate_1x1");
			Piece nxt = s.site.pieces.get(s.site.next());
			if (nxt.type() != other) {
				double cx2 = nxt.x() + nxt.sx() / 2.0, cy2 = (nxt.y3() + nxt.topY3()) / 6.0, cz2 = nxt.z() + nxt.sz() / 2.0;
				player.setPos(cx2, cy2, cz2);
				player.setPos(cx2, cy2 - (player.getEyeY() - player.getY()), cz2);
				helper.assertTrue(LegoApi.GUIDE.snap(player, other, nxt.color(), player.getEyePosition(), BlockPos.containing(cx2, cy2, cz2)) == null,
						"種類が違うのに吸着した");
			}
		}
		helper.succeed();
	}
	/** アーチの下は空洞で、視線の先に手の届くブロックが無い。空中を狙って使っても（use）ガイドに吸着して置けること（0.1.2 の不具合）。 */
	@GameTest(maxTicks = 200)
	public void archSnapsWhenAimingAtAir(GameTestHelper helper) {
		helper.assertTrue(LegoApi.WORLD instanceof LegoWorldImpl, "本物の WORLD が入っていない");
		ServerLevel level = helper.getLevel();
		try (Stage s = new Stage(level, "test_house", baseX(helper, 4), baseZ(helper))) {
			int arch = -1;
			for (int i = 0; i < s.site.total(); i++) {
				if (s.site.pieces.get(i).type().id().startsWith("arch_")) { arch = i; break; }
			}
			helper.assertTrue(arch > 0, "test_house にアーチが無い");
			s.buildInOrder(helper, arch);
			Piece g = s.site.pieces.get(arch);
			double cx = g.x() + g.sx() / 2.0, cy = (g.y3() + g.topY3()) / 6.0, cz = g.z() + g.sz() / 2.0;
			// 斜め上から見下ろす（アーチの真ん中を狙い、向こうは空洞の下＝手の届かない所）
			for (double[] off : new double[][] {{0, 2.2, -2.6}, {0, 2.2, 2.6}, {-2.6, 2.2, 0}, {2.6, 2.2, 0}}) {
				ServerPlayer player = helper.makeMockServerPlayerInLevel();
				double ex = cx + off[0], ey = cy + off[1], ez = cz + off[2];
				player.setPos(ex, ey - (player.getEyeY() - player.getY()), ez);
				double dx = cx - ex, dy = cy - ey, dz = cz - ez;
				player.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
				player.setXRot((float) Math.toDegrees(-Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
				net.minecraft.world.item.ItemStack st = LegoApi.PIECES.stack(g.type(), g.color(), 1);
				player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, st);
				st.getItem().use(level, player, net.minecraft.world.InteractionHand.MAIN_HAND);
				settle(level);
				if (s.site.isDone(arch)) break;
			}
			helper.assertTrue(s.site.isDone(arch), "空中を狙ってアーチ（" + g.type().id() + "）をガイドに置けない");
			helper.assertTrue(s.counter.removed == 0, "アーチを置いたら崩れた");
		}
		helper.succeed();
	}
}
