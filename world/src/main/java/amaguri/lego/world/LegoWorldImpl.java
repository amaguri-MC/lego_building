package amaguri.lego.world;

import amaguri.lego.api.CellRenderData;
import amaguri.lego.api.LegoApi;
import amaguri.lego.core.GroundQuery;
import amaguri.lego.core.LegoColor;
import amaguri.lego.core.Physics;
import amaguri.lego.core.Piece;
import amaguri.lego.core.PieceType;
import amaguri.lego.core.Structure;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** サーバー側のレゴの世界（LegoApi.WORLD の実装）。置く・壊す・物理・崩れる演出。 */
public final class LegoWorldImpl implements LegoApi.World {
	public static final Logger LOG = LoggerFactory.getLogger("legobuild/world");
	public static final LegoWorldImpl INSTANCE = new LegoWorldImpl();
	/** 左クリックで続けて壊せる間隔（tick）。 */
	static final int BREAK_COOLDOWN = 4;

	private LegoWorldImpl() {}

	private static final Map<ServerLevel, LegoWorldData> CACHE = new IdentityHashMap<>();
	private static final Map<UUID, Integer> ROT = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> LAST_BREAK = new ConcurrentHashMap<>();
	/** 自分で lego_cell を書いている最中（外から消えたと見なさない）。 */
	private static boolean writing;
	/** 最後に物理を回したときの時間（ms）と調べた部品数（テスト・ログ用）。 */
	public static volatile double lastSettleMs;
	public static volatile int lastSettleStructure;

	// ---- データ ----

	static LegoWorldData data(ServerLevel level) {
		LegoWorldData d = CACHE.get(level);
		if (d == null) {
			d = level.getDataStorage().computeIfAbsent(LegoWorldData.type(level.dimension()));
			CACHE.put(level, d);
		}
		return d;
	}

	static void forget(ServerLevel level) {
		CACHE.remove(level);
		synchronized (LOADED_CHUNKS) {
			LOADED_CHUNKS.remove(level);
		}
	}

	static void forgetAll() {
		CACHE.clear();
		synchronized (LOADED_CHUNKS) {
			LOADED_CHUNKS.clear();
		}
		LAST_BREAK.clear();
	}

	/** 「部品を回す」キーで回した回数（0〜3）。 */
	public static int rotTurns(UUID player) {
		return ROT.getOrDefault(player, 0);
	}

	static void setRotTurns(UUID player, int v) {
		ROT.put(player, v & 3);
	}

	// ---- ブロックの判定 ----

	private static volatile Block cellBlock;
	private static volatile boolean cellResolved;

	public static boolean isLegoCell(BlockState s) {
		if (!cellResolved) {
			Block b = BuiltInRegistries.BLOCK.get(LegoItems.LEGO_CELL_ID).map(h -> (Block) h.value()).orElse(null);
			if (b != null) {
				cellBlock = b;
				cellResolved = true;
			} else {
				return false;
			}
		}
		return s.getBlock() == cellBlock;
	}

	public static boolean isBaseplate(BlockState s) {
		return s.getBlock() == LegoItems.BASEPLATE;
	}

	/** 契約 §7 の地面: baseplate → CLUTCH、lego_cell 以外で上面が固い → REST、それ以外 NONE。 */
	public static GroundQuery.Ground groundOf(BlockGetter level, BlockPos pos, BlockState s) {
		if (isBaseplate(s)) return GroundQuery.Ground.CLUTCH;
		if (s.isAir() || isLegoCell(s) || isFunctionalBlock(s)) return GroundQuery.Ground.NONE;
		return s.isFaceSturdy(level, pos, Direction.UP) ? GroundQuery.Ground.REST : GroundQuery.Ground.NONE;
	}

