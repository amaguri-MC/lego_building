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
import net.minecraft.world.level.block.state.BlockState;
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
		/**
		 * 機能ブロック（PieceType.isFunctional の種類。ブロックは呼び出し側が先に置いておく）を部品として登録し、物理を回す。
		 * 同じ場所に同じ種類が登録済みならそれを返す（paid が true なら印を付ける）。他の部品と重なるなら null。
		 * paid = サバイバルで置いた（崩れたとき Functional.item をアイテムとして出す）。
		 */
		default Piece addFunctional(ServerLevel level, PieceType type, LegoColor color, int x, int y3, int z, int rot, boolean paid) { return null; }
		/** 機能ブロックの部品を消す（アイテムは出さない）。物理を回す。ブロックが消えたときは world が自分で呼ぶ。 */
		default void removeFunctional(ServerLevel level, Piece piece) {}
		/** 箱の中にかかる部品（両端含む、y3 単位）。機能ブロックは含まない。 */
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

	/** 持ち主: fn。レゴ版の機能ブロック（チェスト・作業台・かまど・ベッド・ドア・たいまつ）。world と press が呼ぶ。 */
	public interface Functional {
		/** レゴ部品として構造に入る機能ブロック（チェスト・作業台・かまど・ベッド）か。world は地面（GroundQuery）から外す。 */
		boolean isFunctional(BlockState state);
		/**
		 * 物理で崩れた（部品は構造から消えた後）: ブロックを消し、中身をその場に散らす。ブロックのアイテムは出さない。
		 * 実際にブロックを消したら true（ブロックがもう無かった＝部品だけ残っていたなら false。world はそのときアイテムを出さない）。
		 */
		boolean onCollapsed(ServerLevel level, Piece piece);
		/** 機能ブロックが別の機能ブロックに置き換わった（world が古い部品を消した後に呼ぶ）: 新しいブロックを部品として登録し直す。 */
		default void onReplaced(ServerLevel level, BlockPos pos, BlockState state) {}
		/** 崩れたときに戻るアイテム（world がサバイバルで置いた部品の分だけ出す）。 */
		ItemStack item(Piece piece);
		/** レゴ加工機: 本物の品物（チェスト等）1 個に対応するレゴ版 1 個。対象外なら ItemStack.EMPTY。 */
		ItemStack legoVersion(ItemStack real);
	}

	public static Pieces PIECES;
	public static Cells CELLS;
	public static World WORLD;
	public static Guide GUIDE = new Guide() {};
	public static Functional FUNCTIONAL;
}
