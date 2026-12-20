package amaguri.lego.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 部品の種類。id は "brick_AxB" / "plate_AxB" / "slope_Nx2" / "slope_inv_Nx2" / "arch_1x4" / "arch_1x6x2"、
 * 機能ブロックは "fn_chest" / "fn_crafting_table" / "fn_furnace" / "fn_bed"（functional()）。
 * A=X方向(rot=0)、B=Z方向。
 *
 * <p>各種類は部品の中の座標 (u,v,段s) で次の 3 つを持つ（u: 0..A-1, v: 0..B-1, s: 0..h-1 で 0 が一番下）。
 * <ul>
 * <li>占めるマス（重なり判定・当たり判定・重さ。空洞は含まない）</li>
 * <li>底の接続マス（s=0 の占めるマスのうち、下の部品とつながる所）</li>
 * <li>上面のポッチのマス（s=h-1 の占めるマスのうち、上の部品とつながる所）</li>
 * </ul>
 *
 * <p>形の図（v 方向の断面。左が v=0、上が s=h-1。# は占める、. は空洞）:
 * <pre>
 * slope_Nx2 (h=3)         slope_inv_Nx2 (h=3)     arch_1x4 (h=3)
 *   v: 0 1                  v: 0 1                  v: 0 1 2 3
 * s=2  . #  ポッチは v=1    s=2  # #  全面ポッチ     s=2  # # # #  全面ポッチ
 * s=1  # #                s=1  # #                s=1  # . . #
 * s=0  # #  底は全面      s=0  . #  底は v=1 だけ  s=0  # . . #  底は v=0,3 だけ
 *
 * arch_1x6x2 (h=6)  底は v=0,5 だけ。上面は全面ポッチ。空洞が弧を描く。
 *   v: 0 1 2 3 4 5
 * s=5  # # # # # #
 * s=4  # # # # # #
 * s=3  # # . . # #
 * s=2  # # . . # #
 * s=1  # . . . . #
 * s=0  # . . . . #
 * </pre>
 * 重さ = 占めるマスの数。
 */
public final class PieceType {
    private static final int[][] SIZES = {
        {1, 1}, {1, 2}, {1, 3}, {1, 4}, {1, 6}, {1, 8}, {2, 2}, {2, 3}, {2, 4}, {2, 6}
    };
    private static final List<PieceType> ALL;
    private static final List<PieceType> FUNCTIONAL;
    private static final Map<String, PieceType> BY_ID = new HashMap<>();

    static {
        List<PieceType> list = new ArrayList<>();
        for (int plate = 0; plate < 2; plate++) {
            for (int[] s : SIZES) list.add(solid(plate == 1, s[0], s[1]));
        }
        for (int n : new int[] {1, 2, 4}) list.add(slope(n, false));
        for (int n : new int[] {1, 2, 4}) list.add(slope(n, true));
        list.add(arch14());
        list.add(arch16x2());
        ALL = Collections.unmodifiableList(list);
        for (PieceType t : list) BY_ID.put(t.id, t);
        FUNCTIONAL = List.of(fnBox("fn_chest"), fnBox("fn_crafting_table"), fnBox("fn_furnace"), fnBed());
        for (PieceType t : FUNCTIONAL) BY_ID.put(t.id, t);
    }

    private final String id;
    private final boolean plate;
    private final boolean functional;
    private final int a, b, h;
    private final int[] occ;     // u,v,s の並び
    private final int[] bottom;  // u,v の並び（s=0）
    private final int[] stud;    // u,v の並び（s=h-1）
    private final boolean[][] bottomGrid, studGrid;
    private final int[] canon = new int[4];

    private PieceType(String id, boolean plate, int a, int b, int h,
                      boolean[][][] occGrid, boolean[][] bottomGrid, boolean[][] studGrid) {
        this(id, plate, false, a, b, h, occGrid, bottomGrid, studGrid);
    }

