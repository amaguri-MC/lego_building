package amaguri.lego.press;

import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;

/**
 * 加工機の中身: 入れたブロック（1 枠）と「たまり」（端数の単位）。
 * 単位の出入りはすべてここを通す（増える手順を作らないため、換算はここだけ）。
 */
public class PressState extends SimpleContainer {
	private int pool;
	private int perOverride;
	private boolean destroyed;
	private Runnable onChange = () -> {};

	public PressState() {
		super(1);
	}

	public void setOnChange(Runnable r) {
		this.onChange = r;
	}

	@Override
	public void setChanged() {
		super.setChanged();
		onChange.run();
	}

	public int pool() {
		return pool;
	}

	public void setPool(int v) {
		this.pool = Math.max(0, v);
	}

	/** 保存の読み込み用（変更通知なしで入れる）。 */
	public void loadRaw(ItemStack input, int pool) {
		getItems().set(0, input);
		this.pool = Math.max(0, pool);
	}

	/** クライアント側: サーバーから教わった 1 ブロックの単位。0 なら設定を使う。 */
	public void setPerOverride(int v) {
		this.perOverride = v;
	}

	public int perBlock() {
		return perOverride > 0 ? perOverride : PressConfig.unitsPerBlock();
	}

	public int blocks() {
		return getItem(0).getCount();
	}

	/** 加工機が壊された（以降は何も作れない）。 */
	public boolean destroyed() {
		return destroyed;
	}

	/** 壊されたとき: たまりは消え、ブロックは呼び出し側が返す。 */
	public void markDestroyed() {
		this.destroyed = true;
		this.pool = 0;
	}

	/** cost 単位ぶんを作れるか（たまり + 入れたブロック）。 */
	public boolean canMake(int cost) {
		if (destroyed || cost <= 0) return false;
		return PressMath.blocksNeeded(pool, cost, perBlock()) <= blocks();
	}

	/** cost 単位ぶんを使う。足りなければ何も変えず false。 */
	public boolean make(int cost) {
		if (!canMake(cost)) return false;
		int per = perBlock();
		int n = PressMath.blocksNeeded(pool, cost, per);
		if (n > 0) {
			ItemStack in = getItem(0);
			in.shrink(n);
			if (in.isEmpty()) getItems().set(0, ItemStack.EMPTY);
		}
		pool = pool + n * per - cost;
		setChanged();
		return true;
	}

	/** 入れられるブロックか: 1 ブロック分の立方体（半ブロック・階段などは不可）で、中身のない素の品物。 */
	public static boolean accepts(ItemStack stack) {
		return PressRules.accepts(stack);
	}
}
