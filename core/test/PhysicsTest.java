package amaguri.lego.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** 自前テスト（JUnit 無し）。失敗があれば終了コード 1。 */
public final class PhysicsTest {
    private static int failures = 0;
    private static int checks = 0;

    private static void check(String name, boolean cond) {
        checks++;
        if (!cond) {
            failures++;
            System.out.println("NG: " + name);
        } else {
            System.out.println("ok: " + name);
        }
    }

    /** y3==0 の全面が基礎板。 */
    private static final GroundQuery CLUTCH_FLOOR = (x, y3, z) -> y3 == 0 ? GroundQuery.Ground.CLUTCH : GroundQuery.Ground.NONE;

    private static final class Fx {
        final Structure s = new Structure();
        final GroundQuery g;
        long next = 0;

        Fx(GroundQuery g) { this.g = g; }

        Piece mk(PieceType t, int x, int y3, int z, int rot) {
            return new Piece(next++, t, LegoColor.RED, x, y3, z, rot);
        }

        /** 1xN（細長い）部品は X 方向に伸ばして置く（rot=1）。 */
        Piece mk(String id, int x, int y3, int z) {
            PieceType t = PieceType.byId(id);
            return mk(t, x, y3, z, t.w() == 1 && t.d() > 1 ? 1 : 0);
        }

        /** 置いて settle。落ちた部品の一覧（グループ平坦化）。 */
        List<Piece> put(Piece p) {
            if (!s.add(p)) throw new IllegalStateException("重なり: " + p);
            return flat(Physics.settle(s, g, List.of(p)));
        }

        List<Piece> put(String id, int x, int y3, int z) { return put(mk(id, x, y3, z)); }
    }

    private static List<Piece> flat(List<List<Piece>> gs) {
        List<Piece> out = new ArrayList<>();
        for (List<Piece> g : gs) out.addAll(g);
        return out;
    }

    public static void main(String[] args) throws Exception {
        testSideways();
        testCantilever();
        testManyStuds();
        testBeams();
        testTipWeight();
        testRest();
        testHanging();
        testStructure();
        testBlueprint();
        testPerformance();
        System.out.println(checks + " 件中 " + failures + " 件失敗");
        if (failures > 0) System.exit(1);
    }

    static void testSideways() {
        Fx f = new Fx(CLUTCH_FLOOR);
        check("基礎板に直接置いた部品は残る", f.put("brick_2x2", 0, 0, 0).isEmpty());
        List<Piece> fell = f.put("brick_2x2", 2, 3, 0); // 横に並べただけ（底が何にも乗っていない）
        check("横に並べただけの部品は落ちる", fell.size() == 1 && f.s.size() == 1);
        check("宙に置いた部品は落ちる", f.put("plate_1x1", 5, 9, 5).size() == 1);
        // 載せれば残る
        check("上に載せた部品は残る", f.put("brick_2x2", 0, 3, 0).isEmpty());
        // 斜め（角だけ接する）は接続しない
        check("角だけ接する部品は落ちる", f.put("brick_2x2", 2, 6, 2).size() == 1);
    }

