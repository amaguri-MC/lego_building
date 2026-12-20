package amaguri.lego.fn;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.block.TorchBlock;

/** レゴのたいまつ（床置き）。明るさ 14。崩れる判定には入らない（支えが無くなると取れる）。 */
public class LegoTorchBlock extends TorchBlock {
	public static final MapCodec<LegoTorchBlock> CODEC = simpleCodec(LegoTorchBlock::new);

	public LegoTorchBlock(Properties properties) {
		super(ParticleTypes.FLAME, properties);
	}

	@Override
	public MapCodec<? extends TorchBlock> codec() {
		return CODEC;
	}
}
