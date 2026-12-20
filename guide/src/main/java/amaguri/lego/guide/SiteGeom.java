package amaguri.lego.guide;

import amaguri.lego.core.Blueprint;
import amaguri.lego.core.Piece;
import amaguri.lego.core.PieceType;
import java.util.ArrayList;
import java.util.List;

/**
 * 建設地の置き方（MC 非依存）。設計図を facing 回（上から見て 90° ずつ）回し、足あとの最小角 (minX, minZ) に置く。
 * 回転 1 回: 設計図内のマス (x, z) → (SZ-1-z, x)。設計図の正面（+Z 側）は facing=0:+Z, 1:-X, 2:-Z, 3:+X を向く。
 * 基礎板はブロック高さ y0 に敷き、その上面が設計図の y3=0（= 世界の (y0+1)*3）。
 */
public record SiteGeom(int sizeX, int sizeZ, int sizeY3, int facing, int minX, int y0, int minZ) {
	/** 床の外周（足あとの周り）。 */
	public static final int FLOOR_MARGIN = 2;
	/** 床の外側のなだらかにつなぐ帯。 */
	public static final int BAND = 6;

	public SiteGeom {
		facing = Math.floorMod(facing, 4);
	}

	public static SiteGeom of(Blueprint bp, int facing, int minX, int y0, int minZ) {
		return new SiteGeom(bp.sizeX(), bp.sizeZ(), bp.sizeY3(), facing, minX, y0, minZ);
	}

	/** 世界での足あとの X 方向の大きさ。 */
	public int fx() { return (facing & 1) == 0 ? sizeX : sizeZ; }
	public int fz() { return (facing & 1) == 0 ? sizeZ : sizeX; }
	public int maxX() { return minX + fx() - 1; }
	public int maxZ() { return minZ + fz() - 1; }
	/** 設計図の y3=0 の世界の y3。 */
	public int oy3() { return (y0 + 1) * 3; }

	public int floorMinX() { return minX - FLOOR_MARGIN; }
	public int floorMaxX() { return maxX() + FLOOR_MARGIN; }
	public int floorMinZ() { return minZ - FLOOR_MARGIN; }
	public int floorMaxZ() { return maxZ() + FLOOR_MARGIN; }

	public SiteGeom withY0(int y) { return new SiteGeom(sizeX, sizeZ, sizeY3, facing, minX, y, minZ); }

	/** 中心をなるべく保ったまま、向きを変える。 */
	public SiteGeom withFacing(int f) {
		f = Math.floorMod(f, 4);
		double cx = minX + fx() / 2.0, cz = minZ + fz() / 2.0;
		int nfx = (f & 1) == 0 ? sizeX : sizeZ, nfz = (f & 1) == 0 ? sizeZ : sizeX;
		return new SiteGeom(sizeX, sizeZ, sizeY3, f, (int) Math.floor(cx - nfx / 2.0), y0, (int) Math.floor(cz - nfz / 2.0));
	}

	/** 左右対称な部品（ブロック・プレート）か。rot2=rot0、rot3=rot1 とみなせる。 */
	public static boolean symmetric(PieceType t) {
		String id = t.id();
		return id.startsWith("brick_") || id.startsWith("plate_");
	}

	/** 向きをそろえる（左右対称なら 0/1、さらに正方形なら 0）。比較と表示の両方で使う。 */
	public static int normRot(PieceType t, int rot) {
		int r = Math.floorMod(rot, 4);
		if (symmetric(t)) {
			r &= 1;
			if (t.w() == t.d()) r = 0;
		}
		return r;
	}

	/**
	 * 設計図の部品 1 個を世界の座標へ（id はそのまま）。向きは rot + facing（mod 4）、位置は部品の占める箱ごと回す。
	 * 左右対称な部品の向きは normRot でそろえる。
	 */
	public Piece toWorld(Piece p) {
		int x = p.x(), z = p.z();
		int sx = p.sx(), sz = p.sz();
		int SX = sizeX, SZ = sizeZ;
		for (int i = 0; i < facing; i++) {
			int nx = SZ - z - sz;
			int nz = x;
			x = nx;
			z = nz;
			int t = sx; sx = sz; sz = t;
			t = SX; SX = SZ; SZ = t;
		}
		int rot = normRot(p.type(), p.rot() + facing);
		return new Piece(p.id(), p.type(), p.color(), minX + x, oy3() + p.y3(), minZ + z, rot);
	}

	public List<Piece> toWorld(List<Piece> pieces) {
		List<Piece> out = new ArrayList<>(pieces.size());
		for (Piece p : pieces) out.add(toWorld(p));
		return out;
	}

	/** 床からの距離（床の中は 0）。帯の判定に使う（ユークリッド距離で角を丸く）。 */
	public double distFromFloor(int x, int z) {
		int dx = x < floorMinX() ? floorMinX() - x : (x > floorMaxX() ? x - floorMaxX() : 0);
		int dz = z < floorMinZ() ? floorMinZ() - z : (z > floorMaxZ() ? z - floorMaxZ() : 0);
		return Math.sqrt(dx * dx + dz * dz);
	}

	public boolean inFootprint(int x, int z) {
		return x >= minX && x <= maxX() && z >= minZ && z <= maxZ();
	}

	public boolean inFloor(int x, int z) {
		return x >= floorMinX() && x <= floorMaxX() && z >= floorMinZ() && z <= floorMaxZ();
	}

	/** 整地の範囲（床＋帯）。 */
	public boolean inRegion(int x, int z) {
		return distFromFloor(x, z) <= BAND + 1e-9;
	}

	/** プレイヤーの向き（yaw）から facing: 設計図の正面がプレイヤーの方を向くように。 */
	public static int facingForYaw(float yaw) {
		int idx = Math.floorMod(Math.round(yaw / 90f), 4); // 0:+Z 1:-X 2:-Z 3:+X を見ている
		return (idx + 2) & 3;
	}

	/** 見ている方向の単位ベクトル（yaw から、4 方向に丸める）。 */
	public static int[] lookDir(float yaw) {
		int idx = Math.floorMod(Math.round(yaw / 90f), 4);
		return switch (idx) {
			case 0 -> new int[] {0, 1};
			case 1 -> new int[] {-1, 0};
			case 2 -> new int[] {0, -1};
			default -> new int[] {1, 0};
		};
	}

	/** プレイヤーの前に置く候補。足あとの手前の辺がプレイヤーから gap マス先、左右は中央。 */
	public static SiteGeom inFrontOf(Blueprint bp, double px, double pz, float yaw, int y0, int gap) {
		int f = facingForYaw(yaw);
		int[] d = lookDir(yaw);
		int nfx = (f & 1) == 0 ? bp.sizeX() : bp.sizeZ(), nfz = (f & 1) == 0 ? bp.sizeZ() : bp.sizeX();
		double depth = d[0] != 0 ? nfx : nfz;
		double cx = Math.floor(px) + 0.5 + d[0] * (gap + depth / 2.0);
		double cz = Math.floor(pz) + 0.5 + d[1] * (gap + depth / 2.0);
		return new SiteGeom(bp.sizeX(), bp.sizeZ(), bp.sizeY3(), f, (int) Math.floor(cx - nfx / 2.0), y0, (int) Math.floor(cz - nfz / 2.0));
	}
}
