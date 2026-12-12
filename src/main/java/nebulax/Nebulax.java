package nebulax;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.ActionResult;
import net.minecraft.text.Style;
import net.minecraft.text.StyleSpriteSource;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

public class Nebulax implements ClientModInitializer {
    static final int PURPLE = 0xFFA675FF, WHITE = 0xFFFFFFFF, GREY = 0xFF77728A;
    static final int PANEL = 0xF0120F1C, CARD_ON = 0xFF251F38, CARD_OFF = 0xFF191525;
    static final int SW_ON = 0xFF6B3FD1, SW_OFF = 0xFF33303F;
    static final String[] TABS = {"Visuals", "HUD", "Utilities"};
    static final KeyBinding.Category CAT = KeyBinding.Category.create(Identifier.of("nebulax", "main"));
    static int oldFov = -1;

    // ---------- модули и настройки ----------
    static class Setting {
        final String key, label;
        final int type;                 // 0 переключатель, 1 ползунок, 2 выбор
        final double min, max;
        final String[] modes;
        double val;

        Setting(String key, String label, int type, double min, double max, double val, String[] modes) {
            this.key = key; this.label = label; this.type = type;
            this.min = min; this.max = max; this.val = val; this.modes = modes;
        }

        boolean b() { return val > 0.5; }
        int i() { return (int) Math.round(val); }
    }

    static Setting bool(String k, String l, boolean d) { return new Setting(k, l, 0, 0, 1, d ? 1 : 0, null); }
    static Setting slider(String k, String l, double min, double max, double d) { return new Setting(k, l, 1, min, max, d, null); }
    static Setting mode(String k, String l, int d, String... m) { return new Setting(k, l, 2, 0, m.length - 1, d, m); }

    static class Mod {
        final String id, name;
        final int tab;
        final boolean hud, movable;
        final Setting[] settings;
        boolean on;
        int ox, oy, bx, by;
        float scale = 1f;
        int[] box = new int[4];

        Mod(String id, String name, int tab, boolean hud, boolean movable, Setting[] settings) {
            this.id = id; this.name = name; this.tab = tab;
            this.hud = hud; this.movable = movable; this.settings = settings;
        }

        Setting s(String k) {
            for (Setting x : settings) if (x.key.equals(k)) return x;
            throw new IllegalArgumentException(k);
        }
        boolean b(String k) { return s(k).b(); }
        int i(String k) { return s(k).i(); }
    }

    static final List<Mod> MODS = new ArrayList<>();

    static Mod mod(String id, String name, int tab, boolean hud, boolean movable, boolean on, Setting... extra) {
        List<Setting> l = new ArrayList<>();
        if (hud) l.add(slider("bg", "Фон", 0, 100, 95));
        l.addAll(Arrays.asList(extra));
        Mod m = new Mod(id, name, tab, hud, movable, l.toArray(new Setting[0]));
        m.on = on;
        MODS.add(m);
        return m;
    }

    static final String[] COLORN = {"Белый", "Фиолетовый", "Красный", "Зелёный", "Голубой", "Жёлтый"};
    static final String[] FXN = {"Тотем", "Огонь", "Звёзды", "Сердца", "Крит", "Искры", "Душа"};
    static final ParticleEffect[] FX = {ParticleTypes.TOTEM_OF_UNDYING, ParticleTypes.FLAME, ParticleTypes.END_ROD,
            ParticleTypes.HEART, ParticleTypes.CRIT, ParticleTypes.ELECTRIC_SPARK, ParticleTypes.SOUL_FIRE_FLAME};

    // tab: 0 Visuals, 1 HUD, 2 Utilities
    static final Mod CROSSHAIR = mod("crosshair", "Прицел", 0, false, false, false,
            mode("style", "Стиль", 0, "Крест", "Точка", "Круг"),
            slider("size", "Размер", 1, 20, 5), slider("gap", "Зазор", 0, 10, 2),
            slider("thick", "Толщина", 1, 4, 1), bool("outline", "Контур", true),
            mode("color", "Цвет", 0, COLORN),
            bool("hitflash", "Цвет при ударе", true), mode("hitcolor", "Цвет удара", 2, COLORN));
    static final Mod WEATHER = mod("weather", "Погода", 0, false, false, false,
            mode("mode", "Тип", 0, "Дождь", "Гроза", "Ясно"), slider("power", "Сила", 10, 100, 100));
    static final Mod KILLFX = mod("killfx", "Эффект убийства", 0, false, false, false,
            mode("fx", "Эффект", 0, FXN), slider("count", "Частиц", 10, 80, 40));
    static final Mod JUMP = mod("jump", "Круги прыжка", 0, false, false, false,
            mode("fx", "Частицы", 2, FXN), slider("radius", "Радиус", 3, 20, 8));
    static final Mod TOTEMFX = mod("totemfx", "Эффект тотема", 0, false, false, false,
            mode("fx", "Эффект", 0, FXN), slider("count", "Частиц", 10, 80, 40));
    static final Mod HITFX = mod("hitfx", "Частицы удара", 0, false, false, false,
            mode("fx", "Эффект", 4, FXN), slider("count", "Частиц", 3, 30, 10));
    static final Mod AUTUMN = mod("autumn", "Осень", 0, false, false, false,
            mode("color", "Цвет", 3, "Оранжевый", "Красный", "Жёлтый", "Микс"), slider("amount", "Плотность", 1, 10, 4));
    static final Mod TRACERS = mod("tracers", "Трейсеры", 0, false, false, false,
            slider("range", "Дистанция", 10, 128, 64), mode("from", "Откуда", 0, "Центр", "Низ"),
            mode("color", "Цвет", 1, COLORN));
    static final Mod WATERMARK = mod("watermark", "Ватермарк", 1, true, false, true,
            bool("head", "Голова скина", false), bool("nick", "Ник", false));
    static final Mod INVENTORY = mod("inventory", "Инвентарь", 1, true, true, false);
    static final Mod ARMOR = mod("armor", "Броня", 1, true, true, false, bool("pct", "Проценты", true));
    static final Mod KEYS = mod("keys", "Клавиши", 1, true, true, false);
    static final Mod POTIONS = mod("potions", "Эффекты", 1, true, true, false);
    static final Mod TARGET = mod("target", "Цель", 1, true, true, false);
    static final Mod COOLDOWNS = mod("cooldowns", "Кулдауны", 1, true, true, false);
    static final Mod PICKUPS = mod("pickups", "Подбор", 1, true, true, false, slider("sec", "Секунд", 2, 10, 5));
    static final Mod HEAL = mod("heal", "Лечение", 1, true, true, false);
    static final Mod ITEMOV = mod("itemov", "Оверлей предметов", 1, false, false, false,
            bool("ench", "Подсветка чар", true), bool("dur", "Прочность", true), mode("color", "Цвет обводки", 1, COLORN));
    static final Mod ITEMHL = mod("itemhl", "Подсветка новых", 1, false, false, false,
            slider("sec", "Секунд", 1, 10, 3), mode("color", "Цвет", 5, COLORN));
    static final Mod FULLBRIGHT = mod("fullbright", "Фулбрайт", 2, false, false, false);

