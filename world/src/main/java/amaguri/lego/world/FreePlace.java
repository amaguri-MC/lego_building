package amaguri.lego.world;

import amaguri.lego.core.PieceType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * 自由に置くときの置き場所（サーバーの置く処理とクライアントの予告表示で同じ計算を使う）。
 * 狙った面の隣の段を基準にする: レゴの上面 → 上の段、下面 → 下の段、側面 → 同じ段の横、
 * ふつうのブロックの上面 → y3=(blockY+1)*3。面に沿う向きはカーソルを中心に、面から離れる向きは面から外へ伸ばす。
 */
public final class FreePlace {
	private FreePlace() {}

	/** マスの部品 id（0 = 空）。 */
	public interface Occupancy {
		long idAt(int x, int y3, int z);
	}

	/**
	 * 向き（0〜3）: スロープの低い側（rot0 で −Z 側）がプレイヤーの方を向くように決め、turns 回 90° 回す。
	 * 南を向く→0、西→1、北→2、東→3（rot は上から見て時計回り）。
	 */
	public static int rotFor(Direction facing, int turns) {
		int r = switch (facing) {
			case SOUTH -> 0;
			case WEST -> 1;
			case NORTH -> 2;
			case EAST -> 3;
			default -> 0;
		};
		return (r + turns) & 3;
	}

	/** 置き場所 {x, y3, z}。 */
	public static int[] compute(PieceType type, int rot, Vec3 hit, Direction face, BlockPos clicked, boolean clickedIsCell, Occupancy occ) {
		int sx = (rot & 1) == 0 ? type.w() : type.d();
		int sz = (rot & 1) == 0 ? type.d() : type.w();
		int h = type.h();
		int nx = face.getStepX(), ny = face.getStepY(), nz = face.getStepZ();
		int ax, az, y3;
		if (clickedIsCell) {
			double iy = hit.y - ny * 0.01;
			int base = clicked.getY() * 3;
			int cy = Math.max(base, Math.min(base + 2, (int) Math.floor(iy * 3)));
			int cx = clicked.getX(), cz = clicked.getZ();
			long id = occ.idAt(cx, cy, cz);
			if (id == 0) {
				// ポッチの出っ張りなどで空の段に当たったときは、近い段の部品を探す
				for (int k = 1; k <= 2 && id == 0; k++) {
					if (cy - k >= base && occ.idAt(cx, cy - k, cz) != 0) { cy -= k; id = occ.idAt(cx, cy, cz); }
					else if (cy + k <= base + 2 && occ.idAt(cx, cy + k, cz) != 0) { cy += k; id = occ.idAt(cx, cy, cz); }
				}
			}
			int bottom = cy, top = cy + 1;
			if (id != 0) {
				while (occ.idAt(cx, bottom - 1, cz) == id) bottom--;
				while (occ.idAt(cx, top, cz) == id) top++;
			}
			if (ny > 0) {
				y3 = top;
				ax = cx;
				az = cz;
			} else if (ny < 0) {
				y3 = bottom - h;
				ax = cx;
				az = cz;
			} else {
				y3 = bottom;
				ax = cx + nx;
				az = cz + nz;
			}
		} else {
			if (ny > 0) {
				y3 = (clicked.getY() + 1) * 3;
				ax = clicked.getX();
				az = clicked.getZ();
			} else if (ny < 0) {
				y3 = clicked.getY() * 3 - h;
				ax = clicked.getX();
				az = clicked.getZ();
			} else {
				y3 = clicked.getY() * 3;
				ax = clicked.getX() + nx;
				az = clicked.getZ() + nz;
			}
		}
		int x0 = nx > 0 ? ax : nx < 0 ? ax - sx + 1 : centered(hit.x, sx, ax);
		int z0 = nz > 0 ? az : nz < 0 ? az - sz + 1 : centered(hit.z, sz, az);
		return new int[] {x0, y3, z0};
	}

	/** カーソル c を中心に長さ len を置いたときの始まり（a を必ず含む）。 */
	static int centered(double c, int len, int a) {
		int v = (int) Math.round(c - len / 2.0);
		return Math.max(a - len + 1, Math.min(a, v));
	}
}
