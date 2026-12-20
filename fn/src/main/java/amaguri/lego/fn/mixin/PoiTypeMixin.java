package amaguri.lego.fn.mixin;

import amaguri.lego.fn.FnPoi;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** HOME の POI の「このブロックの状態は自分か」にレゴのベッドの頭の側を足す。 */
@Mixin(PoiType.class)
public abstract class PoiTypeMixin {
	@Inject(method = "is", at = @At("HEAD"), cancellable = true)
	private void legobuild$is(BlockState state, CallbackInfoReturnable<Boolean> cir) {
		if (FnPoi.isExtraFor((PoiType) (Object) this, state)) cir.setReturnValue(true);
	}
}