	public static GroundQuery ground(ServerLevel level) {
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		return (x, y3, z) -> {
			if (Math.floorMod(y3, 3) != 0) return GroundQuery.Ground.NONE;
			m.set(x, Math.floorDiv(y3, 3) - 1, z);
			// 読み込まれていない場所は支えとみなす（遠くで勝手に崩さない）
			if (!level.isLoaded(m)) return GroundQuery.Ground.REST;
			return groundOf(level, m, level.getBlockState(m));
		};
	}

	/** レゴ版の機能ブロック（構造に部品として入るもの）か。地面には数えない（部品どうしのポッチでつながる）。 */
	public static boolean isFunctionalBlock(BlockState s) {
		LegoApi.Functional fn = LegoApi.FUNCTIONAL;
		return fn != null && fn.isFunctional(s);
	}

	/** 部品がアイテムに戻るときの品物（機能ブロックは Functional.item）。 */
	static ItemStack dropStack(Piece p, int count) {
		if (p.type().isFunctional()) {
			LegoApi.Functional fn = LegoApi.FUNCTIONAL;
			ItemStack s = fn == null ? ItemStack.EMPTY : fn.item(p);
			if (!s.isEmpty()) s.setCount(count);
			return s;
		}
		return LegoItems.INSTANCE.stack(p.type(), p.color(), count);
	}

	public static FreePlace.Occupancy occupancy(ServerLevel level) {
		Structure s = data(level).structure;
		return (x, y3, z) -> {
			Piece p = s.occupied(x, y3, z);
			return p == null ? 0 : p.id();
		};
	}

	/** 部品が占めるマスのあるブロック位置（アーチの空洞だけのブロックは含まない）。 */
	public static List<BlockPos> blocksOf(Piece p) {
		LinkedHashSet<BlockPos> out = new LinkedHashSet<>();
		int[] c = p.worldCells();
		for (int i = 0; i < c.length; i += 3) out.add(new BlockPos(c[i], Math.floorDiv(c[i + 1], 3), c[i + 2]));
		return new ArrayList<>(out);
	}

	/** 世界の差 (dx,dz) → 部品の中の u,v（CONTRACT §2 の式の逆）。 */
	public static int localU(PieceType t, int rot, int dx, int dz) {
		return switch (rot & 3) {
			case 0 -> dx;
			case 1 -> dz;
			case 2 -> t.w() - 1 - dx;
			default -> t.w() - 1 - dz;
		};
	}

	public static int localV(PieceType t, int rot, int dx, int dz) {
		return switch (rot & 3) {
			case 0 -> dz;
			case 1 -> t.d() - 1 - dx;
			case 2 -> t.d() - 1 - dz;
			default -> dx;
		};
	}

	/** 構造の今の中身でマスの見た目を書き直す。 */
	static boolean writeCells(ServerLevel level, LegoWorldData d, Iterable<BlockPos> blocks) {
		LegoApi.Cells cells = LegoApi.CELLS;
		if (cells == null) return true;
		boolean ok = true;
		boolean was = writing;
		writing = true;
		try {
			for (BlockPos pos : blocks) {
				long[] ids = new long[3];
				byte[] colors = {-1, -1, -1};
				int[] meta = new int[3];
				for (int sub = 0; sub < 3; sub++) {
					int y3 = pos.getY() * 3 + sub;
					Piece p = d.structure.occupied(pos.getX(), y3, pos.getZ());
					if (p != null && !p.type().isFunctional()) {
						ids[sub] = p.id();
						colors[sub] = (byte) p.color().ordinal();
						int dx = pos.getX() - p.x(), dz = pos.getZ() - p.z();
						meta[sub] = CellRenderData.meta(LegoItems.typeIndex(p.type()), p.rot(),
								localU(p.type(), p.rot(), dx, dz), localV(p.type(), p.rot(), dx, dz), y3 - p.y3());
					}
				}
				if (!cells.write(level, pos, new CellRenderData(ids, colors, meta))) ok = false;
			}
		} finally {
			writing = was;
		}
		return ok;
	}

	// ---- 置く・消す ----

