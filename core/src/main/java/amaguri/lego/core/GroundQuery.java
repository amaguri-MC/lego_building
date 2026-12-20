package amaguri.lego.core;

/** 地面の問い合わせ。 */
public interface GroundQuery {
    /** 地面の種類。CLUTCH=レゴ基礎板（ポッチでつながる）、REST=ふつうの固いブロック（乗るだけ）。 */
    enum Ground { NONE, CLUTCH, REST }

    /** (x, y3, z) の列で、y3 の真下が地面か。 */
    Ground at(int x, int y3, int z);
}
