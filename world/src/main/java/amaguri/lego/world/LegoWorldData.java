package amaguri.lego.world;

import amaguri.lego.core.LegoColor;
import amaguri.lego.core.Piece;
import amaguri.lego.core.PieceType;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.LongStream;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import amaguri.lego.core.Structure;

/** 次元ごとのレゴの世界（部品の構造・部品 id の採番・アイテムを払った部品の印）。 */
public final class LegoWorldData extends SavedData {
	final Structure structure = new Structure();
	/** サバイバルでアイテムを 1 減らして置いた部品（壊す・崩れるでアイテムに戻るのはこれだけ）。 */
	final Set<Long> paid = new HashSet<>();
	long nextId = 1;

	// ---- 保存しない（実行中だけ） ----
	/** 次の tick の終わりに物理を回す部品（置いた・消した・足場が無くなった）。 */
	final List<Piece> pendingTouched = new ArrayList<>();
	/** 外から（爆発など）lego_cell が消えた場所。 */
	final Set<BlockPos> lostCells = new LinkedHashSet<>();
	/** 崩れた後に出すアイテム。 */
	final List<Drop> drops = new ArrayList<>();

	record Drop(long due, double x, double y, double z, ItemStack stack) {}

	public LegoWorldData() {}

	private LegoWorldData(long nextId, LongStream pieces) {
		this.nextId = Math.max(1, nextId);
		long[] a = pieces.toArray();
		for (int i = 0; i + 3 < a.length; i += 4) {
			long id = a[i];
			long meta = a[i + 1];
			PieceType t = LegoItems.typeByIndex((int) (meta & 0xFF));
			int ci = (int) ((meta >> 8) & 0xFF);
			if (t == null || ci >= LegoColor.values().length) continue;
			int rot = (int) ((meta >> 16) & 1);
			boolean isPaid = ((meta >> 17) & 1) != 0;
			int x = (int) a[i + 2];
			int y3 = (int) (a[i + 3] >> 32);
			int z = (int) a[i + 3];
			Piece p = new Piece(id, t, LegoColor.values()[ci], x, y3, z, rot);
			if (structure.add(p) && isPaid) paid.add(id);
			if (id >= this.nextId) this.nextId = id + 1;
		}
	}

	private LongStream encode() {
		long[] a = new long[structure.size() * 4];
		int i = 0;
		for (Piece p : structure.pieces()) {
			long meta = LegoItems.typeIndex(p.type()) | ((long) p.color().ordinal() << 8) | ((long) p.rot() << 16)
					| (paid.contains(p.id()) ? 1L << 17 : 0);
			a[i++] = p.id();
			a[i++] = meta;
			a[i++] = p.x();
			a[i++] = ((long) p.y3() << 32) | (p.z() & 0xFFFFFFFFL);
		}
		return LongStream.of(a);
	}

	static final Codec<LegoWorldData> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.LONG.fieldOf("next_id").forGetter(d -> d.nextId),
			Codec.LONG_STREAM.fieldOf("pieces").forGetter(LegoWorldData::encode)
	).apply(i, LegoWorldData::new));

	/** 保存の種類（id に次元名を入れる）。 */
	static SavedDataType<LegoWorldData> type(ResourceKey<Level> dim) {
		Identifier d = dim.identifier();
		String path = "world_" + d.getNamespace() + "_" + d.getPath().replace('/', '_');
		return new SavedDataType<>(LegoItems.id(path), LegoWorldData::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
	}
}
