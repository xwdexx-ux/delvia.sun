package nebulax.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HeldItemRenderer.class)
public class HeldItemRendererMixin {
    // the third float argument of the method is swingProgress
    @ModifyVariable(method = "renderFirstPersonItem", at = @At("HEAD"), ordinal = 2, argsOnly = true, require = 0)
    private float nebulax$begin(float swing, @Local(argsOnly = true) MatrixStack matrices, @Local(argsOnly = true) Hand hand) {
        return nebulax.Visuals.hand(matrices, hand, swing);
    }

    @Inject(method = "renderFirstPersonItem", at = @At("RETURN"), require = 0)
    private void nebulax$end(CallbackInfo ci, @Local(argsOnly = true) MatrixStack matrices) {
        nebulax.Visuals.handEnd(matrices);
    }
}
