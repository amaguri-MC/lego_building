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

	private static KeyMapping toggle, color;

	/** ガイドの色のキー（既定 V）。 */
	public static KeyMapping colorKey() {
		return color;
	}

	/** ガイドの表示範囲のキー（既定 G: 段ごと→1個ずつ→全部→非表示）。テストでも押す。 */
	public static KeyMapping toggleKey() {
		return toggle;
	}

	/** テスト用: 表示範囲（0 段ごと / 1 1個ずつ / 2 全部 / 3 非表示）と色を直接決める。 */
	public static void setScope(int scope, boolean vivid) {
		ClientGuide.scope = scope;
		ClientGuide.vivid = vivid;
	}

	public static void init() {
		toggle = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.legobuild.guide_toggle", 71 /* GLFW_KEY_G */, KeyMapping.Category.GAMEPLAY));
		color = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.legobuild.guide_color", 86 /* GLFW_KEY_V */, KeyMapping.Category.GAMEPLAY));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (toggle.consumeClick()) ClientGuide.scope = (ClientGuide.scope + 1) % 4;
			while (color.consumeClick()) ClientGuide.vivid = !ClientGuide.vivid;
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