	/** 置けるか（重ならない・ブロックが無い・高さの範囲内）。 */
	public boolean canPlace(ServerLevel level, PieceType type, int x, int y3, int z, int rot) {
		if (type == null || rot < 0 || rot > 3) return false;
		LegoWorldData d = data(level);
		Piece probe = new Piece(-1, type, LegoColor.WHITE, x, y3, z, rot);
		if (d.structure.overlapping(probe) != null) return false;
		for (BlockPos pos : blocksOf(probe)) {
			if (level.isOutsideBuildHeight(pos.getY()) || !level.isLoaded(pos)) return false;
			BlockState s = level.getBlockState(pos);
			if (!(s.isAir() || s.canBeReplaced() || isLegoCell(s))) return false;
		}
		return true;
	}

	/** 置く本体。paid = アイテムを 1 減らして置いた（壊す・崩れるでアイテムに戻る）。 */
	public Piece placeInternal(ServerLevel level, ServerPlayer by, PieceType type, LegoColor color, int x, int y3, int z, int rot, boolean paid) {
		if (color == null || !canPlace(level, type, x, y3, z, rot)) return null;
		LegoWorldData d = data(level);
		Piece p = new Piece(d.nextId++, type, color, x, y3, z, rot);
		if (!d.structure.add(p)) return null;
		List<BlockPos> blocks = blocksOf(p);
		if (!writeCells(level, d, blocks)) {
			d.structure.remove(p);
			writeCells(level, d, blocks);
			d.setDirty();
			return null;
		}
		if (paid) d.paid.add(p.id());
		d.pendingTouched.add(p);
		d.setDirty();
		RandomSource r = level.getRandom();
		level.playSound(null, p.x() + p.sx() / 2.0, p.y3() / 3.0 + p.h() / 6.0, p.z() + p.sz() / 2.0,
				SoundEvents.BAMBOO_WOOD_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.8f, 1.6f + r.nextFloat() * 0.3f);
		notifyGuide(level, List.of(p), List.of());
		return p;
	}

	/** 消す本体。消せたら「払った部品だったか」を返す（消せなければ null）。 */
	Boolean removeInternal(ServerLevel level, Piece piece) {
		LegoWorldData d = data(level);
		Piece q = d.structure.get(piece.id());
		if (q == null) return null;
		d.structure.remove(q);
		boolean wasPaid = d.paid.remove(q.id());
		if (!q.type().isFunctional()) writeCells(level, d, blocksOf(q));
		d.pendingTouched.add(q);
		d.setDirty();
		notifyGuide(level, List.of(), List.of(q));
		return wasPaid;
	}

	/** プレイヤーが部品を壊す（サバイバルで払った部品ならアイテムを 1 個落とす）。player は null 可（落とす扱い）。 */
	public boolean breakPiece(ServerLevel level, Player player, Piece piece) {
		Boolean wasPaid = removeInternal(level, piece);
		if (wasPaid == null) return false;
		double cx = piece.x() + piece.sx() / 2.0, cy = piece.y3() / 3.0 + piece.h() / 6.0, cz = piece.z() + piece.sz() / 2.0;
		if (wasPaid && (player == null || !player.hasInfiniteMaterials()) && !dropStack(piece, 1).isEmpty()) {
			ItemEntity e = new ItemEntity(level, cx, cy, cz, dropStack(piece, 1));
			e.setDefaultPickUpDelay();
			level.addFreshEntity(e);
		}
		RandomSource r = level.getRandom();
		level.playSound(null, cx, cy, cz, SoundEvents.BAMBOO_WOOD_HIT, SoundSource.BLOCKS, 0.9f, 1.5f + r.nextFloat() * 0.3f);
		level.sendParticles(new DustParticleOptions(piece.color().rgb(), 1.2f), cx, cy, cz, 8,
				piece.sx() * 0.25, piece.h() * 0.08, piece.sz() * 0.25, 0.02);
		return true;
	}

