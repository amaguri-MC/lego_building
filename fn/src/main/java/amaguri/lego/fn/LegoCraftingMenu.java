package amaguri.lego.fn;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;

/** バニラの CraftingMenu は「作業台ブロックの前にいるか」をバニラの作業台で見るので、レゴの作業台で見るように変える。 */
public class LegoCraftingMenu extends CraftingMenu {
	private final ContainerLevelAccess access;

	public LegoCraftingMenu(int id, Inventory inv, ContainerLevelAccess access) {
		super(id, inv, access);
		this.access = access;
	}

	@Override
	public boolean stillValid(Player player) {
		return stillValid(access, player, FnBlocks.CRAFTING_TABLE);
	}
}
