package amaguri.lego.test;

import amaguri.lego.api.LegoApi;
import amaguri.lego.core.LegoColor;
import amaguri.lego.core.PieceType;
import amaguri.lego.press.PressBlockEntity;
import amaguri.lego.press.PressColors;
import amaguri.lego.press.PressConfig;
import amaguri.lego.press.PressInit;
import amaguri.lego.press.PressMenu;
import amaguri.lego.press.PressState;
import java.util.List;
import java.util.Random;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** レゴ加工機の server gametest: 換算・色の候補・増殖しないこと。 */
public class PressGameTest {
	/** world 担当の実装が無いので、仮の部品アイテム（紙の名前に「種類:色」を入れる）。 */
	static final LegoApi.Pieces FAKE = new LegoApi.Pieces() {
		@Override
		public ItemStack stack(PieceType type, LegoColor color, int count) {
			ItemStack s = new ItemStack(Items.PAPER, count);
			s.set(DataComponents.CUSTOM_NAME, Component.literal(type.id() + ":" + color.id()));
			return s;
		}

		@Override
		public PieceType type(ItemStack s) {
			if (s.getItem() != Items.PAPER) return null;
			Component n = s.get(DataComponents.CUSTOM_NAME);
			return n == null ? null : PieceType.byId(n.getString().split(":")[0]);
		}

		@Override
		public LegoColor color(ItemStack s) {
			if (s.getItem() != Items.PAPER) return null;
			Component n = s.get(DataComponents.CUSTOM_NAME);
			return n == null ? null : LegoColor.byId(n.getString().split(":")[1]);
		}
	};

	private static int typeIndex(String id) {
		return PieceType.all().indexOf(PieceType.byId(id));
	}

	private static boolean has(List<LegoColor> l, LegoColor c) {
		return l.contains(c);
	}

	// ---- 換算 ----

	@GameTest
	public void conversion(GameTestHelper helper) {
		PressConfig.setUnitsPerBlock(24);
		PieceType brick24 = PieceType.byId("brick_2x4");
		PieceType plate1 = PieceType.byId("plate_1x1");
		helper.assertTrue(brick24.weight() == 24, "2x4 ブロックは 24 単位");
		helper.assertTrue(plate1.weight() == 1, "1x1 プレートは 1 単位");

		// 2x4 ブロック 1 個に 1 ブロック
		PressState a = new PressState();
		a.setItem(0, new ItemStack(Items.STONE, 1));
		helper.assertTrue(a.make(brick24.weight()), "2x4 を 1 個作れる");
		helper.assertTrue(a.blocks() == 0 && a.pool() == 0, "ちょうど使い切る");
		helper.assertFalse(a.canMake(1), "もう作れない");

		// 1x1 プレート 24 個に 1 ブロック
		PressState b = new PressState();
		b.setItem(0, new ItemStack(Items.STONE, 1));
		for (int i = 0; i < 24; i++) helper.assertTrue(b.make(plate1.weight()), "プレート " + i + " 個目");
		helper.assertTrue(b.blocks() == 0 && b.pool() == 0, "24 個で使い切る");
		helper.assertFalse(b.make(1), "25 個目は作れない");

		// 端数はたまりに残り、次に使う
		PressState c = new PressState();
		c.setItem(0, new ItemStack(Items.STONE, 2));
		PieceType brick26 = PieceType.byId("brick_2x6"); // 36
		helper.assertTrue(c.make(brick26.weight()), "2x6 ブロック");
		helper.assertTrue(c.blocks() == 0 && c.pool() == 12, "2 ブロック使い 12 たまる: pool=" + c.pool());
		helper.assertTrue(c.make(PieceType.byId("plate_2x6").weight()), "たまりで 2x6 プレート(12)");
		helper.assertTrue(c.pool() == 0, "たまりも使い切る");

		// 足りなければ何も変わらない
		PressState d = new PressState();
		d.setItem(0, new ItemStack(Items.STONE, 1));
		helper.assertFalse(d.make(25), "25 単位は 1 ブロックでは作れない");
		helper.assertTrue(d.blocks() == 1 && d.pool() == 0, "失敗しても減らない");

		// 設定で 24 を変えられる
		PressConfig.setUnitsPerBlock(10);
		PressState e = new PressState();
		e.setItem(0, new ItemStack(Items.STONE, 1));
		helper.assertTrue(e.make(4) && e.pool() == 6 && e.blocks() == 0, "10 単位設定: 4 作って 6 たまる");
		helper.assertTrue(e.make(6) && e.pool() == 0, "残りの 6 を使う");
		PressConfig.setUnitsPerBlock(24);
		helper.succeed();
	}

