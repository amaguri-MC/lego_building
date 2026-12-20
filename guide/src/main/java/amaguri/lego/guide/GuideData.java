package amaguri.lego.guide;

import amaguri.lego.core.Blueprint;
import com.mojang.serialization.Codec;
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
 * 次元ごとの建設地の保存（id に次元名を入れる）。設計図そのもの（JSON）も保存するので、ファイルが消えても続きができる。
 * 進み具合は保存しない（読み込んだときに世界の部品から数え直す）。
 */
public final class GuideData extends SavedData {
	private static final Logger LOG = LoggerFactory.getLogger("legobuild/guide");

	String bpJson = "";
	int facing, minX, y0, minZ, phase;
	/** 実行時の建設地（bpJson から作る）。 */
	Site site;

	public GuideData() {}

	private GuideData(String bpJson, int facing, int minX, int y0, int minZ, int phase) {
		this.bpJson = bpJson;
		this.facing = facing;
		this.minX = minX;
		this.y0 = y0;
		this.minZ = minZ;
		this.phase = phase;
		if (!bpJson.isEmpty()) {
			try {
				Blueprint bp = Blueprint.parse(bpJson);
				site = new Site(bp, SiteGeom.of(bp, facing, minX, y0, minZ), phase);
			} catch (Exception e) {
				LOG.warn("保存された建設地を読めない: {}", e.getMessage());
			}
		}
	}

	static final Codec<GuideData> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.optionalFieldOf("blueprint", "").forGetter(d -> d.bpJson),
			Codec.INT.optionalFieldOf("facing", 0).forGetter(d -> d.facing),
			Codec.INT.optionalFieldOf("min_x", 0).forGetter(d -> d.minX),
			Codec.INT.optionalFieldOf("y0", 0).forGetter(d -> d.y0),
			Codec.INT.optionalFieldOf("min_z", 0).forGetter(d -> d.minZ),
			Codec.INT.optionalFieldOf("phase", 0).forGetter(d -> d.phase)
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
			bpJson = "";
		} else {
			bpJson = s.bp.toJson();
			facing = s.geom.facing();
			minX = s.geom.minX();
			y0 = s.geom.y0();
			minZ = s.geom.minZ();
			phase = s.phase;
		}
		setDirty();
	}

	void setPhase(int p) {
		phase = p;
		if (site != null) site.phase = p;
		setDirty();
	}
}
