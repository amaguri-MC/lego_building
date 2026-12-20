package amaguri.lego.test;

import amaguri.lego.api.LegoApi;
import amaguri.lego.core.Piece;
import amaguri.lego.guide.Site;
import amaguri.lego.guide.SiteGeom;
import amaguri.lego.guide.Sites;
import com.mojang.datafixers.util.Pair;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/**
 * 統合のスクショ（ja_jp）: 草原で金閣寺（整地 → 1/3 組んだ途中 → 完成を 4 方向）、別の場所でエッフェル塔（完成を正面と斜め）、
 * エッフェル塔の脚を 1 本途中で消して崩れる瞬間を連写 3 枚。本物の LegoApi を使う。
 */
public class IntegrationShotsClientGameTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext ctx) {
		java.util.concurrent.CompletableFuture<Void> reload = ctx.computeOnClient(mc -> {
			mc.options.languageCode = "ja_jp";
			mc.getLanguageManager().setSelected("ja_jp");
			return mc.reloadResourcePacks();
		});
		ctx.waitFor(mc -> reload.isDone(), 2400);
		try (TestSingleplayerContext sp = ctx.worldBuilder().setUseConsistentSettings(false)
				.adjustSettings(IntegrationShotsClientGameTest::settings).create()) {
			sp.getConnection().waitForChunksDownload(6000);
			ctx.waitTicks(40);
			if (!(LegoApi.WORLD instanceof amaguri.lego.world.LegoWorldImpl)) throw new AssertionError("本物の WORLD が入っていない: " + LegoApi.WORLD);
			sp.getServer().runCommand("time set 5000");
			sp.getServer().runCommand("weather clear");
			sp.getServer().runCommand("gamemode creative @a");

			// ---- 金閣寺 ----
			BlockPos plains = sp.getServer().computeOnServer(server -> {
				ServerLevel lv = server.overworld();
				BlockPos from = server.getPlayerList().getPlayers().get(0).blockPosition();
				Pair<BlockPos, Holder<Biome>> r = lv.findClosestBiome3d(h -> h.is(Biomes.PLAINS), from.atY(70), 4000, 32, 64);
				return r == null ? from : r.getFirst();
			});
			System.out.println("[integ-test] plains at " + plains);
			SiteGeom g = startSite(ctx, sp, plains, "kinkakuji");
			double cx = g.minX() + g.fx() / 2.0, cz = g.minZ() + g.fz() / 2.0;
			int[] f = front(g);
			double hKin = 35;
			double d = 62;

			// 整地後（まだ何も置いていない）
			look(sp, cx + f[0] * d, g.y0() + 22, cz + f[1] * d, cx, g.y0() + 10, cz);
			settleView(ctx, sp);
			shot(ctx, "integ_1_kinkakuji_flattened");

			// 設計図の 1/3 まで
			int third = sp.getServer().computeOnServer(server -> {
				ServerLevel lv = server.overworld();
				Site s = Sites.site(lv);
				int n = s.total() / 3;
				placeRange(lv, s, 0, n);
				return n;
			});
			ctx.waitTicks(10);
			checkProgress(sp, third, 0);
			look(sp, cx + f[0] * 44 - f[1] * 10, g.y0() + 15, cz + f[1] * 44 + f[0] * 10, cx, g.y0() + 6, cz);
			settleView(ctx, sp);
			shot(ctx, "integ_2_kinkakuji_third_guide");
			// 次の部品の近くから（HUD）
			Piece next = sp.getServer().computeOnServer(server -> {
				Site s = Sites.site(server.overworld());
				return s.pieces.get(s.next());
			});
			double nx = next.x() + next.sx() / 2.0, ny = next.y3() / 3.0, nz = next.z() + next.sz() / 2.0;
			look(sp, nx + f[0] * 7, ny + 4, nz + f[1] * 7, nx, ny, nz);
			settleView(ctx, sp);
			shot(ctx, "integ_3_kinkakuji_next_hud");

			// 残り全部
			int total = sp.getServer().computeOnServer(server -> {
				ServerLevel lv = server.overworld();
				Site s = Sites.site(lv);
				placeRange(lv, s, third, s.total());
				return s.total();
			});
			ctx.waitTicks(20);
			checkProgress(sp, total, 0);
			for (int k = 0; k < 4; k++) {
				// 正面、右、背面、左（設計図の向きから見て）
				int fx = k == 0 ? f[0] : k == 1 ? -f[1] : k == 2 ? -f[0] : f[1];
				int fz = k == 0 ? f[1] : k == 1 ? f[0] : k == 2 ? -f[1] : -f[0];
				look(sp, cx + fx * d, g.y0() + 20, cz + fz * d, cx, g.y0() + hKin * 0.42, cz);
				settleView(ctx, sp);
				shot(ctx, "integ_4_kinkakuji_done_" + k);
			}
			// 近寄り（屋根・鳳凰）
			look(sp, cx + f[0] * 26, g.y0() + hKin + 4, cz + f[1] * 26, cx, g.y0() + hKin - 3, cz);
			settleView(ctx, sp);
			shot(ctx, "integ_4_kinkakuji_done_roof");

			// ---- エッフェル塔 ----
			sp.getServer().runCommand("execute as @a run lego remove");
			BlockPos plains2 = sp.getServer().computeOnServer(server -> {
				ServerLevel lv = server.overworld();
				BlockPos far = plains.offset(250, 0, 250);
				Pair<BlockPos, Holder<Biome>> r = lv.findClosestBiome3d(h -> h.is(Biomes.PLAINS), far.atY(70), 600, 32, 64);
				if (r != null && Math.abs(r.getFirst().getX() - plains.getX()) + Math.abs(r.getFirst().getZ() - plains.getZ()) > 150) return r.getFirst();
				return plains.offset(160, 0, 0);
			});
			System.out.println("[integ-test] plains2 at " + plains2);
			SiteGeom ge = startSite(ctx, sp, plains2, "eiffel");
			double ex = ge.minX() + ge.fx() / 2.0, ez = ge.minZ() + ge.fz() / 2.0;
			int[] fe = front(ge);
			double hEif = ge.sizeY3() / 3.0;
			int totalE = sp.getServer().computeOnServer(server -> {
				ServerLevel lv = server.overworld();
				Site s = Sites.site(lv);
				placeRange(lv, s, 0, s.total());
				return s.total();
			});
			ctx.waitTicks(20);
			checkProgress(sp, totalE, 0);
			// 遠いと霧で消えるので、画角を広げて近くから撮る
			ctx.runOnClient(mc -> mc.options.fov().set(95));
			ctx.waitTicks(150);
			double de = 52;
			// 足もとの近く
			look(sp, ex + (fe[0] - fe[1]) * 30, ge.y0() + 6, ez + (fe[1] + fe[0]) * 30, ex, ge.y0() + 14, ez);
			settleView(ctx, sp);
			shot(ctx, "integ_5_eiffel_base");
			// 上の方
			look(sp, ex + (fe[0] - fe[1]) * 30, ge.y0() + hEif * 0.82, ez + (fe[1] + fe[0]) * 30, ex, ge.y0() + hEif * 0.82, ez);
			settleView(ctx, sp);
			shot(ctx, "integ_5_eiffel_top");
			// 正面
			look(sp, ex + fe[0] * de, ge.y0() + hEif * 0.5, ez + fe[1] * de, ex, ge.y0() + hEif * 0.47, ez);
			settleView(ctx, sp);
			shot(ctx, "integ_5_eiffel_front");
			// 斜め
			look(sp, ex + (fe[0] - fe[1]) * 38, ge.y0() + hEif * 0.5, ez + (fe[1] + fe[0]) * 38, ex, ge.y0() + hEif * 0.47, ez);
			settleView(ctx, sp);
			shot(ctx, "integ_5_eiffel_diag");

			// ---- 崩れる瞬間: 脚を 3 本、途中の高さで消して 1 本だけ残す ----
			look(sp, ex + (fe[0] - fe[1]) * 36, ge.y0() + 22, ez + (fe[1] + fe[0]) * 36, ex, ge.y0() + 20, ez);
			settleView(ctx, sp);
			int removed = sp.getServer().computeOnServer(server -> {
				ServerLevel lv = server.overworld();
				Site s = Sites.site(lv);
				int n = 0;
				int lo = ge.oy3() + 10 * 3, hi = ge.oy3() + 17 * 3;
				for (Piece p : s.pieces) {
					// 脚 3 本（残す 1 本は足あとの角の 1/4）の、この高さの部品
					boolean inLeg = !(p.x() >= ge.minX() + ge.fx() / 2 && p.z() >= ge.minZ() + ge.fz() / 2);
					if (inLeg && p.y3() >= lo && p.y3() < hi) {
						Piece w = LegoApi.WORLD.pieceAt(lv, p.x(), p.y3(), p.z());
						if (w != null) {
							LegoApi.WORLD.remove(lv, w);
							n++;
						}
					}
				}
				return n;
			});
			System.out.println("[integ-test] 脚の途中を消した: " + removed + " 個");
			ctx.waitTicks(1);
			shot(ctx, "integ_6_collapse_1");
			ctx.waitTicks(6);
			shot(ctx, "integ_6_collapse_2");
			ctx.waitTicks(10);
			shot(ctx, "integ_6_collapse_3");
			int remain = sp.getServer().computeOnServer(server -> Sites.site(server.overworld()).doneCount());
			System.out.println("[integ-test] 崩れた後の進み具合: " + remain + " / " + totalE);
		}
	}

	/** 建設地を決めて整地を待つ。 */
	private static SiteGeom startSite(ClientGameTestContext ctx, TestSingleplayerContext sp, BlockPos at, String bpId) {
		sp.getServer().runCommand("tp @a " + at.getX() + " 140 " + at.getZ() + " 180 0");
		fly(sp);
		sp.getConnection().waitForChunksDownload(6000);
		ctx.waitTicks(20);
		int sy = sp.getServer().computeOnServer(server -> {
			ServerLevel lv = server.overworld();
			lv.getChunk(at.getX() >> 4, at.getZ() >> 4);
			return lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
		});
		sp.getServer().runCommand("tp @a " + at.getX() + " " + sy + " " + at.getZ() + " 180 0");
		ctx.waitTicks(5);
		sp.getServer().runCommand("execute as @a at @s run lego site " + bpId);
		ctx.waitTicks(5);
		SiteGeom g = sp.getServer().computeOnServer(server -> {
			ServerPlayer p = server.getPlayerList().getPlayers().get(0);
			Sites.Candidate c = Sites.candidate(p);
			return c == null ? null : c.geom();
		});
		if (g == null) throw new AssertionError("候補ができなかった: " + bpId);
		double cx = g.minX() + g.fx() / 2.0, cz = g.minZ() + g.fz() / 2.0;
		look(sp, cx, g.y0() + 40, g.maxZ() + 60, cx, g.y0(), cz);
		sp.getConnection().waitForChunksDownload(6000);
		ctx.waitTicks(20);
		sp.getServer().runCommand("execute as @a run lego confirm");
		sp.getServer().waitFor(server -> {
			Site s = Sites.site(server.overworld());
			return s != null && s.phase == Site.PHASE_GUIDE;
		}, 6000);
		ctx.waitTicks(20);
		return sp.getServer().computeOnServer(server -> Sites.site(server.overworld()).geom);
	}

	/** 設計図の [from, to) 番を、本物の WORLD に順に置く。 */
	private static void placeRange(ServerLevel lv, Site s, int from, int to) {
		for (int i = from; i < to; i++) {
			Piece p = s.pieces.get(i);
			Piece r = LegoApi.WORLD.place(lv, null, p.type(), p.color(), p.x(), p.y3(), p.z(), p.rot());
			if (r == null) throw new AssertionError(s.bp.id() + " の " + (i + 1) + " 番が置けない: " + p);
		}
	}

	/** 置いた数のとおりに進み具合が増えていて、崩れていない。 */
	private static void checkProgress(TestSingleplayerContext sp, int expect, int dummy) {
		int[] got = sp.getServer().computeOnServer(server -> {
			Site s = Sites.site(server.overworld());
			return new int[] {s.doneCount(), s.total()};
		});
		System.out.println("[integ-test] 進み具合 " + got[0] + " / " + got[1] + "（期待 " + expect + "）");
		if (got[0] != expect) throw new AssertionError("進み具合が合わない: " + got[0] + " / 期待 " + expect);
	}

	/** 設計図の正面の向き（世界の X, Z 成分）。 */
	private static int[] front(SiteGeom g) {
		return switch (g.facing()) {
			case 0 -> new int[] {0, 1};
			case 1 -> new int[] {-1, 0};
			case 2 -> new int[] {0, -1};
			default -> new int[] {1, 0};
		};
	}

	private static void settleView(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		sp.getConnection().waitForChunksDownload(6000);
		ctx.waitTicks(30);
		sp.getConnection().waitForChunksRender(6000);
	}

	/** チャットを消して撮る。 */
	private static void shot(ClientGameTestContext ctx, String name) {
		ctx.runOnClient(mc -> mc.gui.hud.getChat().clearMessages(false));
		ctx.waitTicks(2);
		ctx.takeScreenshot(TestScreenshotOptions.of(name));
	}

	private static void fly(TestSingleplayerContext sp) {
		sp.getServer().runOnServer(server -> {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				p.getAbilities().flying = true;
				p.onUpdateAbilities();
			}
		});
	}

	private static void look(TestSingleplayerContext sp, double x, double y, double z, double fx, double fy, double fz) {
		sp.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f facing %.2f %.2f %.2f", x, y, z, fx, fy, fz));
		fly(sp);
	}

	private static void settings(WorldCreationUiState s) {
		s.setSeed("legobuild");
		for (WorldCreationUiState.WorldTypeEntry e : s.getNormalPresetList()) {
			if (e.preset() != null && e.preset().unwrapKey().map(k -> k.equals(WorldPresets.NORMAL)).orElse(false)) {
				s.setWorldType(e);
				break;
			}
		}
		s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
		s.setAllowCommands(true);
	}
}
