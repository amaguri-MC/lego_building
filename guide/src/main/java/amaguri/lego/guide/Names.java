package amaguri.lego.guide;

import amaguri.lego.core.LegoColor;
import amaguri.lego.core.PieceType;
import net.minecraft.network.chat.Component;

/** 部品・色の日本語名（翻訳キーは lang_parts/guide）。 */
public final class Names {
	private Names() {}

	/** 「2x4ブロック」「1x2プレート」 */
	public static Component type(PieceType t) {
		String id = t.id();
		String kind = id.startsWith("slope_inv_") ? "slope_inv" : id.substring(0, Math.max(0, id.indexOf('_')));
		String size = id.substring(Math.min(id.length(), kind.length() + 1));
		return Component.translatable("legobuild.guide.type." + kind, size);
	}

	/** 「茶」 */
	public static Component color(LegoColor c) {
		return Component.translatable("legobuild.guide.color." + c.id());
	}
}
