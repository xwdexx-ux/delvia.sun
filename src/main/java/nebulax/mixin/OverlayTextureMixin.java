package com.nebulax.mixin;

import com.nebulax.visuals.Visuals;
import net.minecraft.client.render.OverlayTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(OverlayTexture.class)
public class OverlayTextureMixin {
    @Inject(method = "<init>", at = @At("TAIL"))
    private void nebulax$initOverlay(CallbackInfo ci) {
        Visuals.textures();
    }
}
