package amaguri.lego.world;

import amaguri.lego.api.LegoApi;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;

/** world 担当の入口: 部品アイテム・基礎板・置く/壊す/物理/崩れる演出。 */
public final class WorldInit {
	private WorldInit() {}

	public static void init() {
		LegoItems.register();
		LegoApi.PIECES = LegoItems.INSTANCE;
		LegoApi.WORLD = LegoWorldImpl.INSTANCE;

		PayloadTypeRegistry.serverboundPlay().register(RotatePayload.TYPE, RotatePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Debris.Payload.TYPE, Debris.Payload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(RotatePayload.TYPE,
				(p, ctx) -> LegoWorldImpl.setRotTurns(ctx.player().getUUID(), p.turns()));

		// 次元を読み込んだらレゴの世界も読んでおく（足場が壊れたのに気づけるように）
		ServerLevelEvents.LOAD.register((server, level) -> LegoWorldImpl.data(level));
		ServerLevelEvents.UNLOAD.register((server, level) -> LegoWorldImpl.forget(level));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> LegoWorldImpl.flushAllDrops(server.getAllLevels()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LegoWorldImpl.forgetAll());
		ServerTickEvents.END_LEVEL_TICK.register(LegoWorldImpl::tick);
		// 機能ブロックの部品とブロックの食い違いを、チャンクを読んだ後の tick で掃除する
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents.CHUNK_LOAD.register(
				(level, chunk, fresh) -> LegoWorldImpl.onChunkLoad(level, chunk.getPos().pack()));

		// lego_cell を左クリック → 狙った段の部品を丸ごと壊す（ブロックとしては壊さない）
		AttackBlockCallback.EVENT.register((player, level, hand, pos, dir) -> {
			if (player.isSpectator() || !LegoWorldImpl.isLegoCell(level.getBlockState(pos))) return InteractionResult.PASS;
			if (level instanceof ServerLevel sl && player instanceof ServerPlayer sp) {
				return LegoWorldImpl.INSTANCE.attack(sl, sp, pos, dir);
			}
			return InteractionResult.SUCCESS;
		});
	}
}
