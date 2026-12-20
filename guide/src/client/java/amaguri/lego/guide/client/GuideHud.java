package amaguri.lego.guide.client;

import amaguri.lego.core.Piece;
import amaguri.lego.guide.GuideNet;
import amaguri.lego.guide.Names;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * 画面左上の小さな表示。細い線と文字だけ（カードにしない）。
 * 設計図名 / 進み具合「523 / 1143（46%）」＋細い棒 / 次の部品＋色の見本 / 段と、この段の残り。
 */
final class GuideHud implements HudElement {
	private static final int X = 6, Y = 6;
	private static final int ACCENT = 0xFFE8C14A;
	private static final int TEXT = 0xFFFFFFFF;
	private static final int SUB = 0xFFC8CCD0;
	private static final int LINE = 0x66FFFFFF;

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return;
		String dim = mc.level.dimension().identifier().toString();
		Font font = mc.font;
		int lh = font.lineHeight + 3;
		if (ClientGuide.has() && dim.equals(ClientGuide.dim)) {
			int x = X + 6, y = Y;
			int w = 132;
			g.text(font, ClientGuide.name, x, y, TEXT, true);
			y += lh;
			if (ClientGuide.phase == 0) {
				String s = Component.translatable("legobuild.guide.hud.flatten", ClientGuide.flatten).getString();
				g.text(font, s, x, y, SUB, true);
				y += lh - 1;
				bar(g, x, y, w, ClientGuide.flatten / 100f);
				y += 4;
			} else {
				int total = ClientGuide.pieces.size();
				int done = ClientGuide.doneCount;
				int pct = total == 0 ? 100 : done * 100 / total;
				String s = Component.translatable("legobuild.guide.hud.progress", done, total, pct).getString();
				g.text(font, s, x, y, TEXT, true);
				w = Math.max(w, font.width(s));
				y += lh - 1;
				bar(g, x, y, w, total == 0 ? 1f : done / (float) total);
				y += 6;
				Piece n = ClientGuide.nextPiece();
				if (n == null) {
					g.text(font, Component.translatable("legobuild.guide.hud.complete").getString(), x, y, ACCENT, true);
					y += lh;
				} else {
					ClientGuide.refresh();
					// 色の見本（細い枠つきの小さな四角）
					int sw = 7;
					g.fill(x, y, x + sw + 2, y + sw + 2, 0xCC000000);
					g.fill(x + 1, y + 1, x + 1 + sw, y + 1 + sw, 0xFF000000 | n.color().rgb());
					String nt = Component.translatable("legobuild.guide.hud.next",
							Names.type(n.type()).getString() + " " + Names.color(n.color()).getString()).getString();
					g.text(font, nt, x + sw + 6, y + 1, TEXT, true);
					y += lh + 1;
					int layer = n.y3() - ClientGuide.oy3 + 1;
					String ls = Component.translatable("legobuild.guide.hud.layer", layer, Math.max(1, ClientGuide.sizeY3)).getString()
							+ "   " + Component.translatable("legobuild.guide.hud.layer_left", ClientGuide.leftInLayer).getString();
					g.text(font, ls, x, y, SUB, true);
					y += lh;
				}
			}
			// いまの表示モード（小さく）
			if (ClientGuide.phase == 1) {
				String m = Component.translatable("legobuild.guide.hud.scope." + ClientGuide.scope).getString()
						+ "  " + Component.translatable(ClientGuide.vivid ? "legobuild.guide.hud.color.vivid" : "legobuild.guide.hud.color.normal").getString()
						+ (ClientGuide.buildMode != 0 ? "  " + Component.translatable("legobuild.guide.hud.build",
								Component.translatable("legobuild.guide.mode.name." + ClientGuide.buildMode)).getString() : "");
				g.pose().pushMatrix();
				g.pose().translate(x, y - 1);
				g.pose().scale(0.75f, 0.75f);
				g.text(font, m, 0, 0, ClientGuide.scope == ClientGuide.SCOPE_HIDDEN ? 0xFFFF9A6A : 0xFF9FD8F0, true);
				g.pose().popMatrix();
				y += lh - 2;
			}
			// 左の細い線
			g.fill(X, Y, X + 1, y - 3, ACCENT);
			return;
		}
		GuideNet.CandidatePayload c = ClientGuide.candidate;
		if (c != null && c.show() && dim.equals(c.dim())) {
			String s = Component.translatable("legobuild.guide.hud.candidate", c.name()).getString();
			g.text(font, s, X + 6, Y, TEXT, true);
			g.fill(X, Y, X + 1, Y + font.lineHeight, ACCENT);
		}
	}

	private static void bar(GuiGraphicsExtractor g, int x, int y, int w, float f) {
		g.fill(x, y, x + w, y + 1, LINE);
		int fw = Math.round(w * Math.max(0, Math.min(1, f)));
		g.fill(x, y - 1, x + fw, y + 1, ACCENT);
	}
}
