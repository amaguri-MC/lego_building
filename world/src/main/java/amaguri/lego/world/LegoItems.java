package amaguri.lego.world;

import amaguri.lego.api.LegoApi;
import amaguri.lego.core.LegoColor;
import amaguri.lego.core.PieceType;
import com.mojang.serialization.Codec;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/** 部品アイテム 20 種・基礎板・色のデータ部品・クリエタブ。LegoApi.PIECES の実装。 */
public final class LegoItems implements LegoApi.Pieces {
	private LegoItems() {}

	public static final LegoItems INSTANCE = new LegoItems();

	public static final Identifier BASEPLATE_ID = id("baseplate");
	public static final Identifier LEGO_CELL_ID = id("lego_cell");

	/** 部品の色（LegoColor の id 文字列）。これが正。 */
	public static DataComponentType<String> COLOR;
	public static Block BASEPLATE;
	public static Item BASEPLATE_ITEM;
	public static final Map<PieceType, PieceItem> ITEMS = new LinkedHashMap<>();
	private static final Map<PieceType, Integer> TYPE_INDEX = new IdentityHashMap<>();

	static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(LegoApi.MOD_ID, path);
	}

	static void register() {
		COLOR = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, id("color"),
				DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());

		ResourceKey<Block> bk = ResourceKey.create(Registries.BLOCK, BASEPLATE_ID);
		BASEPLATE = Registry.register(BuiltInRegistries.BLOCK, bk, new Block(BlockBehaviour.Properties.of()
				.setId(bk).mapColor(MapColor.COLOR_GREEN).strength(0.8f, 3.0f).sound(SoundType.STONE)));
		ResourceKey<Item> bik = ResourceKey.create(Registries.ITEM, BASEPLATE_ID);
		BASEPLATE_ITEM = Registry.register(BuiltInRegistries.ITEM, bik,
				new BlockItem(BASEPLATE, new Item.Properties().setId(bik).useBlockDescriptionPrefix()));

		int i = 0;
		for (PieceType t : PieceType.all()) {
			ResourceKey<Item> k = ResourceKey.create(Registries.ITEM, id(t.id()));
			PieceItem item = Registry.register(BuiltInRegistries.ITEM, k, new PieceItem(t, new Item.Properties().setId(k).stacksTo(64)));
			ITEMS.put(t, item);
			TYPE_INDEX.put(t, i++);
		}
		// 機能ブロック（アイテムは fn が持つ）: 保存・崩れの塊の番号だけ 28 番から続ける
		for (PieceType t : PieceType.functional()) TYPE_INDEX.put(t, i++);

		ResourceKey<CreativeModeTab> tk = ResourceKey.create(Registries.CREATIVE_MODE_TAB, id("lego"));
		Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, tk, FabricCreativeModeTab.builder()
				.title(Component.translatable("itemGroup.legobuild"))
				.icon(() -> INSTANCE.stack(PieceType.byId("brick_2x4"), LegoColor.RED, 1))
				.displayItems((params, out) -> {
					out.accept(new ItemStack(BASEPLATE_ITEM));
					for (PieceType t : PieceType.all())
						for (LegoColor c : LegoColor.values()) out.accept(INSTANCE.stack(t, c, 1));
				})
				.build());
	}

	public static int typeIndex(PieceType t) {
		return TYPE_INDEX.get(t);
	}

	public static PieceType typeByIndex(int i) {
		int n = PieceType.all().size();
		if (i >= 0 && i < n) return PieceType.all().get(i);
		int f = i - n;
		return f >= 0 && f < PieceType.functional().size() ? PieceType.functional().get(f) : null;
	}

	// ---- LegoApi.Pieces ----

	@Override
	public ItemStack stack(PieceType type, LegoColor color, int count) {
		ItemStack s = new ItemStack(ITEMS.get(type), count);
		s.set(COLOR, color.id());
		s.set(DataComponents.DYED_COLOR, new DyedItemColor(color.rgb()));
		s.set(DataComponents.TOOLTIP_DISPLAY, TooltipDisplay.DEFAULT.withHidden(DataComponents.DYED_COLOR, true));
		return s;
	}

	@Override
	public PieceType type(ItemStack stack) {
		return stack != null && stack.getItem() instanceof PieceItem p ? p.type : null;
	}

	@Override
	public LegoColor color(ItemStack stack) {
		String c = stack == null ? null : stack.get(COLOR);
		LegoColor col = c == null ? null : LegoColor.byId(c);
		return col == null ? LegoColor.WHITE : col;
	}
}
