package amaguri.lego.test;

import amaguri.lego.api.LegoApi;
import amaguri.lego.core.LegoColor;
import amaguri.lego.core.Piece;
import amaguri.lego.core.PieceType;
import amaguri.lego.fn.FnBlocks;
import amaguri.lego.fn.LegoChestBlockEntity;
import amaguri.lego.fn.LegoCraftingMenu;
import amaguri.lego.fn.LegoFurnaceBlockEntity;
import amaguri.lego.press.PressBlockEntity;
import amaguri.lego.press.PressInit;
import amaguri.lego.press.PressMenu;
import amaguri.lego.press.PressState;
import java.util.List;
import java.util.Random;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** fn 担当: レゴ版の機能ブロックが本物と同じに使える・崩れる判定どおりに落ちる・中身が消えない・増えない。 */
public class FnGameTest {
	private static LegoApi.World W() {
		return LegoApi.WORLD;
	}

	private static PieceType T(String id) {
		return PieceType.byId(id);
	}

	private static void clear(ServerLevel level, BlockPos o, int sx, int sy, int sz) {
		for (int x = 0; x < sx; x++)
			for (int y = 0; y < sy; y++)
				for (int z = 0; z < sz; z++) level.setBlock(o.offset(x, y, z), Blocks.AIR.defaultBlockState(), 3);
	}

