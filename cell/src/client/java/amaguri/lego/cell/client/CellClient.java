package amaguri.lego.cell.client;

import amaguri.lego.cell.CellInit;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ResolvableModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;

/** cell のクライアント側: レゴのマスのモデル（チャンクに焼く）を登録する。 */
public final class CellClient {
	private CellClient() {}

	/** 白一色のテクスチャ（色は頂点色で付ける）。 */
	public static final Identifier WHITE = Identifier.fromNamespaceAndPath("legobuild", "block/lego_white");

	public static void init() {
		ModelLoadingPlugin.register(ctx -> ctx.registerBlockStateResolver(CellInit.LEGO_CELL, rc -> {
			for (BlockState st : rc.block().getStateDefinition().getPossibleStates()) {
				rc.setModel(st, new Unbaked());
			}
		}));
	}

	/** マスのモデルの焼く前の姿。テクスチャを 1 枚引くだけ。 */
	static final class Unbaked implements BlockStateModel.UnbakedRoot {
		private static final Object GROUP = new Object();

		@Override
		public void resolveDependencies(ResolvableModel.Resolver resolver) {}

		@Override
		public BlockStateModel bake(BlockState state, ModelBaker baker) {
			Material.Baked mat = baker.materials().get(new Material(WHITE), () -> "legobuild:lego_cell");
			return new CellModel(mat);
		}

		@Override
		public Object visualEqualityGroup(BlockState state) {
			return GROUP;
		}
	}
}
