package amaguri.lego.guide;

import amaguri.lego.api.LegoApi;
import amaguri.lego.core.Blueprint;
import amaguri.lego.core.LegoColor;
import amaguri.lego.core.Piece;
import amaguri.lego.core.PieceType;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 建設地のまとめ役（サーバー）。整地の実行・進み具合・クライアントへの同期・LegoApi.GUIDE の実装。 */
public final class Sites {
	private Sites() {}

	private static final Logger LOG = LoggerFactory.getLogger("legobuild/guide");

	/** /lego site の候補（プレイヤーごと）。 */
	public record Candidate(String bpId, ResourceKey<Level> dim, SiteGeom geom) {}

	private static final Map<ResourceKey<Level>, TerrainJob> JOBS = new HashMap<>();
	private static final Map<UUID, Candidate> CANDIDATES = new HashMap<>();
	private static final Map<ResourceKey<Level>, Integer> SERIALS = new HashMap<>();
	/** プレイヤーへ送った建設地（次元＋通し番号）。 */
	private static final Map<UUID, String> SENT = new HashMap<>();
	private static int serialCounter = 1;
	private static int tickCount;

	static void reset() {
		JOBS.clear();
		CANDIDATES.clear();
		SERIALS.clear();
		SENT.clear();
	}

	// ---- 取得 ----

	public static Site site(ServerLevel level) {
		return GuideData.get(level).site;
	}

	public static TerrainJob job(ServerLevel level) {
		return JOBS.get(level.dimension());
	}

	public static Candidate candidate(ServerPlayer p) {
		return CANDIDATES.get(p.getUUID());
	}

	private static void bump(ResourceKey<Level> dim) {
		SERIALS.put(dim, ++serialCounter);
	}

	// ---- 操作 ----

	/** 候補を作る（プレイヤーの前、正面がプレイヤーを向く）。 */
	public static Candidate makeCandidate(ServerPlayer player, Blueprint bp) {
		ServerLevel level = player.level();
		SiteGeom g = SiteGeom.inFrontOf(bp, player.getX(), player.getZ(), player.getYRot(), 0, SiteGeom.FLOOR_MARGIN + 3);
		g = g.withY0(TerrainJob.estimateY0(level, g));
		Candidate c = new Candidate(bp.id(), level.dimension(), g);
		CANDIDATES.put(player.getUUID(), c);
		sendCandidate(player, c, bp);
		return c;
	}

	public static Candidate rotateCandidate(ServerPlayer player) {
		Candidate c = CANDIDATES.get(player.getUUID());
		if (c == null) return null;
		Blueprint bp = Blueprints.get(c.bpId());
		if (bp == null) return null;
		ServerLevel level = player.level();
		SiteGeom g = c.geom().withFacing(c.geom().facing() + 1);
		g = g.withY0(TerrainJob.estimateY0(level, g));
		c = new Candidate(c.bpId(), c.dim(), g);
		CANDIDATES.put(player.getUUID(), c);
		sendCandidate(player, c, bp);
		return c;
	}

	public static void cancelCandidate(ServerPlayer player) {
		CANDIDATES.remove(player.getUUID());
		if (ServerPlayNetworking.canSend(player, GuideNet.CandidatePayload.TYPE)) {
			ServerPlayNetworking.send(player, new GuideNet.CandidatePayload(false, "", "", 0, 0, 0, 0, 0, 0, new int[0]));
		}
	}

	private static void sendCandidate(ServerPlayer player, Candidate c, Blueprint bp) {
		if (!ServerPlayNetworking.canSend(player, GuideNet.CandidatePayload.TYPE)) return;
		SiteGeom g = c.geom();
		ServerPlayNetworking.send(player, new GuideNet.CandidatePayload(true, c.dim().identifier().toString(), bp.name(),
				g.minX(), g.minZ(), g.fx(), g.fz(), g.y0(), g.facing(), GuideNet.pack(g.toWorld(bp.pieces()))));
	}

