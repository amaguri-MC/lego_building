package amaguri.lego.fn;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.block.WallTorchBlock;

/** レゴのたいまつ（壁付き）。 */
public class LegoWallTorchBlock extends WallTorchBlock {
	@SuppressWarnings({"unchecked", "rawtypes"})
	public static final MapCodec<WallTorchBlock> CODEC = (MapCodec) simpleCodec(LegoWallTorchBlock::new);

	public LegoWallTorchBlock(Properties properties) {
		super(ParticleTypes.FLAME, properties);
	}

	@Override
	public MapCodec<WallTorchBlock> codec() {
		return CODEC;
	}
}
