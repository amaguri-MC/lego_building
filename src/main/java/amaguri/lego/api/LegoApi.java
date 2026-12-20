package amaguri.lego.api;

import amaguri.lego.core.LegoColor;
import amaguri.lego.core.Piece;
import amaguri.lego.core.PieceType;
import amaguri.lego.core.Structure;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * 担当どうしの約束（司令塔が管理。勝手に変えない）。
 * 各担当は自分の init で、自分が持ち主の欄に実装を入れる。他の担当はここを通してだけ呼ぶ。
 */
public final class LegoApi {
	private LegoApi() {}

	public static final String MOD_ID = "legobuild";

	/** 持ち主: world。レゴ部品のアイテム。 */
	public interface Pieces {
		/** 部品アイテムを作る（アイテム id は legobuild:<type.id()>、色は部品の色）。 */
		ItemStack stack(PieceType type, LegoColor color, int count);
		/** レゴ部品のアイテムでなければ null。 */
		PieceType type(ItemStack stack);
		LegoColor color(ItemStack stack);
	}

	/** 持ち主: world。サーバー側のレゴの世界。 */
	public interface World {
		/** その次元のレゴ構造（読み取り専用として扱う。書き換えは place/remove で）。 */
		Structure structure(ServerLevel level);
		Piece pieceAt(ServerLevel level, int x, int y3, int z);
		/** 部品を置く。重なる・ブロックがあるなら null。置いたら物理を回し、崩れたら演出する。by は null 可。 */
		Piece place(ServerLevel level, ServerPlayer by, PieceType type, LegoColor color, int x, int y3, int z, int rot);
		/** 部品を消す（アイテムは出さない）。物理を回す。 */
		void remove(ServerLevel level, Piece piece);
		/** 箱の中にかかる部品（両端含む、y3 単位）。 */
		List<Piece> piecesIn(ServerLevel level, int x0, int y30, int z0, int x1, int y31, int z1);
		/** レゴ基礎板ブロックを置く。 */
		void placeBaseplate(ServerLevel level, BlockPos pos);
		boolean isBaseplate(ServerLevel level, BlockPos pos);
	}

	/** 持ち主: cell（render 担当）。レゴのマスのブロック（legobuild:lego_cell）を読み書きする。world が呼ぶ。 */
	public interface Cells {
		/** そのブロック位置のマスを data にする。data が全部空なら空気に戻す。既存のブロックが空気/置き換え可/lego_cell 以外なら false。 */
		boolean write(ServerLevel level, BlockPos pos, CellRenderData data);
		/** lego_cell でなければ CellRenderData.EMPTY。 */
		CellRenderData read(ServerLevel level, BlockPos pos);
	}

	/** 持ち主: guide。world が呼ぶ。既定は何もしない。 */
	public interface Guide {
		/** 部品アイテムを使ったとき、ガイドの部品に吸着させたい場合はその置き場所（Piece の id は 0）を返す。無ければ null。 */
		default Piece snap(ServerPlayer player, PieceType type, LegoColor color, Vec3 hit, BlockPos clicked) { return null; }
		/** 部品が置かれた・消えた（崩れた含む）ときに呼ばれる。進み具合の更新用。 */
		default void onChanged(ServerLevel level, List<Piece> added, List<Piece> removed) {}
	}

	public static Pieces PIECES;
	public static Cells CELLS;
	public static World WORLD;
	public static Guide GUIDE = new Guide() {};
}