    static void testCantilever() {
        // 1x5 を 1 ポッチだけ支えに掛けて 4 ポッチ張り出す → 残る
        Fx a = new Fx(CLUTCH_FLOOR);
        a.put("brick_1x1", 0, 0, 0);
        List<Piece> fell = a.put(a.mk(PieceType.custom(false, 1, 5), 0, 3, 0, 1));
        check("1x5 を 1 ポッチで支え 4 ポッチ張り出し → 残る", fell.isEmpty() && a.s.size() == 2);
        // 1x6 で 5 ポッチ → 折れる
        Fx b = new Fx(CLUTCH_FLOOR);
        b.put("brick_1x1", 0, 0, 0);
        fell = b.put("brick_1x6", 0, 3, 0);
        check("1x6 を 1 ポッチで支え 5 ポッチ張り出し → 折れる",
            fell.size() == 1 && fell.get(0).type() == PieceType.byId("brick_1x6") && b.s.size() == 1);
        // 反対向き（支えが端でなく先端側）でも対称
        Fx c = new Fx(CLUTCH_FLOOR);
        c.put("brick_1x1", 5, 0, 0);
        fell = c.put("brick_1x6", 0, 3, 0);
        check("支えが反対端でも 1x6 は折れる", fell.size() == 1);
        // 回転 (rot=1) でも同じ
        Fx d = new Fx(CLUTCH_FLOOR);
        d.put("brick_1x1", 0, 0, 0);
        fell = d.put(d.mk(PieceType.byId("brick_1x6"), 0, 3, 0, 0));
        check("rot=0 の 1x6（Z方向）も折れる", fell.size() == 1);
    }

    static void testManyStuds() {
        Fx f = new Fx(CLUTCH_FLOOR);
        f.put("brick_1x2", 0, 0, 0);
        List<Piece> fell = f.put("brick_1x8", 0, 3, 0);
        check("1x8 を 2 ポッチ掛けて 6 ポッチ張り出す → 残る", fell.isEmpty() && f.s.size() == 2);
        // 1 ポッチだと折れる（接続が多いと強い）
        Fx g = new Fx(CLUTCH_FLOOR);
        g.put("brick_1x1", 0, 0, 0);
        check("1x8 を 1 ポッチだけで掛けると折れる", g.put("brick_1x8", 0, 3, 0).size() == 1);
    }

    static void testBeams() {
        Fx f = new Fx(CLUTCH_FLOOR);
        f.put("brick_1x1", 0, 0, 0);
        f.put("brick_1x1", 7, 0, 0);
        List<Piece> fell = f.put("brick_1x8", 0, 3, 0);
        check("2 本の柱に渡した長い梁は残る", fell.isEmpty() && f.s.size() == 3);
        Fx g = new Fx(CLUTCH_FLOOR);
        g.put("brick_1x1", 0, 0, 0);
        fell = g.put("brick_1x8", 0, 3, 0);
        check("片方の柱だけから同じ長さを伸ばすと折れる", fell.size() == 1 && g.s.size() == 1);
        // 柱を後から消すと梁が落ちる（消した部品を touched に渡す）
        Piece col = f.s.occupied(7, 0, 0);
        f.s.remove(col);
        List<Piece> after = flat(Physics.settle(f.s, f.g, List.of(col)));
        check("片方の柱を消すと梁が折れる", after.size() == 1 && after.get(0).type() == PieceType.byId("brick_1x8"));
        check("残りの柱は残る", f.s.size() == 1);
    }

    static void testTipWeight() {
        // 1x6 を 1x2（2 ポッチ）で支え、先端に 1x1 を積む。4 個までは残り、5 個目で全体が折れる
        Fx f = new Fx(CLUTCH_FLOOR);
        f.put("brick_1x2", 0, 0, 0);
        check("先端の重り: 梁は残る", f.put("brick_1x6", 0, 3, 0).isEmpty());
        int brokeAt = -1;
        List<Piece> fell = List.of();
        for (int k = 1; k <= 10; k++) {
            fell = f.put("brick_1x1", 5, 6 + 3 * (k - 1), 0);
            if (!fell.isEmpty()) { brokeAt = k; break; }
        }
        check("先端に 5 段積むと折れる (brokeAt=" + brokeAt + ")", brokeAt == 5);
        check("折れたのは梁＋積んだ 5 個", fell.size() == 6 && f.s.size() == 1);
    }

