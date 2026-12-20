package amaguri.lego.cell;

import amaguri.lego.api.CellRenderData;
import amaguri.lego.api.LegoApi;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import java.util.Set;

/** レゴのマス（legobuild:lego_cell）の登録と LegoApi.CELLS の実装。 */
public final class CellInit {
	private CellInit() {}

	public static final Identifier CELL_ID = Identifier.fromNamespaceAndPath(LegoApi.MOD_ID, "lego_cell");

	public static LegoCellBlock LEGO_CELL;
	public static BlockEntityType<LegoCellBlockEntity> LEGO_CELL_BE;

	public static void init() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, CELL_ID);
		BlockBehaviour.Properties props = BlockBehaviour.Properties.of()
			.setId(key)
			.instabreak()
			.noOcclusion()
			.dynamicShape()
			.noLootTable()
			.pushReaction(PushReaction.BLOCK)
			.sound(SoundType.STONE)
			.isValidSpawn((s, l, p, e) -> false)
			.isRedstoneConductor((s, l, p) -> false)
			.isSuffocating((s, l, p) -> false)
			.isViewBlocking((s, l, p) -> false);
		LEGO_CELL = Registry.register(BuiltInRegistries.BLOCK, key, new LegoCellBlock(props));
		LEGO_CELL_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, CELL_ID,
			new BlockEntityType<>(LegoCellBlockEntity::new, Set.of(LEGO_CELL)));
		LegoApi.CELLS = new CellsImpl();
	}

	/** 3 段とも空か。 */
	public static boolean allEmpty(CellRenderData d) {
		return d == null || (d.ids()[0] == 0 && d.ids()[1] == 0 && d.ids()[2] == 0);
	}

	/** 中身が同じか（record の配列は参照比較なので自前で比べる）。 */
	public static boolean same(CellRenderData a, CellRenderData b) {
		if (a == b) return true;
		if (a == null || b == null) return false;
		return java.util.Arrays.equals(a.ids(), b.ids()) && java.util.Arrays.equals(a.colors(), b.colors())
			&& java.util.Arrays.equals(a.meta(), b.meta());
	}

	/** 外から渡されたデータを複製し、空の段の色を -1・meta を 0 にそろえる。 */
	public static CellRenderData normalize(CellRenderData d) {
		if (allEmpty(d)) return CellRenderData.EMPTY;
		long[] ids = new long[3];
		byte[] colors = new byte[3];
		int[] meta = new int[3];
		for (int i = 0; i < 3; i++) {
			ids[i] = d.ids()[i];
			colors[i] = ids[i] == 0 ? -1 : d.colors()[i];
			meta[i] = ids[i] == 0 || d.meta() == null || d.meta().length <= i ? 0 : d.meta()[i];
		}
		return new CellRenderData(ids, colors, meta);
	}

	static final class CellsImpl implements LegoApi.Cells {
		@Override
		public boolean write(ServerLevel level, BlockPos pos, CellRenderData data) {
			BlockState cur = level.getBlockState(pos);
			boolean isCell = cur.is(LEGO_CELL);
			if (!isCell && !cur.isAir() && !cur.canBeReplaced()) return false;
			if (allEmpty(data)) {
				if (isCell) level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				return true;
			}
			if (!isCell) {
				if (!level.setBlock(pos, LEGO_CELL.defaultBlockState(), Block.UPDATE_ALL)) return false;
			}
			if (level.getBlockEntity(pos) instanceof LegoCellBlockEntity be) {
				be.setData(normalize(data));
				return true;
			}
			return false;
		}

		@Override
		public CellRenderData read(ServerLevel level, BlockPos pos) {
			if (level.getBlockState(pos).is(LEGO_CELL) && level.getBlockEntity(pos) instanceof LegoCellBlockEntity be) {
				return be.data();
			}
			return CellRenderData.EMPTY;
		}
	}
}
