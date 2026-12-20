package amaguri.lego.world.mixin;

import amaguri.lego.world.LegoWorldImpl;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** ブロックが変わったら知らせる（足場・基礎板が無くなった、lego_cell が外から消えた）。 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelMixin {
	@Inject(method = "updatePOIOnBlockStateChange", at = @At("HEAD"))
	private void legobuild$onBlockStateChange(BlockPos pos, BlockState oldState, BlockState newState, CallbackInfo ci) {
		LegoWorldImpl.onBlockChanged((ServerLevel) (Object) this, pos, oldState, newState);
	}
}
