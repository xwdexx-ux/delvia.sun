package nebulax.mixin;

import nebulax.Nebulax;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DrawContext.class)
public class DrawContextMixin {
    @Inject(method = "drawStackOverlay(Lnet/minecraft/client/font/TextRenderer;Lnet/minecraft/item/ItemStack;IILjava/lang/String;)V", at = @At("TAIL"), require = 0)
    private void nebulax$cooldown(TextRenderer tr, ItemStack s, int x, int y, String label, CallbackInfo ci) {
        Nebulax.itemCooldown((DrawContext) (Object) this, s, x, y);
    }
}
