package amaguri.lego.client;

import net.fabricmc.api.ClientModInitializer;

/** クライアントの入口（司令塔）。 */
public class LegoClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		amaguri.lego.world.client.WorldClient.init();
		amaguri.lego.render.RenderClient.init();
		amaguri.lego.guide.client.GuideClient.init();
		amaguri.lego.press.client.PressClient.init();
	}
}
