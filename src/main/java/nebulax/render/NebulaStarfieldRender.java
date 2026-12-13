package com.nebulax.render;

import com.nebulax.visuals.Visuals;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.math.MathHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Плавный эффект падающих звёзд в стиле туманности/галактики (nebula / falling stars).
 * Поддерживает полноценный режим для главного меню/паузы и еле уловимый режим для панелей ClickGUI.
 */
public class NebulaStarfieldRenderer {

    private static final class Star {
        float xNorm;
        float yNorm;
        float speed;
        float length;
        float alpha;
        int tint;

        Star(Random rng) {
            reset(rng, true);
        }

        void reset(Random rng, boolean randomY) {
            this.xNorm = rng.nextFloat() * 1.25f - 0.1f;
            this.yNorm = randomY ? rng.nextFloat() : -0.1f - rng.nextFloat() * 0.2f;
            this.speed = 0.035f + rng.nextFloat() * 0.065f;
            this.length = 10.0f + rng.nextFloat() * 18.0f;
            this.alpha = 0.25f + rng.nextFloat() * 0.65f;
            this.tint = rng.nextBoolean() ? 0xFFA78BFA : 0xFF38BDF8;
        }
    }

    private final List<Star> stars = new ArrayList<>();
    private long lastNanos = System.nanoTime();

    public NebulaStarfieldRenderer(int count, long seed) {
        Random rng = new Random(seed);
        for (int i = 0; i < count; i++) {
            stars.add(new Star(rng));
        }
    }

    public void render(DrawContext ctx, int x, int y, int width, int height, boolean subtleGuiMode) {
        long now = System.nanoTime();
        float dt = MathHelper.clamp((now - lastNanos) / 1_000_000_000.0f, 0.0f, 0.05f);
        lastNanos = now;

        float strength = subtleGuiMode ? 0.16f : 1.0f;
        float speedScale = subtleGuiMode ? 0.45f : 1.0f;

        // Мягкий космический градиент без грубых квадратных полос
        int topCol = Visuals.applyAlpha(0xFF090C1C, subtleGuiMode ? 0.18f : 0.96f);
        int midCol = Visuals.applyAlpha(0xFF171236, subtleGuiMode ? 0.14f : 0.94f);
        int botCol = Visuals.applyAlpha(0xFF0B132B, subtleGuiMode ? 0.20f : 0.98f);

        ctx.fillGradient(x, y, x + width, y + height / 2, topCol, midCol);
        ctx.fillGradient(x, y + height / 2, x + width, y + height, midCol, botCol);

        Random rng = new Random(1337L);
        for (Star s : stars) {
            s.xNorm += s.speed * speedScale * dt * 0.45f;
            s.yNorm += s.speed * speedScale * dt;

            if (s.yNorm > 1.15f || s.xNorm > 1.25f) {
                s.reset(rng, false);
            }

            int sx = x + Math.round(s.xNorm * width);
            int sy = y + Math.round(s.yNorm * height);
            float a = s.alpha * strength;

            // Голова звезды и мягкий след падающей звезды
            int headColor = Visuals.applyAlpha(s.tint, a);
            ctx.fill(sx, sy, sx + 2, sy + 2, headColor);

            int trailSteps = subtleGuiMode ? 4 : 8;
            for (int i = 1; i <= trailSteps; i++) {
                float frac = (float) i / trailSteps;
                int tx = sx - Math.round(frac * s.length * 0.45f * strength);
                int ty = sy - Math.round(frac * s.length * strength);
                int trailCol = Visuals.applyAlpha(s.tint, a * (1.0f - frac) * 0.65f);
                ctx.fill(tx, ty, tx + 1, ty + 1, trailCol);
            }
        }
    }
}
