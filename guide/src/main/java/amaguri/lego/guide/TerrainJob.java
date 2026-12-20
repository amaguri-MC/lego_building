package amaguri.lego.guide;

import amaguri.lego.api.LegoApi;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 建設地の整地（自然な見た目）。数 tick に分けて実行する（1 tick の書き換え数と時間に上限）。
 * 床（足あと＋外周 2）: 高さ y0 に平らに削る/埋める。帯（その外 6）: 床の端から元の地形へ smoothstep でつなぎ、
 * 決定的なノイズで ±1 の手ならしを入れる。素材はその柱の元の地表（上・下 3 段・その下）を写す。
 * 範囲にかかる木と草花は消す（根元が範囲内の木は丸ごと）。床の小さな水・溶岩は埋める。範囲外は触らない。
 * 終わったら足あとに基礎板（LegoApi.WORLD.placeBaseplate）を y0 に敷く。
 */
public final class TerrainJob {
	private static final Logger LOG = LoggerFactory.getLogger("legobuild/guide");
	/** 1 tick の書き換え数の上限。 */
	public static int MAX_WRITES_PER_TICK = 2500;
	/** 1 tick の時間の上限（ミリ秒）。 */
	public static double MAX_MS_PER_TICK = 6.0;
	private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
	private static final int SCAN_DEPTH = 96;
	private static final int TREE_LOG_LIMIT = 600;
	private static final int TREE_LEAF_LIMIT = 6000;
	private static final int LEAF_DEPTH = 6;

	private enum Stage { SURVEY, PLAN, TREES, COLUMNS, BASEPLATE, DONE }

	private final ServerLevel level;
	private SiteGeom geom;
	/** y0 を決めずに始めたか（床の中央値で決める）。 */
	private final boolean autoY0;
	private final int rx0, rz0, rw, rd;
	private final boolean[] inRegion;
	private final int[] h0, top0, fluidTop, target;
	private final boolean[] fluid, snowLayer;
	private final BlockState[] topS, subS, deepS;
	private final List<Long> roots = new ArrayList<>();
	private List<BlockPos> treeBlocks = List.of();
	private int[] order;

	private Stage stage = Stage.SURVEY;
	private int cursor;
	private int regionCount;
	private final BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
	// 計測
	private int ticks;
	private long writes;
	private double maxMs, sumMs;

	/** y0 が null なら床の地表の中央値で決める。 */
	public TerrainJob(ServerLevel level, SiteGeom geom, boolean autoY0) {
		this.level = level;
		this.geom = geom;
		this.autoY0 = autoY0;
		int b = SiteGeom.BAND;
		rx0 = geom.floorMinX() - b;
		rz0 = geom.floorMinZ() - b;
		rw = geom.floorMaxX() + b - rx0 + 1;
		rd = geom.floorMaxZ() + b - rz0 + 1;
		int n = rw * rd;
		inRegion = new boolean[n];
		h0 = new int[n];
		top0 = new int[n];
		fluidTop = new int[n];
		target = new int[n];
		fluid = new boolean[n];
		snowLayer = new boolean[n];
		topS = new BlockState[n];
		subS = new BlockState[n];
		deepS = new BlockState[n];
		List<Integer> ord = new ArrayList<>();
		for (int i = 0; i < rw; i++) {
			for (int k = 0; k < rd; k++) {
				int x = rx0 + i, z = rz0 + k;
				if (geom.inRegion(x, z)) {
					inRegion[i * rd + k] = true;
					ord.add(i * rd + k);
				}
			}
		}
		order = ord.stream().mapToInt(Integer::intValue).toArray();
		regionCount = order.length;
	}

	public SiteGeom geom() { return geom; }
	public boolean done() { return stage == Stage.DONE; }

	/** 進み（0〜100）。 */
	public int percent() {
		return switch (stage) {
			case SURVEY -> 10 * cursor / Math.max(1, regionCount);
			case PLAN -> 10;
			case TREES -> 10 + 10 * cursor / Math.max(1, treeBlocks.size());
			case COLUMNS -> 20 + 70 * cursor / Math.max(1, regionCount);
			case BASEPLATE -> 90 + 10 * cursor / Math.max(1, geom.fx() * geom.fz());
			case DONE -> 100;
		};
	}

