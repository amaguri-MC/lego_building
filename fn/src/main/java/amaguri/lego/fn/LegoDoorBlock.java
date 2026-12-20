package amaguri.lego.fn;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.BlockSetType;

/** レゴのドア（legobuild:lego_door）。手で開け閉めでき、村人も通れる（木のドアと同じ扱い）。崩れる判定には入らない。 */
public class LegoDoorBlock extends DoorBlock {
	public static final MapCodec<LegoDoorBlock> CODEC = simpleCodec(LegoDoorBlock::new);

	public LegoDoorBlock(Properties properties) {
		super(BlockSetType.OAK, properties);
	}

	@Override
	public MapCodec<? extends DoorBlock> codec() {
		return CODEC;
	}
}
