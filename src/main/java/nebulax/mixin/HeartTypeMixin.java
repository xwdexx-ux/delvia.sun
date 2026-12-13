package nebulax.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.minecraft.client.gui.hud.InGameHud$HeartType")
public class HeartTypeMixin {
    @Inject(method = "fromPlayerState", at = @At("RETURN"), cancellable = true, require = 0)
    private static void nebulax$normal(CallbackInfoReturnable<Object> cir) {
        if (nebulax.Nebulax.tweak("hearts") && cir.getReturnValue() instanceof Enum<?> type)
            cir.setReturnValue(type.getDeclaringClass().getEnumConstants()[1]);
    }
}
