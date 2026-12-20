package amaguri.lego.press;

/** 換算の計算（MC に依存しない）。単位 = 1 ポッチ × 1 プレート分。 */
public final class PressMath {
	private PressMath() {}

	/** 部品 1 個ぶん（cost 単位）を作るのに、たまり pool に足りない分を補うブロックの数。 */
	public static int blocksNeeded(int pool, int cost, int perBlock) {
		if (perBlock < 1) throw new IllegalArgumentException("perBlock");
		if (cost <= pool) return 0;
		long lack = (long) cost - pool;
		return (int) ((lack + perBlock - 1) / perBlock);
	}
}
