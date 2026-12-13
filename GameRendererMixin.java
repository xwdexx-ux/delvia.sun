package nebulax.mixin;

import nebulax.Nebulax;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public class GameRendererMixin {
    @Inject(method = "getFov", at = @At("RETURN"))
    private void nebulax$fov(Camera camera, float tickProgress, boolean changingFov, CallbackInfoReturnable<Float> cir) {
        if (changingFov) Nebulax.camFov = cir.getReturnValue();
    }

    @org.spongepowered.asm.mixin.injection.Inject(method = "getBasicProjectionMatrix", at = @org.spongepowered.asm.mixin.injection.At("RETURN"), require = 0)
    private void nebulax$aspect(float fov, org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<org.joml.Matrix4f> cir) {
        org.joml.Matrix4f m = cir.getReturnValue();
        m.m00(m.m00() * nebulax.Nebulax.aspect());
    }

    @org.spongepowered.asm.mixin.injection.Inject(method = "tiltViewWhenHurt", at = @org.spongepowered.asm.mixin.injection.At("HEAD"), cancellable = true, require = 0)
    private void nebulax$hurt(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        if (nebulax.Nebulax.noHurt()) ci.cancel();
    }
}