	/** 1 tick 分進める。終わったら true。 */
	public boolean tick() {
		long t0 = System.nanoTime();
		long wStart = writes;
		while (stage != Stage.DONE) {
			double ms = (System.nanoTime() - t0) / 1e6;
			if (ms >= MAX_MS_PER_TICK || writes - wStart >= MAX_WRITES_PER_TICK) break;
			step();
		}
		double ms = (System.nanoTime() - t0) / 1e6;
		ticks++;
		sumMs += ms;
		maxMs = Math.max(maxMs, ms);
		if (stage == Stage.DONE) {
			LOG.info(String.format("整地が終わった: 範囲 %d 列、書き換え %d、%d tick、最大 %.2f ms/tick、合計 %.1f ms、床の高さ y=%d",
					regionCount, writes, ticks, maxMs, sumMs, geom.y0()));
			return true;
		}
		return false;
	}

	/** 全部を一度に（テスト用）。 */
	public void runAll() {
		while (!tick()) { }
	}

	public double maxMsPerTick() { return maxMs; }
	public long writes() { return writes; }
	public int ticks() { return ticks; }

	private int idx(int x, int z) { return (x - rx0) * rd + (z - rz0); }

	/** 少しだけ進める（列 1 本など）。 */
	private void step() {
		switch (stage) {
			case SURVEY -> {
				if (cursor >= regionCount) { stage = Stage.PLAN; cursor = 0; return; }
				int end = Math.min(regionCount, cursor + 16);
				for (; cursor < end; cursor++) survey(order[cursor]);
			}
			case PLAN -> {
				plan();
				stage = Stage.TREES;
				cursor = 0;
			}
			case TREES -> {
				if (cursor >= treeBlocks.size()) { stage = Stage.COLUMNS; cursor = 0; return; }
				int end = Math.min(treeBlocks.size(), cursor + 64);
				for (; cursor < end; cursor++) set(treeBlocks.get(cursor), Blocks.AIR.defaultBlockState());
			}
			case COLUMNS -> {
				if (cursor >= regionCount) { stage = Stage.BASEPLATE; cursor = 0; return; }
				column(order[cursor++]);
			}
			case BASEPLATE -> {
				int n = geom.fx() * geom.fz();
				if (cursor >= n) { stage = Stage.DONE; return; }
				int end = Math.min(n, cursor + 32);
				for (; cursor < end; cursor++) {
					int x = geom.minX() + cursor / geom.fz(), z = geom.minZ() + cursor % geom.fz();
					BlockPos p = new BlockPos(x, geom.y0(), z);
					if (LegoApi.WORLD != null) {
						if (!LegoApi.WORLD.isBaseplate(level, p)) {
							LegoApi.WORLD.placeBaseplate(level, p);
							writes++;
						}
					}
				}
				if (LegoApi.WORLD == null && cursor >= n) LOG.warn("LegoApi.WORLD が無いので基礎板を敷けない");
			}
			case DONE -> { }
		}
	}

	// ---- 調べる ----

