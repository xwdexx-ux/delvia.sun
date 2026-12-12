package nebulax;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.screen.ChatScreen;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.CloudRenderMode;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Style;
import net.minecraft.text.StyleSpriteSource;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.io.*;
import java.nio.file.*;
import java.util.Properties;

public class Nebulax implements ClientModInitializer {
    static final int BG = 0xD016121F, PURPLE = 0xFFA675FF, WHITE = 0xFFFFFFFF;
    // 0 = плашка, 1 = инвентарь, 2 = броня; dx/dy = сдвиг от обычного места
    static final int[][] offset = new int[3][2];
    static final int[][] box = new int[3][4];
    // 0 плашка, 1 инвентарь, 2 броня, 3 оптимизация. Сначала включена только плашка
    static final boolean[] on = {true, false, false, false};
    static final String[] NAMES = {"Ватермарк", "Инвентарь", "Броня", "Оптимизация"};
    static final int[] alpha = {95, 95, 95};
    static int bg(int id) { return (alpha[id] * 255 / 100 << 24) | 0x17161C; }
    static final float[] scale = {1f, 1f, 1f};
    static final int[][] base = new int[3][2];
    static int grabbed = -1;
    static double grabX, grabY;
    static final Properties saved = new Properties();
    static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("nebulax.properties");

    static final Style UI = Style.EMPTY.withFont(new StyleSpriteSource.Font(Identifier.of("nebulax", "ui")));
    static Text t(String s) { return Text.literal(s).setStyle(UI); }

    // Скруглённый прямоугольник: рисуется в 4 раза мельче пикселя GUI, чтобы углы были гладкими
    static void round(DrawContext ctx, int x, int y, int w, int h, int r, int color) {
        var m = ctx.getMatrices();
        m.pushMatrix();
        m.scale(0.25f, 0.25f);
        int x1 = x * 4, y1 = y * 4, x2 = x1 + w * 4, y2 = y1 + h * 4, k = r * 4;
        for (int i = 0; i < k; i++) {
            double d = k - i - 0.5;
            int in = k - (int) Math.round(Math.sqrt(k * k - d * d));
            ctx.fill(x1 + in, y1 + i, x2 - in, y1 + i + 1, color);
            ctx.fill(x1 + in, y2 - i - 1, x2 - in, y2 - i, color);
        }
        ctx.fill(x1, y1 + k, x2, y2 - k, color);
        m.popMatrix();
    }

