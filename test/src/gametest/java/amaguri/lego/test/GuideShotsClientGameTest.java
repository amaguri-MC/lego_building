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
	@Override
	public void runTest(ClientGameTestContext ctx) {
		java.util.concurrent.CompletableFuture<Void> reload = ctx.computeOnClient(mc -> {
			mc.options.languageCode = "ja_jp";
			mc.getLanguageManager().setSelected("ja_jp");
			return mc.reloadResourcePacks();
		});
		ctx.waitFor(mc -> reload.isDone(), 2400);
		try (TestSingleplayerContext sp = ctx.worldBuilder().setUseConsistentSettings(false)
				.adjustSettings(GuideShotsClientGameTest::settings).create()) {
			sp.getConnection().waitForChunksDownload(6000);
			ctx.waitTicks(40);
			ctx.takeScreenshot("guide_0_spawn");

			String bpId = sp.getServer().computeOnServer(server -> {
				GuideGameTest.FakeWorld.install();
				if (Blueprints.get("kinkakuji") != null) return "kinkakuji";
				Blueprints.register(fallback());
				return "guide_sample";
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
			// 全体が見える高い所から（プレイヤーの後ろ上）
			view(sp, cx, g.y0() + 22, g.maxZ() + 26, cx, g.y0() + 2, cz);
			sp.getConnection().waitForChunksDownload(6000);
			ctx.waitTicks(40);
			sp.getConnection().waitForChunksRender(6000);
			ctx.takeScreenshot("guide_1_site");

			sp.getServer().runCommand("execute as @a run lego confirm");
			sp.getServer().waitFor(server -> {
				Site s = Sites.site(server.overworld());
				return s != null && s.phase == Site.PHASE_GUIDE;
			}, 4000);
			ctx.waitTicks(40);
			sp.getConnection().waitForChunksRender(6000);
			ctx.takeScreenshot("guide_2_flattened");
			// 横からも
			view(sp, g.maxX() + 22, g.y0() + 14, cz + 6, cx, g.y0(), cz);
			ctx.waitTicks(40);
			sp.getConnection().waitForChunksRender(6000);
			ctx.takeScreenshot("guide_2b_flattened_side");

			// 4 割ほど組んだところ
			Piece next = sp.getServer().computeOnServer(server -> {
				ServerLevel lv = server.overworld();
				Site s = Sites.site(lv);
				int n = s.total() * 2 / 5;
				for (int i = 0; i < n; i++) {
					Piece p = s.pieces.get(i);
					LegoApi.WORLD.place(lv, null, p.type(), p.color(), p.x(), p.y3(), p.z(), p.rot());
				}
				System.out.println("[guide-test] built " + s.doneCount() + " / " + s.total() + " next " + s.next());
				return s.next() < s.total() ? s.pieces.get(s.next()) : null;
			});
			view(sp, cx + 4, g.y0() + 16, g.maxZ() + 16, cx, g.y0() + 4, cz);
			ctx.waitTicks(40);
			sp.getConnection().waitForChunksRender(6000);
			ctx.takeScreenshot("guide_3_guide");
			if (next != null) {
				double nx = next.x() + next.sx() / 2.0, ny = next.y3() / 3.0, nz = next.z() + next.sz() / 2.0;
				view(sp, nx + 5, ny + 5, nz + 6, nx, ny, nz);
				ctx.waitTicks(30);
				sp.getConnection().waitForChunksRender(6000);
				ctx.takeScreenshot("guide_4_next_hud");
			}
		}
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

	/** 金閣寺がこのブランチに無いときの代わり（小さな 3 層の塔）。 */
	static Blueprint fallback() {
		List<Piece> ps = new ArrayList<>();
		int id = 0;
		int n = 16;
		for (int x = 0; x < n; x += 2) for (int z = 0; z < n; z += 4)
			ps.add(new Piece(id++, PieceType.byId("brick_2x4"), LegoColor.LIGHT_GRAY, x, 0, z, 0));
		LegoColor[] wall = {LegoColor.TAN, LegoColor.TAN, LegoColor.GOLD, LegoColor.GOLD, LegoColor.GOLD};
		for (int l = 0; l < wall.length; l++) {
			int y3 = 3 + l * 3;
			int a = 2 + (l >= 2 ? 2 : 0), b = n - 3 - (l >= 2 ? 2 : 0);
			for (int x = a; x <= b; x++) {
				ps.add(new Piece(id++, PieceType.byId("brick_1x1"), wall[l], x, y3, a, 0));
				ps.add(new Piece(id++, PieceType.byId("brick_1x1"), wall[l], x, y3, b, 0));
			}
			for (int z = a + 1; z < b; z++) {
				ps.add(new Piece(id++, PieceType.byId("brick_1x1"), wall[l], a, y3, z, 0));
				ps.add(new Piece(id++, PieceType.byId("brick_1x1"), wall[l], b, y3, z, 0));
			}
		}
		for (int x = 1; x < n - 1; x += 2) for (int z = 1; z < n - 1; z += 2)
			ps.add(new Piece(id++, PieceType.byId("plate_2x2"), LegoColor.DARK_BROWN, x, 18, z, 0));
		return new Blueprint("guide_sample", "見本の塔", n, 19, n, ps);
	}
}
