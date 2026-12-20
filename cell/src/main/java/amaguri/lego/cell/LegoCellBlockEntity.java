package amaguri.lego.cell;

import amaguri.lego.api.CellRenderData;
import net.fabricmc.fabric.api.blockgetter.v2.RenderDataBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** マスの中身（3 段の部品 id と色）。保存し、クライアントへ同期し、描画データとして渡す。 */
public class LegoCellBlockEntity extends BlockEntity implements RenderDataBlockEntity {
	private CellRenderData data = CellRenderData.EMPTY;

	public LegoCellBlockEntity(BlockPos pos, BlockState state) {
		super(CellInit.LEGO_CELL_BE, pos, state);
	}

	public CellRenderData data() {
		return data;
	}

	/** サーバー側で中身を変える。変わったら保存印を付け、クライアントへ送る。 */
	public void setData(CellRenderData d) {
		if (CellInit.same(data, d)) return;
		data = d;
		setChanged();
		if (level != null && !level.isClientSide()) {
			BlockState st = getBlockState();
			level.sendBlockUpdated(worldPosition, st, st, Block.UPDATE_CLIENTS);
		}
	}

	@Override
	protected void saveAdditional(ValueOutput out) {
		super.saveAdditional(out);
		int[] colors = new int[3];
		for (int i = 0; i < 3; i++) {
			out.putLong("id" + i, data.ids()[i]);
			colors[i] = data.colors()[i];
		}
		out.putIntArray("colors", colors);
		out.putIntArray("meta", data.meta().clone());
	}

	@Override
	protected void loadAdditional(ValueInput in) {
		super.loadAdditional(in);
		long[] ids = new long[3];
		byte[] colors = {-1, -1, -1};
		int[] c = in.getIntArray("colors").orElse(new int[0]);
		int[] mt = in.getIntArray("meta").orElse(new int[0]);
		int[] meta = new int[3];
		for (int i = 0; i < 3; i++) {
			ids[i] = in.getLongOr("id" + i, 0L);
			if (i < c.length) colors[i] = (byte) c[i];
			if (i < mt.length) meta[i] = mt[i];
		}
		CellRenderData next = CellInit.normalize(new CellRenderData(ids, colors, meta));
		boolean changed = !CellInit.same(data, next);
		data = next;
		// クライアントで中身が変わったらチャンクを焼き直す（隣のマスの継ぎ目・面の省略も変わるので周りごと）
		if (changed && level != null && level.isClientSide()) {
			BlockState st = getBlockState();
			level.sendBlockUpdated(worldPosition, st, st, Block.UPDATE_CLIENTS);
		}
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		return saveCustomOnly(registries);
	}

	@Override
	public Object getRenderData() {
		return data;
	}
}
