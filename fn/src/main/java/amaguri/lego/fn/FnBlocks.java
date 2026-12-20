package amaguri.lego.fn;

import amaguri.lego.api.LegoApi;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BedItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DoubleHighBlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.StandingAndWallBlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/** レゴ版の機能ブロック・アイテム・BlockEntity の登録。 */
public final class FnBlocks {
	private FnBlocks() {}

	public static LegoChestBlock CHEST;
	public static LegoCraftingTableBlock CRAFTING_TABLE;
	public static LegoFurnaceBlock FURNACE;
	public static LegoBedBlock BED;
	public static LegoDoorBlock DOOR;
	public static LegoTorchBlock TORCH;
	public static LegoWallTorchBlock WALL_TORCH;

	public static Item CHEST_ITEM, CRAFTING_TABLE_ITEM, FURNACE_ITEM, BED_ITEM, DOOR_ITEM, TORCH_ITEM;

	public static BlockEntityType<LegoChestBlockEntity> CHEST_BE;
	public static BlockEntityType<LegoFurnaceBlockEntity> FURNACE_BE;

	static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(LegoApi.MOD_ID, path);
	}

	private static <B extends Block> B block(String name, Function<BlockBehaviour.Properties, B> f, BlockBehaviour.Properties p) {
		ResourceKey<Block> k = ResourceKey.create(Registries.BLOCK, id(name));
		return Registry.register(BuiltInRegistries.BLOCK, k, f.apply(p.setId(k)));
	}

	private static <I extends Item> I item(String name, Function<Item.Properties, I> f) {
		ResourceKey<Item> k = ResourceKey.create(Registries.ITEM, id(name));
		return Registry.register(BuiltInRegistries.ITEM, k, f.apply(new Item.Properties().setId(k).useBlockDescriptionPrefix()));
	}

	static void register() {
		CHEST = block("lego_chest", LegoChestBlock::new, BlockBehaviour.Properties.of()
				.mapColor(MapColor.WOOD).instrument(NoteBlockInstrument.BASS).strength(2.5f).sound(SoundType.WOOD));
		// ピストンで押せない（押すと部品の「払った」印が引き継げないため。チェスト・かまどは元から押せない）
		CRAFTING_TABLE = block("lego_crafting_table", LegoCraftingTableBlock::new, BlockBehaviour.Properties.of()
				.mapColor(MapColor.WOOD).instrument(NoteBlockInstrument.BASS).strength(2.5f).sound(SoundType.WOOD)
				.pushReaction(PushReaction.BLOCK));
		FURNACE = block("lego_furnace", LegoFurnaceBlock::new, BlockBehaviour.Properties.of()
				.mapColor(MapColor.STONE).instrument(NoteBlockInstrument.BASEDRUM).requiresCorrectToolForDrops().strength(3.5f)
				.lightLevel(s -> s.getValue(LegoFurnaceBlock.LIT) ? 13 : 0));
		BED = block("lego_bed", LegoBedBlock::new, BlockBehaviour.Properties.of()
				.mapColor(MapColor.COLOR_RED).sound(SoundType.WOOD).strength(0.2f).noOcclusion().pushReaction(PushReaction.DESTROY));
		DOOR = block("lego_door", LegoDoorBlock::new, BlockBehaviour.Properties.of()
				.mapColor(MapColor.COLOR_BROWN).instrument(NoteBlockInstrument.BASS).strength(3.0f).noOcclusion()
				.pushReaction(PushReaction.DESTROY).sound(SoundType.WOOD));
		TORCH = block("lego_torch", LegoTorchBlock::new, BlockBehaviour.Properties.of()
				.noCollision().instabreak().lightLevel(s -> 14).sound(SoundType.WOOD).pushReaction(PushReaction.DESTROY));
		WALL_TORCH = block("lego_wall_torch", LegoWallTorchBlock::new, BlockBehaviour.Properties.of()
				.noCollision().instabreak().lightLevel(s -> 14).sound(SoundType.WOOD).pushReaction(PushReaction.DESTROY)
				.overrideLootTable(TORCH.getLootTable()).overrideDescription(TORCH.getDescriptionId()));

		CHEST_ITEM = item("lego_chest", p -> new BlockItem(CHEST, p));
		CRAFTING_TABLE_ITEM = item("lego_crafting_table", p -> new BlockItem(CRAFTING_TABLE, p));
		FURNACE_ITEM = item("lego_furnace", p -> new BlockItem(FURNACE, p));
		BED_ITEM = item("lego_bed", p -> new BedItem(BED, p.stacksTo(1)));
		DOOR_ITEM = item("lego_door", p -> new DoubleHighBlockItem(DOOR, p));
		TORCH_ITEM = item("lego_torch", p -> new StandingAndWallBlockItem(TORCH, WALL_TORCH, Direction.DOWN, p));

		CHEST_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("lego_chest"),
				new BlockEntityType<>(LegoChestBlockEntity::new, Set.of(CHEST)));
		FURNACE_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("lego_furnace"),
				new BlockEntityType<>(LegoFurnaceBlockEntity::new, Set.of(FURNACE)));
	}

	/** クリエタブに並べる順。 */
	public static List<Item> items() {
		return List.of(CHEST_ITEM, CRAFTING_TABLE_ITEM, FURNACE_ITEM, BED_ITEM, DOOR_ITEM, TORCH_ITEM);
	}
}
