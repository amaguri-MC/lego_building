package amaguri.lego.fn;

import amaguri.lego.api.LegoApi;
import amaguri.lego.core.LegoColor;
import amaguri.lego.core.Piece;
import amaguri.lego.core.PieceType;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;

/**
 * レゴ版の機能ブロックと「レゴの世界」（LegoApi.WORLD）のつなぎ。LegoApi.FUNCTIONAL の実装。
 * チェスト・作業台・かまど・ベッドは置かれたら部品（fn_*）として登録し、崩れたらブロックを消して中身を散らす。
 */
public final class FnLogic implements LegoApi.Functional {
	public static final FnLogic INSTANCE = new FnLogic();

	private FnLogic() {}

	/** ブロック → 部品の種類（崩れる判定に入らないものは null）。 */
	public static PieceType typeOf(Block b) {
		if (b == FnBlocks.CHEST) return PieceType.byId("fn_chest");
		if (b == FnBlocks.CRAFTING_TABLE) return PieceType.byId("fn_crafting_table");
		if (b == FnBlocks.FURNACE) return PieceType.byId("fn_furnace");
		if (b == FnBlocks.BED) return PieceType.byId("fn_bed");
		return null;
	}

	/** 部品の色（崩れの塊の色）。見た目の主な色に合わせる。 */
	public static LegoColor colorOf(PieceType t) {
		return switch (t.id()) {
			case "fn_crafting_table" -> LegoColor.TAN;
			case "fn_furnace" -> LegoColor.DARK_GRAY;
			case "fn_bed" -> LegoColor.RED;
			default -> LegoColor.BROWN;
		};
	}

	static Item itemOf(PieceType t) {
		return switch (t.id()) {
			case "fn_chest" -> FnBlocks.CHEST_ITEM;
			case "fn_crafting_table" -> FnBlocks.CRAFTING_TABLE_ITEM;
			case "fn_furnace" -> FnBlocks.FURNACE_ITEM;
			case "fn_bed" -> FnBlocks.BED_ITEM;
			default -> null;
		};
	}

	// ---- 置いた ----

	/** onPlace から: 別のブロックから変わったときだけ登録する（かまどの点灯・ベッドの使用中などは同じブロック）。 */
	static void onPlace(BlockState state, Level level, BlockPos pos, BlockState old) {
		if (!(level instanceof ServerLevel sl) || old.is(state.getBlock())) return;
		register(sl, pos, state, false);
	}

	/** setPlacedBy から: サバイバルで置いたら「払った」印（崩れたらアイテムに戻る）。 */
	static void onPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity by) {
		if (!(level instanceof ServerLevel sl)) return;
		if (by instanceof Player p && !p.hasInfiniteMaterials()) register(sl, pos, level.getBlockState(pos), true);
	}

	/** そのブロックを部品として登録する（もう登録済みなら paid だけ付ける）。登録できたら部品を返す。 */
	public static Piece register(ServerLevel level, BlockPos pos, BlockState state, boolean paid) {
		LegoApi.World w = LegoApi.WORLD;
		PieceType t = typeOf(state.getBlock());
		if (w == null || t == null) return null;
		int x = pos.getX(), z = pos.getZ(), rot = 0;
		if (state.getBlock() == FnBlocks.BED) {
			Direction f = state.getValue(BedBlock.FACING);
			BlockPos head = state.getValue(BedBlock.PART) == BedPart.HEAD ? pos : pos.relative(f);
			BlockPos foot = head.relative(f.getOpposite());
			// 両方そろってから（足側が先に置かれ、頭側はその後）
			if (!level.getBlockState(head).is(FnBlocks.BED) || !level.getBlockState(foot).is(FnBlocks.BED)) return null;
			x = Math.min(head.getX(), foot.getX());
			z = Math.min(head.getZ(), foot.getZ());
			rot = f.getAxis() == Direction.Axis.X ? 1 : 0; // fn_bed は 1x2（rot0 で Z 方向に 2）
		}
		Piece p = w.addFunctional(level, t, colorOf(t), x, pos.getY() * 3, z, rot, paid);
		if (p == null) LegoApiLog.LOG.info("機能ブロックを部品にできなかった（重なり）: {} {}", t.id(), pos);
		return p;
	}

	// ---- LegoApi.Functional ----

	@Override
	public boolean isFunctional(BlockState state) {
		return typeOf(state.getBlock()) != null;
	}

	@Override
	public boolean onCollapsed(ServerLevel level, Piece piece) {
		int[] c = piece.worldBottomCells();
		List<BlockPos> gone = new ArrayList<>();
		for (int i = 0; i < c.length; i += 3) {
			BlockPos pos = new BlockPos(c[i], Math.floorDiv(c[i + 1], 3), c[i + 2]);
			BlockState s = level.getBlockState(pos);
			if (typeOf(s.getBlock()) != piece.type()) continue;
			// 中身をその場に散らしてから空にする（ブロックを消したときに二重に出ないように）
			BlockEntity be = level.getBlockEntity(pos);
			if (be instanceof Container ct) {
				Containers.dropContents(level, pos, ct);
				ct.clearContent();
			}
			// 隣の形の更新をしない（ベッドの残りの半分が destroyBlock でアイテムになるのを防ぐ）。全部消してから知らせる
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			gone.add(pos);
		}
		for (BlockPos pos : gone) {
			level.updateNeighborsAt(pos, Blocks.AIR);
			Blocks.AIR.defaultBlockState().updateNeighbourShapes(level, pos, Block.UPDATE_ALL);
		}
		return !gone.isEmpty();
	}

	@Override
	public void onReplaced(ServerLevel level, BlockPos pos, BlockState state) {
		register(level, pos, state, false);
	}

	@Override
	public ItemStack item(Piece piece) {
		Item it = itemOf(piece.type());
		return it == null ? ItemStack.EMPTY : new ItemStack(it);
	}

	@Override
	public ItemStack legoVersion(ItemStack real) {
		if (real == null || real.isEmpty()) return ItemStack.EMPTY;
		Item it = real.getItem();
		Item out = null;
		if (it == Items.CHEST) out = FnBlocks.CHEST_ITEM;
		else if (it == Items.CRAFTING_TABLE) out = FnBlocks.CRAFTING_TABLE_ITEM;
		else if (it == Items.FURNACE) out = FnBlocks.FURNACE_ITEM;
		else if (it == Items.TORCH) out = FnBlocks.TORCH_ITEM;
		else if (it instanceof BlockItem bi) {
			Block b = bi.getBlock();
			if (b instanceof BedBlock && b != FnBlocks.BED) out = FnBlocks.BED_ITEM;
			else if (b instanceof DoorBlock && b != FnBlocks.DOOR) out = FnBlocks.DOOR_ITEM;
		}
		return out == null ? ItemStack.EMPTY : new ItemStack(out);
	}
}
