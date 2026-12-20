package amaguri.lego.test;

import amaguri.lego.api.LegoApi;
import amaguri.lego.core.LegoColor;
import amaguri.lego.core.Piece;
import amaguri.lego.core.PieceType;
import amaguri.lego.world.LegoWorldImpl;
import amaguri.lego.world.client.BoxDraw;
import amaguri.lego.world.client.DebrisClient;
import amaguri.lego.world.client.WorldClient;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 見た目のスクショ（ja_jp）: 置く予告 → 置く → 崩れて飛び散る（連写）→ アイテムに戻る。
 * このブランチには cell 担当の描画が無いので、置いた部品はテストの中だけの仮の描画（箱＋ポッチ）で見せる。
 */
public class WorldShotsClientGameTest implements FabricClientGameTest {
	private static volatile List<Piece> snap = List.of();
	private static volatile ServerLevel stage;
	private static boolean hooked;

	private static PieceType T(String id) {
		return PieceType.byId(id);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		java.util.concurrent.CompletableFuture<Void> reload = ctx.computeOnClient(mc -> {
			mc.options.languageCode = "ja_jp";
			mc.getLanguageManager().setSelected("ja_jp");
			return mc.reloadResourcePacks();
		});
		ctx.waitFor(mc -> reload.isDone(), 2400);
		WorldGameTest.ensureCells();
		ctx.runOnClient(mc -> hook());
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			sp.getConnection().waitForChunksDownload(6000);
			ctx.waitTicks(40);
			ctx.takeScreenshot("world_0_spawn");

			// 舞台: プレイヤーの前（南向きに見る側）に基礎板を敷いて、2 本の柱と橋を組む（払った部品として置く）
			int[] o = sp.getServer().computeOnServer(server -> {
				ServerPlayer pl = server.getPlayerList().getPlayers().get(0);
				ServerLevel lvl = pl.level();
				stage = lvl;
				pl.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
				BlockPos f = pl.blockPosition();
				BlockPos O = new BlockPos(f.getX() - 4, f.getY() - 1, f.getZ() - 16);
				for (int dx = 0; dx < 10; dx++) for (int dz = 0; dz < 7; dz++) LegoApi.WORLD.placeBaseplate(lvl, O.offset(dx, 0, dz));
				int y0 = (O.getY() + 1) * 3;
				LegoWorldImpl w = LegoWorldImpl.INSTANCE;
				int x = O.getX(), z = O.getZ() + 2;
				for (int k = 0; k < 5; k++) {
					LegoColor c = k % 2 == 0 ? LegoColor.LIGHT_GRAY : LegoColor.DARK_GRAY;
					w.placeInternal(lvl, null, T("brick_2x2"), c, x, y0 + 3 * k, z, 0, true);
					w.placeInternal(lvl, null, T("brick_2x2"), c, x + 6, y0 + 3 * k, z, 0, true);
				}
				w.placeInternal(lvl, null, T("brick_2x4"), LegoColor.BLUE, x, y0 + 15, z, 1, true);
				w.placeInternal(lvl, null, T("brick_2x4"), LegoColor.BLUE, x + 4, y0 + 15, z, 1, true);
				w.placeInternal(lvl, null, T("plate_2x4"), LegoColor.YELLOW, x + 2, y0 + 18, z, 1, true);
				w.placeInternal(lvl, null, T("plate_2x2"), LegoColor.YELLOW, x, y0 + 18, z, 0, true);
				w.placeInternal(lvl, null, T("plate_2x2"), LegoColor.YELLOW, x + 6, y0 + 18, z, 0, true);
				LegoColor[] top = {LegoColor.RED, LegoColor.ORANGE, LegoColor.YELLOW, LegoColor.GREEN, LegoColor.BLUE,
						LegoColor.LIGHT_BLUE, LegoColor.WHITE, LegoColor.BLACK};
				for (int i = 0; i < 8; i++) w.placeInternal(lvl, null, T("brick_1x2"), top[i], x + i, y0 + 19, z, 0, true);
				// 左手前に小さな家
				w.placeInternal(lvl, null, T("brick_2x4"), LegoColor.TAN, O.getX() + 6, y0, O.getZ() + 5, 1, true);
				w.placeInternal(lvl, null, T("slope_4x2"), LegoColor.RED, O.getX() + 6, y0 + 3, O.getZ() + 5, 2, true);
				// 橋の下にアーチ
				w.placeInternal(lvl, null, T("arch_1x4"), LegoColor.DARK_RED, O.getX() + 2, y0, O.getZ() + 2, 1, true);
				// 橋の上にもスロープ（崩れて飛ぶ）
				w.placeInternal(lvl, null, T("slope_2x2"), LegoColor.GREEN, x + 3, y0 + 22, z, 2, true);
				pl.setItemInHand(InteractionHand.MAIN_HAND, LegoApi.PIECES.stack(T("brick_2x4"), LegoColor.RED, 16));
				// 全体を見る台
				lvl.setBlock(new BlockPos(O.getX() + 5, O.getY() + 3, O.getZ() + 16), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
				return new int[] {O.getX(), O.getY(), O.getZ(), y0};
			});
			int ox = o[0], oy = o[1], oz = o[2];
			sp.getServer().runCommand("time set 6000");
			sp.getServer().runCommand("weather clear");
			String overview = String.format("tp @a %d.5 %d %d.5 facing %d %d %d", ox + 5, oy + 4, oz + 16, ox + 4, oy + 3, oz + 3);
			sp.getServer().runCommand(overview);
			ctx.getInput().pressKey(opt -> opt.keyToggleGui); // F1: 手と HUD を隠す
			ctx.waitTicks(10);
			sp.getConnection().waitForChunksRender(6000);
			ctx.takeScreenshot("world_1_built");

			// 予告: 近づいて手前の基礎板を狙う
			sp.getServer().runCommand(String.format("tp @a %d.5 %d %d.5", ox + 3, oy + 1, oz + 9));
			ctx.waitTicks(5);
			ctx.getInput().lookAt(new BlockPos(ox + 3, oy, oz + 5));
			ctx.waitTicks(3);
			WorldClient.Preview pv = ctx.computeOnClient(WorldClient::preview);
			System.out.println("[world-test] preview " + pv);
			ctx.takeScreenshot("world_2_preview");
			ctx.getInput().pressKey(WorldClient.ROTATE);
			ctx.waitTicks(3);
			System.out.println("[world-test] preview(rot) " + ctx.computeOnClient(WorldClient::preview));
			ctx.takeScreenshot("world_3_preview_rot");

			// 置く（右クリック）
			int before = sp.getServer().computeOnServer(s -> LegoApi.WORLD.structure(stage).size());
			ctx.getInput().pressMouse(1);
			ctx.waitTicks(4);
			int after = sp.getServer().computeOnServer(s -> LegoApi.WORLD.structure(stage).size());
			System.out.println("[world-test] place: " + before + " -> " + after);
			if (after != before + 1) throw new AssertionError("右クリックで部品が置かれていない: " + before + " -> " + after);
			ctx.takeScreenshot("world_4_placed");

			// 崩す: 右の柱の一番下を消す → 橋ごと折れて飛び散る
			sp.getServer().runCommand(overview);
			ctx.waitTicks(5);
			int paidBefore = sp.getServer().computeOnServer(s -> {
				int n = 0;
				for (Piece p : LegoApi.WORLD.structure(stage).pieces()) if (LegoWorldImpl.INSTANCE.isPaid(stage, p)) n++;
				return n;
			});
			sp.getServer().runOnServer(s -> {
				Piece bottom = LegoApi.WORLD.pieceAt(stage, ox + 6, o[3], oz + 2);
				LegoWorldImpl.INSTANCE.breakPiece(stage, null, bottom);
			});
			int[] waits = {2, 3, 4, 5, 7};
			String[] names = {"a", "b", "c", "d", "e"};
			for (int i = 0; i < waits.length; i++) {
				ctx.waitTicks(waits[i]);
				System.out.println("[world-test] collapse " + names[i] + " debris=" + ctx.computeOnClient(mc -> DebrisClient.activeCount()));
				ctx.takeScreenshot("world_5_collapse_" + names[i]);
			}
			ctx.waitTicks(25);
			ctx.takeScreenshot("world_6_items");

			// アイテムの数: 払った部品は 1 個ずつ戻る（柱の一番下は壊した分の 1 個）
			int[] res = sp.getServer().computeOnServer(s -> {
				int paidNow = 0;
				for (Piece p : LegoApi.WORLD.structure(stage).pieces()) if (LegoWorldImpl.INSTANCE.isPaid(stage, p)) paidNow++;
				int items = 0;
				AABB box = new AABB(new BlockPos(ox + 4, oy, oz + 3)).inflate(32, 32, 32);
				for (ItemEntity e : stage.getEntitiesOfClass(ItemEntity.class, box)) {
					if (LegoApi.PIECES.type(e.getItem()) != null) items += e.getItem().getCount();
				}
				return new int[] {paidNow, items};
			});
			System.out.println("[world-test] paid before=" + paidBefore + " after=" + res[0] + " items=" + res[1]);
			if (paidBefore - res[0] != res[1]) {
				throw new AssertionError("アイテムの数が合わない: 消えた払った部品 " + (paidBefore - res[0]) + " / アイテム " + res[1]);
			}
			if (res[1] < 10) throw new AssertionError("崩れた数が少ない: " + res[1]);
		}
	}