    static int bg(Mod m) { return ((int) m.s("bg").val * 255 / 100 << 24) | 0x17161C; }

    static Mod grabbed = null;
    static double grabX, grabY;
    static final Properties saved = new Properties();
    static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("nebulax.properties");

    static final Style UI = Style.EMPTY.withFont(new StyleSpriteSource.Font(Identifier.of("nebulax", "ui")));
    static Text t(String s) { return Text.literal(s).setStyle(UI); }

    static final int[] COLORS = {0xFFFFFFFF, PURPLE, 0xFFFF5555, 0xFF55FF55, 0xFF55FFFF, 0xFFFFFF55};

    // ---------- состояние ----------
    static class Pick {
        Item item; int count, age;
        Pick(Item item, int count) { this.item = item; this.count = count; }
    }
    static final List<Pick> PICKS = new ArrayList<>();
    static Map<Item, Integer> lastInv = null;
    static boolean fbOwn = false, wasGround = true;
    static int hitTicks = 0, targetTimer = 0;
    static LivingEntity lastTarget = null;
    static long tickCount = 0;
    static final Map<Item, Long> recent = new HashMap<>();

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

    static void toggle(DrawContext ctx, int x, int y, boolean on) {
        round(ctx, x, y, 18, 10, 5, on ? SW_ON : SW_OFF);
        round(ctx, x + (on ? 9 : 1), y + 1, 8, 8, 4, WHITE);
    }

