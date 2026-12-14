package delvia.mixin;

import net.minecraft.client.render.entity.equipment.EquipmentRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EquipmentRenderer.class)
public class EquipmentRendererMixin {
    @Inject(method = "getDyeColor", at = @At("RETURN"), cancellable = true, require = 0)
    private static void delvia$color(CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(delvia.Visuals.armorColor(cir.getReturnValue()));
    }
}
