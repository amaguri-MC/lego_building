package amaguri.lego.cell;

import amaguri.lego.api.CellRenderData;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * レゴのマス。1 ブロック = 縦 3 段。形は埋まっている段の箱の和。
 * アイテムもドロップも無い（置く・壊すは world 担当が LegoApi.CELLS を通して行う）。
 */
public class LegoCellBlock extends BaseEntityBlock {
	public static final MapCodec<LegoCellBlock> CODEC = simpleCodec(LegoCellBlock::new);

	/** 段の埋まり方（bit0=下段, bit1=中段, bit2=上段）ごとの形。 */
	private static final VoxelShape[] SHAPES = new VoxelShape[8];

	static {
		for (int m = 0; m < 8; m++) {
			VoxelShape s = Shapes.empty();
			for (int i = 0; i < 3; i++) {
				if ((m & (1 << i)) != 0) s = Shapes.or(s, Shapes.box(0, i / 3.0, 0, 1, (i + 1) / 3.0, 1));
			}
			SHAPES[m] = s.optimize();
		}
	}

	public LegoCellBlock(Properties props) {
		super(props);
	}

	@Override
	protected MapCodec<? extends BaseEntityBlock> codec() {
		return CODEC;
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new LegoCellBlockEntity(pos, state);
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	public static int mask(CellRenderData d) {
		int m = 0;
		for (int i = 0; i < 3; i++) if (d.ids()[i] != 0) m |= 1 << i;
		return m;
	}

	public static VoxelShape shapeOf(CellRenderData d) {
		return SHAPES[mask(d)];
	}

	private static VoxelShape shapeAt(BlockGetter level, BlockPos pos) {
		BlockEntity be = level.getBlockEntity(pos);
		if (be instanceof LegoCellBlockEntity cell) return shapeOf(cell.data());
		return Shapes.empty();
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return shapeAt(level, pos);
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return shapeAt(level, pos);
	}
}