	/** 地面（立てる・削る対象）か。木・葉・草花・雪の層・液体は地面ではない。 */
	static boolean isGround(BlockState s) {
		if (s.isAir() || !s.getFluidState().isEmpty()) return false;
		if (s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES)) return false;
		Block b = s.getBlock();
		if (b == Blocks.SNOW || b == Blocks.ICE || b == Blocks.CACTUS || b == Blocks.BAMBOO || b == Blocks.PUMPKIN
				|| b == Blocks.MELON || b == Blocks.BEE_NEST || b == Blocks.BROWN_MUSHROOM_BLOCK
				|| b == Blocks.RED_MUSHROOM_BLOCK || b == Blocks.MUSHROOM_STEM || b == Blocks.MANGROVE_ROOTS
				|| b == Blocks.MOSS_CARPET || b == Blocks.PALE_MOSS_CARPET || b == Blocks.POWDER_SNOW) return false;
		if (!s.blocksMotion() || s.canBeReplaced()) return false;
		return true;
	}

	private static boolean isFluidLike(BlockState s) {
		return !s.getFluidState().isEmpty() || s.getBlock() == Blocks.ICE;
	}

	private void survey(int i) {
		int x = rx0 + i / rd, z = rz0 + i % rd;
		level.getChunk(x >> 4, z >> 4);
		int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
		int minY = Math.max(level.getMinY(), top - SCAN_DEPTH);
		int ground = minY;
		int fTop = Integer.MIN_VALUE;
		BlockState prev = null;
		for (int y = top; y >= minY; y--) {
			BlockState s = level.getBlockState(mp.set(x, y, z));
			if (isGround(s)) {
				ground = y;
				if (prev != null && prev.is(BlockTags.LOGS)) roots.add(BlockPos.asLong(x, y + 1, z));
				break;
			}
			if (isFluidLike(s) && fTop == Integer.MIN_VALUE) fTop = y;
			prev = s;
		}
		top0[i] = top;
		h0[i] = ground;
		fluid[i] = fTop != Integer.MIN_VALUE;
		fluidTop[i] = fluid[i] ? fTop : ground;
		snowLayer[i] = level.getBlockState(mp.set(x, ground + 1, z)).getBlock() == Blocks.SNOW;
		BlockState t = level.getBlockState(mp.set(x, ground, z));
		BlockState s1 = level.getBlockState(mp.set(x, ground - 1, z));
		BlockState s4 = level.getBlockState(mp.set(x, ground - 4, z));
		topS[i] = t;
		subS[i] = isGround(s1) ? s1 : null;
		deepS[i] = isGround(s4) ? s4 : null;
	}

	// ---- 計画 ----

	private void plan() {
		long t0 = System.nanoTime();
		// 床の高さ: 床の地表（水面）の中央値
		if (autoY0) {
			int[] hs = new int[regionCount];
			int n = 0;
			for (int i : order) {
				int x = rx0 + i / rd, z = rz0 + i % rd;
				if (geom.inFloor(x, z)) hs[n++] = fluid[i] ? fluidTop[i] : h0[i];
			}
			geom = geom.withY0(median(hs, n));
		}
		int y0 = geom.y0();
		// 素材の最頻値（水の柱などの代わりに使う）
		BlockState modeTop = mode(topS, true), modeSub = mode(subS, true), modeDeep = mode(deepS, true);
		if (modeTop == null) modeTop = Blocks.GRASS_BLOCK.defaultBlockState();
		if (modeSub == null) modeSub = Blocks.DIRT.defaultBlockState();
		if (modeDeep == null) modeDeep = Blocks.STONE.defaultBlockState();
		for (int i : order) {
			int x = rx0 + i / rd, z = rz0 + i % rd;
			BlockState t = topS[i], s = subS[i], d = deepS[i];
			if (fluid[i] || !isGround(t)) {
				t = modeTop;
				s = modeSub;
				d = modeDeep;
			}
			if (s == null) s = subFor(t, modeSub);
			if (d == null) d = modeDeep;
			topS[i] = clean(t);
			subS[i] = subFor(s, modeSub);
			deepS[i] = clean(d);
			double dist = geom.distFromFloor(x, z);
			if (dist <= 0) {
				target[i] = y0;
			} else {
				double u = Math.min(1.0, dist / (SiteGeom.BAND + 1.0));
				double sm = u * u * (3 - 2 * u);
				double base = y0 + (h0[i] - y0) * sm;
				double jitter = noise(x, z) * 0.9 * 4 * sm * (1 - sm);
				target[i] = (int) Math.floor(base + 0.5 + jitter);
			}
		}
		// 木: 根元が範囲内なら丸ごと
		treeBlocks = collectTrees();
		LOG.info(String.format("整地の計画: 床の高さ y=%d、範囲 %d 列、木の根元 %d、木のブロック %d（%.1f ms）",
				y0, regionCount, roots.size(), treeBlocks.size(), (System.nanoTime() - t0) / 1e6));
	}

	/** 床の地表（水面）の中央値。候補の表示と整地で同じ値を使う。 */
	public static int estimateY0(ServerLevel level, SiteGeom g) {
		BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
		int n = (g.floorMaxX() - g.floorMinX() + 1) * (g.floorMaxZ() - g.floorMinZ() + 1);
		int[] hs = new int[n];
		int k = 0;
		for (int x = g.floorMinX(); x <= g.floorMaxX(); x++) {
			for (int z = g.floorMinZ(); z <= g.floorMaxZ(); z++) {
				level.getChunk(x >> 4, z >> 4);
				int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
				int minY = Math.max(level.getMinY(), top - SCAN_DEPTH);
				int v = minY;
				int fTop = Integer.MIN_VALUE;
				for (int y = top; y >= minY; y--) {
					BlockState s = level.getBlockState(mp.set(x, y, z));
					if (isGround(s)) { v = y; break; }
					if (isFluidLike(s) && fTop == Integer.MIN_VALUE) fTop = y;
				}
				hs[k++] = fTop != Integer.MIN_VALUE ? fTop : v;
			}
		}
		return median(hs, k);
	}

	private static int median(int[] a, int n) {
		if (n == 0) return 64;
		int[] c = Arrays.copyOf(a, n);
		Arrays.sort(c);
		return c[(n - 1) / 2];
	}

	private BlockState mode(BlockState[] arr, boolean dryOnly) {
		Map<BlockState, Integer> m = new HashMap<>();
		for (int i : order) {
			if (dryOnly && fluid[i]) continue;
			BlockState s = arr[i];
			if (s == null || !isGround(s)) continue;
			m.merge(clean(s), 1, Integer::sum);
		}
		BlockState best = null;
		int bn = 0;
		for (Map.Entry<BlockState, Integer> e : m.entrySet()) {
			if (e.getValue() > bn) { bn = e.getValue(); best = e.getKey(); }
		}
		return best;
	}

	/** 雪のせい（snowy）を外す。 */
	private static BlockState clean(BlockState s) {
		if (s.hasProperty(BlockStateProperties.SNOWY)) s = s.setValue(BlockStateProperties.SNOWY, false);
		return s;
	}

	/** 上に置けない地表（草など）は下の段では土にする。 */
	private static BlockState subFor(BlockState s, BlockState fallback) {
		if (s == null) return fallback;
		Block b = s.getBlock();
		if (b == Blocks.GRASS_BLOCK || b == Blocks.MYCELIUM || b == Blocks.PODZOL || b == Blocks.DIRT_PATH
				|| b == Blocks.FARMLAND) return Blocks.DIRT.defaultBlockState();
		return clean(s);
	}

	/** 決定的なノイズ（-1〜1）。3 マス格子の値ノイズを双線形でつなぐ。 */
	static double noise(int x, int z) {
		double gx = x / 3.0, gz = z / 3.0;
		int ix = (int) Math.floor(gx), iz = (int) Math.floor(gz);
		double fx = gx - ix, fz = gz - iz;
		double a = hash(ix, iz), b = hash(ix + 1, iz), c = hash(ix, iz + 1), d = hash(ix + 1, iz + 1);
		double sx = fx * fx * (3 - 2 * fx), sz = fz * fz * (3 - 2 * fz);
		return (a * (1 - sx) + b * sx) * (1 - sz) + (c * (1 - sx) + d * sx) * sz;
	}

	private static double hash(int x, int z) {
		long h = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL;
		h ^= h >>> 31;
		h *= 0xBF58476D1CE4E5B9L;
		h ^= h >>> 29;
		return ((h >>> 11) & ((1L << 53) - 1)) / (double) (1L << 53) * 2 - 1;
	}

	private List<BlockPos> collectTrees() {
		Set<Long> seen = new HashSet<>();
		List<BlockPos> out = new ArrayList<>();
		for (long r : roots) {
			if (seen.contains(r)) continue;
			// 幹と枝（ログ、26 近傍）
			List<Long> logs = new ArrayList<>();
			ArrayDeque<Long> q = new ArrayDeque<>();
			q.add(r);
			seen.add(r);
			while (!q.isEmpty() && logs.size() < TREE_LOG_LIMIT) {
				long p = q.poll();
				logs.add(p);
				int px = BlockPos.getX(p), py = BlockPos.getY(p), pz = BlockPos.getZ(p);
				for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
					if (dx == 0 && dy == 0 && dz == 0) continue;
					long n = BlockPos.asLong(px + dx, py + dy, pz + dz);
					if (seen.contains(n)) continue;
					BlockState s = level.getBlockState(mp.set(px + dx, py + dy, pz + dz));
					if (s.is(BlockTags.LOGS) && py + dy >= BlockPos.getY(r)) {
						seen.add(n);
						q.add(n);
					}
				}
			}
			// 葉（自然に生えたものだけ、幹から LEAF_DEPTH まで）とつる・巣
			ArrayDeque<long[]> lq = new ArrayDeque<>();
			for (long p : logs) lq.add(new long[] {p, 0});
			int leaves = 0;
			while (!lq.isEmpty() && leaves < TREE_LEAF_LIMIT) {
				long[] e = lq.poll();
				int px = BlockPos.getX(e[0]), py = BlockPos.getY(e[0]), pz = BlockPos.getZ(e[0]);
				for (int k = 0; k < 6; k++) {
					int nx = px + (k == 0 ? 1 : k == 1 ? -1 : 0), ny = py + (k == 2 ? 1 : k == 3 ? -1 : 0), nz = pz + (k == 4 ? 1 : k == 5 ? -1 : 0);
					long n = BlockPos.asLong(nx, ny, nz);
					if (seen.contains(n)) continue;
					BlockState s = level.getBlockState(mp.set(nx, ny, nz));
					boolean leaf = s.is(BlockTags.LEAVES) && !(s.hasProperty(BlockStateProperties.PERSISTENT) && s.getValue(BlockStateProperties.PERSISTENT));
					boolean attached = s.getBlock() == Blocks.VINE || s.getBlock() == Blocks.COCOA || s.getBlock() == Blocks.BEE_NEST
							|| s.getBlock() == Blocks.PALE_HANGING_MOSS;
					if (leaf && e[1] < LEAF_DEPTH) {
						seen.add(n);
						leaves++;
						out.add(new BlockPos(nx, ny, nz));
						lq.add(new long[] {n, e[1] + 1});
					} else if (attached) {
						seen.add(n);
						out.add(new BlockPos(nx, ny, nz));
						if (s.getBlock() == Blocks.VINE || s.getBlock() == Blocks.PALE_HANGING_MOSS) lq.add(new long[] {n, LEAF_DEPTH});
					}
				}
			}
			for (long p : logs) out.add(BlockPos.of(p));
		}
		// 上から消す（下から消すと上が浮いて見える時間ができるため）
		out.sort((a, b) -> Integer.compare(b.getY(), a.getY()));
		return out;
	}

	// ---- 書き換え ----

	private void set(BlockPos p, BlockState s) {
		if (level.getBlockState(p) == s) return;
		level.setBlock(p, s, FLAGS);
		writes++;
	}

	private void set(int x, int y, int z, BlockState s) {
		mp.set(x, y, z);
		if (level.getBlockState(mp) == s) return;
		level.setBlock(mp, s, FLAGS);
		writes++;
	}

	private void column(int i) {
		int x = rx0 + i / rd, z = rz0 + i % rd;
		boolean floor = geom.inFloor(x, z);
		if (!floor && fluid[i]) return; // 帯の池・川はそのまま
		int t = target[i];
		BlockState air = Blocks.AIR.defaultBlockState();
		int clearTop = Math.max(top0[i], t) + 2;
		for (int y = clearTop; y > t; y--) {
			BlockState s = level.getBlockState(mp.set(x, y, z));
			if (!s.isAir()) set(x, y, z, air);
		}
		int lower = h0[i] < t ? Math.min(h0[i], t - 3) : t - 3;
		for (int y = t; y >= lower; y--) {
			int depth = t - y;
			BlockState s = depth == 0 ? topS[i] : depth <= 3 ? subS[i] : deepS[i];
			set(x, y, z, s);
		}
		if (floor) {
			// 床の下の水・溶岩を埋める
			for (int y = lower - 1; y >= lower - 6; y--) {
				BlockState s = level.getBlockState(mp.set(x, y, z));
				if (!s.getFluidState().isEmpty() || s.isAir() && y >= lower - 2) set(x, y, z, deepS[i]);
			}
		}
		if (snowLayer[i] && !geom.inFootprint(x, z)) {
			BlockState top = topS[i];
			if (top.hasProperty(BlockStateProperties.SNOWY)) set(x, t, z, top.setValue(BlockStateProperties.SNOWY, true));
			set(x, t + 1, z, Blocks.SNOW.defaultBlockState());
		}
	}

	/** テスト用: 計画した高さ（範囲外は Integer.MIN_VALUE）。 */
	public int plannedHeight(int x, int z) {
		if (x < rx0 || z < rz0 || x >= rx0 + rw || z >= rz0 + rd) return Integer.MIN_VALUE;
		int i = idx(x, z);
		return inRegion[i] ? target[i] : Integer.MIN_VALUE;
	}

	/** テスト用: 調べた元の地表の高さ。 */
	public int originalHeight(int x, int z) {
		if (x < rx0 || z < rz0 || x >= rx0 + rw || z >= rz0 + rd) return Integer.MIN_VALUE;
		int i = idx(x, z);
		return inRegion[i] ? h0[i] : Integer.MIN_VALUE;
	}
}
