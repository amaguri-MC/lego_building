package amaguri.lego.core;

/**
 * 置かれた部品 1 個。占めるマスは x..x+sx()-1, z..z+sz()-1, y3..y3+h()-1。
 * rot=1 のとき X と Z の長さが入れ替わる。
 */
public record Piece(long id, PieceType type, LegoColor color, int x, int y3, int z, int rot) {
    public Piece {
        if (type == null) throw new IllegalArgumentException("type が null");
        if (color == null) throw new IllegalArgumentException("color が null");
        if (rot != 0 && rot != 1) throw new IllegalArgumentException("rot は 0 か 1: " + rot);
    }

    /** X 方向の実寸。 */
    public int sx() { return rot == 0 ? type.w() : type.d(); }
    /** Z 方向の実寸。 */
    public int sz() { return rot == 0 ? type.d() : type.w(); }
    /** 高さ（プレート単位）。 */
    public int h() { return type.h(); }
    public int weight() { return type.weight(); }
    /** 上面の高さ（この y3 から上が次の部品）。 */
    public int topY3() { return y3 + type.h(); }

    public boolean contains(int cx, int cy3, int cz) {
        return cx >= x && cx < x + sx() && cz >= z && cz < z + sz() && cy3 >= y3 && cy3 < y3 + type.h();
    }
}
