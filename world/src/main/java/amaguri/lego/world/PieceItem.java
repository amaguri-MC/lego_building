package amaguri.lego.world;

import amaguri.lego.api.LegoApi;
import amaguri.lego.core.LegoColor;
import amaguri.lego.core.Piece;
import amaguri.lego.core.PieceType;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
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
			int turns = player == null ? 0 : LegoWorldImpl.rotTurns(player.getUUID());
			rot = FreePlace.rotFor(player == null ? ctx.getHorizontalDirection() : player.getDirection(), turns);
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
		if (placed == null) {
			LegoWorldImpl.LOG.info("置けなかった: {} {} {},{},{} rot{}（吸着 {}）", type.id(), color == null ? "?" : color.id(), x, y3, z, rot, target != null);
			return InteractionResult.FAIL;
		}
		if (paid) stack.shrink(1);
		return InteractionResult.SUCCESS;
	}
	/**
	 * ブロックを狙っていない（空中を狙った）ときの使用。アーチの下のように、ガイドの部品の向こうに
	 * 手の届くブロックが無い所でも、ガイドに吸着して置けるようにする。
	 */
	@Override
	public InteractionResult use(Level lv, Player player, InteractionHand hand) {
		if (!(lv instanceof ServerLevel level) || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
		ItemStack stack = player.getItemInHand(hand);
		LegoColor color = LegoItems.INSTANCE.color(stack);
		Piece target;
		try {
			target = LegoApi.GUIDE.snap(sp, type, color, null, null);
		} catch (RuntimeException e) {
			LegoWorldImpl.LOG.error("GUIDE.snap で失敗", e);
			return InteractionResult.PASS;
		}
		if (target == null) return InteractionResult.PASS;
		boolean paid = !player.hasInfiniteMaterials();
		if (paid && stack.isEmpty()) return InteractionResult.FAIL;
		Piece placed = LegoWorldImpl.INSTANCE.placeInternal(level, sp, type, color, target.x(), target.y3(), target.z(), target.rot(), paid);
		if (placed == null) {
			LegoWorldImpl.LOG.info("ガイドの位置に置けなかった: {} {} {},{},{} rot{}", type.id(), color.id(), target.x(), target.y3(), target.z(), target.rot());
			return InteractionResult.FAIL;
		}
		if (paid) stack.shrink(1);
		return InteractionResult.SUCCESS;
	}
}
