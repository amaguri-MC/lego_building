package amaguri.lego.test;

import amaguri.lego.api.LegoApi;
import amaguri.lego.core.LegoColor;
import amaguri.lego.core.PieceType;
import amaguri.lego.press.PressBlockEntity;
import amaguri.lego.press.PressColors;
import amaguri.lego.press.PressInit;
import amaguri.lego.press.PressMenu;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** レゴ加工機の見た目のスクショ（ja_jp で撮る）。 */
public class PressShotsClientGameTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext ctx) {
		java.util.concurrent.CompletableFuture<Void> reload = ctx.computeOnClient(mc -> {
			mc.options.languageCode = "ja_jp";
			mc.getLanguageManager().setSelected("ja_jp");
			return mc.reloadResourcePacks();
		});
		ctx.waitFor(mc -> reload.isDone(), 2400);
		LegoApi.Pieces old = LegoApi.PIECES;
		if (old == null) LegoApi.PIECES = PressGameTest.FAKE; // world 担当の実装がまだ無いときの仮
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			sp.getConnection().waitForChunksDownload(6000);
			ctx.waitTicks(40);
			ctx.takeScreenshot("press_0_spawn");

			// 加工機を目の前に置く
			double[] at = new double[3];
			sp.getServer().runOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().get(0);
				ServerLevel level = (ServerLevel) p.level();
				BlockPos b = p.blockPosition();
				for (int dx = -3; dx <= 3; dx++) {
					for (int dy = 0; dy <= 4; dy++) {
						for (int dz = 1; dz <= 6; dz++) {
							level.setBlock(b.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), 3);
						}
					}
				}
				level.setBlock(b.offset(0, 0, 3), PressInit.PRESS_BLOCK.defaultBlockState(), 3);
				at[0] = b.getX() + 0.5;
				at[1] = b.getY();
				at[2] = b.getZ() + 0.5;
			});
			sp.getServer().runCommand(String.format(java.util.Locale.ROOT, "tp @a %.1f %.1f %.1f 0 25", at[0], at[1], at[2]));
			ctx.waitTicks(30);
			ctx.takeScreenshot("press_1_block");

			// 画面を開く（空のとき）
			sp.getServer().runOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().get(0);
				ServerLevel level = (ServerLevel) p.level();
				PressBlockEntity be = level.getBlockEntity(p.blockPosition().offset(0, 0, 3), PressInit.BLOCK_ENTITY).orElseThrow();
				p.openMenu(be);
			});
			ctx.waitFor(mc -> mc.gui.screen() != null && mc.gui.screen().getClass().getSimpleName().equals("PressScreen"), 600);
			ctx.waitTicks(10);
			ctx.takeScreenshot("press_2_empty");

			// 砂 5 個・たまり 10・2x4 ブロックの金を選ぶ
			sp.getServer().runOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().get(0);
				ServerLevel level = (ServerLevel) p.level();
				PressBlockEntity be = level.getBlockEntity(p.blockPosition().offset(0, 0, 3), PressInit.BLOCK_ENTITY).orElseThrow();
				be.state().setItem(0, new ItemStack(Items.SAND, 5));
				be.state().setPool(10);
				PressMenu m = (PressMenu) p.containerMenu;
				List<LegoColor> cands = PressColors.candidates(new ItemStack(Items.SAND));
				m.clickMenuButton(p, PressMenu.BUTTON_COLOR_BASE + Math.max(0, cands.indexOf(LegoColor.GOLD)));
				m.clickMenuButton(p, PressMenu.BUTTON_TYPE_BASE + PieceType.all().indexOf(PieceType.byId("brick_2x4")));
				p.getInventory().setItem(9, new ItemStack(Items.STONE, 12));
			});
			ctx.waitTicks(20);
			ctx.takeScreenshot("press_3_ready");

			// 1 個取った後（砂 4 個・たまり 10 のまま）、プレートに切り替え
			sp.getServer().runOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().get(0);
				PressMenu m = (PressMenu) p.containerMenu;
				m.clicked(PressMenu.RESULT_SLOT, 0, net.minecraft.world.inventory.ContainerInput.QUICK_MOVE, p);
				m.clickMenuButton(p, PressMenu.BUTTON_TYPE_BASE + PieceType.all().indexOf(PieceType.byId("plate_1x2")));
			});
			ctx.waitTicks(20);
			ctx.takeScreenshot("press_4_after");
			ctx.runOnClient(mc -> mc.gui.setScreen(null));
		} finally {
			if (old == null) LegoApi.PIECES = null;
		}
	}
}
