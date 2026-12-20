package amaguri.lego.press.client;

import amaguri.lego.core.LegoColor;
import amaguri.lego.core.PieceType;
import amaguri.lego.press.PressColors;
import amaguri.lego.press.PressMenu;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * レゴ加工機の画面。
 * 上から: 入れる枠 / 色の候補 / 部品の種類（上段ブロック・下段プレート）/ 説明 / 出す枠 / 持ち物。
 */
public class PressScreen extends AbstractContainerScreen<PressMenu> {
	private static final int W = 176;
	private static final int H = 224;

	// 色の候補ボタン
	private static final int CHIP_X = 34;
	private static final int CHIP_Y = 27;
	private static final int CHIP_W = 42;
	private static final int CHIP_H = 20;
	private static final int CHIP_STEP = 44;
	// 部品の種類ボタン
	private static final int TYPE_X = 3;
	private static final int TYPE_Y = 58;
	private static final int TYPE_W = 17;
	private static final int TYPE_H = 18;
	private static final int TYPE_ROW_STEP = 19;
	private static final int TYPE_COLS = 10;

	private static final int TEXT = 0xFF404040;

	public PressScreen(PressMenu menu, Inventory inv, Component title) {
		super(menu, inv, title, W, H);
		this.inventoryLabelY = H - 94;
	}