	private static int countItems(ServerLevel level, BlockPos center, Item item, double r) {
		int n = 0;
		for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(center).inflate(r, 12, r))) {
			if (e.getItem().is(item)) n += e.getItem().getCount();
		}
		return n;
	}

	/** 調べる用: 近くのその品物の場所の一覧。 */
	private static String where(ServerLevel level, BlockPos center, Item item) {
		StringBuilder b = new StringBuilder(" [中心 " + center.toShortString() + "]");
		for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(center).inflate(64, 64, 64))) {
			if (e.getItem().is(item)) b.append(" ").append(e.getItem().getCount()).append("@").append(e.blockPosition().toShortString());
		}
		return b.toString();
	}

	private static Piece fnAt(ServerLevel level, BlockPos pos) {
		Piece p = W().pieceAt(level, pos.getX(), pos.getY() * 3, pos.getZ());
		return p != null && p.type().isFunctional() ? p : null;
	}

	/** サバイバルのプレイヤーとしてアイテムで置く（clicked の face 側に置かれる）。 */
	private static boolean placeAsPlayer(Player player, ItemStack stack, BlockPos clicked, Direction face) {
		player.setItemInHand(InteractionHand.MAIN_HAND, stack);
		Vec3 hit = Vec3.atCenterOf(clicked).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
		return ((BlockItem) stack.getItem()).useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
				new BlockHitResult(hit, face, clicked, false))).consumesAction();
	}

	// ---- 本物と同じに使える ----

	@GameTest(maxTicks = 100)
	public void chestStoresAndHopperFeeds(GameTestHelper helper) {
		BlockPos chest = new BlockPos(1, 2, 1);
		helper.setBlock(chest.below(), Blocks.STONE);
		helper.setBlock(chest, FnBlocks.CHEST);
		helper.setBlock(chest.above(), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
		HopperBlockEntity hopper = helper.getBlockEntity(chest.above(), HopperBlockEntity.class);
		hopper.setItem(0, new ItemStack(Items.EMERALD, 3));
		LegoChestBlockEntity be = helper.getBlockEntity(chest, LegoChestBlockEntity.class);
		helper.assertValueEqual(be.getContainerSize(), 27, "27 枠");
		be.setItem(26, new ItemStack(Items.STICK, 5));
		ServerPlayer p = helper.makeMockServerPlayerInLevel();
		p.snapTo(Vec3.atCenterOf(helper.absolutePos(chest)).add(1.2, 0, 0));
		helper.assertTrue(be.createMenu(1, p.getInventory(), p).stillValid(p), "チェストの画面が開ける");
		helper.succeedWhen(() -> {
			int em = 0;
			for (int i = 0; i < 27; i++) if (be.getItem(i).is(Items.EMERALD)) em += be.getItem(i).getCount();
			helper.assertValueEqual(em, 3, "ホッパーからチェストに入る");
			helper.assertTrue(be.getItem(26).is(Items.STICK) && be.getItem(26).getCount() == 5, "入れたものが残る");
			helper.assertTrue(fnAt(helper.getLevel(), helper.absolutePos(chest)) != null, "部品として登録される");
		});
	}

	@GameTest(maxTicks = 600)
	public void furnaceSmeltsWithHopper(GameTestHelper helper) {
		BlockPos f = new BlockPos(1, 2, 1);
		helper.setBlock(f.below(), Blocks.STONE);
		helper.setBlock(f, FnBlocks.FURNACE);
		helper.setBlock(f.above(), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
		helper.getBlockEntity(f.above(), HopperBlockEntity.class).setItem(0, new ItemStack(Items.RAW_IRON, 1));
		LegoFurnaceBlockEntity be = helper.getBlockEntity(f, LegoFurnaceBlockEntity.class);
		be.setItem(1, new ItemStack(Items.COAL, 1));
		helper.succeedWhen(() -> {
			helper.assertTrue(be.getItem(2).is(Items.IRON_INGOT), "かまどで焼ける: " + be.getItem(2));
			helper.assertTrue(!be.getRecipesToAwardAndPopExperience(helper.getLevel(), Vec3.atCenterOf(helper.absolutePos(f))).isEmpty(),
					"経験値のもとが残る");
		});
	}

	@GameTest(maxTicks = 100)
	public void craftingTableStaysOpen(GameTestHelper helper) {
		BlockPos t = new BlockPos(1, 2, 1);
		helper.setBlock(t.below(), Blocks.STONE);
		helper.setBlock(t, FnBlocks.CRAFTING_TABLE);
		ServerLevel level = helper.getLevel();
		BlockPos abs = helper.absolutePos(t);
		ServerPlayer p = helper.makeMockServerPlayerInLevel();
		p.snapTo(Vec3.atCenterOf(abs).add(1.3, 0, 0));
		helper.useBlock(t, p);
		helper.assertTrue(p.containerMenu instanceof LegoCraftingMenu, "作業台の画面が開く: " + p.containerMenu);
		LegoCraftingMenu m = (LegoCraftingMenu) p.containerMenu;
		helper.assertTrue(m.stillValid(p), "レゴの作業台の前なら閉じない");
		helper.assertFalse(new CraftingMenu(99, p.getInventory(), ContainerLevelAccess.create(level, abs)).stillValid(p),
				"（バニラの判定のままだと閉じてしまう）");
		m.getSlot(1).set(new ItemStack(Items.OAK_PLANKS));
		m.getSlot(4).set(new ItemStack(Items.OAK_PLANKS));
		helper.runAfterDelay(2, () -> {
			helper.assertTrue(p.containerMenu == m, "数 tick 後も開いたまま");
			helper.assertTrue(m.getSlot(0).getItem().is(Items.STICK), "レシピどおり棒ができる: " + m.getSlot(0).getItem());
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 100)
	public void bedSleepsAndSetsSpawn(GameTestHelper helper) {
		BlockPos foot = new BlockPos(2, 2, 3), head = foot.north();
		helper.setBlock(foot.below(), Blocks.STONE);
		helper.setBlock(head.below(), Blocks.STONE);
		BlockState b = FnBlocks.BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
		helper.setBlock(foot, b.setValue(BedBlock.PART, BedPart.FOOT));
		helper.setBlock(head, b.setValue(BedBlock.PART, BedPart.HEAD));
		helper.setTime(18000);
		ServerPlayer p = helper.makeMockServerPlayerInLevel();
		p.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(foot)).add(1.0, 0, 0));
		helper.runAfterDelay(1, () -> {
			Piece bp = fnAt(helper.getLevel(), helper.absolutePos(head));
			helper.assertTrue(bp != null && bp.type() == T("fn_bed"), "ベッドは 1x2 の部品として登録される");
			var r = p.startSleepInBed(helper.absolutePos(head));
			helper.assertTrue(r.right().isPresent(), "レゴのベッドで寝られる: " + r.left().orElse(null));
			helper.assertTrue(p.isSleeping(), "寝ている");
			helper.assertTrue(p.getRespawnConfig() != null, "リスポーン地点になる");
			helper.setTime(1000);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 100)
	public void doorOpensAndVillagersCanUse(GameTestHelper helper) {
		BlockPos d = new BlockPos(2, 2, 2);
		helper.setBlock(d.below(), Blocks.STONE);
		BlockState s = FnBlocks.DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
		helper.setBlock(d, s.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
		helper.setBlock(d.above(), s.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
		Player p = helper.makeMockPlayer(GameType.SURVIVAL);
		helper.useBlock(d, p);
		BlockState now = helper.getBlockState(d);
		helper.assertTrue(now.getValue(DoorBlock.OPEN), "手で開く");
		helper.assertTrue(helper.getBlockState(d.above()).getValue(DoorBlock.OPEN), "上の半分も開く");
		helper.assertTrue(DoorBlock.isWoodenDoor(now) && now.is(BlockTags.MOB_INTERACTABLE_DOORS), "村人が開けられるドア");
		helper.useBlock(d, p);
		helper.assertFalse(helper.getBlockState(d).getValue(DoorBlock.OPEN), "もう一度で閉まる");
		helper.assertTrue(fnAt(helper.getLevel(), helper.absolutePos(d)) == null, "ドアは崩れる判定に入らない");
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void torchLightsFloorAndWall(GameTestHelper helper) {
		BlockPos floor = new BlockPos(1, 2, 1);
		helper.setBlock(floor.below(), Blocks.STONE);
		helper.setBlock(floor, FnBlocks.TORCH);
		BlockPos wallBlock = new BlockPos(4, 2, 4);
		helper.setBlock(wallBlock, Blocks.STONE);
		helper.setBlock(wallBlock.east(), FnBlocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.EAST));
		helper.succeedWhen(() -> {
			helper.assertTrue(helper.getBlockState(floor).is(FnBlocks.TORCH), "床置きのたいまつ");
			helper.assertTrue(helper.getBlockState(wallBlock.east()).is(FnBlocks.WALL_TORCH), "壁付きのたいまつ");
			helper.assertValueEqual(helper.getLevel().getBrightness(LightLayer.BLOCK, helper.absolutePos(floor)), 14, "明るさ 14");
			helper.assertValueEqual(helper.getLevel().getBrightness(LightLayer.BLOCK, helper.absolutePos(wallBlock.east())), 14, "壁も明るさ 14");
		});
	}

	// ---- 崩れる判定 ----

	@GameTest(maxTicks = 100)
	public void chestOnLegoStays(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos o = helper.absolutePos(new BlockPos(1, 1, 1));
		clear(level, o, 2, 5, 2);
		W().placeBaseplate(level, o);
		Piece brick = W().place(level, null, T("brick_1x1"), LegoColor.RED, o.getX(), (o.getY() + 1) * 3, o.getZ(), 0);
		helper.assertTrue(brick != null, "床のブロック");
		BlockPos chest = o.above(2);
		level.setBlock(chest, FnBlocks.CHEST.defaultBlockState(), 3);
		Piece plate = W().place(level, null, T("plate_1x1"), LegoColor.BLUE, o.getX(), (o.getY() + 3) * 3, o.getZ(), 0);
		helper.assertTrue(plate != null, "チェストの上にプレートを置ける");
		helper.runAfterDelay(3, () -> {
			helper.assertTrue(level.getBlockState(chest).is(FnBlocks.CHEST), "レゴの上のチェストは残る");
			Piece c = fnAt(level, chest);
			helper.assertTrue(c != null && c.type() == T("fn_chest"), "チェストは部品");
			helper.assertTrue(W().pieceAt(level, o.getX(), (o.getY() + 3) * 3, o.getZ()) != null, "チェストのポッチの上のプレートも残る");
			helper.assertTrue(W().piecesIn(level, o.getX(), 0, o.getZ(), o.getX(), 9999, o.getZ()).stream().noneMatch(q -> q.type().isFunctional()),
					"piecesIn には機能ブロックを含めない");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 100, padding = 16)
	public void floatingChestFallsAndScatters(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos o = helper.absolutePos(new BlockPos(2, 1, 2));
		clear(level, o, 1, 6, 1);
		BlockPos chest = o.above(4);
		level.setBlock(chest, FnBlocks.CHEST.defaultBlockState(), 3);
		LegoChestBlockEntity be = (LegoChestBlockEntity) level.getBlockEntity(chest);
		be.setItem(0, new ItemStack(Items.DIAMOND, 5));
		be.setItem(13, new ItemStack(Items.DIAMOND, 2));
		helper.runAfterDelay(2, () -> {
			helper.assertTrue(level.getBlockState(chest).isAir(), "浮いたチェストは落ちる");
			helper.assertTrue(fnAt(level, chest) == null, "部品も消える");
			helper.runAfterDelay(40, () -> {
				helper.assertValueEqual(countItems(level, o, Items.DIAMOND, 4), 7, "中身はその場に散る（消えない・増えない）");
				helper.assertValueEqual(countItems(level, o, FnBlocks.CHEST_ITEM, 6), 0, "クリエで置いたものはアイテムに戻らない" + where(level, o, FnBlocks.CHEST_ITEM));
				helper.succeed();
			});
		});
	}

	@GameTest(maxTicks = 150, padding = 16)
	public void survivalChestFallsReturnsOne(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos o = helper.absolutePos(new BlockPos(2, 1, 2));
		clear(level, o, 2, 6, 1);
		BlockPos side = o.above(4);
		level.setBlock(side, Blocks.STONE.defaultBlockState(), 3);
		Player p = helper.makeMockPlayer(GameType.SURVIVAL);
		ItemStack stack = new ItemStack(FnBlocks.CHEST_ITEM, 3);
		helper.assertTrue(placeAsPlayer(p, stack, side, Direction.EAST), "横に置ける");
		BlockPos chest = side.east();
		helper.assertValueEqual(p.getItemInHand(InteractionHand.MAIN_HAND).getCount(), 2, "1 個減る");
		helper.assertTrue(level.getBlockState(chest).is(FnBlocks.CHEST), "置かれた（この tick の終わりに落ちる）");
		((LegoChestBlockEntity) level.getBlockEntity(chest)).setItem(4, new ItemStack(Items.EMERALD, 9));
		helper.runAfterDelay(45, () -> {
			helper.assertTrue(level.getBlockState(chest).isAir(), "横に付けただけのチェストは落ちる");
			helper.assertValueEqual(countItems(level, chest, FnBlocks.CHEST_ITEM, 10), 1, "サバイバルで置いたチェストは 1 個だけ戻る" + where(level, chest, FnBlocks.CHEST_ITEM));
			helper.assertValueEqual(countItems(level, chest, Items.EMERALD, 10), 9, "中身も 9 個そのまま");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 100, padding = 16)
	public void survivalChestHandBreakNoDup(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos o = helper.absolutePos(new BlockPos(2, 1, 2));
		clear(level, o, 1, 5, 1);
		level.setBlock(o, Blocks.STONE.defaultBlockState(), 3);
		Player p = helper.makeMockPlayer(GameType.SURVIVAL);
		helper.assertTrue(placeAsPlayer(p, new ItemStack(FnBlocks.CHEST_ITEM, 1), o, Direction.UP), "石の上に置ける");
		BlockPos chest = o.above();
		helper.runAfterDelay(2, () -> {
			helper.assertTrue(level.getBlockState(chest).is(FnBlocks.CHEST) && fnAt(level, chest) != null, "石の上（乗っているだけ）は残る");
			level.destroyBlock(chest, true);
			helper.runAfterDelay(40, () -> {
				helper.assertTrue(fnAt(level, chest) == null, "手で壊すと部品も消える");
				helper.assertValueEqual(countItems(level, chest, FnBlocks.CHEST_ITEM, 10), 1, "壊すと 1 個（崩れの分と二重にならない）");
				helper.succeed();
			});
		});
	}

	@GameTest(maxTicks = 100)
	public void floorBreakDropsFurnace(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos o = helper.absolutePos(new BlockPos(2, 1, 2));
		clear(level, o, 1, 5, 1);
		W().placeBaseplate(level, o);
		Piece brick = W().place(level, null, T("brick_1x1"), LegoColor.WHITE, o.getX(), (o.getY() + 1) * 3, o.getZ(), 0);
		BlockPos f = o.above(2);
		level.setBlock(f, FnBlocks.FURNACE.defaultBlockState(), 3);
		((LegoFurnaceBlockEntity) level.getBlockEntity(f)).setItem(0, new ItemStack(Items.RAW_GOLD, 6));
		helper.runAfterDelay(2, () -> {
			helper.assertTrue(level.getBlockState(f).is(FnBlocks.FURNACE), "床のレゴの上のかまどは残る");
			W().remove(level, brick);
			helper.runAfterDelay(3, () -> {
				helper.assertTrue(level.getBlockState(f).isAir(), "床のレゴを壊すと上のかまどが崩れる");
				helper.assertValueEqual(countItems(level, f, Items.RAW_GOLD, 6), 6, "かまどの中身が散る");
				helper.succeed();
			});
		});
	}

	@GameTest(maxTicks = 100)
	public void handBreakChestDropsPlateAbove(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos o = helper.absolutePos(new BlockPos(2, 1, 2));
		clear(level, o, 1, 5, 1);
		W().placeBaseplate(level, o);
		BlockPos chest = o.above();
		level.setBlock(chest, FnBlocks.CHEST.defaultBlockState(), 3);
		Piece plate = W().place(level, null, T("plate_1x1"), LegoColor.YELLOW, o.getX(), (o.getY() + 2) * 3, o.getZ(), 0);
		helper.assertTrue(plate != null, "チェストの上のプレート");
		helper.runAfterDelay(2, () -> {
			helper.assertTrue(W().pieceAt(level, o.getX(), (o.getY() + 2) * 3, o.getZ()) != null, "つながっているので残る");
			level.destroyBlock(chest, false);
			helper.runAfterDelay(2, () -> {
				helper.assertTrue(fnAt(level, chest) == null, "チェストの部品が消える");
				helper.assertTrue(W().pieceAt(level, o.getX(), (o.getY() + 2) * 3, o.getZ()) == null, "上に載っていたプレートが崩れる");
				helper.succeed();
			});
		});
	}

	@GameTest(maxTicks = 100)
	public void plateOffsetChestFalls(GameTestHelper helper) {
		// プレート 1 枚でずれた上面（y3 が 3 の倍数でない）にはブロック単位のチェストはつながらない
		ServerLevel level = helper.getLevel();
		BlockPos o = helper.absolutePos(new BlockPos(2, 1, 2));
		clear(level, o, 1, 5, 1);
		W().placeBaseplate(level, o);
		int y3 = (o.getY() + 1) * 3;
		W().place(level, null, T("plate_1x1"), LegoColor.WHITE, o.getX(), y3, o.getZ(), 0);
		W().place(level, null, T("brick_1x1"), LegoColor.WHITE, o.getX(), y3 + 1, o.getZ(), 0);
		BlockPos chest = o.above(3);
		level.setBlock(chest, FnBlocks.CHEST.defaultBlockState(), 3);
		helper.runAfterDelay(3, () -> {
			helper.assertTrue(level.getBlockState(chest).isAir(), "すき間があるので落ちる");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 100)
	public void floatingBedFalls(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos foot = helper.absolutePos(new BlockPos(2, 5, 3)), head = foot.north();
		BlockState b = FnBlocks.BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
		level.setBlock(foot, b.setValue(BedBlock.PART, BedPart.FOOT), 3);
		level.setBlock(head, b.setValue(BedBlock.PART, BedPart.HEAD), 3);
		helper.runAfterDelay(3, () -> {
			helper.assertTrue(level.getBlockState(foot).isAir() && level.getBlockState(head).isAir(), "浮いたベッドは 2 マスとも落ちる");
			helper.assertTrue(fnAt(level, foot) == null && fnAt(level, head) == null, "部品も消える");
			helper.succeed();
		});
	}

	// ---- ベッドが崩れたときの数（4 方向 × サバイバル/クリエ） ----

	/** 浮いたベッドを置いて崩す。サバイバルで置いたものは 1 個、クリエは 0 個だけ戻る。 */
	private static void bedCase(GameTestHelper helper, Direction facing, boolean paid) {
		ServerLevel level = helper.getLevel();
		BlockPos foot = helper.absolutePos(new BlockPos(3, 5, 3)), head = foot.relative(facing);
		BlockState b = FnBlocks.BED.defaultBlockState().setValue(BedBlock.FACING, facing);
		level.setBlock(foot, b.setValue(BedBlock.PART, BedPart.FOOT), 3);
		level.setBlock(head, b.setValue(BedBlock.PART, BedPart.HEAD), 3);
		if (paid) amaguri.lego.fn.FnLogic.register(level, foot, level.getBlockState(foot), true);
		helper.runAfterDelay(3, () -> {
			helper.assertTrue(level.getBlockState(foot).isAir() && level.getBlockState(head).isAir(), "浮いたベッドは 2 マスとも落ちる");
			helper.assertTrue(fnAt(level, foot) == null && fnAt(level, head) == null, "部品も消える");
			helper.runAfterDelay(42, () -> {
				helper.assertValueEqual(countItems(level, foot, FnBlocks.BED_ITEM, 10), paid ? 1 : 0,
						facing + (paid ? " サバイバル: 1 個だけ戻る" : " クリエ: 戻らない") + where(level, foot, FnBlocks.BED_ITEM));
				helper.succeed();
			});
		});
	}

	@GameTest(maxTicks = 100, padding = 16) public void bedFallsNorthSurvival(GameTestHelper h) { bedCase(h, Direction.NORTH, true); }
	@GameTest(maxTicks = 100, padding = 16) public void bedFallsSouthSurvival(GameTestHelper h) { bedCase(h, Direction.SOUTH, true); }
	@GameTest(maxTicks = 100, padding = 16) public void bedFallsEastSurvival(GameTestHelper h) { bedCase(h, Direction.EAST, true); }
	@GameTest(maxTicks = 100, padding = 16) public void bedFallsWestSurvival(GameTestHelper h) { bedCase(h, Direction.WEST, true); }
	@GameTest(maxTicks = 100, padding = 16) public void bedFallsNorthCreative(GameTestHelper h) { bedCase(h, Direction.NORTH, false); }
	@GameTest(maxTicks = 100, padding = 16) public void bedFallsSouthCreative(GameTestHelper h) { bedCase(h, Direction.SOUTH, false); }
	@GameTest(maxTicks = 100, padding = 16) public void bedFallsEastCreative(GameTestHelper h) { bedCase(h, Direction.EAST, false); }
	@GameTest(maxTicks = 100, padding = 16) public void bedFallsWestCreative(GameTestHelper h) { bedCase(h, Direction.WEST, false); }

	// ---- 村人がレゴのベッドを家にする ----

	@GameTest(maxTicks = 1200)
	public void villagerTakesLegoBedAsHome(GameTestHelper helper) {
		for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
		BlockPos foot = new BlockPos(3, 2, 4), head = foot.north();
		BlockState b = FnBlocks.BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
		helper.setBlock(foot, b.setValue(BedBlock.PART, BedPart.FOOT));
		helper.setBlock(head, b.setValue(BedBlock.PART, BedPart.HEAD));
		BlockPos headAbs = helper.absolutePos(head);
		helper.assertTrue(net.minecraft.world.entity.ai.village.poi.PoiTypes.forState(helper.getLevel().getBlockState(headAbs))
				.map(hh -> hh.is(net.minecraft.world.entity.ai.village.poi.PoiTypes.HOME)).orElse(false), "頭の側は家（HOME）の POI");
		var v = helper.spawn(net.minecraft.world.entity.EntityTypes.VILLAGER, new BlockPos(1, 2, 1));
		helper.succeedWhen(() -> {
			helper.assertTrue(helper.getLevel().getPoiManager().existsAtPosition(net.minecraft.world.entity.ai.village.poi.PoiTypes.HOME, headAbs),
					"POI として登録される");
			var home = v.getBrain().getMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.HOME);
			helper.assertTrue(home.isPresent() && home.get().pos().equals(headAbs), "村人がレゴのベッドを家にする: " + home);
		});
	}

	// ---- ブロックと部品の食い違い ----

	@GameTest(maxTicks = 100)
	public void replaceFunctionalReRegisters(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos o = helper.absolutePos(new BlockPos(2, 1, 2));
		clear(level, o, 1, 4, 1);
		level.setBlock(o, Blocks.STONE.defaultBlockState(), 3);
		BlockPos p = o.above();
		level.setBlock(p, FnBlocks.CHEST.defaultBlockState(), 3);
		helper.assertTrue(fnAt(level, p) != null && fnAt(level, p).type() == T("fn_chest"), "チェストの部品");
		level.setBlock(p, FnBlocks.FURNACE.defaultBlockState(), 3);
		Piece q = fnAt(level, p);
		helper.assertTrue(q != null && q.type() == T("fn_furnace"), "/setblock でかまどに置き換えると、かまどの部品になる: " + q);
		helper.succeed();
	}

	@GameTest(maxTicks = 100, padding = 16)
	public void pieceWithoutBlockGivesNothing(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos at = helper.absolutePos(new BlockPos(3, 5, 3));
		clear(level, at.below(4), 1, 6, 1);
		// ブロックが無いのに部品だけ（払った印つき）: 外の道具でブロックだけ消された状態
		Piece ghost = W().addFunctional(level, T("fn_chest"), LegoColor.BROWN, at.getX(), at.getY() * 3, at.getZ(), 0, true);
		helper.assertTrue(ghost != null, "部品だけ登録");
		helper.runAfterDelay(45, () -> {
			helper.assertTrue(fnAt(level, at) == null, "浮いているので崩れる");
			helper.assertValueEqual(countItems(level, at, FnBlocks.CHEST_ITEM, 10), 0, "ブロックが無かったのでアイテムは出ない");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 100)
	public void staleSweptOnChunkLoad(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos o = helper.absolutePos(new BlockPos(2, 1, 2));
		clear(level, o, 1, 4, 1);
		level.setBlock(o, Blocks.STONE.defaultBlockState(), 3);
		BlockPos at = o.above();
		Piece ghost = W().addFunctional(level, T("fn_furnace"), LegoColor.DARK_GRAY, at.getX(), at.getY() * 3, at.getZ(), 0, true);
		helper.assertTrue(ghost != null, "部品だけ登録（石の上なので崩れない）");
		helper.runAfterDelay(2, () -> {
			helper.assertTrue(fnAt(level, at) != null, "まだ残っている");
			amaguri.lego.world.LegoWorldImpl.onChunkLoad(level, net.minecraft.world.level.ChunkPos.pack(at));
			helper.runAfterDelay(2, () -> {
				helper.assertTrue(fnAt(level, at) == null, "チャンクを読んだ後の掃除で消える");
				helper.succeed();
			});
		});
	}

	// ---- 加工機: 本物 → レゴ版（1:1、増えない） ----

	@GameTest(maxTicks = 100)
	public void pressConvertsOneToOne(GameTestHelper helper) {
		Object[][] pairs = {
			{Items.CHEST, FnBlocks.CHEST_ITEM}, {Items.CRAFTING_TABLE, FnBlocks.CRAFTING_TABLE_ITEM}, {Items.FURNACE, FnBlocks.FURNACE_ITEM},
			{Items.BED.white(), FnBlocks.BED_ITEM}, {Items.BED.red(), FnBlocks.BED_ITEM}, {Items.OAK_DOOR, FnBlocks.DOOR_ITEM},
			{Items.SPRUCE_DOOR, FnBlocks.DOOR_ITEM}, {Items.IRON_DOOR, FnBlocks.DOOR_ITEM}, {Items.TORCH, FnBlocks.TORCH_ITEM},
		};
		for (Object[] e : pairs) {
			PressState s = new PressState();
			helper.assertTrue(PressState.accepts(new ItemStack((Item) e[0])), e[0] + " は入れられる");
			s.setItem(0, new ItemStack((Item) e[0], 2));
			helper.assertTrue(s.fnResult().is((Item) e[1]), e[0] + " → " + e[1]);
			helper.assertFalse(s.canMake(1), e[0] + " は単位にしない");
		}
		helper.assertTrue(new PressState().fnResult().isEmpty(), "空なら何も出ない");
		helper.assertFalse(PressState.accepts(new ItemStack(FnBlocks.CHEST_ITEM)), "レゴ版は入れられない");

		helper.setBlock(BlockPos.ZERO, PressInit.PRESS_BLOCK);
		PressBlockEntity be = helper.getBlockEntity(BlockPos.ZERO, PressBlockEntity.class);
		ServerPlayer p = helper.makeMockServerPlayerInLevel();
		be.state().setItem(0, new ItemStack(Items.CHEST, 3));
		PressMenu m = (PressMenu) be.createMenu(1, p.getInventory(), p);
		helper.assertTrue(m.fnMode(), "本物を入れると 1:1 の変換");
		m.clicked(PressMenu.RESULT_SLOT, 0, ContainerInput.QUICK_MOVE, p);
		int lego = 0;
		for (int i = 0; i < p.getInventory().getContainerSize(); i++)
			if (p.getInventory().getItem(i).is(FnBlocks.CHEST_ITEM)) lego += p.getInventory().getItem(i).getCount();
		helper.assertValueEqual(lego, 3, "3 個 → レゴのチェスト 3 個");
		helper.assertTrue(be.state().getItem(0).isEmpty(), "入れたチェストは使い切る");
		helper.succeed();
	}

	/** 敵のつもりでランダムに操作しても「本物 + レゴ版」の数は種類ごとに変わらない。 */
	@GameTest(maxTicks = 100)
	public void pressNoDuplication(GameTestHelper helper) {
		helper.setBlock(BlockPos.ZERO, PressInit.PRESS_BLOCK);
		PressBlockEntity be = helper.getBlockEntity(BlockPos.ZERO, PressBlockEntity.class);
		ServerPlayer p1 = helper.makeMockServerPlayerInLevel();
		ServerPlayer p2 = helper.makeMockServerPlayerInLevel();
		p1.getInventory().setItem(9, new ItemStack(Items.CHEST, 20));
		p1.getInventory().setItem(10, new ItemStack(Items.TORCH, 30));
		p2.getInventory().setItem(11, new ItemStack(Items.BED.blue(), 1));
		p2.getInventory().setItem(12, new ItemStack(Items.OAK_DOOR, 5));
		p2.getInventory().setItem(13, new ItemStack(Items.FURNACE, 7));
		PressMenu[] menus = {(PressMenu) be.createMenu(1, p1.getInventory(), p1), (PressMenu) be.createMenu(2, p2.getInventory(), p2)};
		ServerPlayer[] ps = {p1, p2};
		List<Inventory> invs = List.of(p1.getInventory(), p2.getInventory());
		long[] start = totals(be.state(), invs, menus);
		Random rng = new Random(20261220L);
		ContainerInput[] kinds = {ContainerInput.PICKUP, ContainerInput.PICKUP, ContainerInput.QUICK_MOVE, ContainerInput.QUICK_MOVE, ContainerInput.SWAP, ContainerInput.PICKUP_ALL};
		int made = 0;
		for (int step = 0; step < 5000; step++) {
			int who = rng.nextInt(2);
			PressMenu m = menus[who];
			int r = rng.nextInt(10);
			if (r < 2) m.clickMenuButton(ps[who], PressMenu.BUTTON_TYPE_BASE + rng.nextInt(20));
			else {
				int slot = rng.nextBoolean() ? rng.nextInt(2) : rng.nextInt(38);
				ContainerInput k = kinds[rng.nextInt(kinds.length)];
				m.clicked(slot, k == ContainerInput.SWAP ? rng.nextInt(9) : rng.nextInt(2), k, ps[who]);
			}
			if (rng.nextInt(4) == 0) menus[1 - who].refresh();
			long[] now = totals(be.state(), invs, menus);
			for (int k = 0; k < start.length; k++) {
				if (now[k] != start[k]) {
					helper.fail("数が変わった: step=" + step + " 種類=" + k + " 開始=" + start[k] + " いま=" + now[k]);
					return;
				}
			}
			made = (int) Math.max(made, legoCount(invs));
		}
		helper.assertTrue(made > 5, "ちゃんとレゴ版が出ている（検査が空振りしていない）: " + made);
		helper.succeed();
	}

	private static int kind(ItemStack s) {
		if (s.isEmpty()) return -1;
		if (s.is(Items.CHEST) || s.is(FnBlocks.CHEST_ITEM)) return 0;
		if (s.is(Items.TORCH) || s.is(FnBlocks.TORCH_ITEM)) return 1;
		if (s.is(Items.BED.blue()) || s.is(FnBlocks.BED_ITEM)) return 2;
		if (s.is(Items.OAK_DOOR) || s.is(FnBlocks.DOOR_ITEM)) return 3;
		if (s.is(Items.FURNACE) || s.is(FnBlocks.FURNACE_ITEM)) return 4;
		return -1;
	}

	private static long[] totals(PressState st, List<Inventory> invs, PressMenu[] menus) {
		long[] t = new long[5];
		add(t, st.getItem(0));
		for (Inventory inv : invs) for (int i = 0; i < inv.getContainerSize(); i++) add(t, inv.getItem(i));
		for (PressMenu m : menus) add(t, m.getCarried());
		return t;
	}

	private static void add(long[] t, ItemStack s) {
		int k = kind(s);
		if (k >= 0) t[k] += s.getCount();
	}

	private static long legoCount(List<Inventory> invs) {
		long n = 0;
		for (Inventory inv : invs)
			for (int i = 0; i < inv.getContainerSize(); i++) {
				ItemStack s = inv.getItem(i);
				if (FnBlocks.items().contains(s.getItem())) n += s.getCount();
			}
		return n;
	}
}
