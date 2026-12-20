package amaguri.lego.fn;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.FurnaceMenu;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** レゴのかまどの中身（バニラのかまどと同じ精錬）。 */
public class LegoFurnaceBlockEntity extends AbstractFurnaceBlockEntity {
	public LegoFurnaceBlockEntity(BlockPos pos, BlockState state) {
		super(FnBlocks.FURNACE_BE, pos, state, RecipeType.SMELTING);
	}

	@Override
	protected Component getDefaultName() {
		return Component.translatable("container.legobuild.lego_furnace");
	}

	@Override
	protected AbstractContainerMenu createMenu(int id, Inventory inv) {
		return new FurnaceMenu(id, inv, this, this.dataAccess);
	}
}
