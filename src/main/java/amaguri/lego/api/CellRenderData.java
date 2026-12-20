package amaguri.lego.api;

/**
 * レゴのマス（legobuild:lego_cell）1 ブロック分の描画データ。持ち主: world が作り、render(cell) が読む。
 * 1 ブロック = 縦 3 段（sub=0,1,2、下から）。各段:
 *  ids    … 部品の id（0 = 空）
 *  colors … 色（LegoColor.ordinal、空は -1）
 *  meta   … 部品の形のどこか: {@link #meta(int, int, int, int, int)} で詰める（種類の番号・向き・部品の中の u,v,段）
 * クライアントでは LegoCellBlockEntity の getRenderData() がこれを返す（Fabric RenderDataBlockEntity）。
 */
public record CellRenderData(long[] ids, byte[] colors, int[] meta) {
	public static final CellRenderData EMPTY = new CellRenderData(new long[3], new byte[] {-1, -1, -1}, new int[3]);

	public boolean empty(int sub) {
		return ids[sub] == 0;
	}

	/** typeIndex = PieceType.all() の並び順の番号（0..63）、rot 0..3、u,v 0..15、layer = 部品の中の段 0..15（プレート単位、下から）。 */
	public static int meta(int typeIndex, int rot, int u, int v, int layer) {
		return (typeIndex & 63) | (rot & 3) << 6 | (u & 15) << 8 | (v & 15) << 12 | (layer & 15) << 16;
	}

	public static int typeIndex(int m) { return m & 63; }
	public static int rot(int m) { return m >> 6 & 3; }
	public static int u(int m) { return m >> 8 & 15; }
	public static int v(int m) { return m >> 12 & 15; }
	public static int layer(int m) { return m >> 16 & 15; }
}
