package amaguri.lego.guide.client;

import amaguri.lego.guide.GuideNet;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.KeyMapping;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.resources.Identifier;

/** guide 担当のクライアント入口: 受信・半透明表示・HUD。 */
public final class GuideClient {
	private GuideClient() {}

	private static KeyMapping toggle, overview;

	/** 全体像のキー（既定 H）。 */
	public static KeyMapping overviewKey() {
		return overview;
	}

	/** ガイドの表示切替のキー（既定 G）。テストでも押す。 */
	public static KeyMapping toggleKey() {
		return toggle;
	}

	public static void init() {
		toggle = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.legobuild.guide_toggle", 71 /* GLFW_KEY_G */, KeyMapping.Category.GAMEPLAY));
		overview = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.legobuild.guide_overview", 72 /* GLFW_KEY_H */, KeyMapping.Category.GAMEPLAY));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (toggle.consumeClick()) ClientGuide.mode = (ClientGuide.mode + 1) % 3;
			while (overview.consumeClick()) ClientGuide.overview = !ClientGuide.overview;
		});
		ClientPlayNetworking.registerGlobalReceiver(GuideNet.SitePayload.TYPE, (p, ctx) -> ClientGuide.onSite(p));
		ClientPlayNetworking.registerGlobalReceiver(GuideNet.ClearPayload.TYPE, (p, ctx) -> ClientGuide.clear());
		ClientPlayNetworking.registerGlobalReceiver(GuideNet.ProgressPayload.TYPE, (p, ctx) -> ClientGuide.onProgress(p));
		ClientPlayNetworking.registerGlobalReceiver(GuideNet.CandidatePayload.TYPE,
				(p, ctx) -> {
					ClientGuide.candidate = p.show() ? p : null;
					ClientGuide.candPieces = p.show() ? GuideNet.unpack(p.pieces()) : java.util.List.of();
				});
		ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> ClientGuide.clearAll());
		LevelRenderEvents.BEFORE_TRANSLUCENT_TERRAIN.register(GuideRenderer::render);
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("legobuild", "guide_hud"), new GuideHud());
	}
}