	/** テストの中だけの仮の描画（cell 担当の描画の代わり）と、サーバーの部品の写し。 */
	private static void hook() {
		if (hooked) return;
		hooked = true;
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			ServerLevel l = stage;
			if (l != null && LegoApi.WORLD != null) snap = new ArrayList<>(LegoApi.WORLD.structure(l).pieces());
		});
		LevelRenderEvents.BEFORE_TRANSLUCENT_TERRAIN.register(rc -> {
			List<Piece> ps = snap;
			if (ps.isEmpty()) return;
			CameraRenderState cam = rc.levelState().cameraRenderState;
			if (cam == null || cam.pos == null) return;
			Vec3 c = cam.pos;
			PoseStack pose = rc.poseStack();
			pose.pushPose();
			rc.submitNodeCollector().submitCustomGeometry(pose, RenderTypes.debugFilledBox(), (p, vc) -> {
				for (Piece q : ps) {
					float cx = (float) (q.x() + q.sx() / 2.0 - c.x);
					float cy = (float) (q.y3() / 3.0 + q.h() / 6.0 - c.y);
					float cz = (float) (q.z() + q.sz() / 2.0 - c.z);
					BoxDraw.piece(vc, p, cx, cy, cz, null, q.type(), q.rot(), 0.995f, 0xFF000000 | q.color().rgb());
				}
			});
			pose.popPose();
		});
	}
}