	/** 建設地を決めて整地を始める。 */
	public static Site start(ServerLevel level, Blueprint bp, SiteGeom geom) {
		GuideData data = GuideData.get(level);
		Site s = new Site(bp, geom, Site.PHASE_FLATTEN);
		data.set(s);
		JOBS.put(level.dimension(), new TerrainJob(level, geom, false));
		bump(level.dimension());
		LOG.info("建設地を決めた: {} 向き {} 足あと ({},{})〜({},{}) 床 y={}", bp.id(), geom.facing(), geom.minX(), geom.minZ(),
				geom.maxX(), geom.maxZ(), geom.y0());
		return s;
	}

	/** 整地なしでガイドを始める（テスト用）。 */
	public static Site startWithoutFlatten(ServerLevel level, Blueprint bp, SiteGeom geom) {
		GuideData data = GuideData.get(level);
		Site s = new Site(bp, geom, Site.PHASE_GUIDE);
		data.set(s);
		recompute(level, s);
		bump(level.dimension());
		return s;
	}

	public static boolean remove(ServerLevel level) {
		GuideData data = GuideData.get(level);
		boolean had = data.site != null;
		data.set(null);
		JOBS.remove(level.dimension());
		bump(level.dimension());
		return had;
	}

	/** 世界の部品から進み具合を数え直す。 */
	public static void recompute(ServerLevel level, Site s) {
		if (LegoApi.WORLD == null) {
			s.recompute(List.of());
			return;
		}
		SiteGeom g = s.geom;
		s.recompute(LegoApi.WORLD.piecesIn(level, g.minX(), g.oy3(), g.minZ(), g.maxX(), g.oy3() + Math.max(1, s.bp.sizeY3()) - 1, g.maxZ()));
	}

	// ---- 毎 tick ----

	static void onServerStarted(MinecraftServer server) {
		reset();
		for (ServerLevel level : server.getAllLevels()) {
			GuideData data = GuideData.get(level);
			Site s = data.site;
			if (s == null) continue;
			if (s.phase == Site.PHASE_FLATTEN) {
				JOBS.put(level.dimension(), new TerrainJob(level, s.geom, false));
				LOG.info("整地の続きを始める: {}", s.bp.id());
			} else {
				recompute(level, s);
			}
		}
	}

	static void tick(MinecraftServer server) {
		tickCount++;
		for (Iterator<Map.Entry<ResourceKey<Level>, TerrainJob>> it = JOBS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<ResourceKey<Level>, TerrainJob> e = it.next();
			ServerLevel level = server.getLevel(e.getKey());
			GuideData data = level == null ? null : GuideData.get(level);
			if (data == null || data.site == null) { it.remove(); continue; }
			TerrainJob job = e.getValue();
			boolean finished = job.tick();
			data.site.flattenPercent = job.percent();
			if (finished) {
				it.remove();
				data.setPhase(Site.PHASE_GUIDE);
				recompute(level, data.site);
				bump(level.dimension());
				Component msg = Component.translatable("legobuild.guide.confirm.done", data.site.bp.name(), data.site.total());
				for (ServerPlayer p : level.players()) p.sendSystemMessage(msg);
			}
		}
		sync(server);
	}

	private static String sentKey(ResourceKey<Level> dim) {
		return dim.identifier() + "#" + SERIALS.getOrDefault(dim, 0);
	}

	static void onDisconnect(ServerPlayer p) {
		SENT.remove(p.getUUID());
		CANDIDATES.remove(p.getUUID());
	}