	// ---- 色の候補 ----

	@GameTest
	public void colors(GameTestHelper helper) {
		List<LegoColor> white = PressColors.candidates(new ItemStack(Items.WOOL.white()));
		helper.assertTrue(white.size() == 3 && has(white, LegoColor.WHITE), "白い羊毛 → white が候補: " + white);
		List<LegoColor> gold = PressColors.candidates(new ItemStack(Items.GOLD_BLOCK));
		helper.assertTrue(has(gold, LegoColor.GOLD), "金ブロック → gold が候補: " + gold);
		for (Item it : new Item[] {Items.SAND, Items.HAY_BLOCK, Items.WOOL.yellow(), Items.CONCRETE.yellow()}) {
			List<LegoColor> l = PressColors.candidates(new ItemStack(it));
			helper.assertTrue(has(l, LegoColor.GOLD) && l.size() == 3, it + " は gold も候補: " + l);
		}
		List<LegoColor> stone = PressColors.candidates(new ItemStack(Items.STONE));
		helper.assertFalse(has(stone, LegoColor.GOLD), "石に gold は出ない: " + stone);
		helper.assertTrue(PressColors.candidates(new ItemStack(Items.STICK)).isEmpty(), "ブロックでなければ候補なし");
		helper.succeed();
	}

	// ---- 入れてよいもの ----

	@GameTest
	public void accepts(GameTestHelper helper) {
		helper.assertTrue(PressState.accepts(new ItemStack(Items.STONE)), "石は入る");
		helper.assertFalse(PressState.accepts(new ItemStack(Items.STONE_SLAB)), "半ブロックは入らない（増殖防止）");
		helper.assertFalse(PressState.accepts(new ItemStack(Items.STONE_STAIRS)), "階段は入らない");
		helper.assertFalse(PressState.accepts(new ItemStack(Items.STICK)), "ブロックでないものは入らない");
		ItemStack named = new ItemStack(Items.STONE);
		named.set(DataComponents.CUSTOM_NAME, Component.literal("x"));
		helper.assertFalse(PressState.accepts(named), "付加情報つきは入らない");
		helper.succeed();
	}

	// ---- 画面の操作（シフトクリックでまとめて） ----

