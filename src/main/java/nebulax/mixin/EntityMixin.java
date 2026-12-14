package delvia.mixin;

import delvia.Delvia;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public class EntityMixin {
    @Inject(method = "changeLookDirection", at = @At("HEAD"), cancellable = true)
    private void delvia$freeLook(double dx, double dy, CallbackInfo ci) {
        if (!Delvia.freeLooking || (Object) this != MinecraftClient.getInstance().player) return;
        Delvia.freeYaw += (float) dx * 0.15f;
        Delvia.freePitch = Math.max(-90f, Math.min(90f, Delvia.freePitch + (float) dy * 0.15f));
        ci.cancel();
    }
}
