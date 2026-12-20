package amaguri.lego.guide;

import amaguri.lego.core.LegoColor;
import amaguri.lego.core.PieceType;
import net.minecraft.network.chat.Component;

/** 部品・色の日本語名（翻訳キーは lang_parts/guide）。 */
public final class Names {
	private Names() {}

	/** 「2x4ブロック」「1x2プレート」 */
	public static Component type(PieceType t) {
		return Component.translatable(t.isPlate() ? "legobuild.guide.type.plate" : "legobuild.guide.type.brick", t.w() + "x" + t.d());
	}

	/** 「茶」 */
	public static Component color(LegoColor c) {
		return Component.translatable("legobuild.guide.color." + c.id());
	}
}
