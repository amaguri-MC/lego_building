package amaguri.lego.guide.client;

import amaguri.lego.guide.GuideNet;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.resources.Identifier;

/** guide 担当のクライアント入口: 受信・半透明表示・HUD。 */
public final class GuideClient {
	private GuideClient() {}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(GuideNet.SitePayload.TYPE, (p, ctx) -> ClientGuide.onSite(p));
		ClientPlayNetworking.registerGlobalReceiver(GuideNet.ClearPayload.TYPE, (p, ctx) -> ClientGuide.clear());
		ClientPlayNetworking.registerGlobalReceiver(GuideNet.ProgressPayload.TYPE, (p, ctx) -> ClientGuide.onProgress(p));
		ClientPlayNetworking.registerGlobalReceiver(GuideNet.CandidatePayload.TYPE,
				(p, ctx) -> ClientGuide.candidate = p.show() ? p : null);
		ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> ClientGuide.clearAll());
		LevelRenderEvents.BEFORE_TRANSLUCENT_TERRAIN.register(GuideRenderer::render);
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("legobuild", "guide_hud"), new GuideHud());
	}
}