    @Override
    public void onInitializeClient() {
        load();
        KeyBinding key = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Nebulax: меню", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, CAT));
        KeyBinding zoom = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Nebulax: зум", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_C, CAT));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (key.wasPressed()) client.setScreen(new Editor());
            var fov = client.options.getFov();
            if (zoom.isPressed() && client.currentScreen == null) {
                if (oldFov < 0) oldFov = fov.getValue();
                fov.setValue(30);
            } else if (oldFov >= 0) {
                fov.setValue(oldFov);
                oldFov = -1;
            }
            tickPickups(client);
            tickWorld(client);
            tickFx(client);
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(c -> {
            if (oldFov >= 0) c.options.getFov().setValue(oldFov);
        });
        ScreenEvents.AFTER_INIT.register((client, screen, sw, sh) -> {
            if (!(screen instanceof ChatScreen)) return;
            ScreenMouseEvents.allowMouseClick(screen).register((sc, click) -> {
                Mod m = at(click.x(), click.y());
                if (click.button() != 0 || m == null) return true;
                grabbed = m;
                grabX = click.x() - m.box[0];
                grabY = click.y() - m.box[1];
                return false;
            });
            ScreenEvents.afterRender(screen).register((sc, ctx, mx, my, delta) -> {
                if (grabbed == null) return;
                grabbed.ox = (int) (mx - grabX) - grabbed.bx;
                grabbed.oy = (int) (my - grabY) - grabbed.by;
            });
            ScreenMouseEvents.allowMouseRelease(screen).register((sc, click) -> {
                if (grabbed == null) return true;
                drop();
                return false;
            });
            ScreenMouseEvents.allowMouseScroll(screen).register((sc, mx, my, horizontal, vertical) -> {
                Mod m = at(mx, my);
                if (m == null) return true;
                m.scale = Math.max(0.5f, Math.min(2f, m.scale + (float) Math.signum(vertical) * 0.1f));
                save();
                return false;
            });
            ScreenEvents.remove(screen).register(sc -> drop());
        });
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (world.isClient() && entity instanceof LivingEntity le) {
                lastTarget = le;
                targetTimer = 80;
                hitTicks = 6;
                if (HITFX.on) burst(le.getX(), le.getBodyY(0.6), le.getZ(), HITFX.i("fx"), HITFX.i("count"), 0.25);
            }
            return ActionResult.PASS;
        });
        HudRenderCallback.EVENT.register((ctx, tick) -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (!mc.options.hudHidden && !(mc.currentScreen instanceof Editor)) draw(ctx);
        });
        HudElementRegistry.replaceElement(VanillaHudElements.CROSSHAIR, original -> (ctx, tick) -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (CROSSHAIR.on && mc.options.getPerspective().isFirstPerson()) {
                crosshair(ctx, ctx.getScaledWindowWidth() / 2, ctx.getScaledWindowHeight() / 2);
            } else {
                original.render(ctx, tick);
            }
        });
    }

    // ---------- тики ----------
    static void tickPickups(MinecraftClient c) {
        tickCount++;
        if (c.player == null) { lastInv = null; PICKS.clear(); return; }
        Map<Item, Integer> now = new HashMap<>();
        var inv = c.player.getInventory();
        for (int i = 0; i < inv.size(); i++) {
            ItemStack s = inv.getStack(i);
            if (!s.isEmpty()) now.merge(s.getItem(), s.getCount(), Integer::sum);
        }
        if (lastInv != null) {
            for (Map.Entry<Item, Integer> e : now.entrySet()) {
                int d = e.getValue() - lastInv.getOrDefault(e.getKey(), 0);
                if (d <= 0) continue;
                recent.put(e.getKey(), tickCount);
                if (!PICKUPS.on) continue;
                boolean merged = false;
                for (Pick p : PICKS) {
                    if (p.item == e.getKey() && p.age < 40) { p.count += d; p.age = 0; merged = true; break; }
                }
                if (!merged) {
                    PICKS.add(0, new Pick(e.getKey(), d));
                    if (PICKS.size() > 6) PICKS.remove(PICKS.size() - 1);
                }
            }
        }
        if (lastInv != null && TOTEMFX.on && c.currentScreen == null) {
            int prev = lastInv.getOrDefault(Items.TOTEM_OF_UNDYING, 0), cur = now.getOrDefault(Items.TOTEM_OF_UNDYING, 0);
            if (cur < prev && (c.player.hurtTime > 0 || c.player.getHealth() <= 4f)) {
                burst(c.player.getX(), c.player.getBodyY(0.5), c.player.getZ(), TOTEMFX.i("fx"), TOTEMFX.i("count"), 0.4);
            }
        }
        lastInv = now;
        int life = PICKUPS.i("sec") * 20;
        PICKS.removeIf(p -> ++p.age > life);
    }

    static void tickWorld(MinecraftClient c) {
        if (c.world != null && WEATHER.on) {
            float g = WEATHER.i("power") / 100f;
            int md = WEATHER.i("mode");
            c.world.setRainGradient(md == 2 ? 0f : g);
            c.world.setThunderGradient(md == 1 ? g : 0f);
        }
        if (c.player != null) {
            if (FULLBRIGHT.on) {
                if (!c.player.hasStatusEffect(StatusEffects.NIGHT_VISION)) {
                    c.player.addStatusEffect(new StatusEffectInstance(StatusEffects.NIGHT_VISION, StatusEffectInstance.INFINITE));
                    fbOwn = true;
                }
            } else if (fbOwn) {
                c.player.removeStatusEffect(StatusEffects.NIGHT_VISION);
                fbOwn = false;
            }
        }
    }

    static void burst(double x, double y, double z, int fx, int n, double spd) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null) return;
        for (int i = 0; i < n; i++) {
            double a = Math.random() * Math.PI * 2, b = (Math.random() - 0.5) * Math.PI;
            mc.world.addParticleClient(FX[fx], x, y, z,
                    Math.cos(a) * Math.cos(b) * spd, Math.sin(b) * spd + 0.05, Math.sin(a) * Math.cos(b) * spd);
        }
    }

    static void tickFx(MinecraftClient c) {
        if (hitTicks > 0) hitTicks--;
        if (c.player == null || c.world == null) { lastTarget = null; return; }
        if (lastTarget != null) {
            if (--targetTimer <= 0) {
                lastTarget = null;
            } else if (lastTarget.isDead() || lastTarget.getHealth() <= 0f) {
                if (KILLFX.on) burst(lastTarget.getX(), lastTarget.getBodyY(0.5), lastTarget.getZ(), KILLFX.i("fx"), KILLFX.i("count"), 0.35);
                lastTarget = null;
            }
        }
        boolean g = c.player.isOnGround();
        if (JUMP.on && wasGround && !g && c.player.getVelocity().y > 0.1) {
            double v = JUMP.i("radius") / 10.0 * 0.09;
            for (int i = 0; i < 36; i++) {
                double a = i * Math.PI / 18, cs = Math.cos(a), sn = Math.sin(a);
                c.world.addParticleClient(FX[JUMP.i("fx")], c.player.getX() + cs * 0.2, c.player.getY() + 0.05,
                        c.player.getZ() + sn * 0.2, cs * v, 0.01, sn * v);
            }
        }
        wasGround = g;
        if (AUTUMN.on) {
            int[] pal = {0xE8761A, 0xC0392B, 0xE6B800};
            int md = AUTUMN.i("color");
            for (int i = 0; i < AUTUMN.i("amount") * 2; i++) {
                int col = md == 3 ? pal[(int) (Math.random() * 3)] : pal[md];
                c.world.addParticleClient(new DustParticleEffect(col, 1.2f),
                        c.player.getX() + (Math.random() - 0.5) * 20, c.player.getY() + 1 + Math.random() * 6,
                        c.player.getZ() + (Math.random() - 0.5) * 20,
                        (Math.random() - 0.5) * 0.04, -0.06, (Math.random() - 0.5) * 0.04);
            }
        }
    }

    // Линии к игрокам: проекция на экран считается вручную по взгляду и FOV
    static void tracers(DrawContext ctx, MinecraftClient mc, int sw, int sh) {
        if (mc.world == null) return;
        double yaw = Math.toRadians(mc.player.getYaw()), pitch = Math.toRadians(mc.player.getPitch());
        double fx = -Math.sin(yaw) * Math.cos(pitch), fy = -Math.sin(pitch), fz = Math.cos(yaw) * Math.cos(pitch);
        double rx = -Math.cos(yaw), ry = 0, rz = -Math.sin(yaw);
        double ux = ry * fz - rz * fy, uy = rz * fx - rx * fz, uz = rx * fy - ry * fx;
        double tan = Math.tan(Math.toRadians(mc.options.getFov().getValue()) / 2), aspect = (double) sw / sh;
        double ex = mc.player.getX(), ey = mc.player.getEyeY(), ez = mc.player.getZ();
        int col = (0xCC << 24) | (COLORS[TRACERS.i("color")] & 0xFFFFFF);
        float ox = sw / 2f, oy = TRACERS.i("from") == 0 ? sh / 2f : sh;
        double range = TRACERS.i("range");
        for (var p : mc.world.getPlayers()) {
            if (p == mc.player) continue;
            double dx = p.getX() - ex, dy = p.getBodyY(0.5) - ey, dz = p.getZ() - ez;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist > range) continue;
            double z = dx * fx + dy * fy + dz * fz;
            if (z < 0.1) continue;
            double x = dx * rx + dy * ry + dz * rz, y = dx * ux + dy * uy + dz * uz;
            float sx = (float) (((x / (z * tan * aspect)) * 0.5 + 0.5) * sw);
            float sy = (float) ((0.5 - (y / (z * tan)) * 0.5) * sh);
            float ddx = sx - ox, ddy = sy - oy;
            int len = (int) Math.hypot(ddx, ddy);
            if (len < 1) continue;
            ctx.getMatrices().pushMatrix();
            ctx.getMatrices().translate(ox, oy);
            ctx.getMatrices().rotate((float) Math.atan2(ddy, ddx));
            ctx.fill(0, 0, len, 1, col);
            ctx.getMatrices().popMatrix();
            ctx.fill((int) sx - 2, (int) sy - 2, (int) sx + 3, (int) sy + 3, col);
            ctx.drawText(mc.textRenderer, t(Math.round(dist) + "м"), (int) sx + 5, (int) sy - 4, WHITE, false);
        }
    }

    // ---------- перетаскивание ----------
    static Mod at(double mx, double my) {
        for (Mod m : MODS) {
            if (!m.hud || !m.movable || !m.on || m.box[2] <= 0) continue;
            int[] b = m.box;
            if (mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3]) return m;
        }
        return null;
    }

    static void drop() {
        if (grabbed == null) return;
        grabbed.ox = grabbed.box[0] - grabbed.bx;
        grabbed.oy = grabbed.box[1] - grabbed.by;
        grabbed = null;
        save();
    }

    // Ставит элемент на место, не даёт уехать за экран и включает его масштаб
    static void begin(DrawContext ctx, Mod m, int x, int y, int w, int h) {
        float sc = m.movable ? m.scale : 1f;
        int ox = m.movable ? m.ox : 0, oy = m.movable ? m.oy : 0;
        int sw = Math.round(w * sc), sh = Math.round(h * sc);
        m.bx = x;
        m.by = y;
        int px = Math.max(0, Math.min(ctx.getScaledWindowWidth() - sw, x + ox));
        int py = Math.max(0, Math.min(ctx.getScaledWindowHeight() - sh, y + oy));
        m.box = new int[]{px, py, sw, sh};
        ctx.getMatrices().pushMatrix();
        ctx.getMatrices().translate(px, py);
        ctx.getMatrices().scale(sc, sc);
    }

    // ---------- отрисовка HUD ----------
    static void draw(DrawContext ctx) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return;
        int sw = ctx.getScaledWindowWidth(), sh = ctx.getScaledWindowHeight();
        boolean demo = mc.currentScreen instanceof Editor || mc.currentScreen instanceof ChatScreen;
        for (Mod m : MODS) Arrays.fill(m.box, 0);
        if (WATERMARK.on) watermark(ctx, mc, sw);
        if (INVENTORY.on) inventory(ctx, mc, sw, sh);
        if (ARMOR.on) armor(ctx, mc, sw, sh);
        if (KEYS.on) keys(ctx, mc, sh);
        if (POTIONS.on) potions(ctx, mc, demo);
        if (TARGET.on) target(ctx, mc, sw, sh, demo);
        if (COOLDOWNS.on) cooldowns(ctx, mc, sh, demo);
        if (PICKUPS.on) pickups(ctx, mc, sw, sh, demo);
        if (HEAL.on) heal(ctx, mc, sw, sh);
        if (TRACERS.on) tracers(ctx, mc, sw, sh);
        if (ITEMOV.on || ITEMHL.on) hotbar(ctx, mc, sw, sh);
    }

    static void watermark(DrawContext ctx, MinecraftClient mc, int sw) {
        boolean head = WATERMARK.b("head"), nickOn = WATERMARK.b("nick");
        PlayerListEntry entry = mc.getNetworkHandler() == null ? null
                : mc.getNetworkHandler().getPlayerListEntry(mc.player.getUuid());
        int ping = entry == null ? 0 : entry.getLatency();
        String ms = String.valueOf(ping), fps = String.valueOf(mc.getCurrentFps());
        String nick = mc.player.getName().getString();
        int msW = mc.textRenderer.getWidth(t(ms)), fpsW = mc.textRenderer.getWidth(t(fps));
        int msU = mc.textRenderer.getWidth(t(" ms")), fpsU = mc.textRenderer.getWidth(t(" FPS"));
        int nameW = mc.textRenderer.getWidth(t("nebulax.pro"));
        int nickW = nickOn ? mc.textRenderer.getWidth(t(nick)) : 0;
        int w = nameW + msW + msU + fpsW + fpsU + 68 + (nickOn ? nickW + 16 : 0);
        begin(ctx, WATERMARK, (sw - w) / 2, 6, w, 18);
        int x = 0, y = 0;
        round(ctx, x, y, w, 18, 9, bg(WATERMARK));
        if (head && entry != null) {
            PlayerSkinDrawer.draw(ctx, entry.getSkinTextures(), x + 5, y + 3, 12);
        } else {
            for (int i = 0; i < 10; i++) {
                int cx = x + 11, half = 2 + i / 2;
                if (i < 4) ctx.fill(cx - half, y + 4 + i, cx + half, y + 5 + i, PURPLE);
                else {
                    ctx.fill(cx - half, y + 4 + i, cx - half + 3, y + 5 + i, PURPLE);
                    ctx.fill(cx + half - 3, y + 4 + i, cx + half, y + 5 + i, PURPLE);
                }
            }
        }
        int grey = 0xFFA5A3B4, line = 0xFF34333C;
        ctx.fill(x + 22, y + 5, x + 23, y + 13, line);
        int tx = x + 30;
        ctx.drawText(mc.textRenderer, t("nebulax.pro"), tx, y + 5, WHITE, false);
        tx += nameW + 7;
        if (nickOn) {
            ctx.fill(tx, y + 5, tx + 1, y + 13, line);
            tx += 8;
            ctx.drawText(mc.textRenderer, t(nick), tx, y + 5, WHITE, false);
            tx += nickW + 7;
        }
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
        begin(ctx, INVENTORY, sw / 2 - 83, sh - 115, 166, 56);
        round(ctx, 0, 0, 166, 56, 6, bg(INVENTORY));
        for (int i = 0; i < 27; i++) {
            item(ctx, mc.player.getInventory().getStack(i + 9), 2 + i % 9 * 18, 2 + i / 9 * 18);
        }
        ctx.getMatrices().popMatrix();
    }

    static void armor(DrawContext ctx, MinecraftClient mc, int sw, int sh) {
        begin(ctx, ARMOR, sw / 2 + 122, sh - 80, 44, 76);
        round(ctx, 0, 0, 44, 76, 6, bg(ARMOR));
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (int i = 0; i < 4; i++) {
            ItemStack s = mc.player.getEquippedStack(slots[i]);
            item(ctx, s, 3, 3 + i * 18);
            if (ARMOR.b("pct") && !s.isEmpty() && s.isDamageable()) {
                int left = 100 * (s.getMaxDamage() - s.getDamage()) / s.getMaxDamage();
                ctx.drawText(mc.textRenderer, t(left + "%"), 21, 7 + i * 18, WHITE, true);
            }
        }
        ctx.getMatrices().popMatrix();
    }

    static void keys(DrawContext ctx, MinecraftClient mc, int sh) {
        begin(ctx, KEYS, 6, sh / 2 - 39, 62, 78);
        round(ctx, 0, 0, 62, 78, 6, bg(KEYS));
        GameOptions o = mc.options;
        key(ctx, mc, "W", 22, 4, 18, 18, o.forwardKey.isPressed());
        key(ctx, mc, "A", 2, 24, 18, 18, o.leftKey.isPressed());
        key(ctx, mc, "S", 22, 24, 18, 18, o.backKey.isPressed());
        key(ctx, mc, "D", 42, 24, 18, 18, o.rightKey.isPressed());
        key(ctx, mc, "ЛКМ", 2, 44, 28, 18, o.attackKey.isPressed());
        key(ctx, mc, "ПКМ", 32, 44, 28, 18, o.useKey.isPressed());
        key(ctx, mc, "", 2, 64, 58, 10, o.jumpKey.isPressed());
        ctx.getMatrices().popMatrix();
    }

    static void key(DrawContext ctx, MinecraftClient mc, String label, int x, int y, int w, int h, boolean down) {
        round(ctx, x, y, w, h, 4, down ? SW_ON : CARD_ON);
        if (label.isEmpty()) return;
        int tw = mc.textRenderer.getWidth(t(label));
        ctx.drawText(mc.textRenderer, t(label), x + (w - tw) / 2, y + (h - 8) / 2, WHITE, false);
    }

    static String time(int sec) { return (sec / 60) + ":" + (sec % 60 < 10 ? "0" : "") + (sec % 60); }

    static void potions(DrawContext ctx, MinecraftClient mc, boolean demo) {
        List<String> left = new ArrayList<>(), right = new ArrayList<>();
        List<Integer> cols = new ArrayList<>();
        for (StatusEffectInstance e : mc.player.getStatusEffects()) {
            if (FULLBRIGHT.on && e.getEffectType().equals(StatusEffects.NIGHT_VISION)) continue;
            StatusEffect se = e.getEffectType().value();
            String n = se.getName().getString();
            if (e.getAmplifier() > 0) n += " " + (e.getAmplifier() + 1);
            left.add(n);
            right.add(e.isInfinite() ? "--" : time(e.getDuration() / 20));
            cols.add(se.isBeneficial() ? WHITE : 0xFFFF6B6B);
        }
        if (left.isEmpty() && demo) {
            left.add("Скорость 2"); right.add("1:30"); cols.add(WHITE);
            left.add("Слабость"); right.add("0:12"); cols.add(0xFFFF6B6B);
        }
        if (left.isEmpty()) return;
        int lw = 0, rw = 0;
        for (int i = 0; i < left.size(); i++) {
            lw = Math.max(lw, mc.textRenderer.getWidth(t(left.get(i))));
            rw = Math.max(rw, mc.textRenderer.getWidth(t(right.get(i))));
        }
        int w = lw + rw + 20, h = left.size() * 12 + 6;
        begin(ctx, POTIONS, 6, 6, w, h);
        round(ctx, 0, 0, w, h, 6, bg(POTIONS));
        for (int i = 0; i < left.size(); i++) {
            ctx.drawText(mc.textRenderer, t(left.get(i)), 5, 4 + i * 12, cols.get(i), false);
            int tw = mc.textRenderer.getWidth(t(right.get(i)));
            ctx.drawText(mc.textRenderer, t(right.get(i)), w - 5 - tw, 4 + i * 12, GREY, false);
        }
        ctx.getMatrices().popMatrix();
    }

    static void target(DrawContext ctx, MinecraftClient mc, int sw, int sh, boolean demo) {
        LivingEntity tg = mc.targetedEntity instanceof LivingEntity le ? le : null;
        if (tg == null && !demo) return;
        String name = tg == null ? "Steve" : tg.getName().getString();
        float hp = tg == null ? 20f : tg.getHealth();
        float max = tg == null ? 20f : Math.max(1f, tg.getMaxHealth());
        String hs = String.valueOf(Math.round(hp * 10) / 10.0);
        int nameW = mc.textRenderer.getWidth(t(name)), hsW = mc.textRenderer.getWidth(t(hs));
        int w = Math.max(110, nameW + hsW + 20);
        begin(ctx, TARGET, sw / 2 - w / 2, sh / 2 + 20, w, 26);
        round(ctx, 0, 0, w, 26, 6, bg(TARGET));
        ctx.drawText(mc.textRenderer, t(name), 6, 4, WHITE, false);
        ctx.drawText(mc.textRenderer, t(hs), w - 6 - hsW, 4, GREY, false);
        round(ctx, 6, 16, w - 12, 4, 2, 0xFF33303F);
        int fill = Math.max(4, Math.round((w - 12) * Math.min(1f, hp / max)));
        round(ctx, 6, 16, fill, 4, 2, hp / max < 0.3f ? 0xFFFF5555 : PURPLE);
        ctx.getMatrices().popMatrix();
    }

    static void cooldowns(DrawContext ctx, MinecraftClient mc, int sh, boolean demo) {
        List<ItemStack> stacks = new ArrayList<>();
        List<Float> progs = new ArrayList<>();
        List<Item> seen = new ArrayList<>();
        List<ItemStack> src = new ArrayList<>();
        for (int i = 0; i < 9; i++) src.add(mc.player.getInventory().getStack(i));
        src.add(mc.player.getOffHandStack());
        for (ItemStack s : src) {
            if (s.isEmpty() || seen.contains(s.getItem())) continue;
            float p = mc.player.getItemCooldownManager().getCooldownProgress(s, 0f);
            if (p > 0f) { seen.add(s.getItem()); stacks.add(s); progs.add(p); }
        }
        if (stacks.isEmpty() && demo) { stacks.add(new ItemStack(Items.ENDER_PEARL)); progs.add(0.6f); }
        if (stacks.isEmpty()) return;
        int w = 84, h = stacks.size() * 18 + 4;
        begin(ctx, COOLDOWNS, 6, sh - 90, w, h);
        round(ctx, 0, 0, w, h, 6, bg(COOLDOWNS));
        for (int i = 0; i < stacks.size(); i++) {
            int y = 2 + i * 18;
            ctx.drawItem(stacks.get(i), 2, y);
            round(ctx, 22, y + 6, 36, 4, 2, 0xFF33303F);
            round(ctx, 22, y + 6, Math.max(4, Math.round(36 * progs.get(i))), 4, 2, PURPLE);
            ctx.drawText(mc.textRenderer, t(Math.round(progs.get(i) * 100) + "%"), 62, y + 4, WHITE, false);
        }
        ctx.getMatrices().popMatrix();
    }

    static void pickups(DrawContext ctx, MinecraftClient mc, int sw, int sh, boolean demo) {
        List<Item> items = new ArrayList<>();
        List<String> texts = new ArrayList<>();
        for (Pick p : PICKS) {
            items.add(p.item);
            texts.add("+" + p.count + " " + p.item.getName().getString());
        }
        if (items.isEmpty() && demo) { items.add(Items.DIAMOND); texts.add("+3 " + Items.DIAMOND.getName().getString()); }
        if (items.isEmpty()) return;
        int tw = 0;
        for (String s : texts) tw = Math.max(tw, mc.textRenderer.getWidth(t(s)));
        int w = tw + 32, h = items.size() * 18 + 4;
        begin(ctx, PICKUPS, sw - w - 6, sh / 2 - h / 2, w, h);
        round(ctx, 0, 0, w, h, 6, bg(PICKUPS));
        for (int i = 0; i < items.size(); i++) {
            int y = 2 + i * 18;
            ctx.drawItem(new ItemStack(items.get(i)), 2, y);
            ctx.drawText(mc.textRenderer, t(texts.get(i)), 22, y + 5, WHITE, false);
        }
        ctx.getMatrices().popMatrix();
    }

    static void heal(DrawContext ctx, MinecraftClient mc, int sw, int sh) {
        Item[] list = {Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE, Items.TOTEM_OF_UNDYING};
        begin(ctx, HEAL, sw / 2 - 53, sh - 62, 106, 22);
        round(ctx, 0, 0, 106, 22, 6, bg(HEAL));
        var inv = mc.player.getInventory();
        for (int n = 0; n < list.length; n++) {
            int count = 0;
            for (int i = 0; i < inv.size(); i++) {
                ItemStack s = inv.getStack(i);
                if (s.getItem() == list[n]) count += s.getCount();
            }
            ctx.drawItem(new ItemStack(list[n]), 3 + n * 34, 3);
            ctx.drawText(mc.textRenderer, t(String.valueOf(count)), 21 + n * 34, 7, count > 0 ? WHITE : GREY, false);
        }
        ctx.getMatrices().popMatrix();
    }

    static void item(DrawContext ctx, ItemStack s, int x, int y) {
        if (s.isEmpty()) return;
        ctx.drawItem(s, x, y);
        ctx.drawStackOverlay(MinecraftClient.getInstance().textRenderer, s, x, y);
    }

    static void outline(DrawContext ctx, int x, int y, int w, int h, int col) {
        ctx.fill(x, y, x + w, y + 1, col);
        ctx.fill(x, y + h - 1, x + w, y + h, col);
        ctx.fill(x, y + 1, x + 1, y + h - 1, col);
        ctx.fill(x + w - 1, y + 1, x + w, y + h - 1, col);
    }

    // Обводка зачарованных, прочность и подсветка только что подобранных предметов на хотбаре
    static void hotbar(DrawContext ctx, MinecraftClient mc, int sw, int sh) {
        for (int i = 0; i < 9; i++) {
            ItemStack s = mc.player.getInventory().getStack(i);
            if (s.isEmpty()) continue;
            int x = sw / 2 - 88 + i * 20, y = sh - 19;
            if (ITEMOV.on) {
                if (ITEMOV.b("ench") && s.hasEnchantments()) {
                    outline(ctx, x - 1, y - 1, 18, 18, 0xB0000000 | (COLORS[ITEMOV.i("color")] & 0xFFFFFF));
                }
                if (ITEMOV.b("dur") && s.isDamageable()) {
                    int left = 100 * (s.getMaxDamage() - s.getDamage()) / s.getMaxDamage();
                    int col = left > 50 ? 0xFF55FF55 : left > 20 ? 0xFFFFFF55 : 0xFFFF5555;
                    ctx.drawText(mc.textRenderer, t(left + "%"), x, y + 8, col, true);
                }
            }
            if (ITEMHL.on) {
                Long at = recent.get(s.getItem());
                if (at != null && (tickCount - at) / 20.0 < ITEMHL.i("sec")) {
                    int a = 0x50 + (int) (Math.abs(Math.sin(tickCount / 5.0)) * 0xA0);
                    int rgb = COLORS[ITEMHL.i("color")] & 0xFFFFFF;
                    ctx.fill(x, y, x + 16, y + 16, ((a / 3) << 24) | rgb);
                    outline(ctx, x - 1, y - 1, 18, 18, (a << 24) | rgb);
                }
            }
        }
    }

    // ---------- прицел ----------
    static void crosshair(DrawContext ctx, int cx, int cy) {
        Mod m = CROSSHAIR;
        int style = m.i("style"), size = m.i("size"), gap = m.i("gap"), th = m.i("thick");
        boolean out = m.b("outline");
        int col = COLORS[m.i("color")];
        if (m.b("hitflash") && hitTicks > 0) col = COLORS[m.i("hitcolor")];
        if (style == 2) {
            int r = size + gap + 2;
            for (int pass = 0; pass < 2; pass++) {
                if (pass == 0 && !out) continue;
                for (int a = 0; a < 48; a++) {
                    int px = cx + (int) Math.round(r * Math.cos(a * Math.PI / 24));
                    int py = cy + (int) Math.round(r * Math.sin(a * Math.PI / 24));
                    if (pass == 0) ctx.fill(px - 1, py - 1, px + th + 1, py + th + 1, 0xFF000000);
                    else ctx.fill(px, py, px + th, py + th, col);
                }
            }
            return;
        }
        int[][] rects;
        int y0 = cy - th / 2, y1 = y0 + th, x0 = cx - th / 2, x1 = x0 + th;
        if (style == 0) {
            rects = new int[][]{
                    {cx - gap - size, y0, cx - gap, y1}, {cx + gap, y0, cx + gap + size, y1},
                    {x0, cy - gap - size, x1, cy - gap}, {x0, cy + gap, x1, cy + gap + size}};
        } else {
            int r = Math.max(1, size / 4);
            rects = new int[][]{{cx - r, cy - r, cx + r, cy + r}};
        }
        if (out) for (int[] r : rects) ctx.fill(r[0] - 1, r[1] - 1, r[2] + 1, r[3] + 1, 0xFF000000);
        for (int[] r : rects) ctx.fill(r[0], r[1], r[2], r[3], col);
    }

    // ---------- конфиг ----------
    static void load() {
        try (InputStream in = Files.newInputStream(FILE)) {
            saved.load(in);
            for (Mod m : MODS) {
                m.on = Boolean.parseBoolean(saved.getProperty(m.id + ".on", String.valueOf(m.on)));
                m.ox = Integer.parseInt(saved.getProperty(m.id + ".x", "0"));
                m.oy = Integer.parseInt(saved.getProperty(m.id + ".y", "0"));
                m.scale = Float.parseFloat(saved.getProperty(m.id + ".s", "1"));
                for (Setting s : m.settings) {
                    s.val = Double.parseDouble(saved.getProperty(m.id + "." + s.key, String.valueOf(s.val)));
                }
            }
        } catch (IOException | NumberFormatException ignored) {
        }
        for (Mod m : MODS) {
            if (!m.movable) { m.ox = 0; m.oy = 0; m.scale = 1f; }
        }
    }

    static void save() {
        for (Mod m : MODS) {
            saved.setProperty(m.id + ".on", String.valueOf(m.on));
            saved.setProperty(m.id + ".x", String.valueOf(m.ox));
            saved.setProperty(m.id + ".y", String.valueOf(m.oy));
            saved.setProperty(m.id + ".s", String.valueOf(m.scale));
            for (Setting s : m.settings) saved.setProperty(m.id + "." + s.key, String.valueOf(s.val));
        }
        try (OutputStream out = Files.newOutputStream(FILE)) {
            saved.store(out, "Nebulax");
        } catch (IOException ignored) {
        }
    }

    // ---------- меню ----------
    static int rowH(Setting s) { return s.type == 1 ? 26 : 16; }

    static int[] rowYs(Mod m) {
        int[] ys = new int[m.settings.length];
        int y = 22;
        for (int i = 0; i < ys.length; i++) { ys[i] = y; y += rowH(m.settings[i]); }
        return ys;
    }

    static int panelH(Mod m) {
        int h = 26;
        for (Setting s : m.settings) h += rowH(s);
        return h + (m == CROSSHAIR ? 46 : 0);
    }

    static class Editor extends Screen {
        private static final int W = 280, H = 176, SP = 130;
        private int tab = 1, dragged = -1;
        private Mod settingsMod, dragMod;
        private Setting sliding;
        private double restX, restY;

        Editor() {
            super(Text.literal("Nebulax"));
        }

        private int left() { return width / 2 - W / 2 + 70; }
        private int top() { return height / 2 - H / 2; }
        private int spY(Mod m) { return Math.max(2, Math.min(top(), height - panelH(m) - 2)); }
        private List<Mod> list() {
            List<Mod> l = new ArrayList<>();
            for (Mod m : MODS) if (m.tab == tab) l.add(m);
            return l;
        }
        private static boolean in(double mx, double my, int x, int y, int w, int h) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }

        @Override
        public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
            draw(ctx);
            int x = left(), y = top();
            round(ctx, x, y, W, H, 10, PANEL);
            for (int i = 0; i < 6; i++) {
                ctx.fill(x + 12 - i, y + 7 + i, x + 14 - i, y + 8 + i, PURPLE);
                ctx.fill(x + 12 + i, y + 7 + i, x + 14 + i, y + 8 + i, PURPLE);
            }
            for (int k = 0; k < 3; k++) {
                ctx.drawText(textRenderer, t(TABS[k]), x + 28 + k * 52, y + 7, k == tab ? WHITE : GREY, false);
            }
            List<Mod> list = list();
            if (list.isEmpty()) ctx.drawText(textRenderer, t("Скоро будут функции"), x + 8, y + 30, GREY, false);
            for (int n = 0; n < list.size(); n++) {
                Mod m = list.get(n);
                int rx = x + 6 + n % 2 * 134, ry = y + 24 + n / 2 * 24;
                round(ctx, rx, ry, 130, 20, 6, m.on ? CARD_ON : CARD_OFF);
                ctx.drawText(textRenderer, t(m.name), rx + 6, ry + 6, m.on ? WHITE : GREY, false);
                if (m.settings.length > 0) {
                    ctx.drawText(textRenderer, t("..."), rx + 90, ry + 3, settingsMod == m ? PURPLE : WHITE, false);
                }
                toggle(ctx, rx + 108, ry + 5, m.on);
            }
            if (settingsMod != null) renderSettings(ctx, x - SP - 4, spY(settingsMod));
        }

        private void renderSettings(DrawContext ctx, int sx, int sy) {
            Mod m = settingsMod;
            round(ctx, sx, sy, SP, panelH(m), 8, PANEL);
            ctx.drawText(textRenderer, t(m.name), sx + 8, sy + 7, WHITE, false);
            int[] ys = rowYs(m);
            for (int i = 0; i < m.settings.length; i++) {
                Setting s = m.settings[i];
                int ry = sy + ys[i];
                if (s.type == 0) {
                    ctx.drawText(textRenderer, t(s.label), sx + 8, ry + 1, s.b() ? WHITE : GREY, false);
                    toggle(ctx, sx + 104, ry, s.b());
                } else if (s.type == 1) {
                    ctx.drawText(textRenderer, t(s.label + ": " + s.i()), sx + 8, ry + 1, PURPLE, false);
                    ctx.fill(sx + 8, ry + 16, sx + 122, ry + 18, SW_OFF);
                    int k = sx + 8 + (int) ((s.val - s.min) / (s.max - s.min) * 114);
                    ctx.fill(sx + 8, ry + 16, k, ry + 18, PURPLE);
                    ctx.fill(k - 2, ry + 13, k + 3, ry + 21, WHITE);
                } else {
                    String v = s.modes[s.i()];
                    ctx.drawText(textRenderer, t(s.label), sx + 8, ry + 1, GREY, false);
                    ctx.drawText(textRenderer, t(v), sx + 122 - textRenderer.getWidth(t(v)), ry + 1, PURPLE, false);
                }
            }
            if (m == CROSSHAIR) {
                int py = sy + panelH(m) - 46;
                round(ctx, sx + 8, py, 114, 40, 6, CARD_OFF);
                crosshair(ctx, sx + 65, py + 20);
            }
        }

        private void slide(double mx) {
            double v = sliding.min + (mx - (left() - SP - 4 + 8)) / 114.0 * (sliding.max - sliding.min);
            sliding.val = Math.round(Math.max(sliding.min, Math.min(sliding.max, v)));
        }

        @Override
        public boolean mouseClicked(Click click, boolean doubled) {
            double mx = click.x(), my = click.y();
            if (click.button() != 0) return false;
            int x = left(), y = top();
            if (settingsMod != null && in(mx, my, x - SP - 4, spY(settingsMod), SP, panelH(settingsMod))) {
                int[] ys = rowYs(settingsMod);
                int spy = spY(settingsMod);
                for (int i = 0; i < ys.length; i++) {
                    Setting s = settingsMod.settings[i];
                    if (!in(mx, my, x - SP - 4, spy + ys[i] - 2, SP, rowH(s))) continue;
                    if (s.type == 0) s.val = s.b() ? 0 : 1;
                    else if (s.type == 1) { sliding = s; slide(mx); }
                    else s.val = (s.i() + 1) % s.modes.length;
                    save();
                    break;
                }
                return true;
            }
            if (in(mx, my, x, y, W, H)) {
                for (int k = 0; k < 3; k++) {
                    if (in(mx, my, x + 28 + k * 52, y + 3, 50, 16)) {
                        tab = k;
                        settingsMod = null;
                    }
                }
                List<Mod> list = list();
                for (int n = 0; n < list.size(); n++) {
                    Mod m = list.get(n);
                    int rx = x + 6 + n % 2 * 134, ry = y + 24 + n / 2 * 24;
                    if (!in(mx, my, rx, ry, 130, 20)) continue;
                    if (m.settings.length > 0 && mx >= rx + 86 && mx < rx + 104) {
                        settingsMod = settingsMod == m ? null : m;
                    } else {
                        m.on = !m.on;
                        save();
                    }
                }
                return true;
            }
            Mod g = at(mx, my);
            if (g != null) {
                dragMod = g;
                restX = 0;
                restY = 0;
                return true;
            }
            return false;
        }

        @Override
        public boolean mouseDragged(Click click, double dx, double dy) {
            if (sliding != null) {
                slide(click.x());
                return true;
            }
            if (dragMod == null) return false;
            restX += dx;
            restY += dy;
            dragMod.ox += (int) restX;
            dragMod.oy += (int) restY;
            restX -= (int) restX;
            restY -= (int) restY;
            return true;
        }

        @Override
        public boolean mouseReleased(Click click) {
            if (dragMod != null) {
                dragMod.ox = dragMod.box[0] - dragMod.bx;
                dragMod.oy = dragMod.box[1] - dragMod.by;
                save();
            }
            if (sliding != null) save();
            dragMod = null;
            sliding = null;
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
