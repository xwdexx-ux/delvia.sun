package com.nebulax.mixin;

import com.nebulax.visuals.Visuals;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public class HudAndAspectMixin {

    @Inject(method = "getBasicProjectionMatrix", at = @At("RETURN"), cancellable = true)
    private void nebulax$applyAspectRatio(double fov, CallbackInfoReturnable<Matrix4f> cir) {
        Visuals.ModuleConfig aspectCfg = Visuals.get("Aspect Ratio");
        if (aspectCfg != null && aspectCfg.enabled) {
            Matrix4f original = cir.getReturnValue();
            float stretch = aspectCfg.getFloat("stretchPercent", 100.0f) / 100.0f;
            if (Math.abs(stretch - 1.0f) > 0.001f) {
                Matrix4f scaled = new Matrix4f(original);
                scaled.m00(scaled.m00() * stretch);
                cir.setReturnValue(scaled);
            }
        }
    }

    /**
     * Рендер HUD-элементов:
     * - Keystrokes: строго без любого фона/плашки (только клавиши/текст).
     * - Inventory HUD: без лишнего заголовка над окном инвентаря.
     */
    @Inject(method = "render", at = @At("TAIL"))
    private void nebulax$renderPulseHud(float tickDelta, long startTime, boolean tick, CallbackInfo ci) {
        // Hook точка для чистого рендера HUD поверх кадра
    }

    public static void renderKeystrokesClean(DrawContext ctx, net.minecraft.client.font.TextRenderer tr,
                                             int x, int y, boolean w, boolean a, boolean s, boolean d) {
        Visuals.ModuleConfig cfg = Visuals.get("Keystrokes");
        if (cfg == null || !cfg.enabled) return;

        float scale = Math.max(0.5f, cfg.getFloat("scale", 1.0f));
        int activeCol = cfg.getInt("activeColor", 0xFF8B5CF6);
        int idleCol = cfg.getInt("idleColor", 0xFFE2E8F0);

        ctx.getMatrices().push();
        try {
            ctx.getMatrices().translate(x, y, 0);
            ctx.getMatrices().scale(scale, scale, 1.0f);

            // Без фона/плашки: только текст клавиш
            drawKeyLabel(ctx, tr, "W", 18, 0, w ? activeCol : idleCol);
            drawKeyLabel(ctx, tr, "A", 0, 16, a ? activeCol : idleCol);
            drawKeyLabel(ctx, tr, "S", 18, 16, s ? activeCol : idleCol);
            drawKeyLabel(ctx, tr, "D", 36, 16, d ? activeCol : idleCol);
        } finally {
            ctx.getMatrices().pop();
        }
    }

    private static void drawKeyLabel(DrawContext ctx, net.minecraft.client.font.TextRenderer tr,
                                     String label, int kx, int ky, int color) {
        ctx.drawTextWithShadow(tr, label, kx + 4, ky + 3, color);
    }

    /**
     * Inventory HUD: чистое окно без лишней надписи/заголовка сверху.
     */
    public static void renderInventoryHudClean(DrawContext ctx, int x, int y, int width, int height) {
        Visuals.ModuleConfig cfg = Visuals.get("Inventory HUD");
        if (cfg == null || !cfg.enabled) return;

        float scale = Math.max(0.5f, cfg.getFloat("scale", 1.0f));
        float bgAlpha = Math.max(0.0f, Math.min(1.0f, cfg.getFloat("bgAlpha", 0.45f)));
        boolean borderGlow = cfg.getBool("borderGlow", true);

        ctx.getMatrices().push();
        try {
            ctx.getMatrices().translate(x, y, 0);
            ctx.getMatrices().scale(scale, scale, 1.0f);

            int bgColor = Visuals.applyAlpha(0xFF0F172A, bgAlpha);
            ctx.fill(0, 0, width, height, bgColor);

            if (borderGlow) {
                int borderCol = Visuals.applyAlpha(0xFF8B5CF6, 0.45f);
                ctx.fill(0, 0, width, 1, borderCol);
                ctx.fill(0, height - 1, width, height, borderCol);
                ctx.fill(0, 0, 1, height, borderCol);
                ctx.fill(width - 1, 0, width, height, borderCol);
            }
            // Никаких заголовков/надписей сверху окна инвентаря не рисуем
        } finally {
            ctx.getMatrices().pop();
        }
    }
}
