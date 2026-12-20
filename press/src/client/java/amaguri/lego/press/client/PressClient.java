package amaguri.lego.press.client;

import amaguri.lego.press.PressInit;
import net.minecraft.client.gui.screens.MenuScreens;

/** レゴ加工機のクライアント側（画面の登録）。 */
public final class PressClient {
	private PressClient() {}

	public static void init() {
		MenuScreens.register(PressInit.MENU_TYPE, PressScreen::new);
	}
}
