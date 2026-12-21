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
import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/** guide の見た目のスクショ（ja_jp）: 草原で site → confirm の前後、ガイド表示中（金閣寺）、HUD。 */
public class GuideShotsClientGameTest implements FabricClientGameTest {
	/** 見比べ用のスクショ名（直す前 before / 後 after）。 */
	private static final String SHOT_TAG = "after";

	@Override
	public void runTest(ClientGameTestContext ctx) {
		java.util.concurrent.CompletableFuture<Void> reload = ctx.computeOnClient(mc -> {
			mc.options.languageCode = "ja_jp";
			mc.getLanguageManager().setSelected("ja_jp");
			return mc.reloadResourcePacks();
		});
		ctx.waitFor(mc -> reload.isDone(), 2400);
		// 前のテストが F1 で HUD を隠したままでも、ここで必ず出す
		ctx.runOnClient(mc -> { if (mc.gui.hud.isHidden()) mc.gui.hud.toggle(); });
		net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave save;
		int[] before = new int[3];
		try (TestSingleplayerContext sp = ctx.worldBuilder().setUseConsistentSettings(false)
				.adjustSettings(GuideShotsClientGameTest::settings).create()) {
			sp.getConnection().waitForChunksDownload(6000);
			ctx.waitTicks(40);
			shot(ctx, "guide_0_spawn");

			String bpId = sp.getServer().computeOnServer(server -> {
				GuideGameTest.FakeWorld.install();
				if (Blueprints.get("kinkakuji") != null) return "kinkakuji";
				Blueprints.register(fallback());
				return "kinkakuji";
			});
			System.out.println("[guide-test] blueprint " + bpId + " / WORLD " + LegoApi.WORLD.getClass().getSimpleName());
			sp.getServer().runCommand("time set 5000");
			sp.getServer().runCommand("weather clear");
			sp.getServer().runCommand("gamemode creative @a");

			// 草原を探して立つ
			BlockPos plains = sp.getServer().computeOnServer(server -> {
				ServerLevel lv = server.overworld();
				BlockPos from = server.getPlayerList().getPlayers().get(0).blockPosition();
				Pair<BlockPos, Holder<Biome>> r = lv.findClosestBiome3d(h -> h.is(Biomes.PLAINS), from.atY(70), 4000, 32, 64);
				return r == null ? from : r.getFirst();
			});
			System.out.println("[guide-test] plains at " + plains);
			sp.getServer().runCommand("tp @a " + plains.getX() + " 140 " + plains.getZ() + " 180 0");
			fly(sp);
			sp.getConnection().waitForChunksDownload(6000);
			ctx.waitTicks(20);
			int sy = sp.getServer().computeOnServer(server -> {
				ServerLevel lv = server.overworld();
				lv.getChunk(plains.getX() >> 4, plains.getZ() >> 4);
				return lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, plains.getX(), plains.getZ());
			});
			sp.getServer().runCommand("tp @a " + plains.getX() + " " + sy + " " + plains.getZ() + " 180 0");
			ctx.waitTicks(5);
			sp.getServer().runCommand("execute as @a at @s run lego site " + bpId);
			ctx.waitTicks(5);
			SiteGeom g = sp.getServer().computeOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().get(0);
				Sites.Candidate c = Sites.candidate(p);
				return c == null ? null : c.geom();
			});
			if (g == null) throw new AssertionError("候補ができなかった");
			double cx = g.minX() + g.fx() / 2.0, cz = g.minZ() + g.fz() / 2.0;
			double r = Math.max(g.fx(), g.fz());
			// 全体が見える高い所から（プレイヤーの後ろ上）
			view(sp, cx, g.y0() + 0.45 * r + 8, g.maxZ() + 0.7 * r + 10, cx, g.y0(), cz);
			sp.getConnection().waitForChunksDownload(6000);
			ctx.waitTicks(40);
			sp.getConnection().waitForChunksRender(6000);
			shot(ctx, "guide_1_site");
			// 候補を回す → 全体像も回る（撮ったら元の向きに戻す）
			sp.getServer().runCommand("execute as @a run lego rotate");
			ctx.waitTicks(10);
			shot(ctx, "guide_1b_site_rotated");
			for (int k = 0; k < 3; k++) sp.getServer().runCommand("execute as @a run lego rotate");
			ctx.waitTicks(10);

			sp.getServer().runCommand("execute as @a run lego confirm");
			sp.getServer().waitFor(server -> {
				Site s = Sites.site(server.overworld());
				return s != null && s.phase == Site.PHASE_GUIDE;
			}, 4000);
			ctx.waitTicks(40);
			sp.getConnection().waitForChunksRender(6000);
			shot(ctx, "guide_2_flattened");
			// 横からも
			view(sp, g.maxX() + 0.6 * r + 10, g.y0() + 0.3 * r + 5, cz + 0.3 * r, cx, g.y0(), cz);
			ctx.waitTicks(40);
			sp.getConnection().waitForChunksRender(6000);
			shot(ctx, "guide_2b_flattened_side");
			// 床の角から帯へのつながり（低い所から）
			view(sp, g.maxX() + 12, g.y0() + 5, g.maxZ() + 12, g.maxX() - 2, g.y0(), g.maxZ() - 2);
			ctx.waitTicks(30);
			sp.getConnection().waitForChunksRender(6000);
			shot(ctx, "guide_2c_flattened_corner");

			// 1/3 ほど組み、次の部品がこげ茶（屋根の段）になるまで進める
			Piece next = sp.getServer().computeOnServer(server -> {
				ServerLevel lv = server.overworld();
				Site s = Sites.site(lv);
				int n = s.total() / 3;
				int i = 0;
				for (; i < n; i++) {
					Piece p = s.pieces.get(i);
					LegoApi.WORLD.place(lv, null, p.type(), p.color(), p.x(), p.y3(), p.z(), p.rot());
				}
				for (; i < s.total() && s.next() < s.total() && s.pieces.get(s.next()).color() != LegoColor.DARK_BROWN; i++) {
					Piece p = s.pieces.get(i);
					LegoApi.WORLD.place(lv, null, p.type(), p.color(), p.x(), p.y3(), p.z(), p.rot());
				}
				System.out.println("[guide-test] built " + s.doneCount() + " / " + s.total() + " next " + s.next());
				return s.next() < s.total() ? s.pieces.get(s.next()) : null;
			});
			view(sp, cx + 0.2 * r, g.y0() + 0.35 * r + 6, g.maxZ() + 0.45 * r + 6, cx, g.y0() + 3, cz);
			ctx.waitTicks(40);
			sp.getConnection().waitForChunksRender(6000);
			shot(ctx, "guide_3_guide");
			if (next != null) {
				double nx = next.x() + next.sx() / 2.0, ny = next.y3() / 3.0, nz = next.z() + next.sz() / 2.0;
				// 近く・中くらい・遠く（約 40 ブロック）から、次の部品を見る
				double[][] cams = {{5, 5, 6}, {12, 10, 14}, {24, 18, 28}};
				String[] names = {"near", "mid", "far"};
				for (int k = 0; k < 3; k++) {
					view(sp, nx + cams[k][0], ny + cams[k][1], nz + cams[k][2], nx, ny, nz);
					ctx.waitTicks(30);
					sp.getConnection().waitForChunksRender(6000);
					shot(ctx, "guide_4_" + SHOT_TAG + "_" + names[k]);
				}
				// 表示範囲（G）: 同じ位置から 段ごと／1個ずつ／全部、それに 全部＋くっきり（V）と 非表示
				view(sp, cx + 0.2 * r, g.y0() + 0.35 * r + 8, g.maxZ() + 0.45 * r + 10, cx, g.y0() + 4, cz);
				ctx.waitTicks(30);
				sp.getConnection().waitForChunksRender(6000);
				String[] scopes = {"layer", "single", "all"};
				for (int k = 0; k < 3; k++) {
					int kk = k;
					ctx.runOnClient(mc -> amaguri.lego.guide.client.GuideClient.setScope(kk, false));
					ctx.waitTicks(5);
					shot(ctx, "guide_7_scope_" + scopes[k]);
				}
				ctx.runOnClient(mc -> amaguri.lego.guide.client.GuideClient.setScope(2, true));
				ctx.waitTicks(5);
				shot(ctx, "guide_7_scope_all_vivid");
				// キー G で一周して非表示 → 段ごとに戻る
				ctx.runOnClient(mc -> amaguri.lego.guide.client.GuideClient.setScope(0, false));
				for (int k = 0; k < 3; k++) ctx.getInput().pressKey(amaguri.lego.guide.client.GuideClient.toggleKey());
				ctx.waitTicks(5);
				shot(ctx, "guide_7_scope_hidden_by_key");
				ctx.getInput().pressKey(amaguri.lego.guide.client.GuideClient.toggleKey());
				ctx.waitTicks(5);
				// 次の部品の矢印 あり／なし（同じ位置から、/lego mode arrow）
				view(sp, nx + 8, ny + 7, nz + 9, nx, ny, nz);
				ctx.waitTicks(30);
				sp.getConnection().waitForChunksRender(6000);
				sp.getServer().runCommand("lego mode arrow on");
				ctx.waitTicks(10);
				shot(ctx, "guide_9_arrow_on");
				sp.getServer().runCommand("lego mode arrow off");
				ctx.waitTicks(10);
				shot(ctx, "guide_9_arrow_off");
				sp.getServer().runCommand("lego mode arrow on");
				ctx.waitTicks(5);
			}
			// 保存→読み直しの前の様子
			int[] b = sp.getServer().computeOnServer(server -> {
				Site s = Sites.site(server.overworld());
				return new int[] {s.total(), s.doneCount(), s.next()};
			});
			System.arraycopy(b, 0, before, 0, 3);
			save = sp.getWorldSave();
		}
		// ワールドを開き直して、建設地と進み具合が戻るか
		try (TestSingleplayerContext sp = save.open()) {
			sp.getConnection().waitForChunksDownload(6000);
			ctx.waitTicks(40);
			int[] after = sp.getServer().computeOnServer(server -> {
				Site s = Sites.site(server.overworld());
				return s == null ? null : new int[] {s.total(), s.doneCount(), s.next()};
			});
			System.out.println("[guide-test] 読み直し: 前 " + java.util.Arrays.toString(before) + " 後 " + java.util.Arrays.toString(after));
			if (after == null || !java.util.Arrays.equals(before, after)) {
				throw new AssertionError("読み直しで建設地・進み具合が戻らない: " + java.util.Arrays.toString(before) + " → "
						+ java.util.Arrays.toString(after));
			}
			ctx.waitTicks(20);
			sp.getConnection().waitForChunksRender(6000);
			shot(ctx, "guide_5_reloaded");

			// エッフェル塔を「全部」で（整地なしで横に置き、1/3 組む）
			SiteGeom eg = sp.getServer().computeOnServer(server -> {
				ServerLevel lv = server.overworld();
				Sites.remove(lv);
				Blueprint ebp = Blueprints.get("eiffel");
				if (ebp == null) return null;
				ServerPlayer pl = server.getPlayerList().getPlayers().get(0);
				int ex = pl.blockPosition().getX() - 80, ez = pl.blockPosition().getZ();
				lv.getChunk(ex >> 4, ez >> 4);
				int ey = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, ex, ez) + 1;
				SiteGeom sg = SiteGeom.of(ebp, 0, ex, ey, ez);
				Site es = Sites.startWithoutFlatten(lv, ebp, sg);
				int n = es.total() / 3;
				for (int i = 0; i < n; i++) {
					Piece p = es.pieces.get(i);
					LegoApi.WORLD.place(lv, null, p.type(), p.color(), p.x(), p.y3(), p.z(), p.rot());
				}
				return sg;
			});
			if (eg != null) {
				ctx.runOnClient(mc -> amaguri.lego.guide.client.GuideClient.setScope(2, false));
				double ex = eg.minX() + eg.fx() / 2.0, ez = eg.minZ() + eg.fz() / 2.0;
				view(sp, ex + 34, eg.y0() + 30, ez + 62, ex, eg.y0() + 28, ez);
				sp.getConnection().waitForChunksDownload(6000);
				ctx.waitTicks(60);
				sp.getConnection().waitForChunksRender(6000);
				shot(ctx, "guide_8_eiffel_all");
				ctx.runOnClient(mc -> amaguri.lego.guide.client.GuideClient.setScope(0, false));
			}
		}
	}

	/** チャットを消して大きめに撮る。 */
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

	private static void view(TestSingleplayerContext sp, double x, double y, double z, double fx, double fy, double fz) {
		sp.getServer().runCommand(String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f facing %.2f %.2f %.2f", x, y, z, fx, fy, fz));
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

	/** 金閣寺がこのブランチのデータパックに無いときの代わり（2026-12-20 時点の kinkakuji.json を gzip+base64 で持つ）。 */
	static Blueprint fallback() {
		try {
			byte[] gz = java.util.Base64.getDecoder().decode(KINKAKUJI_GZ);
			try (java.io.InputStream in = new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(gz))) {
				return Blueprint.read(in);
			}
		} catch (java.io.IOException e) {
			throw new RuntimeException(e);
		}
	}

	private static final String KINKAKUJI_GZ =
			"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" +
			"K/q4e5VSeUPHb4h887v/+uZf+c+pLtq1AAA=";
}
