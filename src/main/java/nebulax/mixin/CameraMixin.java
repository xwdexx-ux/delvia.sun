package nebulax.mixin;

import nebulax.Nebulax;
import net.minecraft.client.render.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow private net.minecraft.util.math.Vec3d pos;
    @Shadow private float yaw;
    @Shadow private float pitch;

    @Inject(method = "update", at = @At("TAIL"))
    private void nebulax$capture(CallbackInfo ci) {
        Nebulax.camPos = pos;
        Nebulax.camYaw = yaw;
        Nebulax.camPitch = pitch;
    }

    @Shadow protected abstract void setRotation(float yaw, float pitch);

    @Inject(method = "update", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/Camera;setPos(DDD)V", shift = At.Shift.AFTER))
    private void nebulax$freeLook(CallbackInfo ci) {
        if (Nebulax.freeLooking) setRotation(Nebulax.freeYaw, Nebulax.freePitch);
    }
}
