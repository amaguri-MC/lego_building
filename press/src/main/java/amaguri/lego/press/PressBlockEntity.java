package amaguri.lego.press;

import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** レゴ加工機の本体: 入れたブロックと「たまり」を持つ。壊すとブロックは返り、たまりは消える。 */
public class PressBlockEntity extends BlockEntity implements ExtendedMenuProvider<BlockPos> {
	private final PressState state = new PressState();

	public PressBlockEntity(BlockPos pos, BlockState blockState) {
		super(PressInit.BLOCK_ENTITY, pos, blockState);
		state.setOnChange(this::setChanged);
	}

	public PressState state() {
		return state;
	}

	@Override
	protected void saveAdditional(ValueOutput out) {
		super.saveAdditional(out);
		out.putInt("pool", state.pool());
		out.store("input", ItemStack.OPTIONAL_CODEC, state.getItem(0));
		out.putString("src", BuiltInRegistries.ITEM.getKey(state.lastSource()).toString());
	}

	@Override
	protected void loadAdditional(ValueInput in) {
		super.loadAdditional(in);
		ItemStack input = in.read("input", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
		if (!PressRules.accepts(input)) input = ItemStack.EMPTY; // 想定外の中身は読まない
		Item src = Items.AIR;
		Identifier srcId = Identifier.tryParse(in.getStringOr("src", "minecraft:air"));
		if (srcId != null) src = BuiltInRegistries.ITEM.getOptional(srcId).orElse(Items.AIR);
		if (src != Items.AIR && !PressRules.accepts(new ItemStack(src))) src = Items.AIR;
		state.loadRaw(input, in.getIntOr("pool", 0), src);
	}

	@Override
	public void preRemoveSideEffects(BlockPos pos, BlockState blockState) {
		// 壊されたとき: ブロックは返す。たまりは消える。開いている画面からはもう何も作れない。
		if (level != null && !level.isClientSide()) {
			ItemStack in = state.getItem(0).copy();
			state.getItems().set(0, ItemStack.EMPTY);
			state.markDestroyed();
			if (!in.isEmpty()) Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, in);
		}
		super.preRemoveSideEffects(pos, blockState);
	}

	@Override
	public Component getDisplayName() {
		return Component.translatable("container.legobuild.lego_press");
	}

	@Override
	public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
		return new PressMenu(id, inv, state, ContainerLevelAccess.create(level, worldPosition), () -> !isRemoved());
	}

	@Override
	public BlockPos getScreenOpeningData(ServerPlayer player) {
		return worldPosition;
	}
}
