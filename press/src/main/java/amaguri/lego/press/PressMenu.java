package amaguri.lego.press;

import amaguri.lego.api.LegoApi;
import amaguri.lego.core.LegoColor;
import amaguri.lego.core.PieceType;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * レゴ加工機の画面の中身。
 * 入れる枠 → 色の候補（ボタン 0〜2）→ 部品の種類（ボタン 10〜29）→ 出す枠。
 * 出す枠は「いま作れる部品 1 個」の見本で、取った瞬間（onTake）に単位を払う。
 * 作れるかどうかは取る直前にもう一度、加工機の中身で確かめる（2 人で同じ加工機を開いても増えない）。
 */
public class PressMenu extends AbstractContainerMenu {
	public static final int INPUT_SLOT = 0;
	public static final int RESULT_SLOT = 1;
	private static final int INV_START = 2;
	private static final int INV_MAIN_END = 29;
	private static final int INV_END = 38;

	public static final int BUTTON_COLOR_BASE = 0;
	public static final int BUTTON_TYPE_BASE = 10;

	private final PressState state;
	private final ContainerLevelAccess access;
	private final BooleanSupplier alive;
	private final boolean clientSide;
	private final SimpleContainer result = new SimpleContainer(1);
	private final DataSlot typeSel = DataSlot.standalone();
	private final DataSlot colorSel = DataSlot.standalone();

	/** クライアント用（中身はサーバーから届く）。 */
	public PressMenu(int id, Inventory inv) {
		this(id, inv, new PressState(), ContainerLevelAccess.NULL, () -> true, true);
	}

	/** サーバー用。 */
	public PressMenu(int id, Inventory inv, PressState state, ContainerLevelAccess access, BooleanSupplier alive) {
		this(id, inv, state, access, alive, false);
	}

	private PressMenu(int id, Inventory inv, PressState state, ContainerLevelAccess access, BooleanSupplier alive, boolean clientSide) {
		super(PressInit.MENU_TYPE, id);
		this.state = state;
		this.access = access;
		this.alive = alive;
		this.clientSide = clientSide;
		addSlot(new InputSlot(state, 0, 9, 29));
		addSlot(new ResultSlot(result, 0, 150, 108));
		addStandardInventorySlots(inv, 8, 142);
		typeSel.set(-1);
		addDataSlot(typeSel);
		addDataSlot(colorSel);
		addDataSlots(new ContainerData() {
			@Override
			public int get(int i) {
				return switch (i) {
					case 0 -> PressMenu.this.state.pool();
					case 1 -> PressMenu.this.state.perBlock();
					default -> PressMenu.this.state.lastSourceId();
				};
			}

			@Override
			public void set(int i, int v) {
				if (!PressMenu.this.clientSide) return; // サーバーはクライアントから受け取らない
				if (i == 0) PressMenu.this.state.setPool(v);
				else if (i == 1) PressMenu.this.state.setPerOverride(v);
				else PressMenu.this.state.setLastSourceId(v);
			}

			@Override
			public int getCount() {
				return 3;
			}
		});
	}

	public PressState state() {
		return state;
	}

	// ---- 選択の読み出し（サーバー・クライアント共通）----

	public List<LegoColor> candidates() {
		return PressColors.candidates(state.colorSource());
	}

	public int selectedTypeIndex() {
		return typeSel.get();
	}

	public PieceType selectedType() {
		int i = typeSel.get();
		List<PieceType> all = PieceType.all();
		return i >= 0 && i < all.size() ? all.get(i) : null;
	}

	public int selectedColorIndex() {
		return colorSel.get();
	}

	public LegoColor selectedColor() {
		List<LegoColor> c = candidates();
		if (c.isEmpty()) return null;
		int i = Math.max(0, Math.min(colorSel.get(), c.size() - 1));
		return c.get(i);
	}

	/** 本物（チェスト等）を入れていて、レゴ版に 1:1 で変える状態か。 */
	public boolean fnMode() {
		return !state.fnResult().isEmpty();
	}

	/** いま出す枠から 1 個取ってよいか（加工機の中身を見て決める）。 */
	public boolean canTake() {
		if (!alive.getAsBoolean()) return false;
		if (fnMode()) return !state.destroyed() && state.blocks() >= 1;
		PieceType t = selectedType();
		return t != null && selectedColor() != null && state.canMake(t.weight());
	}

	// ---- ボタン ----

	@Override
	public boolean clickMenuButton(Player player, int id) {
		if (id >= BUTTON_COLOR_BASE && id < BUTTON_COLOR_BASE + PressColors.CANDIDATES) {
			colorSel.set(id - BUTTON_COLOR_BASE);
			refresh();
			return true;
		}
		if (id >= BUTTON_TYPE_BASE && id < BUTTON_TYPE_BASE + PieceType.all().size()) {
			typeSel.set(id - BUTTON_TYPE_BASE);
			refresh();
			return true;
		}
		return false;
	}

	// ---- 出す枠の見本 ----

