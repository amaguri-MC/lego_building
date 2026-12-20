package amaguri.lego.world.client;

import amaguri.lego.api.CellRenderData;
import amaguri.lego.api.LegoApi;
import amaguri.lego.core.LegoColor;
import amaguri.lego.core.Piece;
import amaguri.lego.core.PieceType;
import amaguri.lego.world.Debris;
import amaguri.lego.world.FreePlace;
import amaguri.lego.world.LegoWorldImpl;
import amaguri.lego.world.RotatePayload;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import net.fabricmc.fabric.api.blockgetter.v2.RenderDataBlockEntity;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** world 担当のクライアント: 「部品を回す」キー・自由に置くときの予告・崩れた塊の描画。 */
public final class WorldClient {
	private WorldClient() {}

	/** 部品を回す（既定 R）。 */
	public static KeyMapping ROTATE;
	/** 「部品を回す」キーで回した回数（0〜3）。 */
	public static int rotTurns;

	/** 予告の置き場所（テスト用に公開）。valid = 置ける。 */
	public record Preview(PieceType type, LegoColor color, int x, int y3, int z, int rot, boolean valid) {}

	public static void init() {
		ROTATE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.legobuild.rotate", 82 /* GLFW_KEY_R */, KeyMapping.Category.GAMEPLAY));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (ROTATE.consumeClick()) {
				rotTurns = (rotTurns + 1) & 3;
				if (mc.getConnection() != null && ClientPlayNetworking.canSend(RotatePayload.TYPE)) {
					ClientPlayNetworking.send(new RotatePayload(rotTurns));
				}
			}
		});
		ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> {
			// 入り直したらサーバーの覚えている向きと合わせる
			if (ClientPlayNetworking.canSend(RotatePayload.TYPE)) sender.sendPacket(new RotatePayload(rotTurns));
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> DebrisClient.clear());
		ClientPlayNetworking.registerGlobalReceiver(Debris.Payload.TYPE, (p, ctx) -> DebrisClient.add(p));
		ClientTickEvents.END_LEVEL_TICK.register(DebrisClient::tick);
		LevelRenderEvents.BEFORE_TRANSLUCENT_TERRAIN.register(WorldClient::render);
	}

	/** マスの部品 id（クライアント: lego_cell の描画データから読む）。 */
	public static FreePlace.Occupancy occupancy(ClientLevel level) {
		return (x, y3, z) -> {
			BlockEntity be = level.getBlockEntity(new BlockPos(x, Math.floorDiv(y3, 3), z));
			if (be instanceof RenderDataBlockEntity r && r.getRenderData() instanceof CellRenderData d) {
				return d.ids()[Math.floorMod(y3, 3)];
			}
			return 0;
		};
	}

	/** 今持っている部品を、今狙っている所に自由に置くとしたら（無ければ null）。 */
	public static Preview preview(Minecraft mc) {
		if (mc.player == null || mc.level == null || mc.player.isSpectator() || LegoApi.PIECES == null) return null;
		ItemStack st = mc.player.getMainHandItem();
		PieceType t = LegoApi.PIECES.type(st);
		if (t == null) {
			st = mc.player.getOffhandItem();
			t = LegoApi.PIECES.type(st);
		}
		if (t == null) return null;
		if (!(mc.hitResult instanceof BlockHitResult bhr) || bhr.getType() != HitResult.Type.BLOCK) return null;
		ClientLevel level = mc.level;
		BlockPos clicked = bhr.getBlockPos();
		boolean cell = LegoWorldImpl.isLegoCell(level.getBlockState(clicked));
		int rot = FreePlace.rotFor(mc.player.getDirection(), rotTurns);
		FreePlace.Occupancy occ = occupancy(level);
		int[] p = FreePlace.compute(t, rot, bhr.getLocation(), bhr.getDirection(), clicked, cell, occ);
		boolean valid = true;
		int[] cells = new Piece(-1, t, LegoColor.WHITE, p[0], p[1], p[2], rot).worldCells();
		for (int i = 0; i < cells.length && valid; i += 3) {
			int x = cells[i], y = cells[i + 1], z = cells[i + 2];
			if (occ.idAt(x, y, z) != 0) { valid = false; break; }
			BlockPos bp = new BlockPos(x, Math.floorDiv(y, 3), z);
			if (level.isOutsideBuildHeight(bp.getY())) { valid = false; break; }
			BlockState s = level.getBlockState(bp);
			if (!(s.isAir() || s.canBeReplaced() || LegoWorldImpl.isLegoCell(s))) valid = false;
		}
		return new Preview(t, LegoApi.PIECES.color(st), p[0], p[1], p[2], rot, valid);
	}

	private static void render(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		CameraRenderState cam = ctx.levelState().cameraRenderState;
		if (cam == null || cam.pos == null) return;
		Vec3 c = cam.pos;
		Preview pv = preview(mc);
		List<DebrisClient.Snap> snap = DebrisClient.snapshot(c.x, c.y, c.z, mc.getDeltaTracker().getGameTimeDeltaPartialTick(false));
		if (pv == null && snap.isEmpty()) return;
		PoseStack ps = ctx.poseStack();
		ps.pushPose();
		ctx.submitNodeCollector().submitCustomGeometry(ps, RenderTypes.debugFilledBox(), (pose, vc) -> {
			DebrisClient.emit(snap, pose, vc);
			if (pv != null) {
				int sx = (pv.rot() & 1) == 0 ? pv.type().w() : pv.type().d();
				int sz = (pv.rot() & 1) == 0 ? pv.type().d() : pv.type().w();
				float cx = (float) (pv.x() + sx / 2.0 - c.x);
				float cy = (float) (pv.y3() / 3.0 + pv.type().h() / 6.0 - c.y);
				float cz = (float) (pv.z() + sz / 2.0 - c.z);
				int argb = pv.valid() ? (0x70 << 24) | pv.color().rgb() : 0x60FF3030;
				BoxDraw.piece(vc, pose, cx, cy, cz, null, pv.type(), pv.rot(), 1.0f, argb);
			}
		});
		ps.popPose();
	}
}
