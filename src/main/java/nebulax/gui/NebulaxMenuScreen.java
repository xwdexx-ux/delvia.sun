package com.nebulax.gui;

import com.nebulax.render.NebulaStarfieldRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.option.OptionsScreen;
import net.minecraft.client.gui.screen.world.SelectWorldScreen;
import net.minecraft.text.Text;

/**
 * Главное меню и меню паузы в стиле Pulse Visuals:
 * - Без праздничных эффектов и квадратных блоков/полос на фоне.
 * - Плавный эффект падающих звёзд/туманности (nebula / falling stars).
 * - Аккуратные пропорции и отступы кнопок.
 */
public class NebulaxMenuScreen extends Screen {

    private final boolean pauseMode;
    private final NebulaStarfieldRenderer starfield = new NebulaStarfieldRenderer(54, 9001L);

    public NebulaxMenuScreen(boolean pauseMode) {
        super(Text.literal(pauseMode ? "Nebulax Pause" : "Nebulax Main Menu"));
        this.pauseMode = pauseMode;
    }

    @Override
    protected void init() {
        super.init();
        int btnW = 196;
        int btnH = 22;
        int gap = 8;
        int centerX = (this.width - btnW) / 2;
        int startY = this.height / 2 - 26;

        if (!pauseMode) {
            addDrawableChild(net.minecraft.client.gui.widget.ButtonWidget.builder(
                    Text.literal("Singleplayer"),
                    b -> this.client.setScreen(new SelectWorldScreen(this))
            ).dimensions(centerX, startY, btnW, btnH).build());

            addDrawableChild(net.minecraft.client.gui.widget.ButtonWidget.builder(
                    Text.literal("Multiplayer"),
                    b -> this.client.setScreen(new MultiplayerScreen(this))
            ).dimensions(centerX, startY + (btnH + gap), btnW, btnH).build());

            addDrawableChild(net.minecraft.client.gui.widget.ButtonWidget.builder(
                    Text.literal("Options"),
                    b -> this.client.setScreen(new OptionsScreen(this, this.client.options))
            ).dimensions(centerX, startY + (btnH + gap) * 2, btnW, btnH).build());

            addDrawableChild(net.minecraft.client.gui.widget.ButtonWidget.builder(
                    Text.literal("Quit"),
                    b -> this.client.scheduleStop()
            ).dimensions(centerX, startY + (btnH + gap) * 3, btnW, btnH).build());
        } else {
            addDrawableChild(net.minecraft.client.gui.widget.ButtonWidget.builder(
                    Text.literal("Resume"),
                    b -> this.client.setScreen(null)
            ).dimensions(centerX, startY, btnW, btnH).build());

            addDrawableChild(net.minecraft.client.gui.widget.ButtonWidget.builder(
                    Text.literal("ClickGUI"),
                    b -> this.client.setScreen(new NebulaxClickGuiScreen())
            ).dimensions(centerX, startY + (btnH + gap), btnW, btnH).build());

            addDrawableChild(net.minecraft.client.gui.widget.ButtonWidget.builder(
                    Text.literal("Options"),
                    b -> this.client.setScreen(new OptionsScreen(this, this.client.options))
            ).dimensions(centerX, startY + (btnH + gap) * 2, btnW, btnH).build());

            addDrawableChild(net.minecraft.client.gui.widget.ButtonWidget.builder(
                    Text.literal("Title Screen"),
                    b -> this.client.setScreen(new TitleScreen())
            ).dimensions(centerX, startY + (btnH + gap) * 3, btnW, btnH).build());
        }
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        starfield.render(ctx, 0, 0, this.width, this.height, pauseMode);

        // Мягкий акцентный логотип без лишнего шума
        int titleY = this.height / 2 - 58;
        ctx.drawCenteredTextWithShadow(
                this.textRenderer,
                Text.literal(pauseMode ? "NEBULAX  •  PAUSED" : "NEBULAX"),
                this.width / 2,
                titleY,
                0xFFF3E8FF
        );

        super.render(ctx, mouseX, mouseY, delta);
    }

    @Override
    public boolean shouldPause() {
        return pauseMode;
    }
}
