package amaguri.lego.api;

/**
 * レゴのマス（legobuild:lego_cell）1 ブロック分の描画データ。持ち主: world が作り、render が読む。
 * 1 ブロック = 縦 3 段（sub=0,1,2、下から）。各段: 部品の id（0 = 空）と色（LegoColor.ordinal、空は -1）。
 * クライアントでは LegoCellBlockEntity の getRenderData() がこれを返す（Fabric RenderDataBlockEntity）。
 */
public record CellRenderData(long[] ids, byte[] colors) {
	public static final CellRenderData EMPTY = new CellRenderData(new long[3], new byte[] {-1, -1, -1});

	public boolean empty(int sub) {
		return ids[sub] == 0;
	}
}