    private PieceType(String id, boolean plate, boolean functional, int a, int b, int h,
                      boolean[][][] occGrid, boolean[][] bottomGrid, boolean[][] studGrid) {
        this.id = id;
        this.plate = plate;
        this.functional = functional;
        this.a = a;
        this.b = b;
        this.h = h;
        this.bottomGrid = bottomGrid;
        this.studGrid = studGrid;
        List<Integer> o = new ArrayList<>(), bt = new ArrayList<>(), st = new ArrayList<>();
        for (int u = 0; u < a; u++)
            for (int v = 0; v < b; v++) {
                for (int s = 0; s < h; s++) if (occGrid[u][v][s]) { o.add(u); o.add(v); o.add(s); }
                if (bottomGrid[u][v]) {
                    if (!occGrid[u][v][0]) throw new IllegalStateException(id + ": 底の接続が空洞");
                    bt.add(u); bt.add(v);
                }
                if (studGrid[u][v]) {
                    if (!occGrid[u][v][h - 1]) throw new IllegalStateException(id + ": ポッチが空洞");
                    st.add(u); st.add(v);
                }
            }
        occ = o.stream().mapToInt(Integer::intValue).toArray();
        bottom = bt.stream().mapToInt(Integer::intValue).toArray();
        stud = st.stream().mapToInt(Integer::intValue).toArray();
        for (int r = 0; r < 4; r++) {
            canon[r] = r;
            for (int q = 0; q < r; q++) if (sameShapeRots(q, r)) { canon[r] = canon[q]; break; }
        }
    }

    private static PieceType solid(boolean plate, int a, int b) {
        int h = plate ? 1 : 3;
        boolean[][][] occ = new boolean[a][b][h];
        boolean[][] all = new boolean[a][b];
        for (int u = 0; u < a; u++)
            for (int v = 0; v < b; v++) {
                all[u][v] = true;
                Arrays.fill(occ[u][v], true);
            }
        return new PieceType((plate ? "plate_" : "brick_") + a + "x" + b, plate, a, b, h, occ, all, all);
    }

    private static PieceType slope(int n, boolean inv) {
        boolean[][][] occ = new boolean[n][2][3];
        boolean[][] bottom = new boolean[n][2], stud = new boolean[n][2];
        for (int u = 0; u < n; u++) {
            Arrays.fill(occ[u][1], true);
            if (!inv) {
                occ[u][0][0] = true;
                occ[u][0][1] = true; // 斜めの面は下 2 段を通る
                bottom[u][0] = true;
                bottom[u][1] = true;
                stud[u][1] = true;
            } else {
                occ[u][0][2] = true;
                occ[u][0][1] = true; // 斜めの面は上 2 段を通る
                bottom[u][1] = true;
                stud[u][0] = true;
                stud[u][1] = true;
            }
        }
        return new PieceType((inv ? "slope_inv_" : "slope_") + n + "x2", false, n, 2, 3, occ, bottom, stud);
    }

    private static PieceType arch14() {
        boolean[][][] occ = new boolean[1][4][3];
        boolean[][] bottom = new boolean[1][4], stud = new boolean[1][4];
        for (int v = 0; v < 4; v++) {
            occ[0][v][2] = true;
            stud[0][v] = true;
        }
        for (int v : new int[] {0, 3}) {
            Arrays.fill(occ[0][v], true);
            bottom[0][v] = true;
        }
        return new PieceType("arch_1x4", false, 1, 4, 3, occ, bottom, stud);
    }

    private static PieceType arch16x2() {
        boolean[][][] occ = new boolean[1][6][6];
        boolean[][] bottom = new boolean[1][6], stud = new boolean[1][6];
        // 各 v で空洞になる下の段数
        int[] hollow = {0, 2, 4, 4, 2, 0};
        for (int v = 0; v < 6; v++) {
            for (int s = hollow[v]; s < 6; s++) occ[0][v][s] = true;
            stud[0][v] = true;
        }
        bottom[0][0] = true;
        bottom[0][5] = true;
        return new PieceType("arch_1x6x2", false, 1, 6, 6, occ, bottom, stud);
    }

    /** 機能ブロック（チェスト・作業台・かまど）: 1x1、h=3、上面は全面ポッチ、底は全面で接続。 */
    private static PieceType fnBox(String id) {
        boolean[][][] occ = {{{true, true, true}}};
        return new PieceType(id, false, true, 1, 1, 3, occ, new boolean[][] {{true}}, new boolean[][] {{true}});
    }

    /** 機能ブロック（ベッド）: 1x2、h=3、上面のポッチなし、底は全面で接続。 */
    private static PieceType fnBed() {
        boolean[][][] occ = new boolean[1][2][3];
        for (boolean[] col : occ[0]) Arrays.fill(col, true);
        return new PieceType("fn_bed", false, true, 1, 2, 3, occ, new boolean[][] {{true, true}}, new boolean[1][2]);
    }

    /** id から種類を引く。無ければ null。 */
    public static PieceType byId(String id) {
        return BY_ID.get(id);
    }