	@GameTest
	public void shiftClickBatch(GameTestHelper helper) {
		PressConfig.setUnitsPerBlock(24);
		LegoApi.Pieces old = LegoApi.PIECES;
		LegoApi.PIECES = FAKE;
		try {
			BlockPos pos = new BlockPos(0, 0, 0);
			helper.setBlock(pos, PressInit.PRESS_BLOCK);
			PressBlockEntity be = helper.getBlockEntity(pos, PressBlockEntity.class);
			ServerPlayer p = helper.makeMockServerPlayerInLevel();
			be.state().setItem(0, new ItemStack(Items.STONE, 5));
			PressMenu m = (PressMenu) be.createMenu(1, p.getInventory(), p);
			helper.assertTrue(m.clickMenuButton(p, PressMenu.BUTTON_TYPE_BASE + typeIndex("plate_1x1")), "種類を選べる");
			m.clicked(PressMenu.RESULT_SLOT, 0, ContainerInput.QUICK_MOVE, p);
			int plates = 0;
			Inventory inv = p.getInventory();
			for (int i = 0; i < inv.getContainerSize(); i++) {
				ItemStack s = inv.getItem(i);
				if (FAKE.type(s) != null) {
					helper.assertTrue(FAKE.type(s).id().equals("plate_1x1"), "選んだ種類が出る");
					plates += s.getCount();
				}
			}
			helper.assertTrue(plates == 5 * 24, "5 ブロック → プレート 120 個: " + plates);
			helper.assertTrue(be.state().blocks() == 0 && be.state().pool() == 0, "使い切る");

			// 2x4 は 1 ブロックに 1 個
			be.state().setItem(0, new ItemStack(Items.STONE, 3));
			m.clickMenuButton(p, PressMenu.BUTTON_TYPE_BASE + typeIndex("brick_2x4"));
			m.clicked(PressMenu.RESULT_SLOT, 0, ContainerInput.QUICK_MOVE, p);
			int bricks = 0;
			for (int i = 0; i < inv.getContainerSize(); i++) {
				ItemStack s = inv.getItem(i);
				if (FAKE.type(s) != null && FAKE.type(s).id().equals("brick_2x4")) bricks += s.getCount();
			}
			helper.assertTrue(bricks == 3, "3 ブロック → 2x4 が 3 個: " + bricks);
		} finally {
			LegoApi.PIECES = old;
			PressConfig.setUnitsPerBlock(24);
		}
		helper.succeed();
	}

	// ---- 増殖しないこと（敵のつもりでランダムに操作する） ----

	private static long worth(ItemStack s, int per) {
		if (s.isEmpty()) return 0;
		if (s.getItem() == Items.STONE) return (long) per * s.getCount();
		PieceType t = FAKE.type(s);
		return t == null ? 0 : (long) t.weight() * s.getCount();
	}

	@GameTest
	public void noDuplication(GameTestHelper helper) {
		PressConfig.setUnitsPerBlock(24);
		LegoApi.Pieces old = LegoApi.PIECES;
		LegoApi.PIECES = FAKE;
		try {
			BlockPos pos = new BlockPos(0, 0, 0);
			helper.setBlock(pos, PressInit.PRESS_BLOCK);
			PressBlockEntity be = helper.getBlockEntity(pos, PressBlockEntity.class);
			ServerPlayer p1 = helper.makeMockServerPlayerInLevel();
			ServerPlayer p2 = helper.makeMockServerPlayerInLevel();
			p1.getInventory().setItem(9, new ItemStack(Items.STONE, 40));
			p2.getInventory().setItem(10, new ItemStack(Items.STONE, 24));
			p1.getInventory().setItem(0, new ItemStack(Items.SAND, 10));
			PressMenu[] menus = {(PressMenu) be.createMenu(1, p1.getInventory(), p1), (PressMenu) be.createMenu(2, p2.getInventory(), p2)};
			ServerPlayer[] ps = {p1, p2};
			List<Inventory> invs = List.of(p1.getInventory(), p2.getInventory());
			// 砂の分はキャリアに入っている: 砂 10 個も数える（砂も 1 ブロック = 24）
			long start = valueWithSand(menus[0], invs, 24);
			Random rng = new Random(20260101L);
			ContainerInput[] kinds = {ContainerInput.PICKUP, ContainerInput.PICKUP, ContainerInput.QUICK_MOVE, ContainerInput.QUICK_MOVE, ContainerInput.SWAP, ContainerInput.PICKUP_ALL};
			long maxPieces = 0;
			for (int step = 0; step < 6000; step++) {
				int who = rng.nextInt(2);
				PressMenu m = menus[who];
				ServerPlayer p = ps[who];
				int r = rng.nextInt(10);
				if (r < 2) {
					m.clickMenuButton(p, PressMenu.BUTTON_TYPE_BASE + rng.nextInt(20));
				} else if (r == 2) {
					m.clickMenuButton(p, rng.nextInt(3));
				} else {
					int slot = rng.nextBoolean() ? rng.nextInt(2) : rng.nextInt(38);
					ContainerInput k = kinds[rng.nextInt(kinds.length)];
					int button = k == ContainerInput.SWAP ? rng.nextInt(9) : rng.nextInt(2);
					m.clicked(slot, button, k, p);
				}
				if (rng.nextInt(4) == 0) menus[1 - who].refresh();
				long v = valueWithSand(menus[0], invs, 24) + carried(menus, 24);
				if (v != start) {
					helper.fail("単位が変わった: step=" + step + " 開始=" + start + " いま=" + v);
					return;
				}
				maxPieces = Math.max(maxPieces, pieces(invs));
			}
			helper.assertTrue(maxPieces > 20, "ちゃんと部品が出ている（検査が空振りしていない）: " + maxPieces);
		} finally {
			LegoApi.PIECES = old;
		}
		helper.succeed();
	}

