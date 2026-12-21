package amaguri.lego.guide;

import amaguri.lego.core.Blueprint;
import amaguri.lego.core.LegoColor;
import amaguri.lego.core.Piece;
import amaguri.lego.core.PieceType;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.stream.IntStream;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 次元ごとの建設地の保存（id に次元名を入れる）。
 * 設計図は id・名前・大きさと部品の int 配列（種類と色は名前の表で引く）で保存する。NBT の文字列は 65535 バイトまでなので JSON 1 本にはしない。
 * 保存した部品の配列が正（後から同じ id の設計図ファイルが変わっても、建て始めた建設地は保存した中身のまま続く）。
 * 進み具合は保存しない（読み込んだときに世界の部品から数え直す）。
 */
public final class GuideData extends SavedData {
	private static final Logger LOG = LoggerFactory.getLogger("legobuild/guide");

	String bpId = "", bpName = "";
	int sizeX, sizeY3, sizeZ;
	List<String> typeTable = List.of(), colorTable = List.of();
	/** 設計図の部品（設計図の座標）。1 個 6 つ: 種類の表の番号, 色の表の番号, x, y3, z, rot。 */
	int[] pieces = new int[0];
	int facing, minX, y0, minZ, phase;
	boolean arrow = true;
	/** 実行時の建設地。 */
	Site site;

	public GuideData() {}

	private GuideData(String legacyJson, String bpId, String bpName, List<Integer> size, List<String> typeTable, List<String> colorTable,
			int[] pieces, int facing, int minX, int y0, int minZ, int phase, boolean arrow) {
		this.arrow = arrow;
		this.facing = facing;
		this.minX = minX;
		this.y0 = y0;
		this.minZ = minZ;
		this.phase = phase;
		try {
			Blueprint bp = null;
			if (!bpId.isEmpty()) {
				bp = decode(bpId, bpName, size, typeTable, colorTable, pieces);
			} else if (!legacyJson.isEmpty()) {
				bp = Blueprint.parse(legacyJson); // 古い保存形式
			}
			if (bp != null) {
				fill(bp);
				site = new Site(bp, SiteGeom.of(bp, facing, minX, y0, minZ), phase);
				site.arrow = arrow;
				Blueprint now = Blueprints.get(bp.id());
				if (now != null && !now.toJson().equals(bp.toJson())) {
					LOG.info("設計図 {} はファイルが変わっているが、建設地は保存した中身で続ける", bp.id());
				}
			}
		} catch (Exception e) {
			LOG.warn("保存された建設地を読めない: {}", e.toString());
		}
	}

	private static Blueprint decode(String id, String name, List<Integer> size, List<String> types, List<String> colors, int[] a) {
		List<Piece> ps = new ArrayList<>(a.length / 6);
		for (int k = 0, i = 0; k + 5 < a.length; k += 6, i++) {
			PieceType t = PieceType.byId(types.get(a[k]));
			LegoColor c = LegoColor.byId(colors.get(a[k + 1]));
			if (t == null || c == null) throw new IllegalArgumentException("未知の部品・色: " + types.get(a[k]) + " / " + colors.get(a[k + 1]));
			ps.add(new Piece(i, t, c, a[k + 2], a[k + 3], a[k + 4], a[k + 5]));
		}
		return new Blueprint(id, name, size.get(0), size.get(1), size.get(2), ps);
	}

	/** 設計図を保存用の形にする。 */
	private void fill(Blueprint bp) {
		bpId = bp.id();
		bpName = bp.name();
		sizeX = bp.sizeX();
		sizeY3 = bp.sizeY3();
		sizeZ = bp.sizeZ();
		List<String> tt = new ArrayList<>(), ct = new ArrayList<>();
		Map<String, Integer> ti = new HashMap<>(), ci = new HashMap<>();
		int[] a = new int[bp.pieces().size() * 6];
		int k = 0;
		for (Piece p : bp.pieces()) {
			a[k++] = ti.computeIfAbsent(p.type().id(), x -> { tt.add(x); return tt.size() - 1; });
			a[k++] = ci.computeIfAbsent(p.color().id(), x -> { ct.add(x); return ct.size() - 1; });
			a[k++] = p.x();
			a[k++] = p.y3();
			a[k++] = p.z();
			a[k++] = p.rot();
		}
		typeTable = tt;
		colorTable = ct;
		pieces = a;
	}

