package amaguri.lego;

import net.fabricmc.api.ModInitializer;

/** 入口（司令塔）。各担当の init を順に呼ぶ。cell・world を先に（他の担当が LegoApi.PIECES/WORLD を使うため）。 */
public class LegoMod implements ModInitializer {
	@Override
	public void onInitialize() {
		amaguri.lego.cell.CellInit.init();
		amaguri.lego.world.WorldInit.init();
		amaguri.lego.guide.GuideInit.init();
		amaguri.lego.press.PressInit.init();
		amaguri.lego.fn.FnInit.init();
	}
}
