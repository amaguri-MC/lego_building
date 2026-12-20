package amaguri.lego.test;

import amaguri.lego.api.CellRenderData;
import amaguri.lego.api.LegoApi;
import amaguri.lego.core.LegoColor;
import amaguri.lego.core.PieceType;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * レゴのマスの見た目のスクショ（ja_jp）。world 担当の部品アイテム・基礎板はこのブランチに無いので、
 * マスは LegoApi.CELLS.write で直接書き、アイテムはふつうのアイテムに item_model と dyed_color を付けて見せる。
 */
public class CellShotsClientGameTest implements FabricClientGameTest {
	private static final int Y = 160;
	private static long nextId = 1;

	private static final String[] NAMES_JA = {"白", "明るい灰", "暗い灰", "黒", "赤", "暗い赤", "オレンジ", "黄", "金", "ベージュ",
		"茶", "こげ茶", "緑", "深緑", "青", "水色", "水", "くすみ緑"};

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
			ctx.takeScreenshot("cell_0_spawn");
			BlockPos base = sp.getServer().computeOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				return new BlockPos(p.blockPosition().getX(), Y, p.blockPosition().getZ());
			});
			sp.getServer().runCommand("time set noon");
			sp.getServer().runCommand("weather clear");
			sp.getServer().runOnServer(s -> buildAll(s, base));
			hud(ctx, true);
			sp.getServer().runCommand("gamemode spectator @a");

			// 1) 2x4 ブロックを互い違いに積んだ壁
			BlockPos a = base;
			shot(ctx, sp, a.offset(15, 6, -9), a.offset(8, 2, 1), "cell_1_wall");
			shot(ctx, sp, a.offset(9, 3, -5), a.offset(9, 2, 1), "cell_1b_wall_close");
			// 2) プレートの階段 + 色の混ざったマス
			BlockPos b = base.offset(40, 0, 0);
			shot(ctx, sp, b.offset(9, 4, -4), b.offset(4, 1, 3), "cell_2_stairs");
			shot(ctx, sp, b.offset(3, 2, 3), b.offset(1, 1, 6), "cell_2b_mixed_close");
			// 3) 18 色
			BlockPos c = base.offset(80, 0, 0);
			shot(ctx, sp, c.offset(8, 9, -7), c.offset(8, 0, 4), "cell_3_colors");
			// 4) 基礎板の上
			BlockPos d = base.offset(120, 0, 0);
			shot(ctx, sp, d.offset(14, 7, -6), d.offset(6, 0, 6), "cell_4_baseplate");
			// 6) 2000 マス（fps）
			BlockPos f = base.offset(200, 0, 0);
			tp(sp, f.offset(10, 12, -40), f.offset(10, 30, -80));
			ctx.waitTicks(60);
			sp.getConnection().waitForChunksRender(6000);
			ctx.waitTicks(100);
			int fpsAway = ctx.computeOnClient(Minecraft::getFps);
			shot(ctx, sp, f.offset(10, 8, -14), f.offset(10, 4, 5), "cell_6_2000cells");
			ctx.waitTicks(100);
			int fpsCells = ctx.computeOnClient(Minecraft::getFps);
			System.out.println("[cell-test] fps: 空を見ている=" + fpsAway + " / 2000 マスを見ている=" + fpsCells);

			// 5) 部品アイテムをホットバーに持つ・手持ち・地面に落ちた姿・インベントリ
			BlockPos e = base.offset(160, 0, 0);
			sp.getServer().runCommand("gamemode creative @a");
			sp.getServer().runOnServer(s -> giveItems(s, e));
			hud(ctx, false);
			shot(ctx, sp, e.offset(0, 2, 0), e.offset(0, -1, 4), "cell_5_hotbar");
			sp.getServer().runCommand("gamemode survival @a");
			ctx.waitTicks(10);
			ctx.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
			ctx.waitTicks(20);
			ctx.takeScreenshot("cell_5b_inventory");
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
		}
	}

	private static void hud(ClientGameTestContext ctx, boolean hidden) {
		ctx.runOnClient(mc -> {
			if (mc.gui.hud.isHidden() != hidden) mc.gui.hud.toggle();
		});
	}

	private static void tp(TestSingleplayerContext sp, BlockPos eye, BlockPos look) {
		sp.getServer().runCommand("tp @a " + (eye.getX() + 0.5) + " " + (eye.getY() - 1.12) + " " + (eye.getZ() + 0.5)
			+ " facing " + (look.getX() + 0.5) + " " + (look.getY() + 0.5) + " " + (look.getZ() + 0.5));
	}

	private static void shot(ClientGameTestContext ctx, TestSingleplayerContext sp, BlockPos eye, BlockPos look, String name) {
		tp(sp, eye, look);
		ctx.waitTicks(20);
		sp.getConnection().waitForChunksDownload(6000);
		sp.getConnection().waitForChunksRender(6000);
		ctx.waitTicks(30);
		ctx.takeScreenshot(name);
	}

	// ---- 場面づくり（サーバー側） ----

	private static void buildAll(MinecraftServer s, BlockPos base) {
		ServerLevel lvl = s.overworld();
		buildWall(lvl, base);
		buildStairs(lvl, base.offset(40, 0, 0));
		buildColors(lvl, base.offset(80, 0, 0));
		buildBaseplate(lvl, base.offset(120, 0, 0));
		buildPerf(lvl, base.offset(200, 0, 0));
	}

	/** 部品を 1 個マスに書く（world が無いので自前）。o からの相対、y3 はプレート単位。 */
	private static void piece(ServerLevel lvl, BlockPos o, String type, LegoColor color, int x, int y3, int z, int rot) {
		PieceType t = PieceType.byId(type);
		long id = nextId++;
		int sx = rot == 0 ? t.w() : t.d();
		int sz = rot == 0 ? t.d() : t.w();
		for (int dx = 0; dx < sx; dx++) {
			for (int dz = 0; dz < sz; dz++) {
				for (int dy = 0; dy < t.h(); dy++) {
					int yy = y3 + dy;
					BlockPos bp = o.offset(x + dx, Math.floorDiv(yy, 3), z + dz);
					int sub = Math.floorMod(yy, 3);
					CellRenderData cur = LegoApi.CELLS.read(lvl, bp);
					long[] ids = cur.ids().clone();
					byte[] cols = cur.colors().clone();
					ids[sub] = id;
					cols[sub] = (byte) color.ordinal();
					if (!LegoApi.CELLS.write(lvl, bp, new CellRenderData(ids, cols))) {
						System.out.println("[cell-test] write 失敗 " + bp);
					}
				}
			}
		}
	}

	private static void buildWall(ServerLevel lvl, BlockPos o) {
		LegoColor[] cs = {LegoColor.RED, LegoColor.RED, LegoColor.WHITE, LegoColor.RED, LegoColor.YELLOW};
		for (int row = 0; row < 5; row++) {
			int off = (row % 2) * 2;
			for (int k = 0; k < 4; k++) {
				piece(lvl, o, "brick_2x4", cs[(row + k) % cs.length], off + 4 * k, row * 3, 0, 1);
			}
		}
		// 同じ色が並ぶ列（継ぎ目の線だけで区切られるか）
		for (int k = 0; k < 4; k++) piece(lvl, o, "brick_2x4", LegoColor.BLUE, 4 * k, 15, 0, 1);
	}

	private static void buildStairs(ServerLevel lvl, BlockPos o) {
		LegoColor[] cs = {LegoColor.BLUE, LegoColor.YELLOW, LegoColor.GREEN, LegoColor.RED, LegoColor.WHITE, LegoColor.ORANGE,
			LegoColor.LIGHT_BLUE, LegoColor.TAN, LegoColor.DARK_GRAY};
		for (int i = 0; i < 9; i++) {
			piece(lvl, o, "plate_2x4", cs[i], i, i, 0, 0);
		}
		// 1x1 プレートを色違いで 6 枚重ねた柱（1 マスに違う色が混ざる）
		LegoColor[] tower = {LegoColor.RED, LegoColor.WHITE, LegoColor.BLUE, LegoColor.YELLOW, LegoColor.GREEN, LegoColor.BLACK};
		for (int i = 0; i < tower.length; i++) piece(lvl, o, "plate_1x1", tower[i], 0, i, 6, 0);
		// プレート 1 枚の上に 2x2 ブロック（ブロックが段をまたぐ）
		piece(lvl, o, "plate_2x4", LegoColor.DARK_GREEN, 3, 0, 6, 1);
		piece(lvl, o, "brick_2x2", LegoColor.GOLD, 4, 1, 6, 0);
		piece(lvl, o, "plate_2x2", LegoColor.SAND_GREEN, 4, 4, 6, 0);
	}

	private static void buildColors(ServerLevel lvl, BlockPos o) {
		LegoColor[] all = LegoColor.values();
		for (int i = 0; i < all.length; i++) {
			piece(lvl, o, "brick_2x2", all[i], 3 * (i % 6), 0, 3 * (i / 6), 0);
		}
	}

	private static ItemStack model(String id, int rgb) {
		ItemStack st = new ItemStack(Items.PAPER);
		st.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath("legobuild", id));
		if (rgb >= 0) st.set(DataComponents.DYED_COLOR, new DyedItemColor(rgb));
		return st;
	}

	private static void buildBaseplate(ServerLevel lvl, BlockPos o) {
		// 基礎板ブロックは world 担当なので、モデルだけを item_display で 1 マスずつ並べて床にする
		for (int x = 0; x < 12; x++) {
			for (int z = 0; z < 12; z++) {
				Display.ItemDisplay d = EntityTypes.ITEM_DISPLAY.create(lvl, EntitySpawnReason.COMMAND);
				if (d == null) continue;
				d.setPos(o.getX() + x + 0.5, o.getY() - 0.5, o.getZ() + z + 0.5);
				d.getSlot(0).set(model("baseplate", -1));
				lvl.addFreshEntity(d);
			}
		}
		// 小さな家
		LegoColor w = LegoColor.WHITE;
		for (int row = 0; row < 3; row++) {
			int off = row % 2 == 0 ? 0 : 1;
			piece(lvl, o, "brick_1x4", w, 2 + off, row * 3, 2, 1);
			piece(lvl, o, "brick_1x4", w, 2 + off, row * 3, 9, 1);
			piece(lvl, o, "brick_1x6", LegoColor.TAN, 2, row * 3, 3, 0);
			piece(lvl, o, "brick_1x6", LegoColor.TAN, 9, row * 3, 3, 0);
		}
		piece(lvl, o, "brick_1x2", LegoColor.BLUE, 7, 0, 2, 1);
		for (int i = 0; i < 4; i++) piece(lvl, o, "plate_2x6", LegoColor.RED, 2 + 2 * i, 9, 3, 0);
		piece(lvl, o, "plate_2x4", LegoColor.DARK_GRAY, 2, 9, 9, 1);
		piece(lvl, o, "plate_2x4", LegoColor.DARK_GRAY, 6, 9, 9, 1);
		piece(lvl, o, "plate_1x8", LegoColor.DARK_GRAY, 2, 9, 2, 1);
		// 木
		piece(lvl, o, "brick_1x1", LegoColor.BROWN, 1, 0, 10, 0);
		piece(lvl, o, "brick_1x1", LegoColor.BROWN, 1, 3, 10, 0);
		piece(lvl, o, "brick_2x2", LegoColor.GREEN, 0, 6, 10, 0);
		piece(lvl, o, "plate_1x1", LegoColor.DARK_GREEN, 0, 9, 10, 0);
	}

	private static void buildPerf(ServerLevel lvl, BlockPos o) {
		LegoColor[] all = LegoColor.values();
		java.util.Random r = new java.util.Random(1);
		int n = 0;
		for (int y = 0; y < 10; y++) {
			for (int x = 0; x < 20; x++) {
				for (int z = 0; z < 10; z++) {
					piece(lvl, o, "brick_1x1", all[r.nextInt(all.length)], x, y * 3, z, 0);
					n++;
				}
			}
		}
		System.out.println("[cell-test] perf cells=" + n);
	}

	private static void giveItems(MinecraftServer s, BlockPos e) {
		ServerLevel lvl = s.overworld();
		ServerPlayer p = s.getPlayerList().getPlayers().get(0);
		// 足場（見えないバリア）と、アイテムを落とす石の床
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) lvl.setBlock(e.offset(x, -1, z), Blocks.BARRIER.defaultBlockState(), Block.UPDATE_ALL);
		}
		for (int x = -3; x <= 3; x++) {
			for (int z = 3; z <= 7; z++) lvl.setBlock(e.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState(), Block.UPDATE_ALL);
		}
		String[] hot = {"brick_2x4", "brick_1x1", "brick_1x8", "brick_2x6", "plate_2x4", "plate_1x2", "plate_2x2", "plate_1x8", "brick_2x2"};
		LegoColor[] hc = {LegoColor.RED, LegoColor.YELLOW, LegoColor.BLUE, LegoColor.GREEN, LegoColor.WHITE, LegoColor.GOLD, LegoColor.BLACK,
			LegoColor.ORANGE, LegoColor.TAN};
		for (int i = 0; i < 9; i++) p.getInventory().setItem(i, named(hot[i], hc[i]));
		java.util.List<PieceType> all = PieceType.all();
		for (int i = 0; i < all.size(); i++) {
			p.getInventory().setItem(9 + i, named(all.get(i).id(), LegoColor.values()[i % 18]));
		}
		p.getInventory().setSelectedSlot(0);
		// 地面に落ちた姿
		String[] drop = {"brick_2x4", "plate_2x2", "brick_1x2", "brick_2x2", "plate_1x4"};
		LegoColor[] dc = {LegoColor.RED, LegoColor.BLUE, LegoColor.YELLOW, LegoColor.GREEN, LegoColor.WHITE};
		for (int i = 0; i < drop.length; i++) {
			ItemEntity it = new ItemEntity(lvl, e.getX() + 0.5 + (i - 2) * 0.8, e.getY() + 0.2, e.getZ() + 3.5 + (i % 2) * 0.6,
				named(drop[i], dc[i]), 0, 0, 0);
			it.setNeverPickUp();
			lvl.addFreshEntity(it);
		}
		piece(lvl, e, "brick_2x4", LegoColor.LIGHT_BLUE, 1, 0, 5, 0);
	}

	private static ItemStack named(String id, LegoColor c) {
		ItemStack st = model(id, c.rgb());
		PieceType t = PieceType.byId(id);
		String size = t.w() + "x" + t.d();
		st.set(DataComponents.CUSTOM_NAME, Component.literal(size + (t.isPlate() ? "プレート" : "ブロック") + "（" + NAMES_JA[c.ordinal()] + "）"));
		return st;
	}
}
