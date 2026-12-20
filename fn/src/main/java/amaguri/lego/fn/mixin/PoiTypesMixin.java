package amaguri.lego.fn.mixin;

import amaguri.lego.fn.FnPoi;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** レゴのベッドの頭の側も村人の家（HOME の POI）にする（バニラの一覧はベッドのブロックを直に並べていてタグを見ない）。 */
@Mixin(PoiTypes.class)
public abstract class PoiTypesMixin {
	@Inject(method = "forState", at = @At("HEAD"), cancellable = true)
	private static void legobuild$forState(BlockState state, CallbackInfoReturnable<Optional<Holder<PoiType>>> cir) {
		Holder<PoiType> h = FnPoi.extra(state);
		if (h != null) cir.setReturnValue(Optional.of(h));
	}

	@Inject(method = "hasPoi", at = @At("HEAD"), cancellable = true)
	private static void legobuild$hasPoi(BlockState state, CallbackInfoReturnable<Boolean> cir) {
		if (FnPoi.extra(state) != null) cir.setReturnValue(true);
	}
}
