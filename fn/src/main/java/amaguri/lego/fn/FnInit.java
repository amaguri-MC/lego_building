package amaguri.lego.fn;

import amaguri.lego.api.LegoApi;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;

/** fn 担当の入口: レゴ版のチェスト・作業台・かまど・ベッド・ドア・たいまつ。 */
public final class FnInit {
	private FnInit() {}

	public static void init() {
		FnBlocks.register();
		LegoApi.FUNCTIONAL = FnLogic.INSTANCE;
		FnPoi.register();

		ResourceKey<CreativeModeTab> lego = ResourceKey.create(Registries.CREATIVE_MODE_TAB, FnBlocks.id("lego"));
		CreativeModeTabEvents.modifyOutputEvent(lego).register(out -> {
			for (Item it : FnBlocks.items()) out.accept(it);
		});
		ResourceKey<CreativeModeTab> functional = ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace("functional_blocks"));
		CreativeModeTabEvents.modifyOutputEvent(functional).register(out -> {
			for (Item it : FnBlocks.items()) out.accept(it);
		});
	}
}
