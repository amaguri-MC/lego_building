package amaguri.lego.core.tools;

import amaguri.lego.core.Blueprint;
import amaguri.lego.core.GroundQuery;
import amaguri.lego.core.LegoColor;
import amaguri.lego.core.Physics;
import amaguri.lego.core.Piece;
import amaguri.lego.core.PieceType;
import amaguri.lego.core.Structure;

import java.io.PrintStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 設計図の検査。使い方: java -cp core/out amaguri.lego.core.tools.Validate &lt;file.json&gt; [--quiet]
 * 終了コード: 0=OK / 1=重なり・範囲外・崩れあり / 2=使い方や読み込みの誤り
 */
public final class Validate {
    private Validate() {}

    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    public static int run(String[] args, PrintStream out, PrintStream err) {
        String file = null;
        boolean quiet = false;
        for (String a : args) {
            if (a.equals("--quiet")) quiet = true;
            else if (file == null) file = a;
            else {
                err.println("使い方: Validate <file.json> [--quiet]");
                return 2;
            }
        }
        if (file == null) {
            err.println("使い方: Validate <file.json> [--quiet]");
            return 2;
        }
        Blueprint bp;
        try {
            bp = Blueprint.read(Path.of(file));
        } catch (Exception e) {
            err.println("読み込み失敗: " + e.getMessage());
            return 2;
        }
        List<Piece> ps = bp.pieces();
        boolean ok = true;
        if (!quiet) out.println("設計図: " + bp.id() + " (" + bp.name() + ") size=[" + bp.sizeX() + "," + bp.sizeY3()
            + "," + bp.sizeZ() + "] 部品数=" + ps.size());

        // 範囲
        int outOfRange = 0;
        for (Piece p : ps) {
            if (p.x() < 0 || p.y3() < 0 || p.z() < 0 || p.x() + p.sx() > bp.sizeX()
                || p.topY3() > bp.sizeY3() || p.z() + p.sz() > bp.sizeZ()) {
                if (outOfRange < 10) out.println("範囲外: " + desc(p));
                outOfRange++;
            }
        }
        if (outOfRange > 0) {
            ok = false;
            out.println("範囲外の部品: " + outOfRange + " 個");
        }

        // 重なり
        Structure overlapCheck = new Structure();
        Set<Long> skip = new HashSet<>();
        int overlaps = 0;
        for (Piece p : ps) {
            Piece o = overlapCheck.overlapping(p);
            if (o != null) {
                if (overlaps < 20) out.println("重なり: " + desc(p) + " と " + desc(o));
                overlaps++;
                skip.add(p.id());
            } else {
                overlapCheck.add(p);
            }
        }
        if (overlaps > 0) {
            ok = false;
            out.println("重なり: " + overlaps + " 件");
        } else if (!quiet) {
            out.println("重なり: なし");
        }

        // 順に置く（y3==0 の全面が基礎板）
        GroundQuery ground = (x, y3, z) -> y3 == 0 ? GroundQuery.Ground.CLUTCH : GroundQuery.Ground.NONE;
        Structure s = new Structure();
        int placed = 0;
        int collapsedAt = -1;
        for (Piece p : ps) {
            if (skip.contains(p.id())) continue;
            s.add(p);
            placed++;
            List<List<Piece>> fallen = Physics.settle(s, ground, List.of(p));
            if (!fallen.isEmpty()) {
                collapsedAt = (int) p.id();
                int total = 0;
                for (List<Piece> g : fallen) total += g.size();
                out.println("崩れた: " + collapsedAt + " 番を置いたとき " + total + " 個が落ちた (" + desc(p) + ")");
                int shown = 0;
                for (List<Piece> g : fallen) {
                    for (Piece f : g) {
                        if (shown++ >= 10) break;
                        out.println("  落ちた: " + desc(f));
                    }
                }
                if (total > 10) out.println("  ...ほか " + (total - 10) + " 個");
                ok = false;
                break;
            }
        }
        if (collapsedAt < 0 && !quiet) out.println("順に置いて崩れない: " + placed + " 個");

        // 統計
        if (!quiet) {
            out.println("個数: " + ps.size());
            out.println("種類別:");
            for (PieceType t : PieceType.all()) {
                int c = 0;
                for (Piece p : ps) if (p.type() == t) c++;
                if (c > 0) out.println("  " + t.id() + ": " + c);
            }
            out.println("色別:");
            for (LegoColor col : LegoColor.values()) {
                int c = 0;
                for (Piece p : ps) if (p.color() == col) c++;
                if (c > 0) out.println("  " + col.id() + ": " + c);
            }
        }
        out.println(ok ? "OK" : "NG");
        return ok ? 0 : 1;
    }

    private static String desc(Piece p) {
        return "#" + p.id() + " " + p.type().id() + " " + p.color().id() + " (" + p.x() + "," + p.y3() + "," + p.z()
            + ") rot=" + p.rot();
    }
}
