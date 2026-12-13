package com.nebulax.gui;

import com.nebulax.render.NebulaStarfieldRenderer;
import com.nebulax.visuals.Visuals;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

import java.util.*;

/**
 * Меню функций (ClickGUI) в стиле Pulse Visuals:
 * - Названия модулей/категорий только на английском, подписи/настройки на русском.
 * - Плавная прокрутка с инерцией (scrollVelocity).
 * - Еле уловимый эффект падающих звёзд/галактики внутри панелей.
 */
public class NebulaxClickGuiScreen extends Screen {

    private final NebulaStarfieldRenderer panelStarfield = new NebulaStarfieldRenderer(26, 2026L);
    private final List<String> categories = List.of("Visuals", "HUD", "World", "Combat");
    private String selectedCategory = "Visuals";
    private Visuals.ModuleConfig selectedModule = null;

    private double scrollOffset = 0.0;
    private double scrollVelocity = 0.0;

    public NebulaxClickGuiScreen() {
        super(Text.literal("Nebulax ClickGUI"));
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // Плавная инерция прокрутки
        scrollOffset += scrollVelocity;
        scrollVelocity *= 0.84;
        if (Math.abs(scrollVelocity) < 0.02) scrollVelocity = 0.0;

        int panelW = Math.min(540, Math.max(360, this.width - 80));
        int panelH = Math.min(340, Math.max(220, this.height - 60));
        int px = (this.width - panelW) / 2;
        int py = (this.height - panelH) / 2;

        // Лёгкий затемняющий фон за окном
        ctx.fill(0, 0, this.width, this.height, 0x66060813);

        // Основа окна ClickGUI
        ctx.fill(px, py, px + panelW, py + panelH, 0xEE0D1022);
        ctx.fill(px, py, px + panelW, py + 1, 0x888B5CF6);

        // Верхняя панель категорий (названия категорий — строго на английском)
        int tabX = px + 14;
        int tabY = py + 10;
        for (String cat : categories) {
            boolean active = cat.equals(selectedCategory);
            int w = this.textRenderer.getWidth(cat) + 18;
            ctx.fill(tabX, tabY, tabX + w, tabY + 20, active ? 0xFF6D28D9 : 0xFF171B33);
            ctx.drawCenteredTextWithShadow(this.textRenderer, cat, tabX + w / 2, tabY + 6, 0xF8FAFC);
            tabX += w + 6;
        }

        // Левая колонка: список функций выбранной категории
        int listX = px + 14;
        int listY = py + 38;
        int listW = 190;
        int listH = panelH - 52;

        ctx.enableScissor(listX, listY, listX + listW, listY + listH);
        panelStarfield.render(ctx, listX, listY, listW, listH, true);

        List<Visuals.ModuleConfig> filtered = new ArrayList<>();
        for (Visuals.ModuleConfig m : Visuals.MODULES.values()) {
            if (m.category.equals(selectedCategory)) filtered.add(m);
        }

        int itemH = 26;
        int totalContentH = filtered.size() * (itemH + 4);
        int maxScroll = Math.max(0, totalContentH - listH);
        scrollOffset = MathHelper.clamp(scrollOffset, 0.0, maxScroll);

        int curY = listY + 4 - (int) Math.round(scrollOffset);
        for (Visuals.ModuleConfig mod : filtered) {
            boolean isSel = mod == selectedModule;
            int bg = mod.enabled ? 0xAA3B1D7A : 0x9914182E;
            if (isSel) bg = 0xCC4C1D95;
            ctx.fill(listX + 4, curY, listX + listW - 4, curY + itemH, bg);
            // Название функции — строго на английском
            ctx.drawTextWithShadow(this.textRenderer, mod.name, listX + 10, curY + 9,
                    mod.enabled ? 0xFFE9D5FF : 0xFFE2E8F0);
            curY += itemH + 4;
        }
        ctx.disableScissor();

        // Правая колонка: настройки выбранной функции (на русском языке)
        int cfgX = listX + listW + 10;
        int cfgY = listY;
        int cfgW = panelW - (cfgX - px) - 14;
        int cfgH = listH;

        ctx.enableScissor(cfgX, cfgY, cfgX + cfgW, cfgY + cfgH);
        panelStarfield.render(ctx, cfgX, cfgY, cfgW, cfgH, true);

        if (selectedModule != null) {
            ctx.drawTextWithShadow(this.textRenderer, selectedModule.name, cfgX + 10, cfgY + 8, 0xFFC4B5FD);
            ctx.drawTextWithShadow(this.textRenderer, selectedModule.description, cfgX + 10, cfgY + 20, 0xFF94A3B8);

            int sy = cfgY + 36;
            for (Map.Entry<String, Object> entry : selectedModule.values.entrySet()) {
                String settingName = selectedModule.labels.getOrDefault(entry.getKey(), entry.getKey());
                String valStr = String.valueOf(entry.getValue());
                ctx.fill(cfgX + 8, sy, cfgX + cfgW - 8, sy + 18, 0x88161B33);
                ctx.drawTextWithShadow(this.textRenderer, settingName + ": " + valStr, cfgX + 14, sy + 5, 0xFFE2E8F0);
                sy += 22;
            }
        } else {
            ctx.drawTextWithShadow(this.textRenderer, "Select a module on the left to configure", cfgX + 12, cfgY + 14, 0xFF94A3B8);
        }
        ctx.disableScissor();

        super.render(ctx, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        // Плавная, контролируемая прокрутка с инерцией (без резких рывков)
        scrollVelocity -= verticalAmount * 6.5;
        return true;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int panelW = Math.min(540, Math.max(360, this.width - 80));
        int panelH = Math.min(340, Math.max(220, this.height - 60));
        int px = (this.width - panelW) / 2;
        int py = (this.height - panelH) / 2;

        // Переключение вкладок категорий
        int tabX = px + 14;
        int tabY = py + 10;
        for (String cat : categories) {
            int w = this.textRenderer.getWidth(cat) + 18;
            if (mouseX >= tabX && mouseX <= tabX + w && mouseY >= tabY && mouseY <= tabY + 20) {
                selectedCategory = cat;
                scrollOffset = 0.0;
                scrollVelocity = 0.0;
                return true;
            }
            tabX += w + 6;
        }

        // Клик по списку функций (ЛКМ — выбрать, ПКМ — вкл/выкл)
        int listX = px + 14;
        int listY = py + 38;
        int listW = 190;
        int listH = panelH - 52;
        if (mouseX >= listX && mouseX <= listX + listW && mouseY >= listY && mouseY <= listY + listH) {
            List<Visuals.ModuleConfig> filtered = new ArrayList<>();
            for (Visuals.ModuleConfig m : Visuals.MODULES.values()) {
                if (m.category.equals(selectedCategory)) filtered.add(m);
            }
            int itemH = 26;
            int curY = listY + 4 - (int) Math.round(scrollOffset);
            for (Visuals.ModuleConfig mod : filtered) {
                if (mouseY >= curY && mouseY <= curY + itemH) {
                    selectedModule = mod;
                    if (button == 1) {
                        mod.enabled = !mod.enabled;
                    }
                    return true;
                }
                curY += itemH + 4;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