	/** lego_cell を左クリックした（サーバー）。狙った段の部品を丸ごと壊す。 */
	InteractionResult attack(ServerLevel level, ServerPlayer player, BlockPos pos, Direction face) {
		long now = level.getGameTime();
		Long last = LAST_BREAK.get(player.getUUID());
		if (last != null && now - last < BREAK_COOLDOWN && now >= last) return InteractionResult.SUCCESS;
		Structure s = data(level).structure;
		int sub = -1;
		HitResult hr = player.pick(player.blockInteractionRange() + 1.0, 1.0f, false);
		if (hr instanceof BlockHitResult bhr && hr.getType() == HitResult.Type.BLOCK && bhr.getBlockPos().equals(pos)) {
			Vec3 in = bhr.getLocation().subtract(bhr.getDirection().getStepX() * 0.01, bhr.getDirection().getStepY() * 0.01,
					bhr.getDirection().getStepZ() * 0.01);
			sub = Math.max(0, Math.min(2, (int) Math.floor(in.y * 3) - pos.getY() * 3));
		} else if (face == Direction.DOWN) {
			sub = 0;
		} else {
			sub = 2;
		}
		Piece target = null;
		for (int k = 0; k < 3 && target == null; k++) {
			int[] order = face == Direction.DOWN ? new int[] {sub + k, sub - k} : new int[] {sub - k, sub + k};
			for (int o : order) {
				if (o < 0 || o > 2) continue;
				target = s.occupied(pos.getX(), pos.getY() * 3 + o, pos.getZ());
				if (target != null) break;
			}
		}
		if (target == null) return InteractionResult.SUCCESS;
		LAST_BREAK.put(player.getUUID(), now);
		breakPiece(level, player, target);
		return InteractionResult.SUCCESS;
	}

	private static void notifyGuide(ServerLevel level, List<Piece> added, List<Piece> removed) {
		// 機能ブロックは設計図の部品ではないのでガイドには知らせない
		added = withoutFunctional(added);
		removed = withoutFunctional(removed);
		if (added.isEmpty() && removed.isEmpty()) return;
		try {
			LegoApi.GUIDE.onChanged(level, added, removed);
		} catch (RuntimeException e) {
			LOG.error("GUIDE.onChanged で失敗", e);
		}
	}

	private static List<Piece> withoutFunctional(List<Piece> ps) {
		boolean any = false;
		for (Piece p : ps) any |= p.type().isFunctional();
		if (!any) return ps;
		List<Piece> out = new ArrayList<>(ps.size());
		for (Piece p : ps) if (!p.type().isFunctional()) out.add(p);
		return out;
	}

	// ---- ブロックが変わった（mixin から） ----

	public static void onBlockChanged(ServerLevel level, BlockPos pos, BlockState oldState, BlockState newState) {
		if (oldState == newState) return;
		LegoWorldData d = CACHE.get(level);
		if (d == null || d.structure.size() == 0) return;
		// 機能ブロックが消えた（手で壊した・爆発など）→ 部品も消して物理
		if (oldState.getBlock() != newState.getBlock() && isFunctionalBlock(oldState)) {
			Piece p = d.structure.occupied(pos.getX(), pos.getY() * 3, pos.getZ());
			if (p != null && p.type().isFunctional()) INSTANCE.removeInternal(level, p);
			// 別の機能ブロックへの置き換え（/setblock など）: 新しい方は onPlace のとき古い部品と重なって登録できていない
			if (isFunctionalBlock(newState)) {
				try {
					LegoApi.FUNCTIONAL.onReplaced(level, pos.immutable(), newState);
				} catch (RuntimeException e) {
					LOG.error("FUNCTIONAL.onReplaced で失敗", e);
				}
			}
			return;
		}
		if (!writing && isLegoCell(oldState) && !isLegoCell(newState)) {
			d.lostCells.add(pos.immutable());
			return;
		}
		GroundQuery.Ground before = groundOf(level, pos, oldState);
		if (before == GroundQuery.Ground.NONE) return;
		GroundQuery.Ground after = groundOf(level, pos, newState);
		if (after == before || after == GroundQuery.Ground.CLUTCH) return;
		Piece above = d.structure.occupied(pos.getX(), (pos.getY() + 1) * 3, pos.getZ());
		if (above != null) d.pendingTouched.add(above);
	}

