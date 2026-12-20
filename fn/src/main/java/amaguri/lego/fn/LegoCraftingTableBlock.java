package amaguri.lego.fn;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.state.BlockState;

/** レゴの作業台（legobuild:lego_crafting_table）。画面はバニラの作業台と同じ（閉じない判定だけ自分のブロックで）。 */
public class LegoCraftingTableBlock extends CraftingTableBlock {
	public static final MapCodec<LegoCraftingTableBlock> CODEC = simpleCodec(LegoCraftingTableBlock::new);
	private static final Component TITLE = Component.translatable("container.crafting");

	public LegoCraftingTableBlock(Properties properties) {
		super(properties);
	}

	@Override
	public MapCodec<? extends CraftingTableBlock> codec() {
		return CODEC;
	}

	@Override
	protected MenuProvider getMenuProvider(BlockState state, Level level, BlockPos pos) {
		return new SimpleMenuProvider((id, inv, p) -> new LegoCraftingMenu(id, inv, ContainerLevelAccess.create(level, pos)), TITLE);
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
		super.onPlace(state, level, pos, old, moved);
		FnLogic.onPlace(state, level, pos, old);
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity by, ItemStack stack) {
		super.setPlacedBy(level, pos, state, by, stack);
		FnLogic.onPlacedBy(level, pos, state, by);
	}
}
