package nebulax.mixin;

import nebulax.Nebulax;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public class EntityMixin {
    @Inject(method = "changeLookDirection", at = @At("HEAD"), cancellable = true)
    private void nebulax$freeLook(double dx, double dy, CallbackInfo ci) {
        if (!Nebulax.freeLooking || (Object) this != MinecraftClient.getInstance().player) return;
        Nebulax.freeYaw += (float) dx * 0.15f;
        Nebulax.freePitch = Math.max(-90f, Math.min(90f, Nebulax.freePitch + (float) dy * 0.15f));
        ci.cancel();
    }
}
