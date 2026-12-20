package amaguri.lego.test;

import amaguri.lego.api.LegoApi;
import amaguri.lego.core.LegoColor;
import amaguri.lego.core.Piece;
import amaguri.lego.core.PieceType;
import amaguri.lego.fn.FnBlocks;
import amaguri.lego.fn.LegoFurnaceBlock;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/**
 * fn のスクショ（ja_jp）: 6 種を並べた所、レゴの家の中に置いた所、ドアの開け閉め、夜のたいまつ、浮かせたチェストが崩れる所。
 */
public class FnShotsClientGameTest implements FabricClientGameTest {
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
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			sp.getConnection().waitForChunksDownload(6000);
			ctx.waitTicks(40);
			sp.getServer().runCommand("time set 6000");
			sp.getServer().runCommand("weather clear");
			sp.getServer().runCommand("gamemode creative @a");

			// ---- 6 種を並べる（南向き = カメラ側が正面） ----
			int[] o = sp.getServer().computeOnServer(server -> {
				ServerPlayer pl = server.getPlayerList().getPlayers().get(0);
				ServerLevel lv = pl.level();
				BlockPos f = pl.blockPosition();
				// 他のテストの仮の描画（world のテストが残す箱）と重ならないよう、スポーンから離す
				BlockPos O = new BlockPos(f.getX() + 60, f.getY() - 1, f.getZ() - 12);
				for (int dx = 0; dx < 15; dx++) for (int dz = 0; dz < 4; dz++) LegoApi.WORLD.placeBaseplate(lv, O.offset(dx, 0, dz));
				BlockPos r = O.offset(0, 1, 1);
				set(lv, r.offset(1, 0, 1), FnBlocks.CHEST.defaultBlockState().setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, Direction.SOUTH));
				set(lv, r.offset(3, 0, 1), FnBlocks.CRAFTING_TABLE.defaultBlockState());
				set(lv, r.offset(5, 0, 1), FnBlocks.FURNACE.defaultBlockState().setValue(LegoFurnaceBlock.FACING, Direction.SOUTH).setValue(LegoFurnaceBlock.LIT, true));
				bed(lv, r.offset(7, 0, 1), Direction.NORTH);
				door(lv, r.offset(9, 0, 1), Direction.NORTH, false);
				set(lv, r.offset(11, 0, 1), FnBlocks.TORCH.defaultBlockState());
				// 比べる用の 1x1 のレゴブロック（同じ列の右端）
				LegoApi.WORLD.place(lv, null, T("brick_1x1"), LegoColor.RED, r.getX() + 13, r.getY() * 3, r.getZ() + 1, 0);
				return new int[] {O.getX(), O.getY(), O.getZ()};
			});
			int ox = o[0], oy = o[1], oz = o[2];
			ctx.getInput().pressKey(opt -> opt.keyToggleGui); // F1: 手と HUD を隠す
			look(sp, ox + 7.5, oy + 3.6, oz + 8.5, ox + 7.5, oy + 1.2, oz + 2.5);
			settle(ctx, sp);
			shot(ctx, "fn_1_lineup");
			// 外形が揃っているか: 真横から遠くの望遠（正射影に近い）と、斜め
			ctx.runOnClient(mc -> mc.options.fov().set(30));
			look(sp, ox + 7.5, oy + 1.55, oz + 34.5, ox + 7.5, oy + 1.55, oz + 2.5);
			settle(ctx, sp);
			shot(ctx, "fn_1_lineup_side");
			look(sp, ox + 22.5, oy + 6.5, oz + 20.5, ox + 7.5, oy + 1.2, oz + 2.5);
			settle(ctx, sp);
			shot(ctx, "fn_1_lineup_diag");
			ctx.runOnClient(mc -> mc.options.fov().set(70));
			look(sp, ox + 3.5, oy + 2.6, oz + 4.5, ox + 3.5, oy + 1.4, oz + 1.5);
			settle(ctx, sp);
			shot(ctx, "fn_1_lineup_close");
			look(sp, ox + 9.5, oy + 2.6, oz + 5.0, ox + 9.5, oy + 1.4, oz + 2.0);
			settle(ctx, sp);
			shot(ctx, "fn_1_lineup_close2");
			// 基礎板のポッチを近くから（lego_cell と同じ円柱に見えるか）
			look(sp, ox + 1.5, oy + 2.1, oz + 5.2, ox + 1.5, oy + 1.05, oz + 3.0);
			settle(ctx, sp);
			shot(ctx, "fn_7_baseplate_close");

			// ---- レゴの家（屋根なし）の中に置く ----
			int[] h = sp.getServer().computeOnServer(server -> {
				ServerPlayer pl = server.getPlayerList().getPlayers().get(0);
				ServerLevel lv = pl.level();
				BlockPos H = new BlockPos(ox + 20, oy, oz);
				for (int dx = 0; dx < 9; dx++) for (int dz = 0; dz < 7; dz++) LegoApi.WORLD.placeBaseplate(lv, H.offset(dx, 0, dz));
				int y0 = (H.getY() + 1) * 3;
				for (int layer = 0; layer < 3; layer++) {
					for (int dx = 0; dx < 9; dx++) {
						for (int dz = 0; dz < 7; dz++) {
							boolean edge = dx == 0 || dx == 8 || dz == 0 || dz == 6;
							if (!edge) continue;
							if (dz == 6 && dx == 4 && layer < 2) continue; // 戸口
							if (dz == 6 && dx >= 3 && dx <= 5 && layer == 2) continue; // 戸口の上は 1x3 で渡す
							LegoColor c = (dx == 0 || dx == 8) && (dz == 0 || dz == 6) ? LegoColor.RED : layer == 2 ? LegoColor.TAN : LegoColor.WHITE;
							LegoApi.WORLD.place(lv, null, T("brick_1x1"), c, H.getX() + dx, y0 + 3 * layer, H.getZ() + dz, 0);
						}
					}
				}
				LegoApi.WORLD.place(lv, null, T("brick_1x3"), LegoColor.TAN, H.getX() + 3, y0 + 6, H.getZ() + 6, 1);
				BlockPos in = H.above();
				set(lv, in.offset(1, 0, 1), FnBlocks.CHEST.defaultBlockState().setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, Direction.SOUTH));
				set(lv, in.offset(2, 0, 1), FnBlocks.CRAFTING_TABLE.defaultBlockState());
				set(lv, in.offset(3, 0, 1), FnBlocks.FURNACE.defaultBlockState().setValue(LegoFurnaceBlock.FACING, Direction.SOUTH).setValue(LegoFurnaceBlock.LIT, true));
				bed(lv, in.offset(7, 0, 2), Direction.NORTH);
				door(lv, in.offset(4, 0, 6), Direction.NORTH, false);
				set(lv, in.offset(1, 0, 5), FnBlocks.TORCH.defaultBlockState());
				// 北の壁（レゴ）に付けたたいまつ
				BlockState wt = FnBlocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.SOUTH);
				boolean ok = wt.canSurvive(lv, in.offset(5, 1, 1));
				System.out.println("[fn-test] レゴの壁にたいまつを付けられる: " + ok);
				set(lv, in.offset(5, 1, 1), ok ? wt : FnBlocks.TORCH.defaultBlockState());
				// チェストの上にもレゴ
				LegoApi.WORLD.place(lv, null, T("plate_1x1"), LegoColor.BLUE, in.getX() + 1, (in.getY() + 1) * 3, in.getZ() + 1, 0);
				int fn = 0;
				for (Piece p : LegoApi.WORLD.structure(lv).pieces()) if (p.type().isFunctional()) fn++;
				return new int[] {H.getX(), H.getY(), H.getZ(), fn};
			});
			System.out.println("[fn-test] 構造の中の機能ブロック: " + h[3]);
			if (h[3] < 8) throw new AssertionError("機能ブロックが部品になっていない: " + h[3]);
			int hx = h[0], hy = h[1], hz = h[2];
			look(sp, hx + 4.5, hy + 9.5, hz + 12.5, hx + 4.5, hy + 1.0, hz + 3.0);
			settle(ctx, sp);
			shot(ctx, "fn_2_house");
			look(sp, hx + 4.5, hy + 7.5, hz + 5.5, hx + 2.5, hy + 1.0, hz + 1.5);
			settle(ctx, sp);
			shot(ctx, "fn_2_house_inside");

			// ---- ドアの開け閉め（外から） ----
			look(sp, hx + 4.5, hy + 2.6, hz + 10.5, hx + 4.5, hy + 2.0, hz + 6.5);
			settle(ctx, sp);
			shot(ctx, "fn_3_door_closed");
			sp.getServer().runOnServer(server -> {
				ServerLevel lv = server.getPlayerList().getPlayers().get(0).level();
				BlockPos d = new BlockPos(hx + 4, hy + 1, hz + 6);
				BlockState s = lv.getBlockState(d);
				((DoorBlock) s.getBlock()).setOpen(null, lv, s, d, true);
			});
			ctx.waitTicks(5);
			boolean open = sp.getServer().computeOnServer(server -> {
				ServerLevel lv = server.getPlayerList().getPlayers().get(0).level();
				return lv.getBlockState(new BlockPos(hx + 4, hy + 1, hz + 6)).getValue(DoorBlock.OPEN);
			});
			if (!open) throw new AssertionError("ドアが開かない");
			settle(ctx, sp);
			shot(ctx, "fn_4_door_open");

			// ---- 夜のたいまつ ----
			sp.getServer().runCommand("time set 18000");
			look(sp, hx + 4.5, hy + 8.5, hz + 11.5, hx + 4.5, hy + 1.0, hz + 3.0);
			settle(ctx, sp);
			shot(ctx, "fn_5_night_torch");
			look(sp, hx + 4.5, hy + 4.5, hz + 4.8, hx + 4.0, hy + 1.2, hz + 1.5);
			settle(ctx, sp);
			shot(ctx, "fn_5b_night_torch_close");
			sp.getServer().runCommand("time set 6000");

			// ---- 浮かせたチェストが崩れる ----
			look(sp, ox + 6.5, oy + 4.5, oz + 9.5, ox + 6.5, oy + 3.0, oz + 1.5);
			settle(ctx, sp);
			sp.getServer().runOnServer(server -> {
				ServerLevel lv = server.getPlayerList().getPlayers().get(0).level();
				set(lv, new BlockPos(ox + 6, oy + 5, oz + 2), FnBlocks.CHEST.defaultBlockState());
			});
			ctx.waitTicks(3);
			shot(ctx, "fn_6_collapse");
		}
	}

	private static void set(ServerLevel lv, BlockPos p, BlockState s) {
		lv.setBlock(p, s, Block.UPDATE_ALL);
	}

	/** ベッド（足の位置 foot、頭は facing 側）。 */
	private static void bed(ServerLevel lv, BlockPos foot, Direction facing) {
		BlockState b = FnBlocks.BED.defaultBlockState().setValue(BedBlock.FACING, facing);
		set(lv, foot, b.setValue(BedBlock.PART, BedPart.FOOT));
		set(lv, foot.relative(facing), b.setValue(BedBlock.PART, BedPart.HEAD));
	}

	private static void door(ServerLevel lv, BlockPos lower, Direction facing, boolean open) {
		BlockState s = FnBlocks.DOOR.defaultBlockState().setValue(DoorBlock.FACING, facing).setValue(DoorBlock.OPEN, open);
		set(lv, lower, s.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
		set(lv, lower.above(), s.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
	}

	private static void look(TestSingleplayerContext sp, double x, double y, double z, double fx, double fy, double fz) {
		sp.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f facing %.2f %.2f %.2f", x, y, z, fx, fy, fz));
		sp.getServer().runOnServer(server -> {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				p.getAbilities().flying = true;
				p.onUpdateAbilities();
			}
		});
	}

	private static void settle(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		sp.getConnection().waitForChunksDownload(6000);
		ctx.waitTicks(20);
		sp.getConnection().waitForChunksRender(6000);
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		ctx.runOnClient(mc -> mc.gui.hud.getChat().clearMessages(false));
		ctx.waitTicks(2);
		ctx.takeScreenshot(TestScreenshotOptions.of(name));
	}
}
