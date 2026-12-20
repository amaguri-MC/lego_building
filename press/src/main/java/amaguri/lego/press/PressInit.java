package amaguri.lego.press;

import java.util.Set;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.inventory.MenuType;

/** レゴ加工機の登録。 */
public final class PressInit {
	private PressInit() {}

	public static final String NAMESPACE = "legobuild";
	public static final String NAME = "lego_press";

	public static PressBlock PRESS_BLOCK;
	public static BlockItem PRESS_ITEM;
	public static BlockEntityType<PressBlockEntity> BLOCK_ENTITY;
	public static MenuType<PressMenu> MENU_TYPE;

	public static void init() {
		PressConfig.load();
		Identifier id = Identifier.fromNamespaceAndPath(NAMESPACE, NAME);

		ResourceKey<Block> blockKey = ResourceKey.create(Registries.BLOCK, id);
		PRESS_BLOCK = Registry.register(BuiltInRegistries.BLOCK, blockKey,
				new PressBlock(BlockBehaviour.Properties.of().setId(blockKey).mapColor(MapColor.COLOR_RED).strength(3.0f).sound(SoundType.METAL)));

		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, id);
		PRESS_ITEM = Registry.register(BuiltInRegistries.ITEM, itemKey,
				new BlockItem(PRESS_BLOCK, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));

		BLOCK_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id,
				new BlockEntityType<>(PressBlockEntity::new, Set.of(PRESS_BLOCK)));

		MENU_TYPE = Registry.register(BuiltInRegistries.MENU, id,
				new ExtendedMenuType<PressMenu, BlockPos>((syncId, inv, pos) -> new PressMenu(syncId, inv), BlockPos.STREAM_CODEC));

		ResourceKey<CreativeModeTab> functional = ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace("functional_blocks"));
		CreativeModeTabEvents.modifyOutputEvent(functional).register(output -> output.accept(PRESS_ITEM));
	}
}
