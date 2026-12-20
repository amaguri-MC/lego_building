package amaguri.lego.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 部品の種類。id は "brick_AxB" / "plate_AxB"。A=X方向(rot=0)、B=Z方向。 */
public final class PieceType {
    private static final int[][] SIZES = {
        {1, 1}, {1, 2}, {1, 3}, {1, 4}, {1, 6}, {1, 8}, {2, 2}, {2, 3}, {2, 4}, {2, 6}
    };
    private static final List<PieceType> ALL;
    private static final Map<String, PieceType> BY_ID = new HashMap<>();

    static {
        List<PieceType> list = new ArrayList<>();
        for (int plate = 0; plate < 2; plate++) {
            for (int[] s : SIZES) {
                list.add(new PieceType(plate == 1, s[0], s[1]));
            }
        }
        ALL = Collections.unmodifiableList(list);
        for (PieceType t : list) BY_ID.put(t.id, t);
    }

    private final String id;
    private final boolean plate;
    private final int a;
    private final int b;

    private PieceType(boolean plate, int a, int b) {
        this.plate = plate;
        this.a = a;
        this.b = b;
        this.id = (plate ? "plate_" : "brick_") + a + "x" + b;
    }

    /** id から種類を引く。無ければ null。 */
    public static PieceType byId(String id) {
        return BY_ID.get(id);
    }

    /** 全 20 種（ブロック10種→プレート10種、契約の並び順）。 */
    public static List<PieceType> all() {
        return ALL;
    }

    /** テスト用: 登録外の大きさの種類を作る（byId では引けない）。 */
    static PieceType custom(boolean plate, int a, int b) {
        return new PieceType(plate, a, b);
    }

    public String id() { return id; }
    /** X 方向の長さ（rot=0）。 */
    public int w() { return a; }
    /** Z 方向の長さ（rot=0）。 */
    public int d() { return b; }
    /** 高さ（プレート単位）。ブロック 3、プレート 1。 */
    public int h() { return plate ? 1 : 3; }
    public boolean isPlate() { return plate; }
    /** 重さ = A*B*h。 */
    public int weight() { return a * b * h(); }

    @Override
    public String toString() { return id; }
}
