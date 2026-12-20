package amaguri.lego.core;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 設計図（CONTRACT §4）。pieces の配列順がガイドの順番。Piece の id は配列の番号。
 * JSON は自前のパーサで読む（外部ライブラリ無し）。
 */
public final class Blueprint {
    public static final int FORMAT = 1;

    private final String id;
    private final String name;
    private final int sizeX, sizeY3, sizeZ;
    private final List<Piece> pieces;

    public Blueprint(String id, String name, int sizeX, int sizeY3, int sizeZ, List<Piece> pieces) {
        this.id = id;
        this.name = name;
        this.sizeX = sizeX;
        this.sizeY3 = sizeY3;
        this.sizeZ = sizeZ;
        this.pieces = Collections.unmodifiableList(new ArrayList<>(pieces));
    }

    public String id() { return id; }
    public String name() { return name; }
    public int sizeX() { return sizeX; }
    public int sizeY3() { return sizeY3; }
    public int sizeZ() { return sizeZ; }
    /** ガイド順の部品（id = 番号）。 */
    public List<Piece> pieces() { return pieces; }

    // ---- 読み ----

    public static Blueprint read(Path path) throws IOException {
        return parse(new String(Files.readAllBytes(path), StandardCharsets.UTF_8));
    }

    public static Blueprint read(InputStream in) throws IOException {
        return parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
    }

