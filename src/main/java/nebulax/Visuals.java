package delvia;

import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.Decoder;
import javazoom.jl.decoder.Header;
import javazoom.jl.decoder.SampleBuffer;
import delvia.mixin.HandledScreenAccessor;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.entity.state.ItemEntityRenderState;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import java.io.BufferedInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Additional visuals and HUD indicators. */
public class Visuals {
    static final String[] AUTO = {"Auto", "White", "Amber", "Red", "Green", "Aqua", "Yellow", "Pink", "Orange", "Blue", "Lime"};

    // ---------- new modules ----------
    static final Delvia.Mod HITCOLOR = Delvia.mod("hitcolor", "Hit Color", 0, false, false, false,
            color("color", "Color", 2), sl("power", "Opacity", 5, 90, 30));
    static final Delvia.Mod ARMORCOLOR = Delvia.mod("armorcolor", "Armor Color", 0, false, false, false,
            md("mode", "Mode", 0, "Solid", "Gradient", "Rainbow"), color("color", "Color", 1), color("color2", "Color 2", 4),
            sl("speed", "Speed", 10, 300, 100));
    static final Delvia.Mod ENCHANT = Delvia.mod("enchant", "Custom Enchant", 0, false, false, false,
            color("color", "Color", 1), color("color2", "Color 2", 4), bl("grad", "Gradient", true), sl("glow", "Glow", 20, 250, 120));
    static final Delvia.Mod FOG = Delvia.mod("fogblur", "Fog Blur", 0, false, false, false,
            md("color", "Color", 0, AUTO), sl("power", "Strength", 5, 100, 40), sl("height", "Density", 5, 60, 25),
            sl("dist", "Distance", -30, 30, 0));
    static final Delvia.Mod ITEMPHYS = Delvia.mod("itemphys", "Item Physics", 0, false, false, false,
            md("fall", "Falling", 0, "Tumble", "Flat", "Upright"), sl("spin", "Rotation", 0, 300, 100),
            sl("bounce", "Bounce", 0, 100, 40), sl("friction", "Friction", 10, 100, 50));
    static final Delvia.Mod COMBO = Delvia.mod("combo", "Hit Counter", 1, true, true, false,
            md("style", "Style", 0, "Big", "Compact", "Minimal"), color("color", "Color", 1), color("color2", "Color 2", 6),
            sl("window", "Window, s", 1, 10, 3), bl("miss", "Reset on miss", true));
    static final Delvia.Mod TOTEMS = Delvia.mod("totemtrack", "Totem Tracker", 1, true, true, false,
            sl("sec", "Seconds", 5, 120, 30), sl("rows", "Lines", 1, 10, 5),
            md("format", "Format", 0, "Name x2", "Name: 2 totems", "Compact"), bl("self", "Show me", true));
    static final Delvia.Mod SHULKER = Delvia.mod("shulker", "Shulker Preview", 1, false, false, false,
            bl("counts", "Show counts", true), bl("world", "Dropped boxes", true), bl("held", "Held box", false),
            md("frame", "Frame", 1, "None", "Line", "Glow"), color("color", "Color", 1), sl("alpha", "Background", 0, 100, 85));

    static final Delvia.Mod COLORFX = Delvia.mod("colorfx", "Color Correction", 0, false, false, false,
            color("color", "Tint color", 1), sl("tint", "Tint, %", 0, 100, 0), sl("hue", "Hue shift", 0, 360, 0),
            sl("temp", "Temperature", -50, 50, 0), sl("bright", "Brightness", -50, 50, 0),
            sl("contrast", "Contrast", -50, 50, 0), sl("sat", "Desaturate, %", 0, 100, 0));

    private static Delvia.Setting sl(String k, String l, double a, double b, double d) { return Delvia.slider(k, l, a, b, d); }
    private static Delvia.Setting bl(String k, String l, boolean d) { return Delvia.bool(k, l, d); }
    private static Delvia.Setting md(String k, String l, int d, String... m) { return Delvia.mode(k, l, d, m); }
    private static Delvia.Setting color(String k, String l, int d) { return Delvia.mode(k, l, d, Delvia.COLORN); }

    static void more(Delvia.Mod m, Delvia.Setting... s) {
        Delvia.Setting[] r = Arrays.copyOf(m.settings, m.settings.length + s.length);
        System.arraycopy(s, 0, r, m.settings.length, s.length);
        m.settings = r;
    }

    // ---------- init (must run before the config is loaded) ----------
    static final Path SOUNDS = FabricLoader.getInstance().getConfigDir().resolve("delvia_sounds");

