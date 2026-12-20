package amaguri.lego.fn;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;

/** レゴのベッドの頭の側 → 村人の家（HOME）の POI。mixin（PoiTypesMixin・PoiTypeMixin）から引く。 */
public final class FnPoi {
	private FnPoi() {}

	private static final Map<BlockState, Holder<PoiType>> EXTRA = new ConcurrentHashMap<>();

	static void register() {
		Holder<PoiType> home = BuiltInRegistries.POINT_OF_INTEREST_TYPE.get(PoiTypes.HOME).orElseThrow();
		for (BlockState s : FnBlocks.BED.getStateDefinition().getPossibleStates()) {
			if (s.getValue(BedBlock.PART) == BedPart.HEAD) EXTRA.put(s, home);
		}
	}

	/** 足した状態ならその POI、でなければ null。 */
	public static Holder<PoiType> extra(BlockState state) {
		return EXTRA.isEmpty() ? null : EXTRA.get(state);
	}

	public static boolean isExtraFor(PoiType type, BlockState state) {
		Holder<PoiType> h = extra(state);
		return h != null && h.value() == type;
	}
}