	/** サーバー側: 出す枠の見本を、いまの中身に合わせる。 */
	public void refresh() {
		if (clientSide) return;
		ItemStack want = ItemStack.EMPTY;
		if (fnMode()) {
			if (canTake()) want = state.fnResult();
		} else if (LegoApi.PIECES != null && canTake()) {
			want = LegoApi.PIECES.stack(selectedType(), selectedColor(), 1);
		}
		ItemStack cur = result.getItem(0);
		boolean same = cur.isEmpty() ? want.isEmpty() : ItemStack.isSameItemSameComponents(cur, want) && cur.getCount() == want.getCount();
		if (!same) result.setItem(0, want);
	}

	@Override
	public void broadcastChanges() {
		refresh();
		super.broadcastChanges();
	}

	@Override
	public void clicked(int slotIndex, int button, ContainerInput input, Player player) {
		refresh();
		super.clicked(slotIndex, button, input, player);
		refresh();
	}

	/** 出す枠から取られた: 単位を払う。 */
	void onResultTaken(ItemStack taken) {
		if (fnMode()) {
			if (!taken.isEmpty()) state.takeFn(taken.getCount());
			refresh();
			return;
		}
		PieceType t = selectedType();
		if (t != null && !taken.isEmpty()) {
			state.make(t.weight() * taken.getCount());
		}
		refresh();
	}

	@Override
	public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
		return slot.container != result && super.canTakeItemForPickAll(stack, slot);
	}

	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		Slot slot = slots.get(index);
		if (slot == null || !slot.hasItem()) return ItemStack.EMPTY;
		if (index == RESULT_SLOT) return quickMoveResult();
		ItemStack s = slot.getItem();
		ItemStack ret = s.copy();
		if (index == INPUT_SLOT) {
			if (!moveItemStackTo(s, INV_START, INV_END, true)) return ItemStack.EMPTY;
		} else if (PressRules.accepts(s)) {
			if (!moveItemStackTo(s, INPUT_SLOT, INPUT_SLOT + 1, false)) return ItemStack.EMPTY;
		} else if (index < INV_MAIN_END) {
			if (!moveItemStackTo(s, INV_MAIN_END, INV_END, false)) return ItemStack.EMPTY;
		} else if (!moveItemStackTo(s, INV_START, INV_MAIN_END, false)) {
			return ItemStack.EMPTY;
		}
		if (s.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
		else slot.setChanged();
		if (s.getCount() == ret.getCount()) return ItemStack.EMPTY;
		slot.onTake(player, s);
		return ret;
	}

	/** シフトクリック: 1 個ずつ、持ち物に入る限り・作れる限り繰り返す（呼び出し側の繰り返しで「まとめて」になる）。 */
	private ItemStack quickMoveResult() {
		if (clientSide || !canTake()) return ItemStack.EMPTY;
		ItemStack made = result.getItem(0);
		if (made.isEmpty()) return ItemStack.EMPTY;
		ItemStack ret = made.copy();
		ItemStack moving = made.copy(); // 見本そのものは動かさない
		if (fnMode()) {
			if (!ItemStack.isSameItemSameComponents(made, state.fnResult())) return ItemStack.EMPTY;
			if (!moveItemStackTo(moving, INV_START, INV_END, true)) return ItemStack.EMPTY;
			int moved = ret.getCount() - moving.getCount();
			if (moved > 0) state.takeFn(moved);
			refresh();
			return moving.isEmpty() ? ret : ItemStack.EMPTY;
		}
		if (!moveItemStackTo(moving, INV_START, INV_END, true)) return ItemStack.EMPTY;
		if (!moving.isEmpty()) {
			// 1 個ずつなので起きないはずだが、中途半端に入った場合は入った分だけ払う
			int moved = ret.getCount() - moving.getCount();
			PieceType t = selectedType();
			if (moved > 0 && t != null) state.make(t.weight() * moved);
			refresh();
			return ItemStack.EMPTY;
		}
		PieceType t = selectedType();
		if (t != null) state.make(t.weight() * ret.getCount());
		refresh();
		return ret;
	}

	@Override
	public boolean stillValid(Player player) {
		return !state.destroyed() && alive.getAsBoolean() && stillValid(access, player, PressInit.PRESS_BLOCK);
	}

	// ---- 枠 ----

	private static final class InputSlot extends Slot {
		InputSlot(PressState c, int i, int x, int y) {
			super(c, i, x, y);
		}

		@Override
		public boolean mayPlace(ItemStack stack) {
			return PressRules.accepts(stack);
		}
	}

	private final class ResultSlot extends Slot {
		ResultSlot(SimpleContainer c, int i, int x, int y) {
			super(c, i, x, y);
		}

		@Override
		public boolean mayPlace(ItemStack stack) {
			return false;
		}

		@Override
		public boolean mayPickup(Player player) {
			return canTake();
		}

		@Override
		public void onTake(Player player, ItemStack stack) {
			onResultTaken(stack);
		}
	}
}
