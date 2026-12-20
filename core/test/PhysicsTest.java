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
        testFunctional();
        testRotation();
        testSlope();
        testArch();
        testBlueprint();
        testPerformance();
        testIncrementalPerformance();
        testRandomAgainstFull();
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
        check("28 種（既存 20 種のあとに新 8 種）", PieceType.all().size() == 28 && LegoColor.values().length == 18
            && PieceType.all().get(19).id().equals("plate_2x6") && PieceType.all().get(20).id().equals("slope_1x2")
            && PieceType.all().get(23).id().equals("slope_inv_1x2") && PieceType.all().get(26).id().equals("arch_1x4")
            && PieceType.all().get(27).id().equals("arch_1x6x2"));
        check("消せる", s.remove(p) && s.size() == 1 && s.occupied(0, 0, 0) == null);
    }

    /** 機能ブロック（fn_*）の形と崩れる判定。 */
    static void testFunctional() {
        List<PieceType> fn = PieceType.functional();
        check("機能ブロックは 4 種で all() に入らない", fn.size() == 4 && PieceType.all().size() == 28
            && fn.stream().allMatch(PieceType::isFunctional) && PieceType.all().stream().noneMatch(PieceType::isFunctional));
        PieceType chest = PieceType.byId("fn_chest"), bed = PieceType.byId("fn_bed");
        check("byId で引ける", chest != null && PieceType.byId("fn_crafting_table") != null
            && PieceType.byId("fn_furnace") != null && bed != null);
        check("チェスト: 1x1 h=3 重さ 3、底・ポッチ 1 マス", chest.w() == 1 && chest.d() == 1 && chest.h() == 3
            && chest.weight() == 3 && chest.bottomCells().length == 2 && chest.studCells().length == 2);
        check("ベッド: 1x2 h=3 重さ 6、底 2 マス、ポッチ無し", bed.w() == 1 && bed.d() == 2 && bed.h() == 3
            && bed.weight() == 6 && bed.bottomCells().length == 4 && bed.studCells().length == 0);

        // 2x4 ブロックの上のチェストは残る。その上のブロックもチェストのポッチでつながる
        Fx f = new Fx(CLUTCH_FLOOR);
        Piece floor = f.mk("brick_2x4", 0, 0, 0);
        f.put(floor);
        check("床のブロックの上のチェストは残る", f.put(f.mk(chest, 0, 3, 0, 0)).isEmpty());
        check("チェストの上のプレートも残る", f.put("plate_1x1", 0, 6, 0).isEmpty());
        // 浮かせたかまどは落ちる
        check("浮いたかまどは落ちる", f.put(f.mk(PieceType.byId("fn_furnace"), 6, 6, 6, 0)).size() == 1);
        // 床を消すとチェストとその上のプレートが落ちる
        f.s.remove(floor);
        List<Piece> fell = flat(Physics.settle(f.s, f.g, List.of(floor)));
        check("床を消すと上のチェストも落ちる", fell.size() == 2 && f.s.size() == 0);

        // プレートの途中（上面が y3=4）の上のブロック位置 y3=6 はすき間 → 接続しない
        Fx g = new Fx(CLUTCH_FLOOR);
        g.put("plate_2x2", 0, 0, 0);
        g.put("brick_2x2", 0, 1, 0);
        check("プレートでずれた上のチェストはつながらず落ちる", g.put(g.mk(chest, 0, 6, 0, 0)).size() == 1);

        // ベッドの上にはポッチが無いのでつながらない
        Fx h = new Fx(CLUTCH_FLOOR);
        h.put(h.mk(bed, 0, 0, 0, 1));
        check("ベッドは基礎板の上に残る", h.s.size() == 1);
        check("ベッドの上のブロックはつながらず落ちる", h.put("brick_1x1", 0, 3, 0).size() == 1);
    }

    static void testBlueprint() throws Exception {
        List<Piece> ps = new ArrayList<>();
        int i = 0;
        for (PieceType t : PieceType.all()) {
            ps.add(new Piece(i, t, LegoColor.values()[i % 18], i * 3, i % 7, i, i % 4));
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

    static void testRotation() {
        PieceType s22 = PieceType.byId("slope_2x2");
        // 部品内 (u=1,v=0) の世界での (dx,dz): rot0 (1,0) / rot1 (B-1-v,u)=(1,1) / rot2 (A-1-u,B-1-v)=(0,1) / rot3 (v,A-1-u)=(0,0)
        int[][] want = {{1, 0}, {1, 1}, {0, 1}, {0, 0}};
        boolean ok = true;
        for (int r = 0; r < 4; r++) ok &= s22.rx(r, 1, 0) == want[r][0] && s22.rz(r, 1, 0) == want[r][1];
        check("rot 0〜3 の座標変換 (2x2)", ok);
        // 2x4: (u=1,v=3) → rot0 (1,3) / rot1 (0,1) / rot2 (0,0) / rot3 (3,0)
        PieceType b24 = PieceType.byId("brick_2x4");
        int[][] w2 = {{1, 3}, {0, 1}, {0, 0}, {3, 0}};
        ok = true;
        for (int r = 0; r < 4; r++) ok &= b24.rx(r, 1, 3) == w2[r][0] && b24.rz(r, 1, 3) == w2[r][1];
        check("rot 0〜3 の座標変換 (2x4)", ok);
        // 足あと
        ok = true;
        for (int r = 0; r < 4; r++) {
            Piece p = new Piece(0, b24, LegoColor.RED, 10, 0, 20, r);
            ok &= p.sx() == ((r & 1) == 0 ? 2 : 4) && p.sz() == ((r & 1) == 0 ? 4 : 2);
            int[] c = p.worldCells();
            int minX = 1 << 30, maxX = -1, minZ = 1 << 30, maxZ = -1;
            for (int i = 0; i < c.length; i += 3) {
                minX = Math.min(minX, c[i]); maxX = Math.max(maxX, c[i]);
                minZ = Math.min(minZ, c[i + 2]); maxZ = Math.max(maxZ, c[i + 2]);
            }
            ok &= c.length / 3 == 24 && minX == 10 && maxX == 10 + p.sx() - 1 && minZ == 20 && maxZ == 20 + p.sz() - 1;
        }
        check("rot ごとの足あと・マス数", ok);
        // スロープの世界の占めるマス: 低い列 (v=0) の位置
        ok = true;
        int[][] lowCol = {{0, 0}, {1, 0}, {0, 1}, {0, 0}}; // 1x2 スロープ: v=0 の 1 マス (u=0)
        PieceType s12 = PieceType.byId("slope_1x2");
        for (int r = 0; r < 4; r++) {
            Piece p = new Piece(0, s12, LegoColor.RED, 0, 0, 0, r);
            int[] c = p.worldCells();
            // 世界で y3=0 の段にあるマスの数は常に 2、y3=1 も 2（斜め面は下 2 段を通る）、y3=2 は 1
            int n0 = 0, n1 = 0;
            for (int i = 0; i < c.length; i += 3) { if (c[i + 1] == 0) n0++; if (c[i + 1] == 1) n1++; }
            ok &= n0 == 2 && n1 == 2 && p.contains(0 + s12.rx(r, 0, 1), 2, 0 + s12.rz(r, 0, 1)) && !p.contains(s12.rx(r, 0, 0), 2, s12.rz(r, 0, 0));
        }
        check("スロープの低い列は下 2 段を占め、上の段は空く", ok);
        // sameShape
        Piece a0 = new Piece(1, b24, LegoColor.RED, 0, 0, 0, 0), a2 = new Piece(2, b24, LegoColor.BLUE, 0, 0, 0, 2);
        Piece a1 = new Piece(3, b24, LegoColor.RED, 0, 0, 0, 1), a3 = new Piece(4, b24, LegoColor.RED, 0, 0, 0, 3);
        check("sameShape: ブロックは rot2=rot0, rot3=rot1", a0.sameShape(a2) && a1.sameShape(a3) && !a0.sameShape(a1));
        Piece q0 = new Piece(1, s12, LegoColor.RED, 0, 0, 0, 0), q2 = new Piece(2, s12, LegoColor.RED, 0, 0, 0, 2);
        check("sameShape: スロープは rot2 ≠ rot0", !q0.sameShape(q2));
        PieceType ar = PieceType.byId("arch_1x4");
        check("sameShape: アーチ 1x4 は rot2=rot0", new Piece(1, ar, LegoColor.RED, 0, 0, 0, 0).sameShape(new Piece(2, ar, LegoColor.RED, 0, 0, 0, 2)));
        PieceType one = PieceType.byId("brick_1x1");
        boolean all = true;
        for (int r = 1; r < 4; r++) all &= new Piece(1, one, LegoColor.RED, 0, 0, 0, 0).sameShape(new Piece(2, one, LegoColor.RED, 0, 0, 0, r));
        check("sameShape: 1x1 は全向き同じ", all);
        check("重さ: スロープ 2x2=10, アーチ 1x4=8, アーチ 1x6x2=24",
            PieceType.byId("slope_2x2").weight() == 10 && ar.weight() == 8 && PieceType.byId("arch_1x6x2").weight() == 24);
    }

    static void testSlope() {
        // スロープ(rot0): v=0 が低い側(z=0)、ポッチは v=1(z=1)の列だけ
        Fx f = new Fx(CLUTCH_FLOOR);
        check("スロープは基礎板に置ける", f.put(f.mk(PieceType.byId("slope_2x2"), 0, 0, 0, 0)).isEmpty());
        check("スロープの斜め面（低い列）の上には接続しない → 落ちる", f.put("plate_1x1", 0, 3, 0).size() == 1);
        check("スロープのポッチの列の上は接続する", f.put("plate_1x1", 0, 3, 1).isEmpty());
        // 逆スロープ: 底は v=1(z=1) の列だけ。上面は全面
        GroundQuery back = (x, y3, z) -> y3 == 0 && z == 1 ? GroundQuery.Ground.CLUTCH : GroundQuery.Ground.NONE;
        Fx g = new Fx(back);
        check("逆スロープは奥の列だけで支えられる", g.put(g.mk(PieceType.byId("slope_inv_2x2"), 0, 0, 0, 0)).isEmpty() && g.s.size() == 1);
        check("逆スロープの下の空洞に別の部品を置ける（重ならない）", g.s.add(g.mk(PieceType.byId("plate_1x1"), 0, 0, 0, 0)));
        GroundQuery front = (x, y3, z) -> y3 == 0 && z == 0 ? GroundQuery.Ground.CLUTCH : GroundQuery.Ground.NONE;
        Fx h = new Fx(front);
        check("逆スロープは手前の列（空洞側）だけでは支えられない → 落ちる", h.put(h.mk(PieceType.byId("slope_inv_2x2"), 0, 0, 0, 0)).size() == 1);
        // 逆スロープの上面は全面ポッチ（手前の列にも載る）
        Fx i = new Fx(CLUTCH_FLOOR);
        i.put(i.mk(PieceType.byId("slope_inv_2x2"), 0, 0, 0, 0));
        check("逆スロープの手前の列の上にも載る", i.put("plate_1x1", 0, 3, 0).isEmpty());
        // 向きを回しても同じ（rot2 なら低い列が z=1 側）
        Fx j = new Fx(CLUTCH_FLOOR);
        j.put(j.mk(PieceType.byId("slope_2x2"), 0, 0, 0, 2));
        check("rot2 のスロープは z=1 側が斜め面", j.put("plate_1x1", 0, 3, 1).size() == 1 && j.put("plate_1x1", 0, 3, 0).isEmpty());
    }

    static void testArch() {
        PieceType a4 = PieceType.byId("arch_1x4");
        // 両端の柱だけで支える（アーチは Z 方向 4 マス: z=0..3）
        Fx f = new Fx(CLUTCH_FLOOR);
        f.put("brick_1x1", 0, 0, 0);
        f.put("brick_1x1", 0, 0, 3);
        check("アーチは両端の柱で支えられる", f.put(f.mk(a4, 0, 3, 0, 0)).isEmpty() && f.s.size() == 3);
        // 真ん中に下から柱を立てても接続しない（アーチの底は空洞）: 真ん中の柱だけでは支えにならない
        Fx g = new Fx(CLUTCH_FLOOR);
        g.put("brick_1x1", 0, 0, 1);
        g.put("brick_1x1", 0, 0, 2);
        List<Piece> fell = g.put(g.mk(a4, 0, 3, 0, 0));
        check("真ん中の柱はアーチに接続しない → アーチは落ちる、柱は残る", fell.size() == 1 && fell.get(0).type() == a4 && g.s.size() == 2);
        // 両端の柱＋真ん中の柱: 真ん中は無関係で、真ん中の柱を消してもアーチは残る
        Fx h = new Fx(CLUTCH_FLOOR);
        h.put("brick_1x1", 0, 0, 0);
        h.put("brick_1x1", 0, 0, 3);
        Piece mid = h.mk("brick_1x1", 0, 0, 1);
        h.put(mid);
        h.put(h.mk(a4, 0, 3, 0, 0));
        h.s.remove(mid);
        check("真ん中の柱を消してもアーチは残る", flat(Physics.settle(h.s, h.g, List.of(mid))).isEmpty() && h.s.size() == 3);
        // 1x6x2: 空洞に柱が入る（占めない）。両端だけで支え、アーチの上に部品も載る
        PieceType a6 = PieceType.byId("arch_1x6x2");
        Fx k = new Fx(CLUTCH_FLOOR);
        k.put("brick_1x1", 0, 0, 0);
        k.put("brick_1x1", 0, 0, 5);
        check("アーチ 1x6x2 は両端で支えられる", k.put(k.mk(a6, 0, 3, 0, 0)).isEmpty());
        check("アーチ 1x6x2 の空洞（弧の下）に柱を置ける", k.s.add(k.mk(PieceType.byId("brick_1x1"), 0, 3, 2, 0)));
        check("アーチの上にも載る", k.put("brick_2x2", 0, 9, 2).isEmpty());
        // 弧の形: v=1 は下 2 段、v=2 は下 4 段が空洞
        Piece ap = new Piece(0, a6, LegoColor.RED, 0, 0, 0, 0);
        check("アーチ 1x6x2 の空洞の形", !ap.contains(0, 1, 1) && ap.contains(0, 2, 1) && !ap.contains(0, 3, 2)
            && ap.contains(0, 4, 2) && ap.contains(0, 0, 0) && ap.contains(0, 5, 5) && !ap.contains(0, 0, 1));
        // 向きを変えても（rot1: X 方向に伸びる）同じ
        Fx m = new Fx(CLUTCH_FLOOR);
        m.put("brick_1x1", 0, 0, 0);
        m.put("brick_1x1", 3, 0, 0);
        check("rot1 のアーチも両端で支えられる", m.put(m.mk(a4, 0, 3, 0, 1)).isEmpty());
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


    /** 2500 部品（50 段 × 50 個）。 */
    static Structure structure2500() {
        Structure s = new Structure();
        long id = 0;
        PieceType t = PieceType.byId("brick_2x4");
        for (int layer = 0; layer < 50; layer++) {
            int rot = layer % 2;
            int sx = rot == 0 ? 2 : 4, sz = rot == 0 ? 4 : 2;
            for (int x = 0; x < 20; x += sx)
                for (int z = 0; z < 20; z += sz)
                    s.add(new Piece(id++, t, LegoColor.WHITE, x, layer * 3, z, rot));
        }
        return s;
    }

    static void testIncrementalPerformance() {
        Structure s = structure2500();
        check("2500 部品", s.size() == 2500);
        long id = 100000;
        int runs = 41;
        long[] add = new long[runs], rem = new long[runs];
        boolean stable = true;
        for (int i = 0; i < runs; i++) {
            // 一番上に 1 個足す（隣と食い違わない位置。段 50 は rot0）
            Piece p = new Piece(id++, PieceType.byId("brick_2x4"), LegoColor.RED, 2 * (i % 10), 150, 4 * (i % 5), 0);
            s.add(p);
            long t0 = System.nanoTime();
            List<List<Piece>> fell = Physics.settle(s, CLUTCH_FLOOR, List.of(p));
            add[i] = System.nanoTime() - t0;
            if (!fell.isEmpty()) stable = false;
            s.remove(p);
            t0 = System.nanoTime();
            fell = Physics.settle(s, CLUTCH_FLOOR, List.of(p));
            rem[i] = System.nanoTime() - t0;
            if (!fell.isEmpty()) stable = false;
        }
        java.util.Arrays.sort(add);
        java.util.Arrays.sort(rem);
        double ma = add[runs / 2] / 1e6, mr = rem[runs / 2] / 1e6;
        System.out.printf("2500 部品に 1 個足す settle: 中央値 %.2f ms / 消す: 中央値 %.2f ms%n", ma, mr);
        check("2500 部品に 1 個足しても崩れない", stable && s.size() == 2500);
        check("2500 部品に 1 個足す settle が 5ms 以内（中央値）", ma <= 5.0);
        check("2500 部品から 1 個消す settle が 5ms 以内（中央値）", mr <= 5.0);
    }

    private static String norm(List<List<Piece>> gs) {
        StringBuilder sb = new StringBuilder();
        for (List<Piece> g : gs) {
            long[] ids = g.stream().mapToLong(Piece::id).sorted().toArray();
            sb.append(java.util.Arrays.toString(ids)).append(';');
        }
        return sb.toString();
    }

    private static String dump(Structure s) {
        return s.pieces().stream().mapToLong(Piece::id).sorted().boxed().toList().toString();
    }

    /** ランダムな構造で、増分の settle(touched) が全計算（PhysicsRef・touched なし）と同じ結果になること。 */
    static void testRandomAgainstFull() {
        java.util.Random rnd = new java.util.Random(12345);
        List<PieceType> types = PieceType.all();
        int cases = 1200, steps = 0, falls = 0, mismatches = 0, removals = 0;
        String firstBad = null;
        for (int c = 0; c < cases; c++) {
            final int seed = rnd.nextInt();
            // 地面: y3==0 は基礎板。ほかに y3 が 3 の倍数のところへ、場所で決まる足場(REST)と基礎板をばらまく
            GroundQuery g = (x, y3, z) -> {
                if (y3 == 0) return GroundQuery.Ground.CLUTCH;
                if (y3 % 3 != 0) return GroundQuery.Ground.NONE;
                int hsh = (x * 73856093) ^ (y3 * 19349663) ^ (z * 83492791) ^ seed;
                hsh = (hsh ^ (hsh >>> 13)) & 31;
                return hsh == 0 ? GroundQuery.Ground.REST : hsh == 1 ? GroundQuery.Ground.CLUTCH : GroundQuery.Ground.NONE;
            };
            Structure a = new Structure(), b = new Structure();
            List<Piece> placed = new ArrayList<>();
            long id = 0;
            int n = 10 + rnd.nextInt(40);
            for (int st = 0; st < n; st++) {
                boolean remove = !placed.isEmpty() && rnd.nextInt(8) == 0;
                Piece touched;
                if (remove) {
                    touched = placed.get(rnd.nextInt(placed.size()));
                    a.remove(touched);
                    b.remove(touched);
                    removals++;
                } else {
                    PieceType t = types.get(rnd.nextInt(types.size()));
                    int rot = rnd.nextInt(4), x, y3, z;
                    int mode = rnd.nextInt(10);
                    if (placed.isEmpty() || mode < 2) {
                        x = rnd.nextInt(8); y3 = 0; z = rnd.nextInt(8);
                    } else if (mode < 8) {
                        Piece q = placed.get(rnd.nextInt(placed.size()));
                        x = q.x() + rnd.nextInt(7) - 3;
                        z = q.z() + rnd.nextInt(7) - 3;
                        y3 = q.topY3();
                    } else {
                        x = rnd.nextInt(8); y3 = rnd.nextInt(12); z = rnd.nextInt(8);
                    }
                    touched = new Piece(id++, t, LegoColor.values()[rnd.nextInt(18)], x, y3, z, rot);
                    if (!a.add(touched)) continue;
                    b.add(touched);
                }
                List<List<Piece>> ra = Physics.settle(a, g, List.of(touched));
                List<List<Piece>> rb = PhysicsRef.settle(b, g, null);
                steps++;
                if (!ra.isEmpty()) falls++;
                if (!norm(ra).equals(norm(rb)) || !dump(a).equals(dump(b))) {
                    mismatches++;
                    if (firstBad == null) firstBad = "case " + c + " step " + st + " fast=" + norm(ra) + " ref=" + norm(rb);
                }
                // 落ちた部品は両方から消えている。placed を作り直す
                placed.removeIf(p -> !a.contains(p));
                if (!remove) placed.add(touched);
                placed.removeIf(p -> !a.contains(p));
            }
        }
        System.out.println("ランダム照合: " + cases + " 例 / " + steps + " 回の settle / うち崩れあり " + falls + " 回 / 消す " + removals + " 回");
        if (firstBad != null) System.out.println("最初の不一致: " + firstBad);
        check("ランダム構造 " + cases + " 例で全計算と結果が一致", mismatches == 0 && steps > 5000 && falls > 200);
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