    static void init() {
        more(Delvia.KILLFX, md("style", "Animation", 0, "Burst", "Nova", "Pillar", "Spiral", "Lightning", "Soul"),
                color("color", "Color", 1), color("color2", "Color 2", 4), sl("size", "Size", 50, 200, 100), sl("time", "Time, 0.1s", 5, 40, 12));
        more(Delvia.TOTEMFX, md("style", "Visual", 0, "Nova", "Helix", "Angel", "Rings", "Shatter"),
                color("color", "Color", 5), color("color2", "Color 2", 3), sl("power", "Intensity", 1, 10, 5),
                bl("flash", "Screen flash", true), bl("all", "All players", true), bl("mp3", "Custom MP3", false), sl("vol", "Volume", 0, 100, 70));
        more(Delvia.HITFX, md("shape", "Shape", 0, "Glow", "Stars", "Hearts", "Shards"), md("color", "Color", 0, AUTO),
                sl("alpha", "Opacity", 10, 100, 100), sl("size", "Size", 50, 250, 100));
        more(Delvia.JUMP, md("style", "Style", 0, "Ring", "Double", "Disc", "Star"), md("color", "Color", 0, AUTO),
                color("color2", "Color 2", 4), sl("time", "Time, 0.1s", 3, 30, 7), sl("width", "Thickness", 1, 8, 2),
                md("fade", "Fade", 0, "Linear", "Smooth", "Late"));
        more(Delvia.TARGETESP, color("color2", "Color 2", 4), sl("size", "Size", 50, 200, 100), sl("height", "Height, %", 0, 100, 50),
                sl("width", "Thickness", 1, 8, 3), sl("speed", "Speed", 20, 300, 100), sl("glow", "Glow", 0, 100, 50),
                bl("grad", "Gradient", true), bl("pulse", "Breathing", true), bl("bob", "Float up and down", true), bl("spin", "Rotation", true));
        more(Delvia.TRAILS, md("mode", "Mode", 0, "Ribbon", "Echo", "Particles", "Lines"), color("color2", "Color 2", 4),
                sl("life", "Length, 0.1s", 3, 40, 14), sl("width", "Height, %", 10, 100, 55), sl("glow", "Glow", 0, 100, 50),
                sl("gravity", "Gravity", -10, 10, 0), sl("wave", "Wave", 0, 10, 0), md("tex", "Texture", 0, "Soft", "Solid", "Striped"));
        more(Delvia.WORLDPART, md("color", "Color", 0, AUTO), sl("speed", "Speed", 20, 300, 100), sl("size", "Size", 50, 300, 100),
                bl("turb", "Turbulence", false));
        more(Delvia.AUTUMN, sl("size", "Size", 50, 250, 100), sl("wind", "Wind", 0, 100, 25), sl("speed", "Speed", 30, 250, 100),
                sl("tint", "Warm tint", 0, 60, 12));
        more(Extras.WEATHER, md("tone", "Color", 0, AUTO));
        more(Extras.BODYGLOW, md("mode", "Mode", 0, "Soft", "Outline", "Aura", "Pulse"), color("color2", "Color 2", 4),
                sl("power", "Glow", 10, 100, 60));
        more(Extras.HITRANGE, bl("circle", "Circle", true), md("who", "Circle for", 0, "Me", "Others", "All"),
                sl("radius", "Radius, 0.1", 20, 60, 30), sl("width", "Thickness", 1, 8, 2), sl("opacity", "Opacity", 10, 100, 80),
                color("in", "In range", 3), color("out", "Out of range", 2));
        more(Delvia.VIEW, md("swing", "Swing", 0, "Vanilla", "Smooth", "Block", "Spin", "Stab", "None"),
                sl("sspeed", "Swing speed", 50, 200, 100), sl("samp", "Swing power", 20, 200, 100),
                sl("rx", "Tilt X", -90, 90, 0), sl("ry", "Tilt Y", -90, 90, 0), sl("rz", "Tilt Z", -90, 90, 0),
                bl("hglow", "Hand glow", false), color("hcolor", "Glow color", 1),
                sl("mz", "Main Z", -200, 200, 0), sl("oz", "Off Z", -200, 200, 0),
                sl("mrx", "Main tilt X", -180, 180, 0), sl("mry", "Main tilt Y", -180, 180, 0), sl("mrz", "Main tilt Z", -180, 180, 0),
                sl("orx", "Off tilt X", -180, 180, 0), sl("ory", "Off tilt Y", -180, 180, 0), sl("orz", "Off tilt Z", -180, 180, 0),
                md("shader", "Shader", 0, "Off", "Web", "Pulse", "Energy", "Waves", "Gradient"), color("hcolor2", "Shader color 2", 4),
                sl("hspeed", "Shader speed", 20, 300, 100), sl("hpower", "Shader power", 10, 100, 60));
        more(Delvia.PREDICT, sl("width", "Thickness", 1, 8, 2), bl("grad", "Gradient", false), color("color2", "Color 2", 6),
                bl("glow", "Glow", true), bl("eta", "Flight time", true));
        more(Extras.ARROWTAG, bl("landed", "Landed arrows", true),
                md("format", "Format", 0, "Name 12m", "Name", "12m", "[Name] 12m"), bl("back", "Background", true));
        more(Delvia.LOWHP, bl("heart", "Heart", true), color("color", "Color", 2), sl("power", "Pulse", 1, 10, 5),
                sl("x", "Heart X, %", 5, 95, 50), sl("y", "Heart Y, %", 5, 95, 68),
                md("sound", "Sound", 1, "Off", "Heartbeat", "MP3"), sl("vol", "Volume", 0, 100, 60));
        more(Delvia.ARMOR, md("dir", "Layout", 0, "Vertical", "Horizontal"), md("text", "Text", 0, "Percent", "Durability", "Bar"),
                md("tone", "Color", 0, AUTO));
        more(Delvia.INVENTORY, md("frame", "Frame", 0, "None", "Line", "Glow"), color("color", "Color", 1));
        more(Delvia.CROSSHAIR, bl("dot", "Center dot", false), sl("dotsize", "Dot size", 1, 6, 2));
        more(Delvia.KEYBINDS, md("filter", "Show", 0, "All", "Active", "Bound"), md("font", "Font", 0, "Delvia", "Large"));
        more(Delvia.PICKUPS, sl("rows", "Lines", 1, 12, 6), md("format", "Format", 0, "+3 Name", "Name x3", "+3"));

        String[][] ru = {{"Hit Color", "Цвет урона"}, {"Armor Color", "Цвет брони"}, {"Custom Enchant", "Свои чары"},
                {"Fog Blur", "Мягкий туман"}, {"Item Physics", "Физика предметов"}, {"Hit Counter", "Счётчик ударов"},
                {"Totem Tracker", "Трекер тотемов"}, {"Shulker Preview", "Просмотр шалкера"}, {"Opacity", "Прозрачность"},
                {"Color 2", "Цвет 2"}, {"Speed", "Скорость"}, {"Gradient", "Градиент"}, {"Glow", "Свечение"}, {"Strength", "Сила"},
                {"Distance", "Дистанция"}, {"Rotation", "Вращение"}, {"Bounce", "Отскок"}, {"Friction", "Трение"}, {"Animation", "Анимация"},
                {"Time, 0.1s", "Время, 0.1с"}, {"Visual", "Визуал"}, {"Intensity", "Интенсивность"}, {"Screen flash", "Вспышка"},
                {"All players", "Все игроки"}, {"Custom MP3", "Свой MP3"}, {"Shape", "Форма"}, {"Fade", "Затухание"},
                {"Ribbons", "Ленты"}, {"Rings", "Кольца"}, {"Ribbon", "Лента"}, {"Echo", "Эхо"}, {"Length, 0.1s", "Длина, 0.1с"},
                {"Gravity", "Гравитация"}, {"Wave", "Волна"}, {"Texture", "Текстура"}, {"Turbulence", "Турбулентность"},
                {"Spirals", "Спирали"}, {"Beams", "Лучи"}, {"Warm tint", "Тёплый оттенок"}, {"Circle for", "Круг для"},
                {"In range", "В зоне"}, {"Out of range", "Вне зоны"}, {"Swing", "Взмах"}, {"None", "Без анимации"},
                {"Swing speed", "Скорость взмаха"}, {"Swing power", "Амплитуда"}, {"Hand glow", "Свечение руки"},
                {"Flight time", "Время полёта"}, {"Landed arrows", "Упавшие стрелы"}, {"Format", "Формат"}, {"Heart", "Сердце"},
                {"Pulse", "Пульсация"}, {"Layout", "Ориентация"}, {"Frame", "Рамка"}, {"Center dot", "Точка в центре"},
                {"Show", "Показывать"}, {"Font", "Шрифт"}, {"Lines", "Строк"}, {"Reset on miss", "Сброс при промахе"},
                {"Ratio", "Пропорции"}, {"Stretch", "Растяг"}, {"Custom", "Своё значение"}, {"Custom ratio, x100", "Своё соотношение, x100"},
                {"Height, %", "Высота, %"}, {"Breathing", "Дыхание"}, {"Float up and down", "Плавание вверх-вниз"},
                {"Main Z", "Основная рука Z"}, {"Off Z", "Вторая рука Z"}, {"Main tilt X", "Основная: наклон X"}, {"Main tilt Y", "Основная: наклон Y"}, {"Main tilt Z", "Основная: наклон Z"}, {"Off tilt X", "Вторая: наклон X"}, {"Off tilt Y", "Вторая: наклон Y"}, {"Off tilt Z", "Вторая: наклон Z"}, {"Shader", "Шейдер"}, {"Shader color 2", "Цвет шейдера 2"},
                {"Shader speed", "Скорость шейдера"}, {"Shader power", "Сила шейдера"}, {"Off", "Выкл"}, {"Web", "Паутина"},
                {"Energy", "Энергия"}, {"Waves", "Волны"}, {"Halloween", "Хэллоуин"}, {"Galaxy", "Галактика"},
                {"Color Correction", "Цветокоррекция"}, {"Tint color", "Цвет оттенка"}, {"Tint, %", "Оттенок, %"}, {"Hue shift", "Сдвиг оттенка"},
                {"Temperature", "Температура"}, {"Brightness", "Яркость"}, {"Contrast", "Контраст"}, {"Desaturate, %", "Обесцвечивание, %"}};
        for (String[] r : ru) Delvia.RU.put(r[0], r[1]);

        try { Files.createDirectories(SOUNDS); } catch (Exception ignored) { }

        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (!(screen instanceof HandledScreen<?> hs)) return;
            ScreenEvents.afterRender(screen).register((s, ctx, mx, my, delta) -> {
                if (!SHULKER.on) return;
                var slot = ((HandledScreenAccessor) hs).delvia$slot();
                if (slot == null || !isShulker(slot.getStack())) return;
                int x = Math.max(2, Math.min(s.width - 170, mx - 176)), y = Math.max(2, Math.min(s.height - 70, my - 30));
                shulker(ctx, slot.getStack(), x, y);
            });
        });
    }

    // ---------- helpers ----------
    static final Random RND = new Random();
    static double rnd() { return RND.nextDouble() - 0.5; }
    static long now() { return System.currentTimeMillis(); }
    static int rgb(Delvia.Mod m, String k) { return Delvia.COLORS[m.i(k)] & 0xFFFFFF; }
    static int auto(Delvia.Mod m, String k, int fallback) {
        int i = m.i(k);
        return (i == 0 ? fallback : Delvia.COLORS[i - 1]) & 0xFFFFFF;
    }
    static int argb(double a, int rgb) { return ((int) (Math.max(0, Math.min(1, a)) * 255) << 24) | (rgb & 0xFFFFFF); }
    static int mix(int a, int b, double t) {
        t = Math.max(0, Math.min(1, t));
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return r << 16 | g << 8 | bl;
    }
    static float[] p(double x, double y, double z, DrawContext c) {
        return Delvia.project(x, y, z, c.getScaledWindowWidth(), c.getScaledWindowHeight());
    }
    static float perBlock(DrawContext c, float depth) {
        return (float) (c.getScaledWindowHeight() / (2 * Math.tan(Math.toRadians(Delvia.camFov) / 2) * depth));
    }

    static void thick(DrawContext ctx, float[] a, float[] b, int color, float width) {
        if (a == null || b == null) return;
        float len = (float) Math.hypot(b[0] - a[0], b[1] - a[1]);
        if (len < 0.3f || len > 2000) return;
        var m = ctx.getMatrices();
        m.pushMatrix();
        m.translate(a[0], a[1]);
        m.rotate((float) Math.atan2(b[1] - a[1], b[0] - a[0]));
        m.scale(0.25f, 0.25f);
        int h = Math.max(1, Math.round(width * 2));
        ctx.fill(0, -h, (int) (len * 4) + 1, h, color);
        m.popMatrix();
    }

    static void ring(DrawContext ctx, double x, double y, double z, double r, int color, float width) {
        float[] prev = null;
        for (int i = 0; i <= 32; i++) {
            double a = i * Math.PI / 16;
            float[] cur = p(x + Math.cos(a) * r, y, z + Math.sin(a) * r, ctx);
            thick(ctx, prev, cur, color, width);
            prev = cur;
        }
    }

    static final String[] HEART = {"01100110", "11111111", "11111111", "01111110", "00111100", "00011000"};

    static void heart(DrawContext ctx, float x, float y, float size, int color) {
        var m = ctx.getMatrices();
        m.pushMatrix();
        m.translate(x - size / 2, y - size * 3 / 8);
        m.scale(size / 32f, size / 32f);
        for (int r = 0; r < 6; r++) for (int c = 0; c < 8; c++)
            if (HEART[r].charAt(c) == '1') ctx.fill(c * 4, r * 4, c * 4 + 4, r * 4 + 4, color);
        m.popMatrix();
    }

    // ---------- particles: 0 glow, 1 star, 2 heart, 3 shard, 4 comet, 5 beam ----------
    static class Bit {
        double x, y, z, vx, vy, vz, g, size, orbit, turb, seed = Math.random() * 7;
        int color, shape, life;
        double alpha = 1;
        long born = now();
        double[] at(double s) {
            double ox = orbit * Math.cos(s * 4 + seed) + turb * Math.sin(s * 2.3 + seed);
            double oy = turb * 0.6 * Math.sin(s * 3.1 + seed * 2);
            double oz = orbit * Math.sin(s * 4 + seed) + turb * Math.cos(s * 1.9 + seed);
            return new double[]{x + vx * s + ox, y + vy * s + g * s * s / 2 + oy, z + vz * s + oz};
        }
    }
    static final List<Bit> BITS = new ArrayList<>();

    static Bit bit(int shape, int color, double size, int life, double x, double y, double z, double vx, double vy, double vz) {
        Bit b = new Bit();
        b.shape = shape; b.color = color; b.size = size; b.life = life;
        b.x = x; b.y = y; b.z = z; b.vx = vx; b.vy = vy; b.vz = vz;
        if (BITS.size() < 700) BITS.add(b);
        return b;
    }

    static void drawBits(DrawContext ctx) {
        long t = now();
        BITS.removeIf(b -> t - b.born > b.life);
        for (Bit b : BITS) {
            double s = (t - b.born) / 1000.0, k = (t - b.born) / (double) b.life;
            double[] w = b.at(s);
            float[] q = p(w[0], w[1], w[2], ctx);
            if (q == null) continue;
            float size = Math.max(1.5f, Math.min(40f, (float) b.size * perBlock(ctx, q[2])));
            int c = argb(b.alpha * Math.min(1, (1 - k) * 2) * Math.min(1, k * 8 + 0.2), b.color);
            if (b.shape == 2) heart(ctx, q[0], q[1], size * 1.4f, c);
            else if (b.shape == 3) {
                var m = ctx.getMatrices();
                m.pushMatrix();
                m.translate(q[0], q[1]);
                m.rotate((float) (b.seed + s * 6));
                ctx.fill((int) -size / 2, -1, (int) size / 2 + 1, 1, c);
                m.popMatrix();
            } else if (b.shape == 4) {
                double[] o = b.at(Math.max(0, s - 0.25));
                thick(ctx, p(o[0], o[1], o[2], ctx), q, c, 1.5f);
                Delvia.sprite(ctx, Delvia.GLOW, q[0], q[1], size * 2, c);
            } else if (b.shape == 5) {
                float[] top = p(w[0], w[1] + 3, w[2], ctx);
                thick(ctx, q, top, argb(0.25 * (1 - k), b.color), 5);
                thick(ctx, q, top, argb(0.7 * (1 - k), b.color), 1);
            } else {
                Delvia.sprite(ctx, Delvia.GLOW, q[0], q[1], size * 2, c);
                if (b.shape == 1) {
                    ctx.fill((int) (q[0] - size), (int) q[1], (int) (q[0] + size), (int) q[1] + 1, c);
                    ctx.fill((int) q[0], (int) (q[1] - size), (int) q[0] + 1, (int) (q[1] + size), c);
                }
            }
        }
    }

    // ---------- world animations: 0 burst, 1 nova, 2 pillar, 3 spiral, 4 bolt, 5 soul, 6 helix, 7 angel, 8 rings, 9 shatter ----------
    static class Anim {
        int type, c1, c2, life;
        double x, y, z, s;
        long born = now();
    }
    static final List<Anim> ANIMS = new ArrayList<>();

    static void anim(int type, double x, double y, double z, double scale, int life, int c1, int c2) {
        Anim a = new Anim();
        a.type = type; a.x = x; a.y = y; a.z = z; a.s = scale; a.life = life; a.c1 = c1; a.c2 = c2;
        if (ANIMS.size() < 24) ANIMS.add(a);
    }

    static void drawAnims(DrawContext ctx) {
        long t = now();
        ANIMS.removeIf(a -> t - a.born > a.life);
        for (Anim a : ANIMS) {
            double k = (t - a.born) / (double) a.life, out = 1 - Math.pow(1 - k, 3), fade = 1 - k, s = a.s;
            int c1 = argb(fade, a.c1), c2 = argb(fade, a.c2);
            switch (a.type) {
                case 1 -> {
                    for (int i = 0; i < 3; i++) ring(ctx, a.x, a.y + i * 0.5 - 0.5, a.z, out * (2.2 - Math.abs(i - 1) * 0.6) * s,
                            i == 1 ? c1 : c2, 3);
                    float[] prev = null;
                    for (int i = 0; i <= 32; i++) {
                        double an = i * Math.PI / 16;
                        float[] q = p(a.x + Math.cos(an) * out * 2 * s, a.y + Math.sin(an) * out * 2 * s, a.z, ctx);
                        thick(ctx, prev, q, c2, 2);
                        prev = q;
                    }
                }
                case 2 -> {
                    for (int i = 0; i < 12; i++) {
                        double an = i * Math.PI / 6 + k * 3, r = 0.6 * s * (1 - k * 0.5);
                        double x = a.x + Math.cos(an) * r, z = a.z + Math.sin(an) * r;
                        thick(ctx, p(x, a.y - 1, z, ctx), p(x, a.y - 1 + 5 * s * Math.min(1, k * 3), z, ctx), i % 2 == 0 ? c1 : c2, 2.5f);
                    }
                    ring(ctx, a.x, a.y - 1, a.z, out * 1.6 * s, c1, 3);
                }
                case 3, 6 -> {
                    int arms = a.type == 6 ? 3 : 2;
                    for (int n = 0; n < arms; n++) {
                        float[] prev = null;
                        for (int i = 0; i <= 30; i++) {
                            double h = i / 30.0;
                            if (h > k * 1.8) break;
                            double an = h * 9 + n * Math.PI * 2 / arms + k * 6, r = (1.1 - h * (a.type == 6 ? 0.8 : 0.3)) * s;
                            float[] q = p(a.x + Math.cos(an) * r, a.y - 1 + h * 3 * s, a.z + Math.sin(an) * r, ctx);
                            thick(ctx, prev, q, argb(fade, mix(a.c1, a.c2, h)), 3);
                            prev = q;
                        }
                    }
                }
                case 4 -> {
                    Random r = new Random(a.born + t / 60);
                    float[] prev = p(a.x, a.y + 12, a.z, ctx);
                    for (int i = 1; i <= 12; i++) {
                        double j = i == 12 ? 0 : 0.8 * s;
                        float[] q = p(a.x + (r.nextDouble() - 0.5) * j, a.y + 12 - i, a.z + (r.nextDouble() - 0.5) * j, ctx);
                        thick(ctx, prev, q, argb(fade * 0.35, a.c1), 7);
                        thick(ctx, prev, q, c2, 2);
                        prev = q;
                    }
                    ring(ctx, a.x, a.y - 1, a.z, out * 2 * s, c1, 2);
                }
                case 5 -> figure(ctx, a.x, a.y - 1 + out * 2.5, a.z, 1.8 * s, c1, 2);
                case 7 -> {
                    double yaw = Math.toRadians(Delvia.camYaw);
                    for (int side = -1; side <= 1; side += 2) for (int i = 0; i < 7; i++) {
                        double an = Math.toRadians(80 - i * 17) * Math.min(1, out * 1.3), len = (2 - i * 0.18) * s * out;
                        thick(ctx, Extras.local(new Vec3d(a.x, a.y, a.z), yaw, 0, 0.3, 0, ctx.getScaledWindowWidth(), ctx.getScaledWindowHeight()),
                                Extras.local(new Vec3d(a.x, a.y, a.z), yaw, side * Math.cos(an) * len, 0.3 + Math.sin(an) * len, 0,
                                        ctx.getScaledWindowWidth(), ctx.getScaledWindowHeight()), argb(fade, mix(a.c1, a.c2, i / 6.0)), 3);
                    }
                    ring(ctx, a.x, a.y + 1.4, a.z, 0.45 * s, c1, 3);
                }
                case 8 -> {
                    for (int i = 0; i < 5; i++) {
                        double local = Math.max(0, Math.min(1, k * 2 - i * 0.18));
                        if (local > 0 && local < 1) ring(ctx, a.x, a.y - 1 + local * 3 * s, a.z, (0.5 + local) * s,
                                argb(1 - local, mix(a.c1, a.c2, i / 4.0)), 4);
                    }
                }
                case 9 -> {
                    Random r = new Random(a.born);
                    for (int i = 0; i < 28; i++) {
                        double an = r.nextDouble() * Math.PI * 2, el = Math.asin(r.nextDouble() * 2 - 1);
                        double dx = Math.cos(el) * Math.cos(an), dy = Math.sin(el), dz = Math.cos(el) * Math.sin(an);
                        double d = out * 2.6 * s, e = d + 0.5 * fade * s;
                        thick(ctx, p(a.x + dx * d, a.y + dy * d, a.z + dz * d, ctx), p(a.x + dx * e, a.y + dy * e, a.z + dz * e, ctx),
                                i % 2 == 0 ? c1 : c2, 2);
                    }
                }
                default -> ring(ctx, a.x, a.y - 1, a.z, out * 1.5 * s, c1, 3);
            }
        }
    }

    // flat player silhouette that always faces the camera
    static final double[][] SHAPE = {{-.25, 1}, {.25, 1}, {.25, .75}, {.5, .75}, {.5, .38}, {.25, .38}, {.25, 0}, {-.25, 0},
            {-.25, .38}, {-.5, .38}, {-.5, .75}, {-.25, .75}};

    static void figure(DrawContext ctx, double x, double y, double z, double h, int color, float width) {
        double yaw = Math.toRadians(Delvia.camYaw), rx = -Math.cos(yaw), rz = -Math.sin(yaw);
        float[] prev = null, first = null;
        for (double[] v : SHAPE) {
            float[] q = p(x + rx * v[0] * h * 0.6, y + v[1] * h, z + rz * v[0] * h * 0.6, ctx);
            if (first == null) first = q;
            thick(ctx, prev, q, color, width);
            prev = q;
        }
        thick(ctx, prev, first, color, width);
    }

    // ---------- events ----------
    static void onHit(LivingEntity le) {
        var hf = Delvia.HITFX;
        if (hf.on) {
            int c = auto(hf, "color", Delvia.FXCOL[hf.i("fx")]);
            for (int i = 0; i < hf.i("count"); i++) {
                Bit b = bit(hf.i("shape"), c, 0.07 * hf.s("size").val / 100, 700, le.getX(), le.getBodyY(0.6), le.getZ(),
                        rnd() * 4, rnd() * 3 + 1, rnd() * 4);
                b.g = -6;
                b.alpha = hf.s("alpha").val / 100;
            }
        }
        long t = now();
        if (!le.getUuid().equals(comboTarget) || t > comboEnd) combo = 0;
        comboTarget = le.getUuid();
        combo++;
        comboBorn = t;
        comboEnd = t + COMBO.i("window") * 1000L;
    }

    static void kill(LivingEntity le) {
        var k = Delvia.KILLFX;
        double x = le.getX(), y = le.getBodyY(0.5), z = le.getZ(), s = k.s("size").val / 100;
        int c1 = rgb(k, "color"), c2 = rgb(k, "color2"), style = k.i("style"), life = k.i("time") * 100;
        for (int i = 0; i < k.i("count"); i++) {
            Bit b = bit(0, i % 2 == 0 ? c1 : c2, 0.08 * s, life, x, y, z, rnd() * 5 * s, rnd() * 5 * s + 1, rnd() * 5 * s);
            b.g = style == 5 ? 2 : -5;
        }
        if (style > 0) anim(style, x, y, z, s, life, c1, c2);
    }

    static class Totem { int count; long last; }
    static final Map<String, Totem> POPS = new LinkedHashMap<>();
    static long flashAt;

    public static void totem(Entity e) {
        MinecraftClient mc = MinecraftClient.getInstance();
        boolean me = e == mc.player;
        if (!me || TOTEMS.b("self")) {
            Totem tt = POPS.computeIfAbsent(e.getName().getString(), n -> new Totem());
            tt.count++;
            tt.last = now();
        }
        var m = Delvia.TOTEMFX;
        if (!m.on || !me && !m.b("all")) return;
        double x = e.getX(), y = e.getY() + 1, z = e.getZ(), power = m.i("power") / 5.0;
        int c1 = rgb(m, "color"), c2 = rgb(m, "color2");
        int[] type = {1, 6, 7, 8, 9};
        anim(type[m.i("style")], x, y, z, 0.6 + power * 0.4, 1600, c1, c2);
        for (int i = 0; i < m.i("count") * power; i++) {
            Bit b = bit(1, Math.random() < 0.5 ? c1 : c2, 0.07, 1400, x, y, z, rnd() * 6, rnd() * 5 + 2, rnd() * 6);
            b.g = -5;
        }
        if (me) {
            flashAt = now();
            if (m.b("mp3")) mp3("totem.mp3", (float) m.s("vol").val / 100f);
        }
    }

    static class Jump { double x, y, z; long born = now(); }
    static final List<Jump> JUMPS = new ArrayList<>();

    static void jump(Entity e) {
        Jump j = new Jump();
        j.x = e.getX(); j.y = e.getY() + 0.05; j.z = e.getZ();
        JUMPS.add(j);
    }

    static void drawJumps(DrawContext ctx) {
        var m = Delvia.JUMP;
        long t = now(), life = m.i("time") * 100L;
        JUMPS.removeIf(j -> t - j.born > life);
        int c1 = auto(m, "color", Delvia.FXCOL[m.i("fx")]), c2 = rgb(m, "color2"), style = m.i("style");
        float w = m.i("width");
        for (Jump j : JUMPS) {
            double k = (t - j.born) / (double) life, r = 0.3 + (1 - (1 - k) * (1 - k)) * m.i("radius") / 8.0;
            double a = m.i("fade") == 0 ? 1 - k : m.i("fade") == 1 ? 1 - k * k : Math.min(1, (1 - k) * 3);
            if (style == 2) for (int i = 1; i <= 6; i++) ring(ctx, j.x, j.y, j.z, r * i / 6, argb(a * i / 9, mix(c1, c2, i / 6.0)), w * 2);
            if (style == 3) {
                float[] prev = null;
                for (int i = 0; i <= 16; i++) {
                    double an = i * Math.PI / 8 + k * 2, rr = i % 2 == 0 ? r : r * 0.55;
                    float[] q = p(j.x + Math.cos(an) * rr, j.y, j.z + Math.sin(an) * rr, ctx);
                    thick(ctx, prev, q, argb(a, i % 4 < 2 ? c1 : c2), w);
                    prev = q;
                }
                continue;
            }
            ring(ctx, j.x, j.y, j.z, r, argb(a * 0.3, c1), w * 3);
            ring(ctx, j.x, j.y, j.z, r, argb(a, c1), w);
            if (style == 1) ring(ctx, j.x, j.y, j.z, r * 0.7, argb(a, c2), w);
        }
    }

    // ---------- ticking ----------
    static class Step { double x, y, z, yaw; long born = now(); }
    static final Deque<Step> TRAIL = new ArrayDeque<>();
    static int combo, beat;
    static UUID comboTarget;
    static long comboEnd, comboBorn;
    static boolean prevAttack;
    static Object lastWorld;

    static void tick(MinecraftClient c) {
        if (c.world != lastWorld) {
            lastWorld = c.world;
            BITS.clear(); ANIMS.clear(); JUMPS.clear(); TRAIL.clear(); POPS.clear(); combo = 0;
        }
        textures(c);
        var p = c.player;
        if (p == null || c.world == null) return;

        boolean atk = c.options.attackKey.isPressed();
        if (atk && !prevAttack && c.currentScreen == null && COMBO.b("miss")
                && c.crosshairTarget != null && c.crosshairTarget.getType() == HitResult.Type.MISS) combo = 0;
        prevAttack = atk;

        var tr = Delvia.TRAILS;
        long life = tr.i("life") * 100L;
        TRAIL.removeIf(s -> now() - s.born > life);
        var v = p.getVelocity();
        if (tr.on && v.x * v.x + v.z * v.z > 0.004) {
            if (tr.i("mode") == 2) {
                for (int i = 0; i < tr.i("len"); i++)
                    bit(0, mix(rgb(tr, "color"), rgb(tr, "color2"), Math.random()), 0.06, (int) life,
                            p.getX() + rnd() * 0.5, p.getY() + 0.1 + Math.random() * 0.3, p.getZ() + rnd() * 0.5,
                            rnd() * 0.2, 0.2, rnd() * 0.2).g = tr.s("gravity").val * 0.3;
            } else if (tr.i("mode") != 1 || Delvia.tickCount % Math.max(1, 7 - tr.i("len")) == 0) {
                Step s = new Step();
                s.x = p.getX(); s.y = p.getY(); s.z = p.getZ(); s.yaw = p.getBodyYaw();
                TRAIL.addLast(s);
            }
        }

        worldParticles(c);
        leaves(c);
        heartbeat(c);
    }

    static void worldParticles(MinecraftClient c) {
        var m = Delvia.WORLDPART;
        if (!m.on || Delvia.tickCount % 4 != 0) return;
        int type = m.i("type");
        int[] base = {0xFFFFFF, 0xFFA8CF, 0x9C98A8, 0x66E0FF, 0xD8CCFF, 0xA675FF, 0x7FD8FF};
        int col = auto(m, "color", base[type]);
        double sp = m.s("speed").val / 100, size = 0.06 * m.s("size").val / 100;
        var p = c.player;
        for (int i = 0; i < m.i("amount"); i++) {
            double x = p.getX() + rnd() * 24, y = p.getY() + 1 + Math.random() * 7, z = p.getZ() + rnd() * 24;
            Bit b;
            if (type < 4) b = bit(0, col, size, 3000, x, y, z, rnd() * 0.4 * sp, -0.8 * sp, rnd() * 0.4 * sp);
            else if (type == 4) {
                if (Math.random() < 0.08) b = bit(4, col, size * 1.3, 1500, x, y + 4, z, 6 * sp, -2 * sp, 3 * sp);
                else b = bit(1, col, size, 2500, x, y, z, rnd() * 0.2 * sp, rnd() * 0.2 * sp, rnd() * 0.2 * sp);
            } else if (type == 5) {
                b = bit(0, col, size, 3000, x, y - 2, z, 0, 0.6 * sp, 0);
                b.orbit = 0.6;
            } else {
                if (i % 3 != 0) continue;
                b = bit(5, col, size, 2000, x, p.getY() + Math.random() * 2, z, 0, 0.3 * sp, 0);
            }
            b.turb = m.b("turb") ? 0.7 : 0;
        }
    }

    static void leaves(MinecraftClient c) {
        var m = Delvia.AUTUMN;
        if (!m.on || Delvia.tickCount % 4 != 0) return;
        int[] pal = {0xE8761A, 0xC0392B, 0xE6B800};
        int mode = m.i("color");
        double sp = m.s("speed").val / 100, wind = m.s("wind").val / 40;
        for (int i = 0; i < m.i("amount"); i++) {
            Bit b = bit(3, mode == 3 ? pal[RND.nextInt(3)] : pal[mode], 0.2 * m.s("size").val / 100, 4500,
                    c.player.getX() + rnd() * 22, c.player.getY() + 2 + Math.random() * 6, c.player.getZ() + rnd() * 22,
                    wind * 0.7, -0.9 * sp, wind * 0.3);
            b.turb = 0.35;
        }
    }

    static void heartbeat(MinecraftClient c) {
        var m = Delvia.LOWHP;
        float hp = c.player.getHealth();
        if (!m.on || hp <= 0 || hp >= m.s("hp").val || m.i("sound") == 0) { beat = 0; return; }
        if (--beat > 0) return;
        beat = 14 + (int) (hp * 1.5f);
        float vol = (float) m.s("vol").val / 100f;
        if (m.i("sound") == 1) c.player.playSound(SoundEvents.ENTITY_WARDEN_HEARTBEAT, vol * 2, 1f);
        else mp3("heartbeat.mp3", vol);
    }

    // ---------- MP3 ----------
    static final Set<String> PLAYING = ConcurrentHashMap.newKeySet();

    static void mp3(String name, float vol) {
        Path f = SOUNDS.resolve(name);
        if (vol <= 0 || !Files.exists(f) || !PLAYING.add(name)) return;
        Thread t = new Thread(() -> {
            SourceDataLine line = null;
            try (InputStream in = new BufferedInputStream(Files.newInputStream(f))) {
                Bitstream stream = new Bitstream(in);
                Decoder decoder = new Decoder();
                Header h;
                while ((h = stream.readFrame()) != null) {
                    SampleBuffer s = (SampleBuffer) decoder.decodeFrame(h, stream);
                    if (line == null) {
                        AudioFormat format = new AudioFormat(s.getSampleFrequency(), 16, s.getChannelCount(), true, false);
                        line = AudioSystem.getSourceDataLine(format);
                        line.open(format);
                        line.start();
                    }
                    short[] data = s.getBuffer();
                    byte[] out = new byte[s.getBufferLength() * 2];
                    for (int i = 0; i < s.getBufferLength(); i++) {
                        int v = (int) (data[i] * vol);
                        out[i * 2] = (byte) v;
                        out[i * 2 + 1] = (byte) (v >> 8);
                    }
                    line.write(out, 0, out.length);
                    stream.closeFrame();
                }
                if (line != null) line.drain();
            } catch (Exception e) {
                System.err.println("Delvia: cannot play " + name + ": " + e);
            } finally {
                if (line != null) line.close();
                PLAYING.remove(name);
            }
        }, "delvia-mp3");
        t.setDaemon(true);
        t.start();
    }

    // ---------- textures: hurt colour and enchant glint ----------
    static int hurtApplied = 0xB2FF0000;
    static String glintKey = "";

    static void textures(MinecraftClient c) {
        var tex = OverlayHolder.texture;
        if (tex != null && tex.getImage() != null) {
            int want = HITCOLOR.on ? argb(1 - HITCOLOR.s("power").val / 100, rgb(HITCOLOR, "color")) : 0xB2FF0000;
            if (want != hurtApplied) {
                for (int y = 0; y < 8; y++) for (int x = 0; x < 16; x++) tex.getImage().setColorArgb(x, y, want);
                tex.upload();
                hurtApplied = want;
            }
        }
        var m = ENCHANT;
        String key = m.on ? m.i("color") + ":" + m.i("color2") + ":" + m.b("grad") + ":" + m.i("glow") : "";
        if (key.equals(glintKey)) return;
        glintKey = key;
        for (String name : new String[]{"item", "armor"}) {
            Identifier id = Identifier.ofVanilla("textures/misc/enchanted_glint_" + name + ".png");
            c.getTextureManager().destroyTexture(id);
            if (!m.on) continue;
            var res = c.getResourceManager().getResource(id);
            if (res.isEmpty()) continue;
            try (InputStream in = res.get().getInputStream(); NativeImage src = NativeImage.read(in)) {
                NativeImage img = new NativeImage(src.getWidth(), src.getHeight(), false);
                double glow = m.s("glow").val / 100;
                for (int y = 0; y < src.getHeight(); y++) for (int x = 0; x < src.getWidth(); x++) {
                    int argb = src.getColorArgb(x, y);
                    int lum = Math.max((argb >> 16) & 255, Math.max((argb >> 8) & 255, argb & 255));
                    double mixAt = m.b("grad") ? 0.5 + 0.5 * Math.sin(x * Math.PI * 2 / src.getWidth()) : 0;
                    int tone = mix(rgb(m, "color"), rgb(m, "color2"), mixAt);
                    int lit = mix(0, tone, Math.min(1, lum / 255.0 * glow * 1.4));
                    img.setColorArgb(x, y, (argb & 0xFF000000) | lit);
                }
                c.getTextureManager().registerTexture(id, new NativeImageBackedTexture(() -> "delvia glint", img));
            } catch (Exception e) {
                System.err.println("Delvia: glint " + e);
            }
        }
    }

    public static int armorColor(int original) {
        var m = ARMORCOLOR;
        if (!m.on || original == 0) return original;
        double t = now() % 100000 / 1000.0 * m.s("speed").val / 100;
        int c = rgb(m, "color");
        if (m.i("mode") == 1) c = mix(c, rgb(m, "color2"), 0.5 + 0.5 * Math.sin(t * 2));
        if (m.i("mode") == 2) c = java.awt.Color.HSBtoRGB((float) (t * 0.2 % 1), 0.7f, 1f) & 0xFFFFFF;
        return 0xFF000000 | c;
    }

    // ---------- hands: position / scale / tilt of both hands (and the items in them), eased every frame ----------
    static boolean handPushed;
    // current (displayed) values per hand: x, y, z, scale %, tiltX, tiltY, tiltZ
    static final float[][] HAND = {{0, 0, 0, 100, 0, 0, 0}, {0, 0, 0, 100, 0, 0, 0}};
    static final float[] HAND_DEFAULT = {0, 0, 0, 100, 0, 0, 0};
    static final String[] HAND_KEYS = {"x", "y", "z", "s", "rx", "ry", "rz"};

    static float handTarget(boolean main, int i) {
        // key names: main -> mx my mz ms mrx mry mrz, off -> ox oy oz os orx ory orz
        return (float) Delvia.VIEW.s((main ? "m" : "o") + HAND_KEYS[i]).val;
    }

    public static float hand(MatrixStack m, Hand hand, float swing) {
        m.push();
        handPushed = true;
        var v = Delvia.VIEW;
        boolean main = hand == Hand.MAIN_HAND;
        float[] c = HAND[main ? 0 : 1];
        float k = 1f - (float) Math.exp(-14f * Delvia.dt());          // frame-rate independent easing
        boolean moving = false;
        for (int i = 0; i < 7; i++) {
            float to = v.on ? handTarget(main, i) : HAND_DEFAULT[i];
            c[i] += (to - c[i]) * k;
            if (Math.abs(to - c[i]) < (i == 3 ? 0.05f : 0.02f)) c[i] = to; else moving = true;
        }
        boolean neutral = !moving;
        for (int i = 0; i < 7 && neutral; i++) if (c[i] != HAND_DEFAULT[i]) neutral = false;
        if (neutral && !v.on) return swing;                            // nothing to apply, vanilla look

        float side = main ? 1f : -1f, px = side * 0.56f, py = -0.52f, pz = -0.72f;
        float sc = Math.max(0.05f, c[3] / 100f);
        // everything pivots around the hand's resting point, so scaling grows from the hand, not from the screen centre
        m.translate(px + side * c[0] / 200f, py + c[1] / 200f, pz + c[2] / 200f);
        m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(c[4]));
        m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(c[5] * side));
        m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(c[6] * side));
        m.scale(sc, sc, sc);
        m.translate(-px, -py, -pz);
        if (!v.on) return swing;

        m.translate(px, py, pz);
        m.multiply(RotationAxis.POSITIVE_X.rotationDegrees((float) v.s("rx").val));
        m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees((float) v.s("ry").val * side));
        m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees((float) v.s("rz").val * side));
        int mode = v.i("swing");
        float s = (float) Math.min(1, swing * v.s("sspeed").val / 100), amp = (float) v.s("samp").val / 100f;
        float wave = (float) Math.sin(Math.sqrt(s) * Math.PI);
        if (mode == 1) {
            m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-wave * 35 * amp * side));
            m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-wave * 25 * amp));
        } else if (mode == 2) {
            m.translate(-side * 0.1f * wave, 0.05f * wave, 0);
            m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(side * 40 * wave * amp));
            m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-70 * wave * amp));
        } else if (mode == 3) {
            if (s > 0) m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-s * 360));
        } else if (mode == 4) {
            m.translate(0, 0, -wave * 0.45f * amp);
        }
        m.translate(-px, -py, -pz);
        return mode == 0 ? s : 0f;
    }

    public static void handEnd(MatrixStack m) {
        if (handPushed) m.pop();
        handPushed = false;
    }

    // ---------- item physics ----------
    static class Drop { boolean ground; long landed; int id; float height; }
    static final Map<Integer, Drop> DROPS = new HashMap<>();
    static final Map<ItemEntityRenderState, Drop> STATES = new WeakHashMap<>();

    public static void itemState(ItemEntity e, ItemEntityRenderState state) {
        if (!ITEMPHYS.on) { STATES.remove(state); return; }
        if (DROPS.size() > 600) DROPS.clear();
        Drop d = DROPS.computeIfAbsent(e.getId(), i -> new Drop());
        if (e.isOnGround() && !d.ground) d.landed = now();
        d.ground = e.isOnGround();
        d.id = e.getId();
        STATES.put(state, d);
    }

    public static void itemTranslate(MatrixStack m, float x, float y, float z, ItemEntityRenderState state) {
        Drop d = STATES.get(state);
        if (d == null) { m.translate(x, y, z); return; }
        double since = (now() - d.landed) / 1000.0;
        double hop = d.ground ? Math.abs(Math.sin(since * 12)) * Math.exp(-since * ITEMPHYS.s("friction").val / 10)
                * ITEMPHYS.s("bounce").val / 250 : 0;
        m.translate(x, (float) (0.08 + hop), z);
    }

    public static void itemRotate(MatrixStack m, Quaternionfc original, ItemEntityRenderState state) {
        Drop d = STATES.get(state);
        if (d == null) { m.multiply(new Quaternionf(original)); return; }
        float yaw = (float) Math.toRadians(d.id * 137 % 360), tilt = (float) Math.PI / 2;
        int fall = ITEMPHYS.i("fall");
        if (fall == 2) tilt = 0;
        if (!d.ground && fall == 0) {
            float spin = (float) (now() % 100000 / 1000.0 * 4 * ITEMPHYS.s("spin").val / 100);
            tilt = spin + d.id;
            yaw += spin * 0.5f;
        }
        m.multiply(new Quaternionf().rotateY(yaw).rotateX(tilt));
    }

    // ---------- world layer ----------
    static void world(DrawContext ctx, MinecraftClient mc, int sw, int sh) {
        if (mc.world == null) return;
        float td = mc.getRenderTickCounter().getTickProgress(false);
        colorFx(ctx, sw, sh);
        if (FOG.on) {
            int hy = Extras.horizonY(sh) + (int) (FOG.s("dist").val / 100 * sh);
            int h = (int) (sh * FOG.s("height").val / 100), c = auto(FOG, "color", 0xB9C4D8);
            int mid = argb(FOG.s("power").val / 140, c);
            ctx.fillGradient(0, hy - h, sw, hy, c, mid);
            ctx.fillGradient(0, hy, sw, hy + h, mid, c);
        }
        if (Delvia.AUTUMN.on && Delvia.AUTUMN.i("tint") > 0)
            ctx.fill(0, 0, sw, sh, argb(Delvia.AUTUMN.s("tint").val / 300, 0xE8761A));
        if (Extras.HITRANGE.on && Extras.HITRANGE.b("circle")) rangeCircle(ctx, mc, td);
        if (Delvia.TRAILS.on && Delvia.TRAILS.i("mode") != 2) trails(ctx, mc, td);
        if (Delvia.TARGETESP.on) targetEsp(ctx, mc, td);
        drawJumps(ctx);
        drawAnims(ctx);
        drawBits(ctx);
    }

    // оттенок и цветокоррекция: наложения поверх картинки (без шейдера)
    static void colorFx(DrawContext ctx, int sw, int sh) {
        var m = COLORFX;
        if (!m.on) return;
        double tint = m.s("tint").val / 100, hue = m.s("hue").val;
        if (tint > 0 || hue > 0) {
            int col = hue > 0 ? net.minecraft.util.math.MathHelper.hsvToRgb((float) (hue / 360.0), 0.85f, 1f) & 0xFFFFFF : rgb(m, "color");
            ctx.fill(0, 0, sw, sh, argb(Math.max(tint, hue > 0 ? 0.12 : 0) * 0.45, col));
        }
        double temp = m.s("temp").val / 50;
        if (temp != 0) ctx.fill(0, 0, sw, sh, argb(Math.abs(temp) * 0.22, temp > 0 ? 0xFF9A3C : 0x3C7CFF));
        double b = m.s("bright").val / 50;
        if (b > 0) ctx.fill(0, 0, sw, sh, argb(b * 0.35, 0xFFFFFF));
        else if (b < 0) ctx.fill(0, 0, sw, sh, argb(-b * 0.45, 0x000000));
        double c = m.s("contrast").val / 50;
        if (c < 0) ctx.fill(0, 0, sw, sh, argb(-c * 0.3, 0x808080));
        else if (c > 0) {
            int edge = (int) (c * 0x60) << 24;
            ctx.fillGradient(0, 0, sw, sh / 3, edge, 0);
            ctx.fillGradient(0, sh - sh / 3, sw, sh, 0, edge);
        }
        double s = m.s("sat").val / 100;
        if (s > 0) ctx.fill(0, 0, sw, sh, argb(s * 0.55, 0x808080));
    }

    // шейдеры руки: эффекты рисуются поверх области руки
    static void circle(DrawContext ctx, float cx, float cy, float r, int color) {
        float[] prev = null;
        for (int i = 0; i <= 36; i++) {
            double a = i * Math.PI / 18;
            float[] q = {cx + (float) Math.cos(a) * r, cy + (float) Math.sin(a) * r};
            Delvia.line(ctx, prev, q, color);
            prev = q;
        }
    }

    static void handShader(DrawContext ctx, MinecraftClient mc, int sw, int sh) {
        var v = Delvia.VIEW;
        int mode = v.i("shader");
        if (!v.on || mode == 0 || mc.currentScreen != null || !mc.options.getPerspective().isFirstPerson()) return;
        int c1 = rgb(v, "hcolor"), c2 = rgb(v, "hcolor2");
        double t = now() % 1000000 / 1000.0 * v.s("hspeed").val / 100, pw = v.s("hpower").val / 100;
        float cx = sw * 0.78f, cy = sh * 0.82f, R = sh * 0.26f;
        if (mode == 1) {
            int n = 8, rings = 4;
            float[][] pts = new float[rings + 1][2 * n];
            for (int k = 1; k <= rings; k++) {
                for (int i = 0; i < n; i++) {
                    double a = i * Math.PI * 2 / n + Math.sin(t * 0.6) * 0.04;
                    float rr = R * k / rings * (float) (1 + 0.025 * Math.sin(t * 2 + k + i));
                    pts[k][i * 2] = cx + (float) Math.cos(a) * rr;
                    pts[k][i * 2 + 1] = cy + (float) Math.sin(a) * rr;
                }
            }
            for (int i = 0; i < n; i++) {
                float[] a = {cx, cy}, b = {pts[rings][i * 2], pts[rings][i * 2 + 1]};
                Delvia.line(ctx, a, b, argb(pw * 0.55, c1));
            }
            for (int k = 1; k <= rings; k++) {
                for (int i = 0; i < n; i++) {
                    int j = (i + 1) % n;
                    float[] a = {pts[k][i * 2], pts[k][i * 2 + 1]}, b = {pts[k][j * 2], pts[k][j * 2 + 1]};
                    float[] mid = {(a[0] + b[0]) / 2 + (cx - (a[0] + b[0]) / 2) * 0.12f, (a[1] + b[1]) / 2 + (cy - (a[1] + b[1]) / 2) * 0.12f};
                    int col = argb(pw * (0.7 - k * 0.1), mix(c1, c2, k / (double) rings));
                    Delvia.line(ctx, a, mid, col);
                    Delvia.line(ctx, mid, b, col);
                }
            }
        } else if (mode == 2) {
            for (int k = 0; k < 3; k++) {
                double ph = (t * 0.6 + k / 3.0) % 1;
                circle(ctx, cx, cy, R * (float) (0.2 + 0.9 * ph), argb(pw * (1 - ph) * 0.8, mix(c1, c2, ph)));
            }
            Delvia.sprite(ctx, Delvia.GLOW, cx, cy, R * (float) (1.2 + 0.2 * Math.sin(t * 3)), argb(pw * 0.3, c1));
        } else if (mode == 3) {
            java.util.Random rnd = new java.util.Random(now() / 80);
            for (int k = 0; k < 6; k++) {
                double a = rnd.nextDouble() * Math.PI * 2;
                float[] prev = {cx + (float) Math.cos(a) * R * 0.1f, cy + (float) Math.sin(a) * R * 0.1f};
                for (int s = 1; s <= 7; s++) {
                    double rr = R * (0.1 + s * 0.14), aa = a + (rnd.nextDouble() - 0.5) * 0.5;
                    float[] q = {cx + (float) (Math.cos(aa) * rr), cy + (float) (Math.sin(aa) * rr)};
                    Delvia.line(ctx, prev, q, argb(pw * (1 - s / 8.0), k % 2 == 0 ? c1 : c2));
                    prev = q;
                }
            }
            Delvia.sprite(ctx, Delvia.GLOW, cx, cy, R * 0.9f, argb(pw * 0.35, c2));
        } else if (mode == 4) {
            for (int j = 0; j < 5; j++) {
                float[] prev = null;
                for (int i = 0; i <= 24; i++) {
                    float x = cx - R + i * (2 * R / 24);
                    float y = cy + (j - 2) * R * 0.28f + (float) Math.sin(t * 2 + i * 0.5 + j) * R * 0.12f;
                    float[] q = {x, y};
                    Delvia.line(ctx, prev, q, argb(pw * (0.85 - 0.12 * Math.abs(j - 2)), mix(c1, c2, j / 4.0)));
                    prev = q;
                }
            }
        } else {
            for (int i = 0; i < 3; i++) {
                double a = t + i * 2.094;
                Delvia.sprite(ctx, Delvia.GLOW, cx + (float) Math.cos(a) * R * 0.35f, cy + (float) Math.sin(a) * R * 0.35f,
                        R * 1.2f, argb(pw * 0.3, mix(c1, c2, i / 2.0)));
            }
            Delvia.sprite(ctx, Delvia.GLOW, cx, cy, R * 1.5f, argb(pw * 0.2, c1));
        }
    }

    static void rangeCircle(DrawContext ctx, MinecraftClient mc, float td) {
        var m = Extras.HITRANGE;
        double r = m.i("radius") / 10.0, a = m.s("opacity").val / 100;
        int who = m.i("who");
        for (var e : mc.world.getPlayers()) {
            boolean me = e == mc.player;
            if (me && who == 1 || !me && who == 0 || !me && !mc.player.canSee(e)) continue;
            boolean in = false;
            if (!me) in = Extras.reach(mc.player, e) <= r;
            else for (var o : mc.world.getEntitiesByClass(LivingEntity.class, mc.player.getBoundingBox().expand(r + 2), x -> x != mc.player))
                if (Extras.reach(mc.player, o) <= r) { in = true; break; }
            Vec3d at = e.getLerpedPos(td);
            ring(ctx, at.x, at.y + 0.03, at.z, r, argb(a, rgb(m, in ? "in" : "out")), m.i("width"));
        }
    }

    static void trails(DrawContext ctx, MinecraftClient mc, float td) {
        var m = Delvia.TRAILS;
        if (TRAIL.isEmpty()) return;
        int c1 = rgb(m, "color"), c2 = rgb(m, "color2"), mode = m.i("mode"), tex = m.i("tex");
        long life = m.i("life") * 100L, t = now();
        double h = mc.player.getHeight() * m.s("width").val / 100, glow = m.s("glow").val / 100;
        Step prev = null;
        int n = 0;
        for (Step s : TRAIL) {
            double age = Math.min(1, (t - s.born) / (double) life), sec = (t - s.born) / 1000.0;
            double dy = -m.s("gravity").val * 0.15 * sec * sec + Math.sin(sec * 8 + n * 0.3) * m.s("wave").val * 0.02;
            int c = mix(c1, c2, age);
            double a = 1 - age;
            n++;
            if (mode == 1) {
                figure(ctx, s.x, s.y + dy, s.z, mc.player.getHeight(), argb(a * glow * 0.4, c), 4);
                figure(ctx, s.x, s.y + dy, s.z, mc.player.getHeight(), argb(a * 0.8, c), 1);
                continue;
            }
            if (prev != null && !(tex == 2 && n % 2 == 0)) {
                double pa = (t - prev.born) / 1000.0;
                double pdy = -m.s("gravity").val * 0.15 * pa * pa + Math.sin(pa * 8 + (n - 1) * 0.3) * m.s("wave").val * 0.02;
                int levels = mode == 3 ? 1 : 6;
                for (int i = 0; i <= levels; i++) {
                    double y = 0.1 + h * i / levels, edge = tex == 1 ? 1 : 1 - Math.abs(i / (double) levels - 0.5) * 1.4;
                    float[] q1 = p(prev.x, prev.y + pdy + y, prev.z, ctx), q2 = p(s.x, s.y + dy + y, s.z, ctx);
                    if (glow > 0) thick(ctx, q1, q2, argb(a * edge * glow * 0.25, c), 7);
                    thick(ctx, q1, q2, argb(a * edge * 0.8, c), 2);
                }
            }
            prev = s;
        }
    }

    static LivingEntity espTarget;
    static float espA;

    static void targetEsp(DrawContext ctx, MinecraftClient mc, float td) {
        var m = Delvia.TARGETESP;
        LivingEntity cur = mc.targetedEntity instanceof LivingEntity le0 && le0 != mc.player ? le0 : null;
        if (cur != null) { espTarget = cur; espA += (1f - espA) * 0.2f; }
        else { espA = Math.max(0f, espA - 0.06f); if (espA == 0f) espTarget = null; }
        LivingEntity le = espTarget;
        if (le == null || le.isRemoved()) { espTarget = null; espA = 0f; return; }
        Vec3d e = le.getLerpedPos(td);
        int c1 = rgb(m, "color"), c2 = rgb(m, "color2");
        double t = now() % 1000000 / 1000.0 * m.s("speed").val / 100, h = le.getHeight(), glow = m.s("glow").val / 100;
        double r = Math.max(0.4, le.getWidth() * 0.9) * m.s("size").val / 100 * (m.b("pulse") ? 1 + 0.07 * Math.sin(t * 3) : 1);
        double y = e.y + h * m.s("height").val / 100 + (m.b("bob") ? Math.sin(t * 2) * h * 0.12 : 0);
        float w = m.i("width");
        int seg = 56;
        float[] prev = null;
        for (int i = 0; i <= seg; i++) {
            double a = i * Math.PI * 2 / seg + (m.b("spin") ? t * 1.2 : 0);
            float[] q = p(e.x + Math.cos(a) * r, y, e.z + Math.sin(a) * r, ctx);
            double k = m.b("grad") ? 0.5 + 0.5 * Math.sin(i * Math.PI * 2 / seg - t * 1.5) : 0;
            double fade = m.b("spin") ? 0.3 + 0.7 * (0.5 + 0.5 * Math.sin(i * Math.PI * 2 / seg - t * 2)) : 1;
            int c = mix(c1, c2, k);
            if (glow > 0) thick(ctx, prev, q, argb(espA * glow * 0.3 * fade, c), w * 3);
            thick(ctx, prev, q, argb(espA * fade, c), w);
            prev = q;
        }
    }

    static void bodyGlow(DrawContext ctx, MinecraftClient mc, int sw, int sh, float td) {
        var m = Extras.BODYGLOW;
        int who = m.i("who"), mode = m.i("mode"), c1 = rgb(m, "color"), c2 = rgb(m, "color2");
        double scale = m.i("size") / 6.0, power = m.s("power").val / 100, time = now() % 1000000 / 1000.0;
        boolean third = !mc.options.getPerspective().isFirstPerson();
        for (var e : mc.world.getPlayers()) {
            boolean me = e == mc.player;
            if (me && (who == 0 || !third) || !me && (who == 1 || !mc.player.canSee(e))) continue;
            Vec3d at = e.getLerpedPos(td);
            double h = e.getHeight();
            if (mode == 1) {
                double grow = 1 + 0.08 * scale;
                figure(ctx, at.x, at.y - h * (grow - 1) / 2, at.z, h * grow, argb(power * 0.3, c2), 8);
                figure(ctx, at.x, at.y - h * (grow - 1) / 2, at.z, h * grow, argb(power, c1), 2);
            } else if (mode == 2) {
                for (int i = 0; i < 24; i++) {
                    double k = (time * 0.6 + i / 24.0) % 1, a = i * 2.4 + time;
                    float[] q = p(at.x + Math.cos(a) * 0.5 * scale, at.y + k * h * 1.1, at.z + Math.sin(a) * 0.5 * scale, ctx);
                    if (q != null) Delvia.sprite(ctx, Delvia.GLOW, q[0], q[1], 0.25f * perBlock(ctx, q[2]),
                            argb(power * (1 - k), mix(c1, c2, k)));
                }
            } else {
                double pulse = mode == 3 ? 0.75 + 0.25 * Math.sin(time * 5) : 1;
                for (int i = 0; i < 4; i++) {
                    float[] q = p(at.x, at.y + h * (0.15 + 0.23 * i), at.z, ctx);
                    if (q != null) Delvia.sprite(ctx, Delvia.GLOW, q[0], q[1],
                            Math.min(260f, perBlock(ctx, q[2]) * (float) (0.9 * scale * pulse)), argb(power * 0.6, mix(c2, c1, i / 3.0)));
                }
            }
        }
    }

    // ---------- HUD layer ----------
    static void hud(DrawContext ctx, MinecraftClient mc, int sw, int sh, boolean demo) {
        if (mc.player == null) return;
        long t = now();
        var tm = Delvia.TOTEMFX;
        if (tm.on && tm.b("flash") && t - flashAt < 600) {
            double a = (1 - (t - flashAt) / 600.0) * tm.i("power") / 14.0;
            int c = rgb(tm, "color");
            ctx.fillGradient(0, 0, sw, sh / 3, argb(a, c), c);
            ctx.fillGradient(0, sh - sh / 3, sw, sh, c, argb(a, c));
        }
        lowHp(ctx, mc, sw, sh);
        if (Delvia.VIEW.on && Delvia.VIEW.b("hglow") && mc.options.getPerspective().isFirstPerson())
            Delvia.sprite(ctx, Delvia.GLOW, sw * 0.78f, sh * 0.85f, sh * 0.6f, argb(0.35, rgb(Delvia.VIEW, "hcolor")));
        handShader(ctx, mc, sw, sh);
        if (COMBO.on) combo(ctx, mc, sw, sh, demo);
        if (TOTEMS.on) totems(ctx, mc, sw, sh, demo);
        if (SHULKER.on && mc.currentScreen == null) worldShulker(ctx, mc, sw, sh);
    }

    static void lowHp(DrawContext ctx, MinecraftClient mc, int sw, int sh) {
        var m = Delvia.LOWHP;
        float hp = mc.player.getHealth();
        if (!m.on || hp <= 0 || hp >= m.s("hp").val) return;
        double pulse = Math.pow(Math.abs(Math.sin(now() % 1000000 / (260.0 - m.i("power") * 14))), 3);
        double a = 0.25 + pulse * m.i("power") / 20.0;
        int c = rgb(m, "color");
        ctx.fillGradient(0, 0, sw, sh / 4, argb(a, c), c);
        ctx.fillGradient(0, sh - sh / 4, sw, sh, c, argb(a, c));
        for (int i = 0; i < 24; i++) {
            int col = argb(a * (1 - i / 24.0), c);
            ctx.fill(i * 2, 0, i * 2 + 2, sh, col);
            ctx.fill(sw - i * 2 - 2, 0, sw - i * 2, sh, col);
        }
        if (!m.b("heart")) return;
        float x = (float) (sw * m.s("x").val / 100), y = (float) (sh * m.s("y").val / 100);
        heart(ctx, x, y, 20 + (float) (pulse * m.i("power")), 0xFF000000 | c);
        Text text = Delvia.t(String.valueOf((int) Math.ceil(hp)));
        ctx.drawText(mc.textRenderer, text, (int) x - mc.textRenderer.getWidth(text) / 2, (int) y - 5, 0xFFFFFFFF, true);
    }

    static void combo(DrawContext ctx, MinecraftClient mc, int sw, int sh, boolean demo) {
        long t = now(), window = COMBO.i("window") * 1000L;
        boolean live = combo > 0 && t < comboEnd;
        if (!live && !demo) return;
        int n = live ? combo : 5, style = COMBO.i("style");
        float left = live ? (comboEnd - t) / (float) window : 0.7f;
        int w = style == 0 ? 74 : 58, h = style == 0 ? 34 : style == 1 ? 18 : 12;
        int c = mix(rgb(COMBO, "color"), rgb(COMBO, "color2"), n / 12.0);
        Delvia.begin(ctx, COMBO, sw / 2 + 60, sh / 2 - 17, w, h);
        if (style != 2) Delvia.round(ctx, 0, 0, w, h, 6, Delvia.bg(COMBO));
        Text text = Delvia.t(style == 0 ? "x" + n : n + " hits");
        float scale = style == 0 ? 2f + 0.5f * Math.max(0, 1 - (t - comboBorn) / 180f) : 1f;
        var m = ctx.getMatrices();
        m.pushMatrix();
        m.translate(w / 2f, style == 0 ? 14 : 6);
        m.scale(scale, scale);
        ctx.drawText(mc.textRenderer, text, -mc.textRenderer.getWidth(text) / 2, -4, 0xFF000000 | c, true);
        m.popMatrix();
        ctx.fill(4, h - 4, w - 4, h - 2, 0x60FFFFFF);
        ctx.fill(4, h - 4, 4 + (int) ((w - 8) * left), h - 2, 0xFF000000 | c);
        m.popMatrix();
    }

    static void panel(DrawContext ctx, MinecraftClient mc, Delvia.Mod mod, int x, int y, List<String> lines) {
        int w = 70;
        for (String s : lines) w = Math.max(w, mc.textRenderer.getWidth(Delvia.t(s)) + 12);
        int h = lines.size() * 11 + 6;
        Delvia.begin(ctx, mod, x, y, w, h);
        Delvia.round(ctx, 0, 0, w, h, 6, Delvia.bg(mod));
        for (int i = 0; i < lines.size(); i++) ctx.drawText(mc.textRenderer, Delvia.t(lines.get(i)), 6, 4 + i * 11, 0xFFFFFFFF, false);
        ctx.getMatrices().popMatrix();
    }

    static void totems(DrawContext ctx, MinecraftClient mc, int sw, int sh, boolean demo) {
        long t = now(), keep = TOTEMS.i("sec") * 1000L;
        int format = TOTEMS.i("format");
        List<String> lines = new ArrayList<>();
        List<Map.Entry<String, Totem>> all = new ArrayList<>(POPS.entrySet());
        all.sort((a, b) -> Long.compare(b.getValue().last, a.getValue().last));
        for (var e : all) {
            if (t - e.getValue().last > keep || lines.size() >= TOTEMS.i("rows")) continue;
            int n = e.getValue().count;
            lines.add(format == 0 ? e.getKey() + " x" + n : format == 1 ? e.getKey() + ": " + n + " totems"
                    : n + " " + e.getKey().substring(0, Math.min(6, e.getKey().length())));
        }
        if (lines.isEmpty() && demo) lines.add("Steve x2");
        if (!lines.isEmpty()) panel(ctx, mc, TOTEMS, 6, sh / 2 + 30, lines);
    }

    // ---------- shulker ----------
    static boolean isShulker(ItemStack s) {
        return s.getItem() instanceof BlockItem b && b.getBlock() instanceof ShulkerBoxBlock;
    }

    static void shulker(DrawContext ctx, ItemStack box, int x, int y) {
        var content = box.get(DataComponentTypes.CONTAINER);
        if (content == null) return;
        DefaultedList<ItemStack> items = DefaultedList.ofSize(27, ItemStack.EMPTY);
        content.copyTo(items);
        var m = SHULKER;
        int w = 168, h = 60, frame = m.i("frame"), c = rgb(m, "color");
        if (frame == 2) for (int i = 4; i > 0; i--) Delvia.outline(ctx, x - i, y - i, w + i * 2, h + i * 2, argb(0.35 / i, c));
        ctx.fill(x, y, x + w, y + h, argb(m.s("alpha").val / 100, 0x17161C));
        if (frame > 0) Delvia.outline(ctx, x, y, w, h, 0xFF000000 | c);
        for (int i = 0; i < 27; i++) {
            int ix = x + 4 + i % 9 * 18, iy = y + 4 + i / 9 * 18;
            ctx.drawItem(items.get(i), ix, iy);
            if (m.b("counts")) ctx.drawStackOverlay(MinecraftClient.getInstance().textRenderer, items.get(i), ix, iy);
        }
    }

    static void worldShulker(DrawContext ctx, MinecraftClient mc, int sw, int sh) {
        ItemStack found = null;
        if (SHULKER.b("world")) {
            Vec3d eye = mc.player.getEyePos(), look = mc.player.getRotationVec(1f);
            double best = 0.97;
            for (ItemEntity e : mc.world.getEntitiesByClass(ItemEntity.class, mc.player.getBoundingBox().expand(8), x -> isShulker(x.getStack()))) {
                Vec3d to = new Vec3d(e.getX(), e.getY() + 0.2, e.getZ()).subtract(eye);
                double dot = to.normalize().dotProduct(look);
                if (dot > best) { best = dot; found = e.getStack(); }
            }
        }
        if (found == null && SHULKER.b("held") && isShulker(mc.player.getMainHandStack())) found = mc.player.getMainHandStack();
        if (found != null) shulker(ctx, found, sw / 2 - 84, sh / 2 + 16);
    }

    // ---------- reworked HUD widgets ----------
    static void armor(DrawContext ctx, MinecraftClient mc, int sw, int sh) {
        var m = Delvia.ARMOR;
        boolean flat = m.i("dir") == 1, text = m.b("pct");
        int w = flat ? 100 : 56, h = flat ? (text ? 34 : 22) : 76;
        Delvia.begin(ctx, m, sw / 2 + 110, sh - (flat ? 60 : 80), w, h);
        Delvia.round(ctx, 0, 0, w, h, 7, Delvia.bg(m));
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (int i = 0; i < 4; i++) {
            ItemStack s = mc.player.getEquippedStack(slots[i]);
            int x = flat ? 4 + i * 24 : 3, y = flat ? 3 : 3 + i * 18;
            Delvia.item(ctx, s, x, y);
            if (!text || s.isEmpty() || !s.isDamageable()) continue;
            int left = s.getMaxDamage() - s.getDamage(), pct = 100 * left / s.getMaxDamage();
            int col = 0xFF000000 | auto(m, "tone", pct > 50 ? 0x55FF55 : pct > 20 ? 0xFFFF55 : 0xFF5555);
            int tx = flat ? x - 2 : 22, ty = flat ? 22 : 8 + i * 18;
            if (m.i("text") == 2) {
                int bw = flat ? 20 : 30;
                ctx.fill(tx, ty + 2, tx + bw, ty + 5, 0xFF33303F);
                ctx.fill(tx, ty + 2, tx + bw * pct / 100, ty + 5, col);
            } else ctx.drawText(mc.textRenderer, Delvia.t(m.i("text") == 0 ? pct + "%" : String.valueOf(left)), tx, ty, col, false);
        }
        ctx.getMatrices().popMatrix();
    }

    static void frame(DrawContext ctx, Delvia.Mod m, int w, int h) {
        int f = m.i("frame"), c = rgb(m, "color");
        if (f == 2) for (int i = 3; i > 0; i--) Delvia.outline(ctx, -i, -i, w + i * 2, h + i * 2, argb(0.35 / i, c));
        if (f > 0) Delvia.outline(ctx, 0, 0, w, h, 0xFF000000 | c);
    }

    static void hotkeys(DrawContext ctx, MinecraftClient mc, int sw) {
        var m = Delvia.KEYBINDS;
        boolean demo = mc.currentScreen != null, large = m.i("font") == 1;
        List<Map.Entry<String, KeyBinding>> list = new ArrayList<>();
        for (var en : Delvia.BINDS.entrySet()) {
            boolean locked = false;
            for (boolean l : Delvia.LOCKED) locked |= l;
            boolean active = en.getValue().isPressed() || en.getKey().equals("Free look") && Delvia.freeLooking
                    || en.getKey().equals("Lock slot") && Delvia.LOCKSLOT.on && locked;
            if (demo || m.i("filter") == 0 || m.i("filter") == 1 && active || m.i("filter") == 2 && !en.getValue().isUnbound())
                list.add(en);
        }
        if (list.isEmpty()) return;
        int row = large ? 13 : 11, w = large ? 112 : 96, h = list.size() * row + 19;
        Delvia.begin(ctx, m, sw - w - 6, 60, w, h);
        Delvia.round(ctx, 0, 0, w, h, 6, Delvia.bg(m));
        Delvia.header(ctx, mc, "Keybinds");
        int y = 17;
        for (var en : list) {
            String key = en.getValue().getBoundKeyLocalizedText().getString();
            boolean down = en.getValue().isPressed();
            Text name = large ? Text.literal(en.getKey()) : Delvia.t(en.getKey());
            Text bound = large ? Text.literal(key) : Delvia.t(key);
            int kw = mc.textRenderer.getWidth(bound);
            ctx.fill(3, y, 4, y + 8, down ? 0xFF7CE38B : Delvia.ACCENT);
            ctx.drawText(mc.textRenderer, name, 7, y, down ? 0xFFFFFFFF : Delvia.GREY, false);
            ctx.drawText(mc.textRenderer, bound, w - kw - 6, y, 0xFFFFFFFF, false);
            y += row;
        }
        ctx.getMatrices().popMatrix();
    }

    static String pickText(Delvia.Pick p) {
        String name = p.item.getName().getString();
        int f = Delvia.PICKUPS.i("format");
        return f == 0 ? "+" + p.count + " " + name : f == 1 ? name + " x" + p.count : "+" + p.count;
    }

    // ---------- predictions and arrow tags ----------
    static void predictSegment(DrawContext ctx, float[] a, float[] b, int col, int i, int size) {
        var m = Delvia.PREDICT;
        int c = m.b("grad") && col != 0xFFFF5555 ? 0xFF000000 | mix(col, rgb(m, "color2"), i / (double) size) : col;
        if (m.b("glow")) thick(ctx, a, b, (c & 0xFFFFFF) | 0x40000000, m.i("width") * 3);
        thick(ctx, a, b, c, m.i("width"));
    }

    static String arrowText(String name, long dist) {
        int f = Extras.ARROWTAG.i("format");
        return f == 0 ? name + " " + dist + "m" : f == 1 ? name : f == 2 ? dist + "m" : "[" + name + "] " + dist + "m";
    }

    // ---------- crosshair ----------
    static final int GRID = 15;

    static String pixels() {
        String s = Delvia.saved.getProperty("xhair", "");
        if (s.length() == GRID * GRID) return s;
        StringBuilder b = new StringBuilder();
        for (int y = 0; y < GRID; y++) for (int x = 0; x < GRID; x++)
            b.append((x == 7 && Math.abs(y - 7) > 1 && Math.abs(y - 7) < 6) || (y == 7 && Math.abs(x - 7) > 1 && Math.abs(x - 7) < 6) ? '1' : '0');
        return b.toString();
    }

    static void crosshairExtra(DrawContext ctx, int cx, int cy, int style, int size, int gap, int th, boolean outline, int col) {
        List<int[]> r = new ArrayList<>();
        int y0 = cy - th / 2, x0 = cx - th / 2;
        if (style == 3) {
            r.add(new int[]{x0 - gap - size, y0, x0 - gap, y0 + th});
            r.add(new int[]{x0 + th + gap, y0, x0 + th + gap + size, y0 + th});
            r.add(new int[]{x0, y0 + th + gap, x0 + th, y0 + th + gap + size});
        } else if (style == 4) {
            for (int i = gap + 1; i <= gap + size; i++) for (int a = -1; a <= 1; a += 2) for (int b = -1; b <= 1; b += 2)
                r.add(new int[]{x0 + a * i, y0 + b * i, x0 + a * i + th, y0 + b * i + th});
        } else if (style == 5) {
            int d = gap + size;
            r.add(new int[]{cx - d, cy - d, cx + d, cy - d + th});
            r.add(new int[]{cx - d, cy + d - th, cx + d, cy + d});
            r.add(new int[]{cx - d, cy - d, cx - d + th, cy + d});
            r.add(new int[]{cx + d - th, cy - d, cx + d, cy + d});
        } else {
            String s = pixels();
            for (int i = 0; i < s.length(); i++) if (s.charAt(i) == '1') {
                int x = cx + (i % GRID - 7) * th, y = cy + (i / GRID - 7) * th;
                r.add(new int[]{x, y, x + th, y + th});
            }
        }
        if (outline) for (int[] v : r) ctx.fill(v[0] - 1, v[1] - 1, v[2] + 1, v[3] + 1, 0xFF000000);
        for (int[] v : r) ctx.fill(v[0], v[1], v[2], v[3], col);
    }

    static class CrosshairEditor extends Screen {
        private final Screen parent;
        private final char[] data = pixels().toCharArray();
        private char brush = '1';

        CrosshairEditor(Screen parent) {
            super(Text.literal("Crosshair"));
            this.parent = parent;
        }

        private int cell() { return Math.max(5, Math.min(12, (height - 60) / GRID)); }
        private int gx() { return width / 2 - GRID * cell() / 2; }
        private int gy() { return height / 2 - GRID * cell() / 2 - 10; }

        @Override
        public void render(DrawContext ctx, int mx, int my, float delta) {
            super.render(ctx, mx, my, delta);
            int c = cell(), x = gx(), y = gy(), bottom = y + GRID * c + 8;
            for (int i = 0; i < data.length; i++) {
                int px = x + i % GRID * c, py = y + i / GRID * c;
                ctx.fill(px, py, px + c - 1, py + c - 1, data[i] == '1' ? Delvia.ACCENT : i == 112 ? 0xFF55506A : 0xFF25202F);
            }
            ctx.fill(width / 2 - 62, bottom, width / 2 - 4, bottom + 16, Delvia.CARD_ON);
            ctx.fill(width / 2 + 4, bottom, width / 2 + 62, bottom + 16, Delvia.SW_ON);
            ctx.drawText(textRenderer, Delvia.t("Clear"), width / 2 - 45, bottom + 4, 0xFFFFFFFF, false);
            ctx.drawText(textRenderer, Delvia.t("Done"), width / 2 + 22, bottom + 4, 0xFFFFFFFF, false);
        }

        private int index(double mx, double my) {
            int x = (int) Math.floor((mx - gx()) / cell()), y = (int) Math.floor((my - gy()) / cell());
            return x < 0 || y < 0 || x >= GRID || y >= GRID ? -1 : y * GRID + x;
        }

        @Override
        public boolean mouseClicked(Click click, boolean doubled) {
            int i = index(click.x(), click.y());
            if (i >= 0) {
                brush = data[i] == '1' ? '0' : '1';
                data[i] = brush;
                return true;
            }
            int bottom = gy() + GRID * cell() + 8;
            if (click.y() >= bottom && click.y() < bottom + 16) {
                if (click.x() >= width / 2 - 62 && click.x() < width / 2 - 4) Arrays.fill(data, '0');
                if (click.x() >= width / 2 + 4 && click.x() < width / 2 + 62) close();
            }
            return true;
        }

        @Override
        public boolean mouseDragged(Click click, double dx, double dy) {
            int i = index(click.x(), click.y());
            if (i >= 0) data[i] = brush;
            return true;
        }

        @Override
        public void removed() {
            Delvia.saved.setProperty("xhair", new String(data));
            Delvia.save();
        }

        @Override
        public void close() { client.setScreen(parent); }
    }
}
