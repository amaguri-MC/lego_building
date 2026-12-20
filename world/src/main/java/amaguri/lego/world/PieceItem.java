package amaguri.lego.world;

import amaguri.lego.api.LegoApi;
import amaguri.lego.core.LegoColor;
import amaguri.lego.core.Piece;
import amaguri.lego.core.PieceType;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;

/** レゴ部品のアイテム（種類ごとに 1 つ。色はデータ部品 legobuild:color）。 */
public class PieceItem extends Item {
	public final PieceType type;

	public PieceItem(PieceType type, Properties props) {
		super(props);
		this.type = type;
	}

	/** 「2x4ブロック（茶）」の形。 */
	@Override
	public Component getName(ItemStack stack) {
		LegoColor c = LegoItems.INSTANCE.color(stack);
		return Component.translatable("item.legobuild.piece_name",
				Component.translatable("item.legobuild." + type.id()),
				Component.translatable("color.legobuild." + c.id()));
	}

	@Override
	public InteractionResult useOn(UseOnContext ctx) {
		if (!(ctx.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
		Player player = ctx.getPlayer();
		ItemStack stack = ctx.getItemInHand();
		LegoColor color = LegoItems.INSTANCE.color(stack);
		ServerPlayer sp = player instanceof ServerPlayer s ? s : null;

		Piece target = null;
		if (sp != null) {
			try {
				target = LegoApi.GUIDE.snap(sp, type, color, ctx.getClickLocation(), ctx.getClickedPos());
			} catch (RuntimeException e) {
				LegoWorldImpl.LOG.error("GUIDE.snap で失敗", e);
			}
		}
		int x, y3, z, rot;
		if (target != null) {
			x = target.x();
			y3 = target.y3();
			z = target.z();
			rot = target.rot();
		} else {
			boolean toggle = player != null && LegoWorldImpl.rotToggle(player.getUUID());
			rot = FreePlace.rotFor(player == null ? ctx.getHorizontalDirection() : player.getDirection(), toggle);
			int[] p = FreePlace.compute(type, rot, ctx.getClickLocation(), ctx.getClickedFace(), ctx.getClickedPos(),
					LegoWorldImpl.isLegoCell(level.getBlockState(ctx.getClickedPos())), LegoWorldImpl.occupancy(level));
			x = p[0];
			y3 = p[1];
			z = p[2];
		}
		// アイテムを 1 減らした部品だけ「払った」印を付ける（壊す・崩れるでアイテムに戻るのはこの部品だけ）
		boolean paid = player != null && !player.hasInfiniteMaterials();
		if (paid && stack.isEmpty()) return InteractionResult.FAIL;
		Piece placed = LegoWorldImpl.INSTANCE.placeInternal(level, sp, type, color, x, y3, z, rot, paid);
		if (placed == null) return InteractionResult.FAIL;
		if (paid) stack.shrink(1);
		return InteractionResult.SUCCESS;
	}
}