	// ---- 描画 ----

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float pt) {
		super.extractBackground(g, mx, my, pt);
		int x = leftPos;
		int y = topPos;
		// 本体の枠（バニラの灰色の画面に合わせる）
		g.fill(x, y, x + W, y + H, 0xFF000000);
		g.fill(x + 1, y + 1, x + W - 1, y + H - 1, 0xFFC6C6C6);
		g.fill(x + 1, y + 1, x + W - 2, y + 2, 0xFFFFFFFF);
		g.fill(x + 1, y + 1, x + 2, y + H - 2, 0xFFFFFFFF);
		g.fill(x + 2, y + H - 2, x + W - 1, y + H - 1, 0xFF555555);
		g.fill(x + W - 2, y + 2, x + W - 1, y + H - 1, 0xFF555555);

		// 枠の見出し
		g.text(font, Component.translatable("legobuild.press.caption.input"), x + 8, y + 17, TEXT, false);
		g.text(font, Component.translatable("legobuild.press.caption.color"), x + CHIP_X + 8, y + 17, TEXT, false);
		g.text(font, Component.translatable("legobuild.press.caption.parts"), x + 8, y + 49, TEXT, false);
		g.text(font, Component.translatable("legobuild.press.caption.output"), x + 150, y + 98, TEXT, false);

		for (Slot s : menu.slots) slotFrame(g, x + s.x - 1, y + s.y - 1);
		// 出す枠は目立たせる
		g.outline(x + 148, y + 106, 20, 20, 0xFF2E7D32);

		extractColorChips(g, mx, my);
		extractTypeButtons(g, mx, my);
		extractInfo(g);
	}

	private static void slotFrame(GuiGraphicsExtractor g, int x, int y) {
		g.fill(x, y, x + 18, y + 18, 0xFF373737);
		g.fill(x + 1, y + 1, x + 18, y + 18, 0xFFFFFFFF);
		g.fill(x + 1, y + 1, x + 17, y + 17, 0xFF8B8B8B);
	}

	private void extractColorChips(GuiGraphicsExtractor g, int mx, int my) {
		List<LegoColor> cands = menu.candidates();
		if (cands.isEmpty()) {
			g.text(font, Component.translatable("legobuild.press.hint.insert"), leftPos + CHIP_X, topPos + CHIP_Y + 6, 0xFF7A3B3B, false);
			return;
		}
		int sel = Math.min(menu.selectedColorIndex(), cands.size() - 1);
		for (int i = 0; i < cands.size(); i++) {
			LegoColor c = cands.get(i);
			int x = leftPos + CHIP_X + CHIP_STEP * i;
			int y = topPos + CHIP_Y;
			boolean hover = inRect(mx, my, x, y, CHIP_W, CHIP_H);
			int border = i == sel ? 0xFFFFFFFF : 0xFF555555;
			g.fill(x, y, x + CHIP_W, y + CHIP_H, border);
			g.fill(x + 1, y + 1, x + CHIP_W - 1, y + CHIP_H - 1, i == sel ? 0xFF6E8F6E : (hover ? 0xFF9A9A9A : 0xFF7C7C7C));
			int sx = x + 3;
			int sy = y + 3;
			g.fill(sx, sy, sx + CHIP_W - 6, sy + 7, 0xFF000000 | darken(c.rgb(), 0.6f));
			g.fill(sx + 1, sy + 1, sx + CHIP_W - 7, sy + 6, 0xFF000000 | c.rgb());
			g.centeredText(font, colorName(c), x + CHIP_W / 2, y + 11, 0xFFFFFFFF);
		}
	}

	private void extractTypeButtons(GuiGraphicsExtractor g, int mx, int my) {
		List<PieceType> all = PieceType.all();
		LegoColor shown = menu.selectedColor();
		int rgb = shown != null ? shown.rgb() : 0xC8C8C8;
		int sel = menu.selectedTypeIndex();
		for (int i = 0; i < all.size(); i++) {
			int x = leftPos + TYPE_X + TYPE_W * (i % TYPE_COLS);
			int y = topPos + TYPE_Y + TYPE_ROW_STEP * (i / TYPE_COLS);
			boolean hover = inRect(mx, my, x, y, TYPE_W, TYPE_H);
			g.fill(x, y, x + TYPE_W, y + TYPE_H, i == sel ? 0xFFFFFFFF : 0xFF373737);
			g.fill(x + 1, y + 1, x + TYPE_W - 1, y + TYPE_H - 1, i == sel ? 0xFF6E8F6E : (hover ? 0xFFA0A0A0 : 0xFF8B8B8B));
			pieceIcon(g, x, y, all.get(i), rgb);
		}
	}

	/** 部品の小さな絵: 上から見た形（長い辺が横）に、ポッチと、横から見た厚み（ブロックは厚く・プレートは薄く）。 */
	private static void pieceIcon(GuiGraphicsExtractor g, int cellX, int cellY, PieceType t, int rgb) {
		int longSide = Math.max(t.w(), t.d());
		int shortSide = Math.min(t.w(), t.d());
		int u = 2;
		int w = longSide * u;
		int h = shortSide * u;
		int side = t.isPlate() ? 1 : 3;
		int total = h + side;
		int x0 = cellX + (TYPE_W - w) / 2;
		int y0 = cellY + (TYPE_H - total) / 2;
		int edge = 0xFF000000 | darken(rgb, 0.6f);
		int body = 0xFF000000 | rgb;
		int stud = 0xFF000000 | lighten(rgb, 0.45f);
		int sideC = 0xFF000000 | darken(rgb, 0.75f);
		// 上面（縁は暗い同系色）
		g.fill(x0, y0, x0 + w, y0 + h, body);
		g.fill(x0, y0 + h - 1, x0 + w, y0 + h, edge);
		g.fill(x0 + w - 1, y0, x0 + w, y0 + h, edge);
		// ポッチ
		for (int cx = 0; cx < longSide; cx++) {
			for (int cy = 0; cy < shortSide; cy++) {
				int px = x0 + cx * u;
				int py = y0 + cy * u;
				g.fill(px, py, px + 1, py + 1, stud);
			}
		}
		// 横から見た厚み
		g.fill(x0, y0 + h, x0 + w, y0 + h + side, sideC);
		g.fill(x0, y0 + h + side - 1, x0 + w, y0 + h + side, edge);
	}

	private void extractInfo(GuiGraphicsExtractor g) {
		int x = leftPos + 8;
		int y = topPos + 99;
		PieceType t = menu.selectedType();
		LegoColor c = menu.selectedColor();
		int per = menu.state().perBlock();
		int blocks = menu.state().blocks();
		int pool = menu.state().pool();
		if (menu.fnMode()) {
			g.text(font, Component.translatable("legobuild.press.info.fn", menu.state().fnResult().getHoverName()), x, y, 0xFF1B5E20, false);
			g.text(font, Component.translatable("legobuild.press.info.fn_stock", blocks), x, y + 20, TEXT, false);
			return;
		}
		if (t == null) {
			g.text(font, Component.translatable("legobuild.press.hint.pick"), x, y, TEXT, false);
		} else {
			Component name = c != null ? pieceName(t, c) : pieceKind(t);
			g.text(font, Component.translatable("legobuild.press.info.make", name), x, y, TEXT, false);
			boolean ok = menu.canTake();
			g.text(font, Component.translatable("legobuild.press.info.need", t.weight(), pool), x, y + 10, ok ? 0xFF1B5E20 : 0xFF8B1A1A, false);
		}
		g.text(font, Component.translatable("legobuild.press.info.stock", blocks, blocks * per), x, y + 20, TEXT, false);
	}

	@Override
	protected void extractTooltip(GuiGraphicsExtractor g, int mx, int my) {
		super.extractTooltip(g, mx, my);
		int idx = typeIndexAt(mx, my);
		if (idx >= 0) {
			PieceType t = PieceType.all().get(idx);
			List<Component> lines = new ArrayList<>();
			lines.add(pieceKind(t));
			lines.add(Component.translatable("legobuild.press.tip.cost", t.weight()));
			g.setComponentTooltipForNextFrame(font, lines, mx, my);
			return;
		}
		int ci = chipIndexAt(mx, my);
		List<LegoColor> cands = menu.candidates();
		if (ci >= 0 && ci < cands.size()) {
			g.setTooltipForNextFrame(font, colorName(cands.get(ci)), mx, my);
		}
	}

	// ---- クリック ----

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == 0) {
			int mx = (int) event.x();
			int my = (int) event.y();
			int ti = typeIndexAt(mx, my);
			if (ti >= 0) {
				send(PressMenu.BUTTON_TYPE_BASE + ti);
				return true;
			}
			int ci = chipIndexAt(mx, my);
			if (ci >= 0 && ci < menu.candidates().size()) {
				send(PressMenu.BUTTON_COLOR_BASE + ci);
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	private void send(int id) {
		if (minecraft != null && minecraft.gameMode != null) {
			minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
		}
	}

	private int typeIndexAt(int mx, int my) {
		for (int i = 0; i < PieceType.all().size(); i++) {
			int x = leftPos + TYPE_X + TYPE_W * (i % TYPE_COLS);
			int y = topPos + TYPE_Y + TYPE_ROW_STEP * (i / TYPE_COLS);
			if (inRect(mx, my, x, y, TYPE_W, TYPE_H)) return i;
		}
		return -1;
	}

	private int chipIndexAt(int mx, int my) {
		for (int i = 0; i < PressColors.CANDIDATES; i++) {
			if (inRect(mx, my, leftPos + CHIP_X + CHIP_STEP * i, topPos + CHIP_Y, CHIP_W, CHIP_H)) return i;
		}
		return -1;
	}

	private static boolean inRect(int mx, int my, int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	// ---- 名前・色の計算 ----

	static Component colorName(LegoColor c) {
		return Component.translatable("legobuild.press.color." + c.id());
	}

	static Component pieceKind(PieceType t) {
		String size = t.w() + "x" + t.d();
		return Component.translatable(t.isPlate() ? "legobuild.press.piece.plate" : "legobuild.press.piece.brick", size);
	}

	static Component pieceName(PieceType t, LegoColor c) {
		return Component.translatable("legobuild.press.piece.named", pieceKind(t), colorName(c));
	}

	private static int darken(int rgb, float f) {
		int r = (int) (((rgb >> 16) & 255) * f);
		int gg = (int) (((rgb >> 8) & 255) * f);
		int b = (int) ((rgb & 255) * f);
		return (r << 16) | (gg << 8) | b;
	}

	private static int lighten(int rgb, float f) {
		int r = ((rgb >> 16) & 255);
		int gg = ((rgb >> 8) & 255);
		int b = (rgb & 255);
		r += (int) ((255 - r) * f);
		gg += (int) ((255 - gg) * f);
		b += (int) ((255 - b) * f);
		return (r << 16) | (gg << 8) | b;
	}
}