	// ---- tick の終わり ----

	/** 読み込まれたチャンク（機能ブロックの部品とブロックの食い違いを tick で掃除する）。 */
	private static final Map<ServerLevel, Set<Long>> LOADED_CHUNKS = new IdentityHashMap<>();

	/** チャンク読み込み（コールバックの中では何も書かず、場所を覚えるだけ）。 */
	public static void onChunkLoad(ServerLevel level, long chunkPos) {
		synchronized (LOADED_CHUNKS) {
			LOADED_CHUNKS.computeIfAbsent(level, k -> new java.util.HashSet<>()).add(chunkPos);
		}
	}

	/** 読み込まれたチャンクの中の機能ブロックの部品で、ブロックがもう無いもの（外の道具で消された等）を消す。 */
	private static void sweepFunctional(ServerLevel level, LegoWorldData d) {
		Set<Long> chunks;
		synchronized (LOADED_CHUNKS) {
			chunks = LOADED_CHUNKS.remove(level);
		}
		if (chunks == null || chunks.isEmpty() || d.structure.size() == 0) return;
		List<Piece> stale = new ArrayList<>();
		for (Piece p : d.structure.pieces()) {
			if (!p.type().isFunctional()) continue;
			BlockPos pos = new BlockPos(p.x(), Math.floorDiv(p.y3(), 3), p.z());
			if (!chunks.contains(net.minecraft.world.level.ChunkPos.pack(pos)) || !level.isLoaded(pos)) continue;
			if (!isFunctionalBlock(level.getBlockState(pos))) stale.add(p);
		}
		for (Piece p : stale) {
			LOG.info("ブロックが無い機能ブロックの部品を消す: {}", p);
			INSTANCE.removeInternal(level, p);
		}
	}

	static void tick(ServerLevel level) {
		LegoWorldData d = CACHE.get(level);
		if (d == null) return;
		sweepFunctional(level, d);
		if (!d.lostCells.isEmpty()) processLostCells(level, d);
		if (!d.pendingTouched.isEmpty()) runPhysics(level, d);
		if (!d.drops.isEmpty()) processDrops(level, d, false);
	}

	private static void processLostCells(ServerLevel level, LegoWorldData d) {
		List<BlockPos> lost = new ArrayList<>(d.lostCells);
		d.lostCells.clear();
		for (BlockPos pos : lost) {
			for (int sub = 0; sub < 3; sub++) {
				Piece p = d.structure.occupied(pos.getX(), pos.getY() * 3 + sub, pos.getZ());
				if (p != null) INSTANCE.breakPiece(level, null, p);
			}
		}
	}