    static void testRest() {
        // 足場(REST)に乗った部品: 重心が支えの上なら残る
        GroundQuery g1 = (x, y3, z) -> y3 == 3 && z == 0 && x >= 0 && x <= 3 ? GroundQuery.Ground.REST : GroundQuery.Ground.NONE;
        Fx a = new Fx(g1);
        check("REST: 重心が支えの上なら残る", a.put("brick_1x6", 0, 3, 0).isEmpty());
        // 外なら落ちる
        GroundQuery g2 = (x, y3, z) -> y3 == 3 && z == 0 && x >= 2 && x <= 3 ? GroundQuery.Ground.REST : GroundQuery.Ground.NONE;
        Fx b2 = new Fx(g2);
        check("REST: 支え x=2..3 に 1x6 を x=2..7 で載せる → 落ちる", b2.put("brick_1x6", 2, 3, 0).size() == 1);
        // 足場を消すと支えのない部分が落ちる
        AtomicBoolean scaffold = new AtomicBoolean(true);
        GroundQuery g3 = (x, y3, z) -> {
            if (y3 == 0) return GroundQuery.Ground.CLUTCH;
            if (scaffold.get() && y3 == 3 && z == 0 && x >= 4 && x <= 7) return GroundQuery.Ground.REST;
            return GroundQuery.Ground.NONE;
        };
        Fx c = new Fx(g3);
        c.put("brick_1x1", 0, 0, 0);
        Piece beam = c.mk("brick_1x8", 0, 3, 0);
        check("足場つきの梁は残る", c.put(beam).isEmpty());
        scaffold.set(false);
        List<Piece> fell = flat(Physics.settle(c.s, g3, List.of(beam)));
        check("足場を消すと梁が落ちる", fell.size() == 1 && c.s.size() == 1);
    }

    static void testHanging() {
        GroundQuery one = (x, y3, z) -> y3 == 0 && x == 0 && z == 0 ? GroundQuery.Ground.CLUTCH : GroundQuery.Ground.NONE;
        // 梁 1x4 の下にぶら下がる 1x3 は残る（重さは梁側に乗る）
        Fx a = new Fx(one);
        a.put("brick_1x1", 0, 0, 0);
        a.put("brick_1x4", 0, 3, 0);
        check("ぶら下がり 1x3 は残る", a.put("brick_1x3", 1, 0, 0).isEmpty() && a.s.size() == 3);
        // 1x4 をぶら下げると重さで梁ごと折れる（柱は残る）
        Fx b = new Fx(one);
        b.put("brick_1x1", 0, 0, 0);
        b.put("brick_1x4", 0, 3, 0);
        List<Piece> fell = b.put("brick_1x4", 1, 0, 0);
        check("ぶら下がり 1x4 は梁ごと折れる、柱は残る", fell.size() == 2 && b.s.size() == 1
            && b.s.occupied(0, 0, 0) != null);
    }

    static void testStructure() {
        Structure s = new Structure();
        Piece p = new Piece(1, PieceType.byId("brick_2x4"), LegoColor.RED, 0, 0, 0, 1);
        check("rot=1 で sx/sz が入れ替わる", p.sx() == 4 && p.sz() == 2);
        check("追加できる", s.add(p));
        check("重なりは拒否", !s.add(new Piece(2, PieceType.byId("plate_1x1"), LegoColor.BLUE, 3, 2, 1, 0)));
        check("id 重複は拒否", !s.add(new Piece(1, PieceType.byId("plate_1x1"), LegoColor.BLUE, 9, 9, 9, 0)));
        check("占有の問い合わせ", s.occupied(3, 2, 1) == p && s.occupied(4, 2, 1) == null && s.occupied(0, 3, 0) == null);
        Piece top = new Piece(3, PieceType.byId("plate_2x2"), LegoColor.BLUE, 2, 3, 0, 0);
        s.add(top);
        check("真上・真下の検索", s.piecesAbove(p).equals(List.of(top)) && s.piecesBelow(top).equals(List.of(p)));
        check("重さ", PieceType.byId("brick_2x4").weight() == 24 && PieceType.byId("plate_2x4").weight() == 8);
        check("20 種", PieceType.all().size() == 20 && LegoColor.values().length == 18);
        check("消せる", s.remove(p) && s.size() == 1 && s.occupied(0, 0, 0) == null);
    }

