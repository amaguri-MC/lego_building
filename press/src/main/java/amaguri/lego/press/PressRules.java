package amaguri.lego.press;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** 何を入れてよいか。1 ブロック = 24 単位なので、1 ブロック未満の形（半ブロック等）は入れさせない。 */
public final class PressRules {
	private PressRules() {}

	public static boolean accepts(ItemStack stack) {
		if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem bi)) return false;
		if (!stack.getComponentsPatch().isEmpty()) return false; // 箱の中身・名前付きなどは入れない
		Block block = bi.getBlock();
		if (block == PressInit.PRESS_BLOCK) return false;
		// 基礎板は建設地で自動で敷かれる（素材にすると増やせてしまう）
		if (net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).getPath().equals("baseplate")) return false;
		BlockState st = block.defaultBlockState();
		return Block.isShapeFullBlock(st.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO));
	}
}