	private static void runPhysics(ServerLevel level, LegoWorldData d) {
		List<Piece> touched = new ArrayList<>(d.pendingTouched);
		d.pendingTouched.clear();
		long t0 = System.nanoTime();
		List<List<Piece>> fell = Physics.settle(d.structure, ground(level), touched);
		double ms = (System.nanoTime() - t0) / 1e6;
		lastSettleMs = ms;
		lastSettleStructure = d.structure.size();
		int n = 0;
		for (List<Piece> g : fell) n += g.size();
		if (ms >= 5 || d.structure.size() >= 1000 || n > 0) {
			LOG.info("物理: 構造 {} 部品 / 変化 {} 個 / {} ms / 落ちた {} 個（{} かたまり）",
					d.structure.size(), touched.size(), String.format("%.2f", ms), n, fell.size());
		}
		if (n == 0) return;
		List<Piece> all = new ArrayList<>(n);
		for (List<Piece> g : fell) all.addAll(g);
		Set<BlockPos> blocks = new LinkedHashSet<>();
		List<Piece> paidPieces = new ArrayList<>();
		List<Piece> fnPieces = new ArrayList<>();
		for (Piece p : all) {
			if (d.paid.remove(p.id())) paidPieces.add(p);
			if (p.type().isFunctional()) fnPieces.add(p);
			else blocks.addAll(blocksOf(p));
		}
		writeCells(level, d, blocks);
		d.setDirty();
		// 機能ブロック: ブロックを消して中身を散らす。ブロックが実際にあったものだけ、払った分のアイテムを下の collapse で出す
		LegoApi.Functional fn = LegoApi.FUNCTIONAL;
		for (Piece p : fnPieces) {
			boolean removed = false;
			if (fn != null) {
				try {
					removed = fn.onCollapsed(level, p);
				} catch (RuntimeException e) {
					LOG.error("FUNCTIONAL.onCollapsed で失敗", e);
				}
			}
			if (!removed && paidPieces.remove(p)) LOG.info("ブロックが無い機能ブロックの部品が崩れた（アイテムは出さない）: {}", p);
		}
		collapse(level, d, all, paidPieces);
		notifyGuide(level, List.of(), all);
	}

	// ---- 崩れる演出 ----