	private static long valueWithSand(PressMenu m, List<Inventory> invs, int per) {
		long v = m.state().pool();
		ItemStack in = m.state().getItem(0);
		v += (long) per * in.getCount();
		for (Inventory inv : invs) {
			for (int i = 0; i < inv.getContainerSize(); i++) {
				ItemStack s = inv.getItem(i);
				if (s.getItem() == Items.SAND) v += (long) per * s.getCount();
				else v += worth(s, per);
			}
		}
		return v;
	}

	private static long carried(PressMenu[] menus, int per) {
		long v = 0;
		for (PressMenu m : menus) {
			ItemStack c = m.getCarried();
			if (c.getItem() == Items.SAND) v += (long) per * c.getCount();
			else v += worth(c, per);
		}
		return v;
	}

	private static long pieces(List<Inventory> invs) {
		long n = 0;
		for (Inventory inv : invs) {
			for (int i = 0; i < inv.getContainerSize(); i++) if (FAKE.type(inv.getItem(i)) != null) n += inv.getItem(i).getCount();
		}
		return n;
	}

	// ---- 壊したとき ----

	@GameTest
	public void breakReturnsBlocks(GameTestHelper helper) {
		PressConfig.setUnitsPerBlock(24);
		LegoApi.Pieces old = LegoApi.PIECES;
		LegoApi.PIECES = FAKE;
		try {
			BlockPos pos = new BlockPos(0, 0, 0);
			helper.setBlock(pos, PressInit.PRESS_BLOCK);
			PressBlockEntity be = helper.getBlockEntity(pos, PressBlockEntity.class);
			ServerPlayer p = helper.makeMockServerPlayerInLevel();
			be.state().setItem(0, new ItemStack(Items.STONE, 7));
			be.state().setPool(13);
			PressMenu m = (PressMenu) be.createMenu(1, p.getInventory(), p);
			m.clickMenuButton(p, PressMenu.BUTTON_TYPE_BASE + typeIndex("plate_1x1"));
			helper.setBlock(pos, Blocks.AIR);
			helper.assertTrue(be.state().destroyed(), "壊れた印がつく");
			helper.assertTrue(be.state().pool() == 0, "たまりは消える");
			helper.assertFalse(m.canTake(), "開いていた画面からはもう作れない");
			m.clicked(PressMenu.RESULT_SLOT, 0, ContainerInput.QUICK_MOVE, p);
			helper.assertTrue(pieces(List.of(p.getInventory())) == 0, "壊れたあとは出ない");
			int dropped = 0;
			for (ItemEntity e : helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(pos)).inflate(3))) {
				if (e.getItem().getItem() == Items.STONE) dropped += e.getItem().getCount();
			}
			helper.assertTrue(dropped == 7, "ブロックは返る: " + dropped);
		} finally {
			LegoApi.PIECES = old;
		}
		helper.succeed();
	}
}
