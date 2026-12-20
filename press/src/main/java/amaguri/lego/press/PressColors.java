package amaguri.lego.press;

import amaguri.lego.core.LegoColor;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.MapColor;

/** ブロック → 色の候補（MapColor の RGB に近い LegoColor 3 つ。黄色っぽければ gold も入れる）。 */
public final class PressColors {
	private PressColors() {}

	public static final int CANDIDATES = 3;

	public static List<LegoColor> candidates(ItemStack stack) {
		if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem bi)) return List.of();
		MapColor mc = bi.getBlock().defaultMapColor();
		int rgb = mc == MapColor.NONE ? 0x999999 : mc.col;
		return candidatesFor(rgb);
	}

	/** RGB（0xRRGGBB）に近い順の候補。 */
	public static List<LegoColor> candidatesFor(int rgb) {
		List<LegoColor> all = new ArrayList<>(List.of(LegoColor.values()));
		all.sort((a, b) -> Long.compare(dist2(a.rgb(), rgb), dist2(b.rgb(), rgb)));
		List<LegoColor> out = new ArrayList<>(all.subList(0, CANDIDATES));
		if (isYellowish(rgb) && !out.contains(LegoColor.GOLD)) {
			out.set(CANDIDATES - 1, LegoColor.GOLD);
		}
		return List.copyOf(out);
	}

	private static long dist2(int a, int b) {
		long dr = ((a >> 16) & 255) - ((b >> 16) & 255);
		long dg = ((a >> 8) & 255) - ((b >> 8) & 255);
		long db = (a & 255) - (b & 255);
		return dr * dr + dg * dg + db * db;
	}

	/** 色相 38〜68 度・彩度 0.3 以上・明るさ 0.6 以上を「黄色っぽい」とする。 */
	static boolean isYellowish(int rgb) {
		float r = ((rgb >> 16) & 255) / 255f;
		float g = ((rgb >> 8) & 255) / 255f;
		float b = (rgb & 255) / 255f;
		float max = Math.max(r, Math.max(g, b));
		float min = Math.min(r, Math.min(g, b));
		float d = max - min;
		if (max <= 0f || d <= 0f) return false;
		float sat = d / max;
		if (sat < 0.3f || max < 0.6f) return false;
		float h;
		if (max == r) h = ((g - b) / d) % 6f;
		else if (max == g) h = (b - r) / d + 2f;
		else h = (r - g) / d + 4f;
		h *= 60f;
		if (h < 0f) h += 360f;
		return h >= 38f && h <= 68f;
	}
}
