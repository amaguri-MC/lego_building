package amaguri.lego.core;

/** レゴの色（18色。順番は契約どおり、index = ordinal）。 */
public enum LegoColor {
    WHITE("white", 0xF4F4F4),
    LIGHT_GRAY("light_gray", 0xA0A5A9),
    DARK_GRAY("dark_gray", 0x6C6E68),
    BLACK("black", 0x1B2A34),
    RED("red", 0xC91A09),
    DARK_RED("dark_red", 0x720E0F),
    ORANGE("orange", 0xFE8A18),
    YELLOW("yellow", 0xF2CD37),
    GOLD("gold", 0xD9A82E),
    TAN("tan", 0xE4CD9E),
    BROWN("brown", 0x582A12),
    DARK_BROWN("dark_brown", 0x352100),
    GREEN("green", 0x237841),
    DARK_GREEN("dark_green", 0x184632),
    BLUE("blue", 0x0055BF),
    LIGHT_BLUE("light_blue", 0x5A93DB),
    WATER("water", 0x7DBFDD),
    SAND_GREEN("sand_green", 0xA0BCAC);

    private final String id;
    private final int rgb;

    LegoColor(String id, int rgb) {
        this.id = id;
        this.rgb = rgb;
    }

    public String id() { return id; }
    /** 0xRRGGBB */
    public int rgb() { return rgb; }
    public int index() { return ordinal(); }

    /** id から引く。無ければ null。 */
    public static LegoColor byId(String id) {
        for (LegoColor c : values()) if (c.id.equals(id)) return c;
        return null;
    }
}