    @Override
    public void onInitializeClient() {
        load();
        KeyBinding key = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Nebulax: меню", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT,
                KeyBinding.Category.create(Identifier.of("nebulax", "main"))));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (key.wasPressed()) client.setScreen(new Editor());
        });
        ScreenEvents.AFTER_INIT.register((client, screen, sw, sh) -> {
            if (!(screen instanceof ChatScreen)) return;
            ScreenMouseEvents.allowMouseClick(screen).register((sc, click) -> {
                int id = at(click.x(), click.y());
                if (click.button() != 0 || id < 0) return true;
                grabbed = id;
                grabX = click.x() - box[id][0];
                grabY = click.y() - box[id][1];
                return false;
            });
            ScreenEvents.afterRender(screen).register((sc, ctx, mx, my, delta) -> {
                if (grabbed < 0) return;
                offset[grabbed][0] = (int) (mx - grabX) - base[grabbed][0];
                offset[grabbed][1] = (int) (my - grabY) - base[grabbed][1];
            });
            ScreenMouseEvents.allowMouseRelease(screen).register((sc, click) -> {
                if (grabbed < 0) return true;
                drop();
                return false;
            });
            ScreenMouseEvents.allowMouseScroll(screen).register((sc, mx, my, horizontal, vertical) -> {
                int id = at(mx, my);
                if (id < 0) return true;
                scale[id] = Math.max(0.5f, Math.min(2f, scale[id] + (float) Math.signum(vertical) * 0.1f));
                save();
                return false;
            });
            ScreenEvents.remove(screen).register(sc -> drop());
        });
        HudRenderCallback.EVENT.register((ctx, tick) -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (!mc.options.hudHidden && !(mc.currentScreen instanceof Editor)) draw(ctx);
        });
    }

    static int at(double mx, double my) {
        for (int i = 0; i < 3; i++) {
            int[] b = box[i];
            if (mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3]) return i;
        }
        return -1;
    }

    static void drop() {
        if (grabbed < 0) return;
        offset[grabbed][0] = box[grabbed][0] - base[grabbed][0];
        offset[grabbed][1] = box[grabbed][1] - base[grabbed][1];
        grabbed = -1;
        save();
    }

    // Ставит элемент на место, не даёт уехать за экран и включает его масштаб
    static void begin(DrawContext ctx, int id, int x, int y, int w, int h) {
        int sw = Math.round(w * scale[id]), sh = Math.round(h * scale[id]);
        base[id][0] = x;
        base[id][1] = y;
        int px = Math.max(0, Math.min(ctx.getScaledWindowWidth() - sw, x + offset[id][0]));
        int py = Math.max(0, Math.min(ctx.getScaledWindowHeight() - sh, y + offset[id][1]));
        box[id] = new int[]{px, py, sw, sh};
        ctx.getMatrices().pushMatrix();
        ctx.getMatrices().translate(px, py);
        ctx.getMatrices().scale(scale[id], scale[id]);
    }

    static void draw(DrawContext ctx) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return;
        int sw = ctx.getScaledWindowWidth(), sh = ctx.getScaledWindowHeight();

        for (int[] r : box) java.util.Arrays.fill(r, 0);
        if (on[0]) watermark(ctx, mc, sw);
        if (on[1]) inventory(ctx, mc, sw, sh);
        if (on[2]) armor(ctx, mc, sw, sh);
    }

    static void watermark(DrawContext ctx, MinecraftClient mc, int sw) {
        PlayerListEntry entry = mc.getNetworkHandler() == null ? null
                : mc.getNetworkHandler().getPlayerListEntry(mc.player.getUuid());
        int ping = entry == null ? 0 : entry.getLatency();
        String ms = String.valueOf(ping), fps = String.valueOf(mc.getCurrentFps());
        int msW = mc.textRenderer.getWidth(t(ms)), fpsW = mc.textRenderer.getWidth(t(fps));
        int msU = mc.textRenderer.getWidth(t(" ms")), fpsU = mc.textRenderer.getWidth(t(" FPS"));
        int nameW = mc.textRenderer.getWidth(t("nebulax.pro"));
        int w = nameW + msW + msU + fpsW + fpsU + 68;
        begin(ctx, 0, (int) ((sw - w * scale[0]) / 2), 6, w, 18);
        int x = 0, y = 0;
        round(ctx, x, y, w, 18, 9, bg(0));
        for (int i = 0; i < 10; i++) {           // значок
            int cx = x + 11, half = 2 + i / 2;
            if (i < 4) ctx.fill(cx - half, y + 4 + i, cx + half, y + 5 + i, PURPLE);
            else {
                ctx.fill(cx - half, y + 4 + i, cx - half + 3, y + 5 + i, PURPLE);
                ctx.fill(cx + half - 3, y + 4 + i, cx + half, y + 5 + i, PURPLE);
            }
        }
        int grey = 0xFFA5A3B4, line = 0xFF34333C;
        ctx.fill(x + 22, y + 5, x + 23, y + 13, line);
        int tx = x + 30;
        ctx.drawText(mc.textRenderer, t("nebulax.pro"), tx, y + 5, WHITE, false);
        tx += nameW + 7;
        ctx.fill(tx, y + 5, tx + 1, y + 13, line);
        tx += 8;
        ctx.drawText(mc.textRenderer, t(ms), tx, y + 5, WHITE, false);
        ctx.drawText(mc.textRenderer, t(" ms"), tx + msW, y + 5, grey, false);
        tx += msW + msU + 7;
        ctx.fill(tx, y + 5, tx + 1, y + 13, line);
        tx += 8;
        ctx.drawText(mc.textRenderer, t(fps), tx, y + 5, WHITE, false);
        ctx.drawText(mc.textRenderer, t(" FPS"), tx + fpsW, y + 5, grey, false);
        ctx.getMatrices().popMatrix();
    }

    static void inventory(DrawContext ctx, MinecraftClient mc, int sw, int sh) {
        begin(ctx, 1, sw / 2 - 83, sh - 115, 166, 56);
        int x = 0, y = 0;
        round(ctx, x, y, 166, 56, 6, bg(1));
        for (int i = 0; i < 27; i++) {
            item(ctx, mc.player.getInventory().getStack(i + 9), x + 2 + i % 9 * 18, y + 2 + i / 9 * 18);
        }
        ctx.getMatrices().popMatrix();
    }

    static void armor(DrawContext ctx, MinecraftClient mc, int sw, int sh) {
        begin(ctx, 2, sw / 2 + 122, sh - 80, 44, 76);
        int x = 0, y = 0;
        round(ctx, x, y, 44, 76, 6, bg(2));
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (int i = 0; i < 4; i++) {
            ItemStack s = mc.player.getEquippedStack(slots[i]);
            item(ctx, s, x + 3, y + 3 + i * 18);
            if (!s.isEmpty() && s.isDamageable()) {
                int left = 100 * (s.getMaxDamage() - s.getDamage()) / s.getMaxDamage();
                ctx.drawText(mc.textRenderer, t(left + "%"), x + 21, y + 7 + i * 18, WHITE, true);
            }
        }
        ctx.getMatrices().popMatrix();
    }

    static void item(DrawContext ctx, ItemStack s, int x, int y) {
        if (s.isEmpty()) return;
        ctx.drawItem(s, x, y);
        ctx.drawStackOverlay(MinecraftClient.getInstance().textRenderer, s, x, y);
    }

    // Выключает тени существ, облака и смешивание биомов; при выключении возвращает как было
    static void optimize(boolean enable) {
        GameOptions o = MinecraftClient.getInstance().options;
        if (enable) {
            saved.setProperty("shadows", String.valueOf(o.getEntityShadows().getValue()));
            saved.setProperty("clouds", o.getCloudRenderMode().getValue().name());
            saved.setProperty("blend", String.valueOf(o.getBiomeBlendRadius().getValue()));
            o.getEntityShadows().setValue(false);
            o.getCloudRenderMode().setValue(CloudRenderMode.OFF);
            o.getBiomeBlendRadius().setValue(0);
        } else {
            o.getEntityShadows().setValue(Boolean.parseBoolean(saved.getProperty("shadows", "true")));
            o.getCloudRenderMode().setValue(CloudRenderMode.valueOf(saved.getProperty("clouds", "FANCY")));
            o.getBiomeBlendRadius().setValue(Integer.parseInt(saved.getProperty("blend", "2")));
        }
        o.write();
    }

    static void load() {
        try (InputStream in = Files.newInputStream(FILE)) {
            saved.load(in);
            for (int i = 0; i < 4; i++) {
                on[i] = Boolean.parseBoolean(saved.getProperty("on" + i, String.valueOf(on[i])));
            }
            for (int i = 0; i < 3; i++) {
                alpha[i] = Integer.parseInt(saved.getProperty("a" + i, "95"));
                offset[i][0] = Integer.parseInt(saved.getProperty("x" + i, "0"));
                offset[i][1] = Integer.parseInt(saved.getProperty("y" + i, "0"));
                scale[i] = Float.parseFloat(saved.getProperty("s" + i, "1"));
            }
        } catch (IOException | NumberFormatException ignored) {
        }
    }

    static void save() {
        for (int i = 0; i < 4; i++) saved.setProperty("on" + i, String.valueOf(on[i]));
        for (int i = 0; i < 3; i++) {
            saved.setProperty("a" + i, String.valueOf(alpha[i]));
            saved.setProperty("x" + i, String.valueOf(offset[i][0]));
            saved.setProperty("y" + i, String.valueOf(offset[i][1]));
            saved.setProperty("s" + i, String.valueOf(scale[i]));
        }
        try (OutputStream out = Files.newOutputStream(FILE)) {
            saved.store(out, "Nebulax");
        } catch (IOException ignored) {
        }
    }

    static class Editor extends Screen {
        private static final String[] TABS = {"Visuals", "HUD", "Utilities"};
        private int tab = 1, settings = -1, dragged = -1;
        private boolean sliding;
        private double restX, restY;

        Editor() {
            super(Text.literal("Nebulax"));
        }

        private int left() { return width / 2 - 130; }
        private int top() { return height / 2 - 65; }
        private int[] items() {
            return tab == 1 ? new int[]{0, 1, 2} : tab == 2 ? new int[]{3} : new int[0];
        }
        private static boolean in(double mx, double my, int x, int y, int w, int h) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }

        @Override
        public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
            draw(ctx);
            int x = left(), y = top();
            round(ctx, x, y, 260, 130, 10, 0xF0120F1C);
            for (int i = 0; i < 6; i++) {      // маленький значок
                ctx.fill(x + 12 - i, y + 7 + i, x + 14 - i, y + 8 + i, PURPLE);
                ctx.fill(x + 12 + i, y + 7 + i, x + 14 + i, y + 8 + i, PURPLE);
            }
            for (int t = 0; t < 3; t++) {
                ctx.drawText(textRenderer, t(TABS[t]), x + 28 + t * 52, y + 7, t == tab ? WHITE : 0xFF77728A, false);
            }
            int[] list = items();
            if (list.length == 0) ctx.drawText(textRenderer, t("Скоро будут функции"), x + 8, y + 30, 0xFF77728A, false);
            for (int n = 0; n < list.length; n++) {
                int id = list[n], rx = x + 6 + n % 2 * 126, ry = y + 22 + n / 2 * 24;
                round(ctx, rx, ry, 122, 20, 6, on[id] ? 0xFF251F38 : 0xFF191525);
                ctx.drawText(textRenderer, t(NAMES[id]), rx + 5, ry + 6, on[id] ? WHITE : 0xFF77728A, false);
                if (id < 3) ctx.drawText(textRenderer, t("..."), rx + 85, ry + 3, WHITE, false);
                round(ctx, rx + 100, ry + 5, 18, 10, 5, on[id] ? 0xFF6B3FD1 : 0xFF33303F);
                int k = rx + (on[id] ? 109 : 101);
                round(ctx, k, ry + 6, 8, 8, 4, WHITE);
            }
            if (settings >= 0) {
                int sx = x - 104;
                round(ctx, sx, y, 100, 56, 8, 0xF0120F1C);
                ctx.drawText(textRenderer, t(NAMES[settings]), sx + 6, y + 6, WHITE, false);
                ctx.drawText(textRenderer, t("Фон: " + alpha[settings] + "%"), sx + 6, y + 22, PURPLE, false);
                ctx.fill(sx + 6, y + 41, sx + 94, y + 43, 0xFF33303F);
                int k = sx + 6 + alpha[settings] * 88 / 100;
                ctx.fill(sx + 6, y + 41, k, y + 43, PURPLE);
                ctx.fill(k - 2, y + 38, k + 3, y + 46, WHITE);
            }
        }

        private void slide(double mx) {
            alpha[settings] = (int) Math.max(0, Math.min(100, (mx - (left() - 98)) * 100 / 88));
        }

        @Override
        public boolean mouseClicked(Click click, boolean doubled) {
            double mx = click.x(), my = click.y();
            int button = click.button();
            if (button != 0) return false;
            int x = left(), y = top();
            if (settings >= 0 && in(mx, my, x - 104, y, 100, 56)) {
                if (my >= y + 34) {
                    sliding = true;
                    slide(mx);
                }
                return true;
            }
            if (in(mx, my, x, y, 260, 130)) {
                for (int t = 0; t < 3; t++) {
                    if (in(mx, my, x + 28 + t * 52, y + 3, 50, 16)) {
                        tab = t;
                        settings = -1;
                    }
                }
                int[] list = items();
                for (int n = 0; n < list.length; n++) {
                    int id = list[n], rx = x + 6 + n % 2 * 126, ry = y + 22 + n / 2 * 24;
                    if (!in(mx, my, rx, ry, 122, 20)) continue;
                    if (id < 3 && mx >= rx + 82 && mx < rx + 98) {
                        settings = settings == id ? -1 : id;
                    } else {
                        on[id] = !on[id];
                        if (id == 3) optimize(on[id]);
                        save();
                    }
                }
                return true;
            }
            for (int i = 0; i < 3; i++) {
                int[] b = box[i];
                if (in(mx, my, b[0], b[1], b[2], b[3])) {
                    dragged = i;
                    restX = 0;
                    restY = 0;
                    return true;
                }
            }
            return false;
        }

        @Override
        public boolean mouseDragged(Click click, double dx, double dy) {
            double mx = click.x();
            if (sliding) {
                slide(mx);
                return true;
            }
            if (dragged < 0) return false;
            restX += dx;
            restY += dy;
            offset[dragged][0] += (int) restX;
            offset[dragged][1] += (int) restY;
            restX -= (int) restX;
            restY -= (int) restY;
            return true;
        }

        @Override
        public boolean mouseReleased(Click click) {
            if (dragged >= 0) {
                offset[dragged][0] = box[dragged][0] - base[dragged][0];
                offset[dragged][1] = box[dragged][1] - base[dragged][1];
            }
            dragged = -1;
            sliding = false;
            return true;
        }

        @Override
        public void removed() {
            save();
        }

        @Override
        public boolean shouldPause() {
            return false;
        }
    }
}