    /** 全 28 種。既存 20 種（ブロック10→プレート10）のあとにスロープ・逆スロープ・アーチ。並びは変えない。 */
    public static List<PieceType> all() {
        return ALL;
    }

    /**
     * 機能ブロック（本物のブロックとして置かれ、物理ではレゴ部品として扱う）の 4 種:
     * fn_chest, fn_crafting_table, fn_furnace（1x1）, fn_bed（1x2）。all() には入らない（byId では引ける）。
     */
    public static List<PieceType> functional() {
        return FUNCTIONAL;
    }

    /** テスト用: 登録外の大きさの種類を作る（byId では引けない）。 */
    static PieceType custom(boolean plate, int a, int b) {
        return solid(plate, a, b);
    }

    public String id() { return id; }
    /** X 方向の長さ（rot=0）。 */
    public int w() { return a; }
    /** Z 方向の長さ（rot=0）。 */
    public int d() { return b; }
    /** 高さ（プレート単位）。 */
    public int h() { return h; }
    public boolean isPlate() { return plate; }
    /** 機能ブロック（lego_cell ではなく本物のブロックで描く）か。 */
    public boolean isFunctional() { return functional; }
    /** 重さ = 占めるマスの数。 */
    public int weight() { return occ.length / 3; }

    /** 占めるマス (u,v,s) の並び。 */
    public int[] occupiedCells() { return occ.clone(); }
    /** 底の接続マス (u,v) の並び（段は s=0）。 */
    public int[] bottomCells() { return bottom.clone(); }
    /** 上面のポッチのマス (u,v) の並び（段は s=h-1）。 */
    public int[] studCells() { return stud.clone(); }

    boolean hasBottom(int u, int v) { return bottomGrid[u][v]; }
    boolean hasStud(int u, int v) { return studGrid[u][v]; }
    int[] occRaw() { return occ; }
    int[] bottomRaw() { return bottom; }
    int[] studRaw() { return stud; }

    /** 部品内 (u,v) の世界での X 差。 */
    public int rx(int rot, int u, int v) {
        return switch (rot & 3) {
            case 0 -> u;
            case 1 -> b - 1 - v;
            case 2 -> a - 1 - u;
            default -> v;
        };
    }

    /** 部品内 (u,v) の世界での Z 差。 */
    public int rz(int rot, int u, int v) {
        return switch (rot & 3) {
            case 0 -> v;
            case 1 -> u;
            case 2 -> b - 1 - v;
            default -> a - 1 - u;
        };
    }

    /** 世界の差 (dx,dz) → 部品内 u。 */
    int localU(int rot, int dx, int dz) {
        return switch (rot & 3) {
            case 0 -> dx;
            case 1 -> dz;
            case 2 -> a - 1 - dx;
            default -> a - 1 - dz;
        };
    }

    int localV(int rot, int dx, int dz) {
        return switch (rot & 3) {
            case 0 -> dz;
            case 1 -> b - 1 - dx;
            case 2 -> b - 1 - dz;
            default -> dx;
        };
    }

    /** 向き r1 と r2 で、占めるマス・底・ポッチが世界で同じ形か（足あとの原点合わせ）。 */
    public boolean sameShapeRots(int r1, int r2) {
        if (((r1 ^ r2) & 1) != 0 && a != b) return false;
        return Arrays.equals(sortedWorld(occ, 3, r1, true), sortedWorld(occ, 3, r2, true))
            && Arrays.equals(sortedWorld(bottom, 2, r1, false), sortedWorld(bottom, 2, r2, false))
            && Arrays.equals(sortedWorld(stud, 2, r1, false), sortedWorld(stud, 2, r2, false));
    }

    private long[] sortedWorld(int[] cells, int stride, int rot, boolean hasS) {
        long[] r = new long[cells.length / stride];
        for (int i = 0; i < r.length; i++) {
            int u = cells[i * stride], v = cells[i * stride + 1];
            int s = hasS ? cells[i * stride + 2] : 0;
            r[i] = ((long) rx(rot, u, v) << 40) | ((long) rz(rot, u, v) << 20) | s;
        }
        Arrays.sort(r);
        return r;
    }

    /** 同じ形になる向きのうち一番小さい番号（ブロック・プレートの rot2→0, rot3→1 など）。 */
    public int canonicalRot(int rot) { return canon[rot & 3]; }

    @Override
    public String toString() { return id; }
}
