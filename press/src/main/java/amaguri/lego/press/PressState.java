package amaguri.lego.press;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 加工機の中身: 入れたブロック（1 枠）と「たまり」（端数の単位）。
 * 単位の出入りはすべてここを通す（増える手順を作らないため、換算はここだけ）。
 */
public class PressState extends SimpleContainer {
	private int pool;
	private int perOverride;
	private boolean destroyed;
	/** 最後に入れたブロックの種類（入れたブロックを使い切っても、たまりの色の候補に使う）。 */
	private Item lastSource = Items.AIR;
	private Runnable onChange = () -> {};

	public PressState() {
		super(1);
	}

	public void setOnChange(Runnable r) {
		this.onChange = r;
	}

	@Override
	public void setChanged() {
		ItemStack in = getItem(0);
		if (!in.isEmpty()) lastSource = in.getItem();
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
	public void loadRaw(ItemStack input, int pool, Item lastSource) {
		getItems().set(0, input);
		this.pool = Math.max(0, pool);
		this.lastSource = input.isEmpty() ? lastSource : input.getItem();
	}

	public Item lastSource() {
		return lastSource;
	}

	/** 色の候補を決める元: 入れたブロック。空ならさっきまで入れていたブロック。 */
	public ItemStack colorSource() {
		ItemStack in = getItem(0);
		if (!in.isEmpty()) return in;
		return lastSource == Items.AIR ? ItemStack.EMPTY : new ItemStack(lastSource);
	}

	/** クライアント用の同期（品物の番号。0 は無し）。 */
	public int lastSourceId() {
		return lastSource == Items.AIR ? 0 : BuiltInRegistries.ITEM.getId(lastSource);
	}

	public void setLastSourceId(int id) {
		Item it = id <= 0 ? Items.AIR : BuiltInRegistries.ITEM.byId(id);
		this.lastSource = it == null ? Items.AIR : it;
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

	/** 入れた品物がレゴ版にできる本物（チェスト等）なら、そのレゴ版 1 個。でなければ空。 */
	public ItemStack fnResult() {
		ItemStack in = getItem(0);
		if (!PressRules.isFunctional(in)) return ItemStack.EMPTY;
		ItemStack r = amaguri.lego.api.LegoApi.FUNCTIONAL.legoVersion(in).copy();
		r.setCount(1);
		return r;
	}

	/** 本物 n 個をレゴ版 n 個に変える分だけ入れた品物を減らす。足りなければ何も変えず false。 */
	public boolean takeFn(int n) {
		if (destroyed || n <= 0 || fnResult().isEmpty()) return false;
		ItemStack in = getItem(0);
		if (in.getCount() < n) return false;
		in.shrink(n);
		if (in.isEmpty()) getItems().set(0, ItemStack.EMPTY);
		setChanged();
		return true;
	}

	/** cost 単位ぶんを作れるか（たまり + 入れたブロック）。本物（チェスト等）を入れている間は単位にしない。 */
	public boolean canMake(int cost) {
		if (destroyed || cost <= 0) return false;
		if (!fnResult().isEmpty()) return false;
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
