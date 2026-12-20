package amaguri.lego.test;

import amaguri.lego.api.CellRenderData;
import amaguri.lego.api.LegoApi;
import java.util.Arrays;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;

/** レゴのマス（legobuild:lego_cell）と LegoApi.CELLS の gametest。 */
public class CellGameTest {
	private static Block cellBlock() {
		return BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("legobuild", "lego_cell"));
	}

	private static boolean same(CellRenderData a, CellRenderData b) {
		return Arrays.equals(a.ids(), b.ids()) && Arrays.equals(a.colors(), b.colors()) && Arrays.equals(a.meta(), b.meta());
	}

	@GameTest
	public void writeReadShape(GameTestHelper h) {
		ServerLevel lvl = h.getLevel();
		BlockPos p = h.absolutePos(new BlockPos(1, 2, 1));
		CellRenderData d = new CellRenderData(new long[] {5, 0, 7}, new byte[] {3, -1, 8},
			new int[] {CellRenderData.meta(22, 3, 1, 0, 1), 0, CellRenderData.meta(26, 1, 0, 3, 2)});
		if (!LegoApi.CELLS.write(lvl, p, d)) h.fail("write が false");
		BlockState st = lvl.getBlockState(p);
		if (!st.is(cellBlock())) h.fail("lego_cell になっていない: " + st);
		CellRenderData r = LegoApi.CELLS.read(lvl, p);
		if (!same(d, r)) h.fail("読み戻しが違う: " + Arrays.toString(r.ids()) + " " + Arrays.toString(r.colors()) + " " + Arrays.toString(r.meta()));

		// 形: 下段と上段の 2 つの箱
		List<AABB> boxes = st.getShape(lvl, p).toAabbs();
		List<AABB> coll = st.getCollisionShape(lvl, p).toAabbs();
		if (boxes.size() != 2 || coll.size() != 2) h.fail("形の箱の数が違う: " + boxes + " / " + coll);
		double eps = 1e-6;
		boolean low = false, high = false;
		for (AABB b : boxes) {
			if (Math.abs(b.minY) < eps && Math.abs(b.maxY - 1 / 3.0) < eps && Math.abs(b.maxX - 1) < eps) low = true;
			if (Math.abs(b.minY - 2 / 3.0) < eps && Math.abs(b.maxY - 1) < eps && Math.abs(b.maxZ - 1) < eps) high = true;
		}
		if (!low || !high) h.fail("形が段と合わない: " + boxes);

		// ピストンで動かない
		if (st.getPistonPushReaction() != PushReaction.BLOCK) h.fail("ピストンで動く: " + st.getPistonPushReaction());

		// 1 段だけ（1/3 の厚み）
		CellRenderData one = new CellRenderData(new long[] {0, 9, 0}, new byte[] {-1, 2, -1}, new int[] {0, CellRenderData.meta(27, 2, 0, 4, 5), 0});
		LegoApi.CELLS.write(lvl, p, one);
		List<AABB> mid = lvl.getBlockState(p).getShape(lvl, p).toAabbs();
		if (mid.size() != 1 || Math.abs(mid.get(0).minY - 1 / 3.0) > eps || Math.abs(mid.get(0).maxY - 2 / 3.0) > eps) {
			h.fail("中段の形が違う: " + mid);
		}

		// NBT の往復（保存 → 読み込み）
		BlockEntity be = lvl.getBlockEntity(p);
		CompoundTag tag = be.saveWithFullMetadata(lvl.registryAccess());
		BlockEntity copy = BlockEntity.loadStatic(p, lvl.getBlockState(p), tag, lvl.registryAccess());
		if (copy == null || !(copy instanceof net.fabricmc.fabric.api.blockgetter.v2.RenderDataBlockEntity rd)
				|| !(rd.getRenderData() instanceof CellRenderData cd) || !same(cd, one)) {
			h.fail("NBT の往復で中身が変わった: " + tag);
		}

		// 全部空 → 空気に戻る
		if (!LegoApi.CELLS.write(lvl, p, CellRenderData.EMPTY)) h.fail("空の write が false");
		if (!lvl.getBlockState(p).isAir()) h.fail("全部空で空気に戻らない: " + lvl.getBlockState(p));
		if (!same(LegoApi.CELLS.read(lvl, p), CellRenderData.EMPTY)) h.fail("空気の read が EMPTY でない");

		// 固いブロックの場所には書けない
		BlockPos q = h.absolutePos(new BlockPos(2, 2, 1));
		lvl.setBlock(q, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
		if (LegoApi.CELLS.write(lvl, q, d)) h.fail("石の場所に書けてしまった");
		if (!lvl.getBlockState(q).is(Blocks.STONE)) h.fail("石が消えた");

		// 置き換え可（草）なら書ける
		BlockPos g = h.absolutePos(new BlockPos(3, 2, 1));
		lvl.setBlock(g, Blocks.SHORT_GRASS.defaultBlockState(), Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_CLIENTS);
		if (!LegoApi.CELLS.write(lvl, g, d)) h.fail("草の場所に書けない");
		h.succeed();
	}
}
