package amaguri.lego.fn;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;

/** レゴのベッド（legobuild:lego_bed）。寝る・夜を飛ばす・リスポーン地点はバニラのベッドと同じ。2 マス。 */
public class LegoBedBlock extends BedBlock {
	@SuppressWarnings({"unchecked", "rawtypes"})
	public static final MapCodec<BedBlock> CODEC = (MapCodec) simpleCodec(LegoBedBlock::new);

	public LegoBedBlock(Properties properties) {
		super(DyeColor.RED, properties);
	}

	@Override
	public MapCodec<BedBlock> codec() {
		return CODEC;
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
		super.onPlace(state, level, pos, old, moved);
		FnLogic.onPlace(state, level, pos, old);
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity by, ItemStack stack) {
		super.setPlacedBy(level, pos, state, by, stack); // ここで頭の側が置かれる
		FnLogic.onPlacedBy(level, pos, state, by);
	}
}
