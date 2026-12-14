package delvia.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.minecraft.client.gui.hud.InGameHud$HeartType")
public class HeartTypeMixin {
    @Inject(method = "fromPlayerState", at = @At("RETURN"), cancellable = true, require = 0)
    private static void delvia$normal(CallbackInfoReturnable<Object> cir) {
        if (delvia.Delvia.tweak("hearts") && cir.getReturnValue() instanceof Enum<?> type)
            cir.setReturnValue(type.getDeclaringClass().getEnumConstants()[1]);
    }
}