	private static void sync(MinecraftServer server) {
		// 全部を送る（参加・次元の移動・建設地の変化）
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (!ServerPlayNetworking.canSend(p, GuideNet.SitePayload.TYPE)) continue;
			ServerLevel level = p.level();
			String key = sentKey(level.dimension());
			if (key.equals(SENT.get(p.getUUID()))) continue;
			SENT.put(p.getUUID(), key);
			Site s = GuideData.get(level).site;
			String dim = level.dimension().identifier().toString();
			if (s == null) ServerPlayNetworking.send(p, new GuideNet.ClearPayload(dim));
			else ServerPlayNetworking.send(p, fullPayload(dim, s));
		}
		// 差分
		for (ServerLevel level : server.getAllLevels()) {
			if (level.players().isEmpty()) continue;
			GuideData data = GuideData.get(level);
			Site s = data.site;
			if (s == null) continue;
			boolean flattening = s.phase == Site.PHASE_FLATTEN;
			if (!s.hasPending() && !(flattening && tickCount % 10 == 0)) continue;
			int[] changes = s.takePendingDone();
			boolean fd = s.takeForeignDirty();
			GuideNet.ProgressPayload pl = new GuideNet.ProgressPayload(level.dimension().identifier().toString(), s.phase,
					s.flattenPercent, changes, fd, fd ? GuideNet.pack(s.foreign()) : new int[0]);
			String key = sentKey(level.dimension());
			for (ServerPlayer p : level.players()) {
				if (key.equals(SENT.get(p.getUUID())) && ServerPlayNetworking.canSend(p, GuideNet.ProgressPayload.TYPE)) {
					ServerPlayNetworking.send(p, pl);
				}
			}
		}
	}

	static GuideNet.SitePayload fullPayload(String dim, Site s) {
		SiteGeom g = s.geom;
		s.takePendingDone();
		s.takeForeignDirty();
		return new GuideNet.SitePayload(dim, s.bp.id(), s.bp.name(), s.bp.sizeY3(), g.oy3(), g.minX(), g.minZ(), g.fx(), g.fz(),
				g.y0(), s.phase, s.flattenPercent, s.arrow, GuideNet.pack(s.pieces), s.doneBits().toLongArray(), GuideNet.pack(s.foreign()));
	}

	// ---- 吸着 ----

	/** 視線が当たる、済みでない同じ種類のガイド部品の番号（無ければ -1）。 */
	static int aimed(ServerPlayer player, PieceType type, Vec3 hit) {
		Site s = site(player.level());
		if (s == null || s.phase != Site.PHASE_GUIDE) return -1;
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0f);
		double reach = player.blockInteractionRange() + 0.5;
		Vec3 to = eye.add(look.scale(reach));
		double max2 = reach * reach;
		if (hit != null) {
			double d = hit.distanceTo(eye) + 0.01;
			max2 = Math.min(max2, d * d);
		}
		// 手前にある上の段のガイドに邪魔されないよう、「今すぐ支えのある（下にポッチか基礎板がある）」部品を優先する
		int[] hits = s.raycastAll(eye.x, eye.y, eye.z, to.x, to.y, to.z, type, max2);
		if (hits.length == 0) return -1;
		ServerLevel level = (ServerLevel) player.level();
		int floor = s.floorY3();
		for (int i : hits) {
			if (supported(level, s.pieces.get(i), floor)) return i;
		}
		return hits[0];
	}

	/** その部品の底の接続マスのどれかが、基礎板（設計図の一番下）か、既に置かれた部品のポッチの上にあるか。 */
	static boolean supported(ServerLevel level, Piece p, int floorY3) {
		if (p.y3() <= floorY3) return true;
		if (LegoApi.WORLD == null) return false;
		int[] b = p.worldBottomCells();
		for (int k = 0; k < b.length; k += 3) {
			Piece below = LegoApi.WORLD.pieceAt(level, b[k], b[k + 1] - 1, b[k + 2]);
			if (below != null && below.topY3() == p.y3() && below.hasStudAt(b[k], b[k + 2])) return true;
		}
		return false;
	}

	/** 次の 1 個の目印（矢印など）の有無を変える（全員へ送り直す）。 */
	public static boolean setArrow(ServerLevel level, boolean on) {
		GuideData data = GuideData.get(level);
		if (data.site == null) return false;
		data.site.arrow = on;
		data.arrow = on;
		data.setDirty();
		bump(level.dimension());
		return true;
	}

	/** 点が建設地の範囲（足あと・設計図の高さ＋上下 1）にあるか。 */
	static boolean inSite(Site s, Vec3 hit) {
		if (hit == null) return false;
		SiteGeom g = s.geom;
		double y0 = g.oy3() / 3.0 - 1, y1 = (g.oy3() + Math.max(1, s.bp.sizeY3())) / 3.0 + 1;
		return hit.x >= g.minX() && hit.x < g.maxX() + 1 && hit.z >= g.minZ() && hit.z < g.maxZ() + 1 && hit.y >= y0 && hit.y <= y1;
	}

	/**
	 * 部品を置いてよいか。だめなら理由（アクションバーに出す文）、よければ null。置く順番の制限は無く、色ちがいだけ止める。
	 * aimed: 視線が当たる同じ種類のガイド部品の番号（-1 なし）。
	 */
	public static Component verdict(Site s, int aimed, PieceType t, LegoColor c, boolean inSite) {
		if (s == null || s.phase != Site.PHASE_GUIDE || aimed < 0) return null;
		Piece g = s.pieces.get(aimed);
		if (g.color() != c) return Component.translatable("legobuild.guide.color_mismatch", Names.color(g.color()));
		return null;
	}

	/** プレイヤーの操作に対する判定（UseBlockCallback / snap 共通）。 */
	static Component verdict(ServerPlayer player, PieceType type, LegoColor color, Vec3 hit) {
		Site s = site(player.level());
		if (s == null || s.phase != Site.PHASE_GUIDE) return null;
		if (player.isShiftKeyDown()) return null; // しゃがむとガイドを無視して自由に置ける（色・種類の判定もしない）
		int a = aimed(player, type, hit);
		if (a < 0) {
			// 種類のちがう部品のガイドを狙っている → 何も起きないと分かりにくいので理由を出す（しゃがむと無視して自由に置ける）
			int any = aimed(player, null, hit);
			if (any >= 0 && !s.isDone(any)) {
				Piece g = s.pieces.get(any);
				return Component.translatable("legobuild.guide.type_mismatch", Names.type(g.type()), Names.color(g.color()));
			}
		}
		return verdict(s, a, type, color, inSite(s, hit));
	}

	static final class Api implements LegoApi.Guide {
		@Override
		public Piece snap(ServerPlayer player, PieceType type, LegoColor color, Vec3 hit, BlockPos clicked) {
			if (player == null || type == null) return null;
			if (player.isShiftKeyDown()) return null; // しゃがみ中は吸着しない（自由に置く）
			Component why = verdict(player, type, color, hit);
			if (why != null) {
				player.sendOverlayMessage(why);
				return null;
			}
			int i = aimed(player, type, hit);
			if (i < 0) return null;
			Piece g = site(player.level()).pieces.get(i);
			return new Piece(0, g.type(), g.color(), g.x(), g.y3(), g.z(), g.rot());
		}

		@Override
		public void onChanged(ServerLevel level, List<Piece> added, List<Piece> removed) {
			if (level == null) return;
			Site s = site(level);
			if (s == null || s.phase != Site.PHASE_GUIDE) return;
			s.onChanged(added == null ? List.of() : added, removed == null ? List.of() : removed);
		}
	}

	/** 残りの部品の一覧の文（/lego materials）。 */
	static List<Component> materials(Site s) {
		List<Component> out = new ArrayList<>();
		for (Map.Entry<String, Integer> e : s.remainingMaterials()) {
			String[] k = e.getKey().split("\\|");
			out.add(Component.translatable("legobuild.guide.materials.entry", Names.type(PieceType.byId(k[0])),
					Names.color(LegoColor.byId(k[1])), e.getValue()));
		}
		return out;
	}
}
