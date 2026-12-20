package amaguri.lego.core;

/**
 * 置かれた部品 1 個。(x,y3,z) は部品の足あとの最小の角（原点）。rot は 0〜3（上から見て時計回り 90°×rot）。
 * 部品内の (u,v,段s) → 世界 (x+dx, y3+s, z+dz)。dx,dz は CONTRACT §2 の式（PieceType.rx / rz）。
 */
public record Piece(long id, PieceType type, LegoColor color, int x, int y3, int z, int rot) {
    public Piece {
        if (type == null) throw new IllegalArgumentException("type が null");
        if (color == null) throw new IllegalArgumentException("color が null");
        if (rot < 0 || rot > 3) throw new IllegalArgumentException("rot は 0〜3: " + rot);
    }

    /** X 方向の足あと（rot が奇数なら B）。 */
    public int sx() { return (rot & 1) == 0 ? type.w() : type.d(); }
    /** Z 方向の足あと。 */
    public int sz() { return (rot & 1) == 0 ? type.d() : type.w(); }
    /** 高さ（プレート単位）。 */
    public int h() { return type.h(); }
    public int weight() { return type.weight(); }
    /** 上面の高さ（この y3 から上が次の部品）。 */
    public int topY3() { return y3 + type.h(); }

    /** 世界のマス (cx,cy3,cz) をこの部品が占めるか（空洞は占めない）。 */
    public boolean contains(int cx, int cy3, int cz) {
        int dx = cx - x, dz = cz - z, s = cy3 - y3;
        if (dx < 0 || dz < 0 || s < 0 || dx >= sx() || dz >= sz() || s >= type.h()) return false;
        int u = type.localU(rot, dx, dz), v = type.localV(rot, dx, dz);
        int[] o = type.occRaw();
        for (int i = 0; i < o.length; i += 3) if (o[i] == u && o[i + 1] == v && o[i + 2] == s) return true;
        return false;
    }

    /** 占めるマスの世界座標（x,y3,z の並び）。 */
    public int[] worldCells() {
        int[] o = type.occRaw();
        int[] r = new int[o.length];
        for (int i = 0; i < o.length; i += 3) {
            r[i] = x + type.rx(rot, o[i], o[i + 1]);
            r[i + 1] = y3 + o[i + 2];
            r[i + 2] = z + type.rz(rot, o[i], o[i + 1]);
        }
        return r;
    }

    /** 底の接続マスの世界座標（x,y3,z の並び。y3 は部品の底）。 */
    public int[] worldBottomCells() {
        int[] o = type.bottomRaw();
        int[] r = new int[o.length / 2 * 3];
        for (int i = 0, k = 0; i < o.length; i += 2, k += 3) {
            r[k] = x + type.rx(rot, o[i], o[i + 1]);
            r[k + 1] = y3;
            r[k + 2] = z + type.rz(rot, o[i], o[i + 1]);
        }
        return r;
    }

    /** 上面のポッチのマスの世界座標（x,y3,z の並び。y3 は部品の一番上の段）。 */
    public int[] worldStudCells() {
        int[] o = type.studRaw();
        int[] r = new int[o.length / 2 * 3];
        for (int i = 0, k = 0; i < o.length; i += 2, k += 3) {
            r[k] = x + type.rx(rot, o[i], o[i + 1]);
            r[k + 1] = y3 + type.h() - 1;
            r[k + 2] = z + type.rz(rot, o[i], o[i + 1]);
        }
        return r;
    }

    /** この列 (wx,wz) に底の接続マスがあるか。 */
    public boolean hasBottomAt(int wx, int wz) {
        int dx = wx - x, dz = wz - z;
        if (dx < 0 || dz < 0 || dx >= sx() || dz >= sz()) return false;
        return type.hasBottom(type.localU(rot, dx, dz), type.localV(rot, dx, dz));
    }

    /** この列 (wx,wz) に上面のポッチがあるか。 */
    public boolean hasStudAt(int wx, int wz) {
        int dx = wx - x, dz = wz - z;
        if (dx < 0 || dz < 0 || dx >= sx() || dz >= sz()) return false;
        return type.hasStud(type.localU(rot, dx, dz), type.localV(rot, dx, dz));
    }

    /** 同じ形になる向きのうち一番小さい番号。 */
    public int canonicalRot() { return type.canonicalRot(rot); }

    /**
     * 同じ種類・同じ位置・同じ形（左右対称な部品は rot2=rot0, rot3=rot1 とみなす）か。id と色は見ない。
     */
    public boolean sameShape(Piece o) {
        return type == o.type && x == o.x && y3 == o.y3 && z == o.z && canonicalRot() == o.canonicalRot();
    }
}