    /** 不正な内容は IllegalArgumentException（日本語のメッセージ）。 */
    public static Blueprint parse(String json) {
        Object root = new Json(json).parseRoot();
        if (!(root instanceof Map<?, ?> m)) throw new IllegalArgumentException("設計図: 最上位がオブジェクトではない");
        Object fmt = m.get("format");
        if (!(fmt instanceof Double f) || f.intValue() != FORMAT)
            throw new IllegalArgumentException("設計図: format が " + FORMAT + " ではない: " + fmt);
        String id = str(m.get("id"), "id");
        String name = m.get("name") == null ? id : str(m.get("name"), "name");
        if (!(m.get("size") instanceof List<?> sz) || sz.size() != 3)
            throw new IllegalArgumentException("設計図: size が [X,Y3,Z] ではない");
        int sx = toInt(sz.get(0), "size[0]"), sy = toInt(sz.get(1), "size[1]"), szz = toInt(sz.get(2), "size[2]");
        if (!(m.get("pieces") instanceof List<?> list)) throw new IllegalArgumentException("設計図: pieces が配列ではない");
        List<Piece> pieces = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            if (!(list.get(i) instanceof List<?> a) || (a.size() != 6 && a.size() != 5))
                throw new IllegalArgumentException("設計図: pieces[" + i + "] が [種類,色,x,y3,z,rot] ではない");
            PieceType t = PieceType.byId(str(a.get(0), "pieces[" + i + "] 種類"));
            if (t == null) throw new IllegalArgumentException("設計図: pieces[" + i + "] 未知の部品: " + a.get(0));
            LegoColor c = LegoColor.byId(str(a.get(1), "pieces[" + i + "] 色"));
            if (c == null) throw new IllegalArgumentException("設計図: pieces[" + i + "] 未知の色: " + a.get(1));
            int rot = a.size() == 6 ? toInt(a.get(5), "pieces[" + i + "] rot") : 0;
            if (rot != 0 && rot != 1) throw new IllegalArgumentException("設計図: pieces[" + i + "] rot は 0 か 1");
            pieces.add(new Piece(i, t, c, toInt(a.get(2), "pieces[" + i + "] x"),
                toInt(a.get(3), "pieces[" + i + "] y3"), toInt(a.get(4), "pieces[" + i + "] z"), rot));
        }
        return new Blueprint(id, name, sx, sy, szz, pieces);
    }

    private static String str(Object o, String what) {
        if (o instanceof String s) return s;
        throw new IllegalArgumentException("設計図: " + what + " が文字列ではない");
    }

    private static int toInt(Object o, String what) {
        if (o instanceof Double d && d == Math.rint(d) && Math.abs(d) < 1e9) return d.intValue();
        throw new IllegalArgumentException("設計図: " + what + " が整数ではない: " + o);
    }

    // ---- 書き ----

    public String toJson() {
        StringBuilder sb = new StringBuilder(64 + pieces.size() * 32);
        sb.append("{\"format\":").append(FORMAT)
            .append(",\"id\":").append(quote(id))
            .append(",\"name\":").append(quote(name))
            .append(",\"size\":[").append(sizeX).append(',').append(sizeY3).append(',').append(sizeZ).append("],\n");
        sb.append(" \"pieces\":[\n");
        for (int i = 0; i < pieces.size(); i++) {
            Piece p = pieces.get(i);
            sb.append("[\"").append(p.type().id()).append("\",\"").append(p.color().id()).append("\",")
                .append(p.x()).append(',').append(p.y3()).append(',').append(p.z()).append(',').append(p.rot()).append(']');
            if (i + 1 < pieces.size()) sb.append(',');
            sb.append('\n');
        }
        sb.append("]}\n");
        return sb.toString();
    }

    public void write(Path path) throws IOException {
        Files.write(path, toJson().getBytes(StandardCharsets.UTF_8));
    }

    static String quote(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 2).append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        return sb.append('"').toString();
    }

    // ---- 小さな JSON パーサ（オブジェクト=LinkedHashMap, 配列=List, 数=Double, 文字列, Boolean, null）----

    private static final class Json {
        private final String s;
        private int p;

        Json(String s) { this.s = s; }

        Object parseRoot() {
            ws();
            Object v = value();
            ws();
            if (p != s.length()) fail("末尾に余計な文字");
            return v;
        }

        private IllegalArgumentException fail(String msg) {
            return new IllegalArgumentException("JSON エラー(" + p + " 文字目): " + msg);
        }

        private void ws() {
            while (p < s.length()) {
                char c = s.charAt(p);
                if (c == ' ' || c == '\n' || c == '\r' || c == '\t' || c == '\uFEFF') p++;
                else break;
            }
        }

        private Object value() {
            if (p >= s.length()) throw fail("途中で終わっている");
            char c = s.charAt(p);
            switch (c) {
                case '{': return object();
                case '[': return array();
                case '"': return string();
                case 't': lit("true"); return Boolean.TRUE;
                case 'f': lit("false"); return Boolean.FALSE;
                case 'n': lit("null"); return null;
                default: return number();
            }
        }

        private void lit(String w) {
            if (!s.startsWith(w, p)) throw fail("不正な値");
            p += w.length();
        }

        private Map<String, Object> object() {
            Map<String, Object> m = new LinkedHashMap<>();
            p++;
            ws();
            if (peek() == '}') { p++; return m; }
            while (true) {
                ws();
                if (peek() != '"') throw fail("キーが文字列ではない");
                String k = string();
                ws();
                if (peek() != ':') throw fail("':' が無い");
                p++;
                ws();
                m.put(k, value());
                ws();
                char c = peek();
                p++;
                if (c == ',') continue;
                if (c == '}') return m;
                throw fail("',' か '}' が必要");
            }
        }

        private List<Object> array() {
            List<Object> l = new ArrayList<>();
            p++;
            ws();
            if (peek() == ']') { p++; return l; }
            while (true) {
                ws();
                l.add(value());
                ws();
                char c = peek();
                p++;
                if (c == ',') continue;
                if (c == ']') return l;
                throw fail("',' か ']' が必要");
            }
        }

        private char peek() {
            if (p >= s.length()) throw fail("途中で終わっている");
            return s.charAt(p);
        }

        private String string() {
            p++;
            StringBuilder sb = new StringBuilder();
            while (true) {
                if (p >= s.length()) throw fail("文字列が閉じていない");
                char c = s.charAt(p++);
                if (c == '"') return sb.toString();
                if (c != '\\') { sb.append(c); continue; }
                if (p >= s.length()) throw fail("文字列が閉じていない");
                char e = s.charAt(p++);
                switch (e) {
                    case '"' -> sb.append('"');
                    case '\\' -> sb.append('\\');
                    case '/' -> sb.append('/');
                    case 'b' -> sb.append('\b');
                    case 'f' -> sb.append('\f');
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    case 't' -> sb.append('\t');
                    case 'u' -> {
                        if (p + 4 > s.length()) throw fail("\\u が途中");
                        try {
                            sb.append((char) Integer.parseInt(s.substring(p, p + 4), 16));
                        } catch (NumberFormatException ex) {
                            throw fail("\\u が不正");
                        }
                        p += 4;
                    }
                    default -> throw fail("不正なエスケープ");
                }
            }
        }

        private Double number() {
            int st = p;
            while (p < s.length()) {
                char c = s.charAt(p);
                if ((c >= '0' && c <= '9') || c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E') p++;
                else break;
            }
            if (st == p) throw fail("不正な値");
            try {
                return Double.valueOf(s.substring(st, p));
            } catch (NumberFormatException ex) {
                throw fail("不正な数");
            }
        }
    }
}
