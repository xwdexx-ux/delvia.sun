package delvia.mixin;

import delvia.Delvia;
import net.minecraft.client.gui.hud.InGameHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InGameHud.class)
public class InGameHudMixin {
    @Inject(method = "renderStatusEffectOverlay", at = @At("HEAD"), cancellable = true, require = 0)
    private void delvia$icons(CallbackInfo ci) {
        if (Delvia.tweak("icons")) ci.cancel();
    }

    @Inject(method = {"renderNauseaOverlay", "renderPortalOverlay"}, at = @At("HEAD"), cancellable = true, require = 0)
    private void delvia$nausea(CallbackInfo ci) {
        if (Delvia.tweak("nausea")) ci.cancel();
    }

    @Inject(method = "renderVignetteOverlay", at = @At("HEAD"), cancellable = true, require = 0)
    private void delvia$vignette(CallbackInfo ci) {
        if (Delvia.tweak("vignette")) ci.cancel();
    }
}
