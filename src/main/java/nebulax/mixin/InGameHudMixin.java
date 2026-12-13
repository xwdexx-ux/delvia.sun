package nebulax.mixin;

import nebulax.Nebulax;
import net.minecraft.client.gui.hud.InGameHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InGameHud.class)
public class InGameHudMixin {
    @Inject(method = "renderStatusEffectOverlay", at = @At("HEAD"), cancellable = true, require = 0)
    private void nebulax$icons(CallbackInfo ci) {
        if (Nebulax.tweak("icons")) ci.cancel();
    }

    @Inject(method = {"renderNauseaOverlay", "renderPortalOverlay"}, at = @At("HEAD"), cancellable = true, require = 0)
    private void nebulax$nausea(CallbackInfo ci) {
        if (Nebulax.tweak("nausea")) ci.cancel();
    }

    @Inject(method = "renderVignetteOverlay", at = @At("HEAD"), cancellable = true, require = 0)
    private void nebulax$vignette(CallbackInfo ci) {
        if (Nebulax.tweak("vignette")) ci.cancel();
    }
}