	private static final Codec<int[]> INTS = Codec.INT_STREAM.xmap(IntStream::toArray, Arrays::stream);

	static final Codec<GuideData> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.optionalFieldOf("blueprint", "").forGetter(d -> ""),
			Codec.STRING.optionalFieldOf("bp_id", "").forGetter(d -> d.site == null ? "" : d.bpId),
			Codec.STRING.optionalFieldOf("bp_name", "").forGetter(d -> d.bpName),
			Codec.INT.listOf().optionalFieldOf("size", List.of(0, 0, 0)).forGetter(d -> List.of(d.sizeX, d.sizeY3, d.sizeZ)),
			Codec.STRING.listOf().optionalFieldOf("types", List.of()).forGetter(d -> d.typeTable),
			Codec.STRING.listOf().optionalFieldOf("colors", List.of()).forGetter(d -> d.colorTable),
			INTS.optionalFieldOf("pieces", new int[0]).forGetter(d -> d.pieces),
			Codec.INT.optionalFieldOf("facing", 0).forGetter(d -> d.facing),
			Codec.INT.optionalFieldOf("min_x", 0).forGetter(d -> d.minX),
			Codec.INT.optionalFieldOf("y0", 0).forGetter(d -> d.y0),
			Codec.INT.optionalFieldOf("min_z", 0).forGetter(d -> d.minZ),
			Codec.INT.optionalFieldOf("phase", 0).forGetter(d -> d.phase),
			Codec.BOOL.optionalFieldOf("arrow", true).forGetter(d -> d.site == null ? d.arrow : d.site.arrow)
	).apply(i, GuideData::new));

	/** 同じ次元には同じ SavedDataType を使う（作り直すと別物扱いになる）。 */
	private static final Map<String, SavedDataType<GuideData>> TYPES = new ConcurrentHashMap<>();

	static SavedDataType<GuideData> type(ServerLevel level) {
		Identifier dim = level.dimension().identifier();
		String path = "guide_" + (dim.getNamespace() + "_" + dim.getPath()).replaceAll("[^a-z0-9_.-]", "_");
		return TYPES.computeIfAbsent(path, k -> new SavedDataType<>(Identifier.fromNamespaceAndPath("legobuild", k), GuideData::new,
				CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE));
	}

	static GuideData get(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(type(level));
	}

	void set(Site s) {
		site = s;
		if (s == null) {
			bpId = "";
			bpName = "";
			pieces = new int[0];
			typeTable = List.of();
			colorTable = List.of();
		} else {
			fill(s.bp);
			facing = s.geom.facing();
			minX = s.geom.minX();
			y0 = s.geom.y0();
			minZ = s.geom.minZ();
			phase = s.phase;
			arrow = s.arrow;
		}
		setDirty();
	}

	/**
	 * テスト用: 建設地を保存の形（NBT を圧縮したバイト列）にして読み直す。保存と同じ codec・NbtIo を通る。
	 * 返り値は読み直した建設地（読めなければ null）。bytes[0] に書いたバイト数を入れる。
	 */
	public static Site saveAndLoad(Site s, int[] bytes) throws java.io.IOException {
		return saveAndLoad(s, bytes, null);
	}

	/** テスト用: edit で保存した中身（"data" の CompoundTag）を書き換えてから読む（古い保存データの再現）。 */
	public static Site saveAndLoad(Site s, int[] bytes, java.util.function.Consumer<net.minecraft.nbt.CompoundTag> edit) throws java.io.IOException {
		GuideData d = new GuideData();
		d.set(s);
		net.minecraft.nbt.CompoundTag root = new net.minecraft.nbt.CompoundTag();
		root.put("data", CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, d).getOrThrow());
		if (edit != null && root.get("data") instanceof net.minecraft.nbt.CompoundTag dt) edit.accept(dt);
		java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
		net.minecraft.nbt.NbtIo.writeCompressed(root, out);
		if (bytes != null && bytes.length > 0) bytes[0] = out.size();
		net.minecraft.nbt.CompoundTag back = net.minecraft.nbt.NbtIo.readCompressed(
				new java.io.ByteArrayInputStream(out.toByteArray()), net.minecraft.nbt.NbtAccounter.unlimitedHeap());
		GuideData r = CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, back.get("data")).getOrThrow();
		return r.site;
	}

	void setPhase(int p) {
		phase = p;
		if (site != null) site.phase = p;
		setDirty();
	}
}