	private static void collapse(ServerLevel level, LegoWorldData d, List<Piece> all, List<Piece> paidPieces) {
		RandomSource r = level.getRandom();
		double W = 0, cx = 0, cy = 0, cz = 0;
		for (Piece p : all) {
			double w = p.weight();
			W += w;
			cx += w * (p.x() + p.sx() / 2.0);
			cy += w * (p.y3() / 3.0 + p.h() / 6.0);
			cz += w * (p.z() + p.sz() / 2.0);
		}
		cx /= W;
		cy /= W;
		cz /= W;

		int n = all.size();
		int m = Math.min(n, Debris.MAX_CHIPS);
		List<Debris.Chip> chips = new ArrayList<>(m);
		List<Piece> chipPieces = new ArrayList<>(m);
		for (int k = 0; k < m; k++) {
			Piece p = all.get((int) ((long) k * n / m));
			double px = p.x() + p.sx() / 2.0, py = p.y3() / 3.0 + p.h() / 6.0, pz = p.z() + p.sz() / 2.0;
			double dx = px - cx, dz = pz - cz;
			double len = Math.hypot(dx, dz);
			if (len < 0.3) {
				double a = r.nextDouble() * Math.PI * 2;
				dx = Math.cos(a);
				dz = Math.sin(a);
			} else {
				dx /= len;
				dz /= len;
			}
			double speed = 0.12 + r.nextDouble() * 0.22;
			double vx = dx * speed + (r.nextDouble() - 0.5) * 0.08;
			double vz = dz * speed + (r.nextDouble() - 0.5) * 0.08;
			double vy = 0.12 + r.nextDouble() * 0.28 + Math.max(-0.1, Math.min(0.1, (py - cy) * 0.03));
			double ax = r.nextDouble() - 0.5, ay = r.nextDouble() - 0.5, az = r.nextDouble() - 0.5;
			double al = Math.sqrt(ax * ax + ay * ay + az * az);
			if (al < 1e-3) { ax = 0; ay = 1; az = 0; al = 1; }
			float spin = (float) ((0.15 + r.nextDouble() * 0.35) * (r.nextBoolean() ? 1 : -1));
			chips.add(new Debris.Chip(LegoItems.typeIndex(p.type()), p.color().ordinal(), p.rot(),
					(float) px, (float) py, (float) pz, (float) vx, (float) vy, (float) vz,
					(float) (ax / al), (float) (ay / al), (float) (az / al), spin));
			chipPieces.add(p);
		}

		// サーバーでも同じ動きを計算して、地面に着いた場所を求める
		double[][] ends = new double[m][];
		for (int k = 0; k < m; k++) {
			Debris.Chip c = chips.get(k);
			Debris.Sim s = new Debris.Sim(c, Debris.halfHeight(c));
			for (int t = 0; t < Debris.LIFE; t++) s.step(level, level.getMinY());
			ends[k] = new double[] {s.x, s.y, s.z};
		}

		// 粉と音
		for (int k = 0; k < m; k++) {
			Piece p = chipPieces.get(k);
			Debris.Chip c = chips.get(k);
			level.sendParticles(new DustParticleOptions(p.color().rgb(), 1.6f), c.x(), c.y(), c.z(), 6,
					p.sx() * 0.3, p.h() * 0.1, p.sz() * 0.3, 0.05);
		}
		level.playSound(null, cx, cy, cz, SoundEvents.SCAFFOLDING_BREAK, SoundSource.BLOCKS, 1.2f, 0.9f + r.nextFloat() * 0.2f);
		level.playSound(null, cx, cy, cz, SoundEvents.BAMBOO_WOOD_HIT, SoundSource.BLOCKS, 1.0f, 1.3f + r.nextFloat() * 0.3f);
		level.playSound(null, cx, cy, cz, SoundEvents.CHISELED_BOOKSHELF_PICKUP, SoundSource.BLOCKS, 1.0f, 1.6f);

		Debris.Payload payload = new Debris.Payload(chips);
		for (ServerPlayer sp : PlayerLookup.around(level, new Vec3(cx, cy, cz), 192)) {
			if (ServerPlayNetworking.canSend(sp, Debris.Payload.TYPE)) ServerPlayNetworking.send(sp, payload);
		}

		long due = level.getGameTime() + Debris.LIFE;
		for (int k = 0; k < m; k++) d.drops.add(new LegoWorldData.Drop(due, ends[k][0], ends[k][1], ends[k][2], null));

		// アイテムは「着いた場所×種類×色」ごとにまとめる。出す場所は同じ種類×色の塊のうち、その部品に一番近い塊が着いた場所
		// （無ければ一番近い塊）。同じ tick に離れた所で崩れても、それぞれの場所に出る。
		Map<Long, Integer> counts = new LinkedHashMap<>();
		Map<Long, Piece> sample = new LinkedHashMap<>();
		for (Piece p : paidPieces) {
			double px = p.x() + p.sx() / 2.0, py = p.y3() / 3.0 + p.h() / 6.0, pz = p.z() + p.sz() / 2.0;
			int best = -1;
			double bd = Double.MAX_VALUE;
			for (int k = 0; k < m; k++) {
				Piece q = chipPieces.get(k);
				Debris.Chip c = chips.get(k);
				double dd = (c.x() - px) * (c.x() - px) + (c.y() - py) * (c.y() - py) + (c.z() - pz) * (c.z() - pz);
				if (q.type() != p.type() || q.color() != p.color()) dd += 1e9;
				if (dd < bd) { bd = dd; best = k; }
			}
			long key = ((long) (best + 1) << 16) | ((long) LegoItems.typeIndex(p.type()) << 8) | p.color().ordinal();
			counts.merge(key, 1, Integer::sum);
			sample.putIfAbsent(key, p);
		}
		for (Map.Entry<Long, Integer> e : counts.entrySet()) {
			Piece p = sample.get(e.getKey());
			int k = (int) (e.getKey() >>> 16) - 1;
			double[] at = k >= 0 ? ends[k] : new double[] {cx, cy, cz};
			int left = e.getValue();
			ItemStack proto = dropStack(p, 1);
			if (proto.isEmpty()) continue;
			int max = proto.getMaxStackSize();
			while (left > 0) {
				int c = Math.min(max, left);
				left -= c;
				d.drops.add(new LegoWorldData.Drop(due, at[0], at[1] + 0.1, at[2], dropStack(p, c)));
			}
		}
	}

