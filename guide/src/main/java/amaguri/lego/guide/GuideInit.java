package amaguri.lego.guide;

import amaguri.lego.api.LegoApi;
import amaguri.lego.core.LegoColor;
import amaguri.lego.core.Piece;
import amaguri.lego.core.PieceType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** guide 担当の入口: 設計図・/lego・建設地（整地）・進み具合・吸着。 */
public final class GuideInit {
	private GuideInit() {}

	public static void init() {
		GuideNet.register();
		Blueprints.init();
		LegoApi.GUIDE = new Sites.Api();
		CommandRegistrationCallback.EVENT.register((d, ctx, sel) -> GuideCommands.register(d));
		ServerLifecycleEvents.SERVER_STARTED.register(Sites::onServerStarted);
		ServerLifecycleEvents.SERVER_STOPPED.register(s -> Sites.reset());
		ServerTickEvents.END_SERVER_TICK.register(Sites::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((h, server) -> Sites.onDisconnect(h.getPlayer()));
		// 色が違うガイド部品を狙って置こうとしたら、置かせずに知らせる（順番は強制しない）
		UseBlockCallback.EVENT.register((player, level, hand, hit) ->
				checkColor(player, hand, hit == null ? null : hit.getLocation()));
		UseItemCallback.EVENT.register((player, level, hand) -> checkColor(player, hand, null));
	}

	private static InteractionResult checkColor(Player player, InteractionHand hand, Vec3 hit) {
		if (!(player instanceof ServerPlayer sp) || LegoApi.PIECES == null) return InteractionResult.PASS;
		ItemStack st = player.getItemInHand(hand);
		if (st.isEmpty()) return InteractionResult.PASS;
		PieceType t = LegoApi.PIECES.type(st);
		LegoColor c = t == null ? null : LegoApi.PIECES.color(st);
		if (t == null || c == null) return InteractionResult.PASS;
		Piece g = Sites.colorMismatch(sp, t, c, hit);
		if (g == null) return InteractionResult.PASS;
		sp.sendOverlayMessage(Component.translatable("legobuild.guide.color_mismatch", Names.color(g.color())));
		return InteractionResult.FAIL;
	}
}