    static void testBlueprint() throws Exception {
        List<Piece> ps = new ArrayList<>();
        int i = 0;
        for (PieceType t : PieceType.all()) {
            ps.add(new Piece(i, t, LegoColor.values()[i % 18], i * 3, i % 7, i, i % 2));
            i++;
        }
        Blueprint bp = new Blueprint("test_id", "名前 \"引用\" と\\と日本語", 100, 50, 60, ps);
        Blueprint r1 = Blueprint.parse(bp.toJson());
        check("Blueprint: 読み→書き→読みで同じ内容", same(bp, r1) && r1.toJson().equals(bp.toJson()));
        Path tmp = Files.createTempFile("bp", ".json");
        try {
            bp.write(tmp);
            check("Blueprint: ファイル経由でも同じ", same(bp, Blueprint.read(tmp)));
        } finally {
            Files.deleteIfExists(tmp);
        }
        boolean threw = false;
        try {
            Blueprint.parse("{\"format\":1,\"id\":\"x\",\"size\":[1,1,1],\"pieces\":[[\"brick_9x9\",\"red\",0,0,0,0]]}");
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        check("Blueprint: 未知の部品は拒否", threw);
        Blueprint u = Blueprint.parse("{ \"format\" : 1 , \"id\":\"u\", \"name\":\"\\u3042\\n\", \"size\":[1,3,1],\n"
            + "\"pieces\":[ [ \"brick_1x1\" , \"red\" , 0 , 0 , 0 , 0 ] ] }");
        check("Blueprint: 空白・\\u エスケープ", u.name().equals("あ\n") && u.pieces().size() == 1);
    }

    private static boolean same(Blueprint a, Blueprint b) {
        if (!a.id().equals(b.id()) || !a.name().equals(b.name()) || a.sizeX() != b.sizeX() || a.sizeY3() != b.sizeY3()
            || a.sizeZ() != b.sizeZ() || a.pieces().size() != b.pieces().size()) return false;
        for (int i = 0; i < a.pieces().size(); i++) if (!a.pieces().get(i).equals(b.pieces().get(i))) return false;
        return true;
    }

    /** 2x4 を互い違いの向きで 20x20 に敷き詰めて 60 段 = 3000 部品。 */
    static Structure bigStructure() {
        Structure s = new Structure();
        long id = 0;
        PieceType t = PieceType.byId("brick_2x4");
        for (int layer = 0; layer < 60; layer++) {
            int rot = layer % 2;
            int sx = rot == 0 ? 2 : 4, sz = rot == 0 ? 4 : 2;
            for (int x = 0; x < 20; x += sx)
                for (int z = 0; z < 20; z += sz)
                    s.add(new Piece(id++, t, LegoColor.WHITE, x, layer * 3, z, rot));
        }
        return s;
    }

    static void testPerformance() {
        Structure s = bigStructure();
        check("巨大構造は 3000 部品", s.size() == 3000);
        for (int i = 0; i < 3; i++) Physics.settle(s, CLUTCH_FLOOR, null); // ウォームアップ
        long[] ns = new long[7];
        boolean stable = true;
        for (int i = 0; i < ns.length; i++) {
            long t0 = System.nanoTime();
            List<List<Piece>> fell = Physics.settle(s, CLUTCH_FLOOR, null);
            ns[i] = System.nanoTime() - t0;
            if (!fell.isEmpty()) stable = false;
        }
        java.util.Arrays.sort(ns);
        double ms = ns[ns.length / 2] / 1e6;
        System.out.printf("3000 部品の settle: 中央値 %.1f ms (最小 %.1f ms)%n", ms, ns[0] / 1e6);
        check("3000 部品の構造は崩れない", stable && s.size() == 3000);
        check("3000 部品で settle 50ms 以内", ms <= 50.0);
    }
}