	/** 時間が来たアイテム・煙を出す。all = 時間に関係なく全部（サーバー停止時）。 */
	static void processDrops(ServerLevel level, LegoWorldData d, boolean all) {
		long now = level.getGameTime();
		for (Iterator<LegoWorldData.Drop> it = d.drops.iterator(); it.hasNext(); ) {
			LegoWorldData.Drop dr = it.next();
			if (!all && dr.due() > now) continue;
			it.remove();
			if (dr.stack() == null) {
				if (!all) level.sendParticles(ParticleTypes.POOF, dr.x(), dr.y(), dr.z(), 2, 0.1, 0.1, 0.1, 0.01);
			} else {
				ItemEntity e = new ItemEntity(level, dr.x(), dr.y(), dr.z(), dr.stack(), 0, 0.1, 0);
				e.setDefaultPickUpDelay();
				level.addFreshEntity(e);
			}
		}
	}

	static void flushAllDrops(Iterable<ServerLevel> levels) {
		for (ServerLevel l : levels) {
			LegoWorldData d = CACHE.get(l);
			if (d != null && !d.drops.isEmpty()) processDrops(l, d, true);
		}
	}

	// ---- LegoApi.World ----

	@Override
	public Structure structure(ServerLevel level) {
		return data(level).structure;
	}

	@Override
	public Piece pieceAt(ServerLevel level, int x, int y3, int z) {
		return data(level).structure.occupied(x, y3, z);
	}

	@Override
	public Piece place(ServerLevel level, ServerPlayer by, PieceType type, LegoColor color, int x, int y3, int z, int rot) {
		return placeInternal(level, by, type, color, x, y3, z, rot, false);
	}

	@Override
	public void remove(ServerLevel level, Piece piece) {
		removeInternal(level, piece);
	}

	@Override
	public List<Piece> piecesIn(ServerLevel level, int x0, int y30, int z0, int x1, int y31, int z1) {
		return withoutFunctional(data(level).structure.inBox(Math.min(x0, x1), Math.min(y30, y31), Math.min(z0, z1),
				Math.max(x0, x1), Math.max(y30, y31), Math.max(z0, z1)));
	}

	@Override
	public Piece addFunctional(ServerLevel level, PieceType type, LegoColor color, int x, int y3, int z, int rot, boolean paid) {
		if (type == null || !type.isFunctional() || color == null) return null;
		LegoWorldData d = data(level);
		Piece probe = new Piece(-1, type, color, x, y3, z, rot & 3);
		Piece over = d.structure.overlapping(probe);
		if (over != null) {
			if (over.type() == type && over.x() == x && over.y3() == y3 && over.z() == z) {
				if (paid && d.paid.add(over.id())) d.setDirty();
				return over;
			}
			return null;
		}
		Piece p = new Piece(d.nextId++, type, color, x, y3, z, rot & 3);
		if (!d.structure.add(p)) return null;
		if (paid) d.paid.add(p.id());
		d.pendingTouched.add(p);
		d.setDirty();
		return p;
	}

	@Override
	public void removeFunctional(ServerLevel level, Piece piece) {
		if (piece != null && piece.type().isFunctional()) removeInternal(level, piece);
	}

	@Override
	public void placeBaseplate(ServerLevel level, BlockPos pos) {
		level.setBlock(pos, LegoItems.BASEPLATE.defaultBlockState(), 3);
	}

	@Override
	public boolean isBaseplate(ServerLevel level, BlockPos pos) {
		return isBaseplate(level.getBlockState(pos));
	}

	/** 置いた部品が「払った」ものか（テスト用）。 */
	public boolean isPaid(ServerLevel level, Piece p) {
		return data(level).paid.contains(p.id());
	}

	/** 部品 id から（テスト用）。 */
	public Piece byId(ServerLevel level, long id) {
		return data(level).structure.get(id);
	}
}
