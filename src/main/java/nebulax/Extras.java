package nebulax;

import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * Дополнительные модули Nebulax. Подключаются тремя вызовами из Nebulax.java:
 * Extras.init() / Extras.tick(client) / Extras.draw(...).
 * Новых миксинов нет, всё рисуется поверх HUD так же, как существующие эффекты.
 */
public class Extras {
    static final String[] SNDN = {"Off", "Orb", "Level Up", "Bell", "Chime", "Anvil"};
    static final SoundEvent[] SND = {null, SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, SoundEvents.ENTITY_PLAYER_LEVELUP,
            SoundEvents.BLOCK_BELL_USE, SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundEvents.BLOCK_ANVIL_LAND};

    // ---------- модули ----------
    static final Nebulax.Mod BODYGLOW = Nebulax.mod("bodyglow", "Body Glow", 0, false, false, false,
            Nebulax.mode("who", "Show for", 0, "Others", "Me", "All"),
            Nebulax.mode("color", "Color", 1, Nebulax.COLORN),
            Nebulax.slider("size", "Size", 3, 12, 6));
    static final Nebulax.Mod WINGS = Nebulax.mod("wings", "Wings", 0, false, false, false,
            Nebulax.mode("style", "Style", 0, "Angel", "Dragon", "Butterfly"),
            Nebulax.mode("color", "Color", 0, Nebulax.COLORN),
            Nebulax.slider("size", "Size", 5, 20, 10));
    static final Nebulax.Mod ACCESSORY = Nebulax.mod("accessory", "Accessories", 0, false, false, false,
            Nebulax.mode("type", "Type", 0, "Crown", "Horns", "Cat Ears"),
            Nebulax.mode("color", "Color", 5, Nebulax.COLORN));
    static final Nebulax.Mod WEATHER = Nebulax.mod("weather", "Custom Weather", 0, false, false, false,
            Nebulax.mode("type", "Weather", 0, "Snow", "Blizzard", "Rain", "Puddles", "Thunder", "Screen Stars", "Spring", "Summer", "Autumn", "Halloween"),
            Nebulax.slider("amount", "Intensity", 1, 10, 4),
            Nebulax.slider("wind", "Wind", 0, 100, 30),
            Nebulax.slider("haze", "Haze", 0, 100, 30),
            Nebulax.bool("puddles", "Puddles", true),
            Nebulax.slider("count", "Count", 10, 150, 40),
            Nebulax.slider("speed", "Speed", 20, 300, 100),
            Nebulax.slider("size", "Size", 50, 300, 100));
    static final Nebulax.Mod ATMOS = Nebulax.mod("atmos", "Atmosphere", 0, false, false, false,
            Nebulax.mode("preset", "Preset", 0, "Dusk", "Sunset", "Night", "Overcast", "Dawn", "Toxic", "Galaxy", "Halloween"),
            Nebulax.slider("power", "Intensity", 10, 100, 50),
            Nebulax.bool("stars", "Stars", true));
    static final Nebulax.Mod ARROWTAG = Nebulax.mod("arrowtag", "Arrow Nametag", 0, false, false, false,
            Nebulax.slider("range", "Range", 16, 128, 64),
            Nebulax.mode("color", "Color", 5, Nebulax.COLORN));

    static final Nebulax.Mod HITRANGE = Nebulax.mod("hitrange", "Hit Range", 1, true, true, false);
    static final Nebulax.Mod MACE = Nebulax.mod("mace", "Mace Helper", 1, true, true, false);

    static final Nebulax.Mod AUTOCMD = Nebulax.mod("autocmd", "Auto Command", 2, false, false, false,
            Nebulax.bool("join", "On join", true),
            Nebulax.slider("repeat", "Repeat (sec)", 0, 600, 0));
    static final Nebulax.Mod SOUNDS = Nebulax.mod("sounds", "Custom Sounds", 2, false, false, false,
            Nebulax.mode("kill", "Kill sound", 2, SNDN),
            Nebulax.mode("totem", "Totem sound", 3, SNDN),
            Nebulax.slider("vol", "Volume", 10, 100, 70));
    static final Nebulax.Mod EMOTES = Nebulax.mod("emotes", "Emotes", 2, false, false, true,
            Nebulax.mode("fx", "Effect", 3, Nebulax.FXN));
    static final Nebulax.Mod PHRASES = Nebulax.mod("phrases", "Phrases", 2, false, false, false,
            Nebulax.mode("order", "Order", 0, "In order", "Random"));
    static final Nebulax.Mod OVERLAY = Nebulax.mod("overlay", "Quick Overlay", 2, false, false, true);
    static final Nebulax.Mod FTHELPER = Nebulax.mod("fthelper", "FT Helper", 2, true, true, true,
            Nebulax.bool("preview", "Preview zone", true),
            Nebulax.bool("timers", "Timers", true),
            Nebulax.slider("trap", "Trap size", 2, 5, 3),
            Nebulax.slider("plast", "Plast size", 3, 9, 5),
            Nebulax.mode("color", "Color", 4, Nebulax.COLORN), Nebulax.bool("lines", "Lines after placing", false));

    static KeyBinding emoteKey, phraseKey, overlayKey;

    // ---------- файлы настроек ----------
    static final String PHRASES_DEF = "# Одна фраза на строку. Строки с # игнорируются.\n# Если фраза начинается с /, она отправится как команда.\ngg\nez\ngl hf\nwp\n";
    static final String AUTOCMD_DEF = "# Первая строка без # будет выполнена (с / или без).\n# Пример:\n# /home\n";

    static Path cfg(String name) {
        return FabricLoader.getInstance().getConfigDir().resolve(name);
    }

    static List<String> lines(String file, String defaults) {
        List<String> out = new ArrayList<>();
        Path f = cfg(file);
        try {
            if (!Files.exists(f)) Files.writeString(f, defaults, StandardCharsets.UTF_8);
            for (String s : Files.readAllLines(f, StandardCharsets.UTF_8)) {
                s = s.trim();
                if (!s.isEmpty() && !s.startsWith("#")) out.add(s);
            }
        } catch (IOException ignored) {
        }
        return out;
    }

    static void send(MinecraftClient c, String s) {
        var h = c.getNetworkHandler();
        if (h == null || s == null) return;
        s = s.trim();
        if (s.isEmpty()) return;
        if (s.startsWith("/")) h.sendChatCommand(s.substring(1));
        else h.sendChatMessage(s);
    }

    // ---------- состояние ----------
    static class Tgt {
        LivingEntity e;
        int age;
    }
    static final List<Tgt> TGTS = new ArrayList<>();
    static double lastDist;
    static long lastDistTick = -999;
    static int lastTot = -1, emoteLeft = 0, phraseIdx = 0;
    static boolean joined = false;
    static int acDelay = -1, acRepeat = 0;

    static class P {
        double x, y, z, vx, vy, vz;
        int age, life;
    }
    static final List<P> WP = new ArrayList<>();

    static class Rip {
        double x, y, z;
        long born;
        int life;
    }
    static final List<Rip> RIPS = new ArrayList<>();

    // ---------- инициализация ----------
    public static void init() {
        emoteKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Nebulax: Emote", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_B, Nebulax.CAT));
        phraseKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Nebulax: Phrase", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_V, Nebulax.CAT));
        overlayKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Nebulax: Overlay (Shift+Tab)", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_TAB, Nebulax.CAT));

        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (world.isClient() && entity instanceof LivingEntity le) {
                lastDist = reach(player, entity);
                lastDistTick = Nebulax.tickCount;
                boolean found = false;
                for (Tgt t : TGTS) {
                    if (t.e == le) { t.age = 0; found = true; break; }
                }
                if (!found) {
                    Tgt t = new Tgt();
                    t.e = le;
                    TGTS.add(t);
                }
            }
            return ActionResult.PASS;
        });

        String[][] ru = {
                {"Body Glow", "Свечение тела"}, {"Show for", "Показывать"}, {"Others", "Другие"}, {"Me", "Я"}, {"All", "Все"},
                {"Wings", "Крылья"}, {"Style", "Стиль"}, {"Angel", "Ангел"}, {"Dragon", "Дракон"}, {"Butterfly", "Бабочка"},
                {"Accessories", "Аксессуары"}, {"Type", "Тип"}, {"Crown", "Корона"}, {"Horns", "Рога"}, {"Cat Ears", "Ушки"},
                {"Custom Weather", "Своя погода"}, {"Blizzard", "Метель"}, {"Rain", "Дождь"}, {"Puddles", "Лужи"},
                {"Arrow Nametag", "Ники стрел"}, {"Hit Range", "Дистанция удара"}, {"Mace Helper", "Помощник булавы"},
                {"Auto Command", "Автокоманда"}, {"On join", "При входе"}, {"Repeat (sec)", "Повтор (сек)"},
                {"Custom Sounds", "Свои звуки"}, {"Kill sound", "Звук убийства"}, {"Totem sound", "Звук тотема"},
                {"Off", "Выкл"}, {"Level Up", "Уровень"}, {"Bell", "Колокол"}, {"Chime", "Звон"},
                {"Emotes", "Эмоции"}, {"Phrases", "Фразы"}, {"Order", "Порядок"}, {"In order", "По порядку"}, {"Random", "Случайно"},
                {"Quick Overlay", "Быстрый оверлей"}, {"Fall", "Падение"}, {"Smash", "Удар"}, {"Ready", "Готово"},
                {"FT Helper", "FT Хелпер"}, {"Preview zone", "Зона предикта"}, {"Timers", "Таймеры"},
                {"Intensity", "Сила осадков"}, {"Wind", "Ветер"}, {"Haze", "Плотность дымки"}, {"Weather", "Погода"}, {"Snow", "Снегопад"}, {"Thunder", "Гроза"},
                {"Atmosphere", "Атмосфера"}, {"Preset", "Пресет"}, {"Dusk", "Сумерки"}, {"Sunset", "Закат"}, {"Night", "Ночь"},
                {"Overcast", "Пасмурно"}, {"Dawn", "Рассвет"}, {"Toxic", "Токсик"}, {"Stars", "Звёзды"},
                {"Trap size", "Размер трапки"}, {"Plast size", "Размер пласта"}, {"Trap", "Трапка"}, {"Plast", "Пласт"}
        };
        for (String[] r : ru) Nebulax.RU.put(r[0], r[1]);
    }

    // ---------- тики ----------
    public static void tick(MinecraftClient c) {
        tickKeys(c);
        tickAuto(c);
        tickSounds(c);
        tickEmote(c);
        tickWeather(c);
        tickFt(c);
    }

    static void tickKeys(MinecraftClient c) {
        while (emoteKey.wasPressed()) {
            if (EMOTES.on && c.player != null && c.currentScreen == null) emoteLeft = 30;
        }
        while (phraseKey.wasPressed()) {
            if (PHRASES.on && c.player != null && c.currentScreen == null) sendPhrase(c);
        }
        while (overlayKey.wasPressed()) {
            if (OVERLAY.on && c.player != null && c.currentScreen == null && c.options.sneakKey.isPressed()) {
                c.setScreen(new Overlay());
            }
        }
    }

    static void sendPhrase(MinecraftClient c) {
        List<String> l = lines("nebulax_phrases.txt", PHRASES_DEF);
        if (l.isEmpty()) return;
        int i = PHRASES.i("order") == 1 ? (int) (Math.random() * l.size()) : (phraseIdx++ % l.size());
        send(c, l.get(i));
    }

    static void tickAuto(MinecraftClient c) {
        boolean in = c.player != null && c.world != null && c.getNetworkHandler() != null;
        if (!in) {
            joined = false;
            acDelay = -1;
            acRepeat = 0;
            return;
        }
        if (!joined) {
            joined = true;
            acDelay = 60;
            acRepeat = 0;
        }
        if (!AUTOCMD.on) return;
        if (acDelay > 0 && --acDelay == 0 && AUTOCMD.b("join")) runAuto(c);
        int rep = AUTOCMD.i("repeat");
        if (rep > 0) {
            if (++acRepeat >= rep * 20) {
                acRepeat = 0;
                runAuto(c);
            }
        } else {
            acRepeat = 0;
        }
    }

    static void runAuto(MinecraftClient c) {
        List<String> l = lines("nebulax_autocmd.txt", AUTOCMD_DEF);
        if (!l.isEmpty()) send(c, l.get(0));
    }

    static void play(MinecraftClient c, int idx) {
        if (idx <= 0 || idx >= SND.length || c.player == null) return;
        c.player.playSound(SND[idx], SOUNDS.i("vol") / 100f, 1f);
    }

    static void tickSounds(MinecraftClient c) {
        if (c.player == null || c.world == null) {
            TGTS.clear();
            lastTot = -1;
            return;
        }
        Iterator<Tgt> it = TGTS.iterator();
        while (it.hasNext()) {
            Tgt t = it.next();
            t.age++;
            if (t.e.isDead() || t.e.getHealth() <= 0f) {
                if (SOUNDS.on) play(c, SOUNDS.i("kill"));
                it.remove();
            } else if (t.age > 100) {
                it.remove();
            }
        }
        int tot = 0;
        var inv = c.player.getInventory();
        for (int i = 0; i < inv.size(); i++) {
            ItemStack s = inv.getStack(i);
            if (s.getItem() == Items.TOTEM_OF_UNDYING) tot += s.getCount();
        }
        if (lastTot >= 0 && tot < lastTot && SOUNDS.on && (c.player.hurtTime > 0 || c.player.getHealth() <= 4f)) {
            play(c, SOUNDS.i("totem"));
        }
        lastTot = tot;
    }

    static void tickEmote(MinecraftClient c) {
        if (emoteLeft <= 0 || c.player == null) { emoteLeft = 0; return; }
        var p = c.player;
        int fx = EMOTES.i("fx");
        double a = emoteLeft * 0.55;
        double x = p.getX(), y = p.getY() + p.getHeight() + 0.45, z = p.getZ();
        for (int k = 0; k < 2; k++) {
            double ang = a + k * Math.PI;
            Nebulax.dot(Nebulax.FXCOL[fx], 6f, 22, x + Math.cos(ang) * 0.55, y - emoteLeft * 0.004, z + Math.sin(ang) * 0.55,
                    0, 0.02, 0);
        }
        if (emoteLeft == 30) {
            Nebulax.burst(x, y, z, fx, 30, 0.2);
            p.playSound(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.4f);
        }
        emoteLeft--;
    }

    // ---------- небо и атмосфера ----------
    static float flash = 0f;
    static int flashWait = 120;

    static final int[] SKY_TOP = {0xB0201848, 0x90402060, 0xC0050818, 0x90606670, 0x80305080, 0x80103010, 0xC0140A3A, 0xB0200A28};
    static final int[] SKY_HOR = {0x70C0508A, 0xA0FF7A30, 0x80102048, 0x90909AA2, 0x80FFB070, 0x8070D040, 0x906A34B8, 0xA0FF6A10};
    static final double[][] STARS = new double[70][3];
    static {
        java.util.Random rnd = new java.util.Random(7);
        for (double[] s : STARS) {
            double az = rnd.nextDouble() * Math.PI * 2, el = Math.toRadians(10 + rnd.nextDouble() * 75);
            s[0] = Math.cos(el) * Math.cos(az);
            s[1] = Math.sin(el);
            s[2] = Math.cos(el) * Math.sin(az);
        }
    }

    // Линия горизонта на экране по наклону камеры
    static int horizonY(int sh) {
        double half = Math.tan(Math.toRadians(Nebulax.camFov) / 2);
        double y = sh / 2.0 - Math.tan(Math.toRadians(Nebulax.camPitch)) / half * sh / 2.0;
        return (int) Math.max(0, Math.min(sh, y));
    }

    // Плавный градиент от верха экрана до горизонта (полосками)
    static void skyTint(DrawContext ctx, int sw, int sh, int top, int hor, double power) {
        int hy = horizonY(sh);
        if (hy <= 0) return;
        for (int y = 0; y < hy; y += 3) {
            float t = (float) y / hy;
            int c = net.minecraft.util.math.ColorHelper.lerp(t, top, hor);
            int a = (int) Math.min(255, ((c >>> 24) & 255) * power);
            ctx.fill(0, y, sw, Math.min(hy, y + 3), (a << 24) | (c & 0xFFFFFF));
        }
    }

    static void atmosDraw(DrawContext ctx, MinecraftClient mc, int sw, int sh, float td) {
        if (!mc.world.isSkyVisible(mc.player.getBlockPos()) || Nebulax.camPos == null) return;
        int p = ATMOS.i("preset");
        double power = ATMOS.i("power") / 60.0;
        skyTint(ctx, sw, sh, SKY_TOP[p], SKY_HOR[p], power);
        if (!ATMOS.b("stars") || (p != 0 && p != 2 && p != 5 && p != 6)) return;
        int hy = horizonY(sh);
        double time = (Nebulax.tickCount + td) / 14.0;
        for (int i = 0; i < STARS.length; i++) {
            double[] s = STARS[i];
            float[] q = Nebulax.project(Nebulax.camPos.x + s[0] * 100, Nebulax.camPos.y + s[1] * 100, Nebulax.camPos.z + s[2] * 100, sw, sh);
            if (q == null || q[1] > hy - 4) continue;
            int a = (int) ((0.35 + 0.35 * Math.sin(time + i * 1.7)) * 255 * Math.min(1.0, power));
            Nebulax.sprite(ctx, Nebulax.GLOW, q[0], q[1], 2.5f + (i % 3), (a << 24) | 0xF4F0FF);
        }
    }

    // ---------- погода ----------
    static void tickWeather(MinecraftClient c) {
        if (!WEATHER.on || WEATHER.i("type") >= 5 || c.player == null || c.world == null) {
            WP.clear();
            RIPS.clear();
            return;
        }
        int type = WEATHER.i("type"), dens = WEATHER.i("amount");
        boolean rain = type >= 2;
        boolean puddles = WEATHER.b("puddles") || type == 3;
        double wind = WEATHER.i("wind") / 50.0;
        if (type == 4 && c.world.isSkyVisible(c.player.getBlockPos())) {
            if (flashWait-- <= 0) {
                flash = 1f;
                flashWait = 90 + (int) (Math.random() * 260);
                c.player.playSound(SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 0.6f, 0.85f + (float) Math.random() * 0.3f);
            } else if (flash < 0.35f && flash > 0.2f && Math.random() < 0.12) {
                flash = 0.9f;
            }
        }
        flash *= 0.82f;
        if (flash < 0.02f) flash = 0f;
        Iterator<P> it = WP.iterator();
        while (it.hasNext()) {
            P q = it.next();
            q.x += q.vx;
            q.y += q.vy;
            q.z += q.vz;
            q.age++;
            BlockPos bp = BlockPos.ofFloored(q.x, q.y, q.z);
            boolean solid = !c.world.getBlockState(bp).isAir();
            if (solid || q.age >= q.life) {
                if (solid && rain && RIPS.size() < 24 && Math.random() < (puddles ? 0.5 : 0.08)) {
                    Rip r = new Rip();
                    r.x = q.x; r.y = bp.getY() + 1.02; r.z = q.z;
                    r.born = Nebulax.tickCount;
                    r.life = puddles ? 40 : 16;
                    RIPS.add(r);
                }
                it.remove();
            }
        }
        RIPS.removeIf(r -> Nebulax.tickCount - r.born > r.life);
        int n = dens * (type == 0 ? 2 : type == 1 ? 5 : 3);
        double px = c.player.getX(), py = c.player.getY(), pz = c.player.getZ();
        for (int i = 0; i < n && WP.size() < 700; i++) {
            double x = px + (Math.random() - 0.5) * 28, z = pz + (Math.random() - 0.5) * 28, y = py + 7 + Math.random() * 4;
            if (!c.world.isSkyVisible(BlockPos.ofFloored(x, y, z))) continue;
            P q = new P();
            q.x = x; q.y = y; q.z = z;
            switch (type) {
                case 0 -> { q.vx = (Math.random() - 0.5) * 0.02 - 0.03 * wind; q.vy = -0.05 - Math.random() * 0.03; q.vz = (Math.random() - 0.5) * 0.02; q.life = 220; }
                case 1 -> { q.vx = (-0.22 - Math.random() * 0.08) * (0.4 + wind * 0.6); q.vy = -0.07; q.vz = 0.05 + (Math.random() - 0.5) * 0.05; q.life = 120; }
                default -> { q.vx = -0.02 - 0.06 * wind; q.vy = -0.85; q.vz = 0; q.life = 40; }
            }
            WP.add(q);
        }
    }

    static void weatherDraw(DrawContext ctx, MinecraftClient mc, int sw, int sh, float td) {
        int type = WEATHER.i("type");
        if (type >= 5) { Nebulax.stars(ctx, sw, sh); return; }
        boolean puddles = WEATHER.b("puddles") || type == 3;
        boolean sky = mc.world.isSkyVisible(mc.player.getBlockPos());
        if (sky) {
            // небо темнеет и затягивается дымкой
            double power = 0.5 + WEATHER.i("amount") * 0.07;
            if (!ATMOS.on) {
                if (type >= 2) skyTint(ctx, sw, sh, type == 4 ? 0xA0262B38 : 0x80404858, type == 4 ? 0x70505868 : 0x60808A98, power);
                else skyTint(ctx, sw, sh, 0x50A8B8D0, 0x40D8E4F0, power * 0.7);
            }
            int haze = (int) (WEATHER.i("haze") / 100.0 * 0x58);
            if (haze > 0) ctx.fill(0, 0, sw, sh, (haze << 24) | (type < 2 ? 0xE6EEF8 : type == 4 ? 0x4A5062 : 0x7C8696));
            if (flash > 0f) ctx.fill(0, 0, sw, sh, ((int) (flash * 0x70) << 24) | 0xE8E8FF);
        }
        for (P q : WP) {
            float[] a = Nebulax.project(q.x + q.vx * td, q.y + q.vy * td, q.z + q.vz * td, sw, sh);
            if (a == null) continue;
            if (type < 2) {
                float size = Math.min(9f, 12f / a[2] + 1.5f);
                Nebulax.sprite(ctx, Nebulax.GLOW, a[0], a[1], size, 0xC0000000 | Visuals.auto(WEATHER, "tone", 0xFFFFFF));
            } else {
                float[] b = Nebulax.project(q.x + q.vx * (td - 0.6), q.y + q.vy * (td - 0.6), q.z + q.vz * (td - 0.6), sw, sh);
                Nebulax.line(ctx, a, b, 0x90000000 | Visuals.auto(WEATHER, "tone", 0xA8C8FF));
            }
        }
        for (Rip r : RIPS) {
            float k = Math.min(1f, (Nebulax.tickCount - r.born + td) / r.life);
            int col = ((int) (200 * (1 - k)) << 24) | Visuals.auto(WEATHER, "tone", 0xA8C8FF);
            Nebulax.ring(ctx, r.x, r.y, r.z, 0.1 + k * 0.6, col, sw, sh);
            if (puddles) Nebulax.ring(ctx, r.x, r.y, r.z, 0.05 + k * 0.9, col, sw, sh);
        }
    }

    // ---------- отрисовка ----------
    public static void draw(DrawContext ctx, MinecraftClient mc, int sw, int sh, boolean demo) {
        if (mc.world == null || mc.player == null) return;
        float td = mc.getRenderTickCounter().getTickProgress(false);
        if (ATMOS.on) atmosDraw(ctx, mc, sw, sh, td);
        if (WEATHER.on) weatherDraw(ctx, mc, sw, sh, td);
        if (BODYGLOW.on) Visuals.bodyGlow(ctx, mc, sw, sh, td);
        boolean third = !mc.options.getPerspective().isFirstPerson();
        if (third && WINGS.on) wings(ctx, mc, sw, sh, td);
        if (third && ACCESSORY.on) accessory(ctx, mc, sw, sh, td);
        if (ARROWTAG.on) arrowTags(ctx, mc, sw, sh, td);
        if (HITRANGE.on) hitRange(ctx, mc, sw, sh, demo);
        if (MACE.on) mace(ctx, mc, sw, sh, demo);
        if (FTHELPER.on) ftDraw(ctx, mc, sw, sh, demo);
    }

    static double reach(Entity from, Entity to) {
        Vec3d eye = from.getEyePos();
        Box b = to.getBoundingBox();
        double dx = Math.max(Math.max(b.minX - eye.x, 0), eye.x - b.maxX);
        double dy = Math.max(Math.max(b.minY - eye.y, 0), eye.y - b.maxY);
        double dz = Math.max(Math.max(b.minZ - eye.z, 0), eye.z - b.maxZ);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    static void bodyGlow(DrawContext ctx, MinecraftClient mc, int sw, int sh, float td) {
        int who = BODYGLOW.i("who");
        int rgb = Nebulax.COLORS[BODYGLOW.i("color")] & 0xFFFFFF;
        double scale = BODYGLOW.i("size") / 6.0;
        boolean third = !mc.options.getPerspective().isFirstPerson();
        int alpha = 0x40 + (int) (Math.abs(Math.sin((Nebulax.tickCount + td) / 12.0)) * 0x30);
        double tan = Math.tan(Math.toRadians(Nebulax.camFov) / 2);
        for (var e : mc.world.getPlayers()) {
            boolean me = e == mc.player;
            if (me && (who == 0 || !third)) continue;
            if (!me && who == 1) continue;
            if (!me && !mc.player.canSee(e)) continue;
            Vec3d pos = e.getLerpedPos(td);
            double h = e.getHeight();
            for (int i = 0; i < 4; i++) {
                float[] q = Nebulax.project(pos.x, pos.y + h * (0.15 + 0.23 * i), pos.z, sw, sh);
                if (q == null) continue;
                float perBlock = (float) (sh / (2 * tan * q[2]));
                float size = Math.min(260f, perBlock * (float) (0.9 * scale));
                Nebulax.sprite(ctx, Nebulax.GLOW, q[0], q[1], size, (alpha << 24) | rgb);
            }
        }
    }

    // Точка в системе игрока: lx вправо, ly вверх, lz назад
    static float[] local(Vec3d at, double yaw, double lx, double ly, double lz, int sw, int sh) {
        double rx = -Math.cos(yaw), rz = -Math.sin(yaw), bx = Math.sin(yaw), bz = -Math.cos(yaw);
        return Nebulax.project(at.x + rx * lx + bx * lz, at.y + ly, at.z + rz * lx + bz * lz, sw, sh);
    }

    static final double[] ANG_ANGEL = {75, 55, 35, 15, -5}, LEN_ANGEL = {0.55, 0.8, 0.95, 0.9, 0.7};
    static final double[] ANG_DRAGON = {80, 55, 30, 5}, LEN_DRAGON = {1.0, 1.1, 1.0, 0.8};
    static final double[] ANG_BFLY = {70, 45, 20, -15, -40}, LEN_BFLY = {0.9, 1.0, 0.8, 0.6, 0.5};

    static void wings(DrawContext ctx, MinecraftClient mc, int sw, int sh, float td) {
        var p = mc.player;
        Vec3d at = p.getLerpedPos(td);
        double yaw = Math.toRadians(p.getBodyYaw());
        int style = WINGS.i("style");
        double[] ang = style == 0 ? ANG_ANGEL : style == 1 ? ANG_DRAGON : ANG_BFLY;
        double[] len = style == 0 ? LEN_ANGEL : style == 1 ? LEN_DRAGON : LEN_BFLY;
        double sc = WINGS.i("size") / 10.0;
        double time = (Nebulax.tickCount + td) / 6.0;
        double flap = Math.sin(time) * (p.isOnGround() ? 0.08 : 0.35);
        double base = 1.3 - (p.isSneaking() ? 0.2 : 0.0);
        int col = 0xFF000000 | (Nebulax.COLORS[WINGS.i("color")] & 0xFFFFFF);
        int soft = 0x70000000 | (col & 0xFFFFFF);
        for (int side = -1; side <= 1; side += 2) {
            float[] root = local(at, yaw, side * 0.1, base, 0.2, sw, sh);
            float[] prev = null;
            for (int i = 0; i < ang.length; i++) {
                double a = Math.toRadians(ang[i]) + flap;
                double l = len[i] * sc;
                float[] tip = local(at, yaw, side * (0.1 + Math.cos(a) * l), base + Math.sin(a) * l, 0.2 + l * 0.35, sw, sh);
                Nebulax.line(ctx, root, tip, col);
                if (style != 0) Nebulax.line(ctx, prev, tip, soft);
                else Nebulax.line(ctx, local(at, yaw, side * (0.1 + Math.cos(a) * l * 0.5), base + Math.sin(a) * l * 0.5, 0.2 + l * 0.17, sw, sh), tip, soft);
                prev = tip;
            }
            if (style == 1) Nebulax.line(ctx, prev, root, soft);
        }
    }

    static void accessory(DrawContext ctx, MinecraftClient mc, int sw, int sh, float td) {
        var p = mc.player;
        Vec3d at = p.getLerpedPos(td);
        double top = p.getHeight();
        int col = 0xFF000000 | (Nebulax.COLORS[ACCESSORY.i("color")] & 0xFFFFFF);
        int type = ACCESSORY.i("type");
        if (type == 0) {
            Nebulax.ring(ctx, at.x, at.y + top + 0.02, at.z, 0.26, col, sw, sh);
            float[] first = null, prev = null;
            for (int i = 0; i < 10; i++) {
                double a = i * Math.PI / 5;
                float[] q = Nebulax.project(at.x + Math.cos(a) * 0.26, at.y + top + (i % 2 == 0 ? 0.02 : 0.22), at.z + Math.sin(a) * 0.26, sw, sh);
                if (i == 0) first = q;
                Nebulax.line(ctx, prev, q, col);
                prev = q;
            }
            Nebulax.line(ctx, prev, first, col);
            return;
        }
        double yaw = Math.toRadians(p.getYaw());
        double y0 = top - 0.03;
        for (int side = -1; side <= 1; side += 2) {
            if (type == 1) {
                float[] prev = null;
                for (int i = 0; i <= 4; i++) {
                    double t = i / 4.0;
                    float[] q = local(at, yaw, side * (0.22 + 0.2 * Math.sin(t * 1.6)), y0 + 0.32 * t, 0, sw, sh);
                    Nebulax.line(ctx, prev, q, col);
                    prev = q;
                }
            } else {
                float[] a = local(at, yaw, side * 0.08, y0, 0, sw, sh);
                float[] tip = local(at, yaw, side * 0.18, y0 + 0.24, 0, sw, sh);
                float[] b = local(at, yaw, side * 0.26, y0, 0, sw, sh);
                Nebulax.line(ctx, a, tip, col);
                Nebulax.line(ctx, tip, b, col);
                Nebulax.line(ctx, b, a, col);
            }
        }
    }

    static void arrowTags(DrawContext ctx, MinecraftClient mc, int sw, int sh, float td) {
        double r = ARROWTAG.i("range");
        int col = Nebulax.COLORS[ARROWTAG.i("color")];
        var list = mc.world.getEntitiesByClass(PersistentProjectileEntity.class, mc.player.getBoundingBox().expand(r), e -> true);
        for (PersistentProjectileEntity a : list) {
            boolean landed = a.getVelocity().lengthSquared() < 0.01;
            if (landed && !ARROWTAG.b("landed")) continue;
            Vec3d pos = a.getLerpedPos(td);
            float[] q = Nebulax.project(pos.x, pos.y, pos.z, sw, sh);
            if (q == null) continue;
            Entity o = a.getOwner();
            String n = o == null ? "?" : o.getName().getString();
            String s = Visuals.arrowText(n, Math.round(Math.sqrt(a.squaredDistanceTo(mc.player))));
            int w = mc.textRenderer.getWidth(Nebulax.t(s));
            if (ARROWTAG.b("back")) ctx.fill((int) q[0] - w / 2 - 3, (int) q[1] - 14, (int) q[0] + w / 2 + 3, (int) q[1] - 2, 0x90000000);
            ctx.drawText(mc.textRenderer, Nebulax.t(s), (int) q[0] - w / 2, (int) q[1] - 12, col, true);
            Nebulax.sprite(ctx, Nebulax.GLOW, q[0], q[1], 8f, (col & 0xFFFFFF) | 0xB0000000);
        }
    }

    static void hitRange(DrawContext ctx, MinecraftClient mc, int sw, int sh, boolean demo) {
        double d;
        if (mc.targetedEntity != null && mc.targetedEntity != mc.player) d = reach(mc.player, mc.targetedEntity);
        else if (Nebulax.tickCount - lastDistTick < 40) d = lastDist;
        else if (demo) d = 2.84;
        else return;
        String s = String.format(java.util.Locale.ROOT, "%.2f m", d);
        int col = d <= 2.5 ? 0xFF55FF55 : d <= 3.0 ? 0xFFFFFF55 : 0xFFFF5555;
        int w = mc.textRenderer.getWidth(Nebulax.t(s)) + 14;
        Nebulax.begin(ctx, HITRANGE, sw / 2 - w / 2, sh / 2 + 88, w, 16);
        Nebulax.round(ctx, 0, 0, w, 16, 7, Nebulax.bg(HITRANGE));
        ctx.drawText(mc.textRenderer, Nebulax.t(s), 7, 4, col, false);
        ctx.getMatrices().popMatrix();
    }

    static void mace(DrawContext ctx, MinecraftClient mc, int sw, int sh, boolean demo) {
        boolean holding = mc.player.getMainHandStack().isOf(Items.MACE);
        if (!holding && !demo) return;
        double fd = holding ? mc.player.fallDistance : 12.3;
        double bonus = fd <= 0 ? 0 : fd <= 3 ? 4 * fd : fd <= 8 ? 12 + 2 * (fd - 3) : 22 + (fd - 8);
        float cd = holding ? mc.player.getAttackCooldownProgress(0f) : 0.7f;
        boolean ready = fd > 1.5 && cd >= 0.95f;
        String a = Nebulax.tr("Fall") + ": " + (Math.round(fd * 10) / 10.0) + "m";
        String b = Nebulax.tr("Smash") + ": +" + Math.round(bonus);
        int w = Math.max(mc.textRenderer.getWidth(Nebulax.t(a)), mc.textRenderer.getWidth(Nebulax.t(b))) + 16;
        w = Math.max(w, 80);
        begin(ctx, w);
        Nebulax.round(ctx, 0, 0, w, 40, 7, Nebulax.bg(MACE));
        ctx.drawText(mc.textRenderer, Nebulax.t(a), 6, 5, Nebulax.WHITE, false);
        ctx.drawText(mc.textRenderer, Nebulax.t(b), 6, 16, ready ? 0xFF55FF55 : Nebulax.GREY, false);
        Nebulax.round(ctx, 6, 30, w - 12, 4, 2, 0xFF33303F);
        Nebulax.round(ctx, 6, 30, Math.max(4, Math.round((w - 12) * Math.min(1f, cd))), 4, 2, ready ? 0xFF55FF55 : Nebulax.PURPLE);
        ctx.getMatrices().popMatrix();
    }

    private static void begin(DrawContext ctx, int w) {
        Nebulax.begin(ctx, MACE, ctx.getScaledWindowWidth() - w - 6, ctx.getScaledWindowHeight() / 2 + 40, w, 40);
    }

    // ---------- FT Helper: предикты и таймеры трапки / пласта, радиус дезориентации и пыли ----------
    // По FunTime Wiki: трапка 15 сек, пласт 20 сек (вертикальный) или 60 сек (горизонтальный),
    // дезориентация и явная пыль действуют в радиусе 10 блоков. Размеры зон трапки и пласта настраиваются ползунками.
    static class Act {
        double[] box;
        long born;
        int life, kind;
    }
    static final List<Act> ACTS = new ArrayList<>();
    static final float[] lastCd = new float[3];

    // 1 трапка, 2 пласт, 3 дезориентация, 4 явная пыль
    static int ftKind(ItemStack s) {
        if (s.isEmpty()) return 0;
        String n = s.getName().getString().toLowerCase(Locale.ROOT);
        if (n.contains("трапк")) return 1;
        if (n.contains("пласт")) return 2;
        if (n.contains("дезориентац")) return 3;
        if (n.contains("явная пыль")) return 4;
        if (s.isOf(net.minecraft.item.Items.NETHERITE_SCRAP)) return 1;
        if (s.isOf(net.minecraft.item.Items.DRIED_KELP)) return 2;
        if (s.isOf(net.minecraft.item.Items.ENDER_EYE)) return 3;
        if (s.isOf(net.minecraft.item.Items.SUGAR)) return 4;
        return 0;
    }

    static final ItemStack[] USED = {ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY};
    static double[] shown;

    static double[] zone(MinecraftClient mc, int kind, boolean[] vertical) {
        var p = mc.player;
        if (kind == 1) {
            double cx = p.getX(), cy = p.getY(), cz = p.getZ();
            if (mc.targetedEntity instanceof LivingEntity le && le != p) {
                cx = le.getX();
                cy = le.getY();
                cz = le.getZ();
            }
            int n = FTHELPER.i("trap");
            double h = n / 2.0, mx = Math.floor(cx) + 0.5, mz = Math.floor(cz) + 0.5, my = Math.floor(cy) - 1;
            return new double[]{mx - h, my, mz - h, mx + h, my + n, mz + h};
        }
        if (kind == 2 && mc.crosshairTarget instanceof BlockHitResult bh) {
            Direction d = bh.getSide();
            BlockPos bp = bh.getBlockPos().offset(d);
            double w = FTHELPER.i("plast"), hw = w / 2.0;
            double cx = bp.getX() + 0.5, cz = bp.getZ() + 0.5;
            if (d.getAxis().isVertical()) {
                vertical[0] = false;
                return new double[]{cx - hw, bp.getY(), cz - hw, cx + hw, bp.getY() + 1, cz + hw};
            }
            vertical[0] = true;
            if (d.getAxis() == Direction.Axis.X) {
                return new double[]{bp.getX(), bp.getY(), cz - hw, bp.getX() + 1, bp.getY() + w, cz + hw};
            }
            return new double[]{cx - hw, bp.getY(), bp.getZ(), cx + hw, bp.getY() + w, bp.getZ() + 1};
        }
        return null;
    }

    static void box(DrawContext ctx, double[] b, int col, int sw, int sh) {
        float[][] c = new float[8][];
        for (int i = 0; i < 8; i++) {
            c[i] = Nebulax.project((i & 1) == 0 ? b[0] : b[3], (i & 2) == 0 ? b[1] : b[4], (i & 4) == 0 ? b[2] : b[5], sw, sh);
        }
        int[][] e = {{0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};
        for (int[] k : e) Nebulax.line(ctx, c[k[0]], c[k[1]], col);
    }

    static void tickFt(MinecraftClient c) {
        if (!FTHELPER.on || c.player == null || c.world == null) {
            ACTS.clear();
            return;
        }
        ACTS.removeIf(a -> Nebulax.tickCount - a.born >= a.life);
        ItemStack hand = c.player.getMainHandStack();
        int k = ftKind(hand);
        if (k == 1 || k == 2) USED[k] = hand.copy();
        else if (hand.isEmpty()) for (int i = 1; i <= 2; i++) if (!USED[i].isEmpty() && lastCd[i] <= 0f
                && c.player.getItemCooldownManager().getCooldownProgress(USED[i], 0f) > 0.97f) { k = i; hand = USED[i]; }
        for (int i = 1; i <= 2; i++) if (i != k && c.player.getItemCooldownManager().getCooldownProgress(USED[i], 0f) <= 0f) lastCd[i] = 0f;
        if (k != 1 && k != 2) return;
        float cd = c.player.getItemCooldownManager().getCooldownProgress(hand, 0f);
        if (cd > 0.97f && lastCd[k] <= 0f && FTHELPER.b("timers")) {
            boolean[] v = new boolean[1];
            double[] z = zone(c, k, v);
            if (z != null) {
                Act a = new Act();
                a.box = z;
                a.born = Nebulax.tickCount;
                a.kind = k;
                a.life = k == 1 ? 300 : (v[0] ? 400 : 1200);
                ACTS.add(a);
            }
        }
        lastCd[k] = cd;
    }

    static void ftDraw(DrawContext ctx, MinecraftClient mc, int sw, int sh, boolean demo) {
        var p = mc.player;
        int rgb = Nebulax.COLORS[FTHELPER.i("color")] & 0xFFFFFF;
        int col = 0xFF000000 | rgb;
        if (FTHELPER.b("preview")) {
            int k = ftKind(p.getMainHandStack());
            if (k == 1 || k == 2) {
                double[] z = zone(mc, k, new boolean[1]);
                if (z != null) {
                    if (shown == null || Math.abs(shown[0] - z[0]) > 8 || Math.abs(shown[2] - z[2]) > 8) shown = z.clone();
                    for (int i = 0; i < 6; i++) shown[i] += (z[i] - shown[i]) * 0.3;
                    box(ctx, shown, col, sw, sh);
                }
            } else if (k == 3 || k == 4) {
                Nebulax.ring(ctx, p.getX(), p.getY() + 0.1, p.getZ(), 10, col, sw, sh);
            }
        }
        List<String> left = new ArrayList<>(), right = new ArrayList<>();
        for (Act a : ACTS) {
            int sec = (int) Math.ceil((a.life - (Nebulax.tickCount - a.born)) / 20.0);
            if (FTHELPER.b("lines")) box(ctx, a.box, (0x90 << 24) | rgb, sw, sh);
            float[] q = Nebulax.project((a.box[0] + a.box[3]) / 2, (a.box[1] + a.box[4]) / 2, (a.box[2] + a.box[5]) / 2, sw, sh);
            String txt = sec + "s";
            if (q != null) {
                ctx.drawText(mc.textRenderer, Nebulax.t(txt), (int) q[0] - mc.textRenderer.getWidth(Nebulax.t(txt)) / 2, (int) q[1] - 4, Nebulax.WHITE, true);
            }
            left.add(Nebulax.tr(FTN[a.kind]));
            right.add(txt);
        }
        if (left.isEmpty() && demo) {
            left.add(Nebulax.tr("Trap"));
            right.add("12s");
            left.add(Nebulax.tr("Plast"));
            right.add("55s");
        }
        if (left.isEmpty()) return;
        int lw = 0, rw = 0;
        for (int i = 0; i < left.size(); i++) {
            lw = Math.max(lw, mc.textRenderer.getWidth(Nebulax.t(left.get(i))));
            rw = Math.max(rw, mc.textRenderer.getWidth(Nebulax.t(right.get(i))));
        }
        int w = Math.max(60, lw + rw + 20), h = left.size() * 11 + 6;
        Nebulax.begin(ctx, FTHELPER, 6, sh / 2 + 60, w, h);
        Nebulax.round(ctx, 0, 0, w, h, 7, Nebulax.bg(FTHELPER));
        for (int i = 0; i < left.size(); i++) {
            ctx.drawText(mc.textRenderer, Nebulax.t(left.get(i)), 5, 5 + i * 11, Nebulax.WHITE, false);
            int tw = mc.textRenderer.getWidth(Nebulax.t(right.get(i)));
            ctx.drawText(mc.textRenderer, Nebulax.t(right.get(i)), w - 5 - tw, 5 + i * 11, Nebulax.GREY, false);
        }
        ctx.getMatrices().popMatrix();
    }

    static final String[] FTN = {"", "Trap", "Plast"};

    // ---------- Shift+Tab: быстрый оверлей с переключателями модулей ----------
    static class Overlay extends Screen {
        private int scroll;

        Overlay() {
            super(Text.literal("Nebulax"));
        }

        private int pw() { return 150; }
        private int px() { return width - pw() - 8; }
        private int py() { return 8; }
        private int ph() { return height - 16; }
        private int rows() { return Math.max(1, (ph() - 28) / 16); }

        @Override
        public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        }

        @Override
        public void render(DrawContext ctx, int mx, int my, float delta) {
            Nebulax.round(ctx, px(), py(), pw(), ph(), 8, Nebulax.PANEL);
            ctx.drawText(textRenderer, Nebulax.t("Quick Overlay"), px() + 8, py() + 7, Nebulax.WHITE, false);
            for (int i = 0; i < rows() && i + scroll < Nebulax.MODS.size(); i++) {
                Nebulax.Mod m = Nebulax.MODS.get(i + scroll);
                int y = py() + 24 + i * 16;
                boolean hov = Nebulax.inside(mx, my, px() + 4, y, pw() - 8, 15);
                if (hov) Nebulax.round(ctx, px() + 4, y, pw() - 8, 15, 5, Nebulax.CARD_OFF);
                ctx.drawText(textRenderer, Nebulax.t(m.name), px() + 9, y + 4, m.on ? Nebulax.WHITE : Nebulax.GREY, false);
                Nebulax.toggle(ctx, px() + pw() - 28, y + 3, m.on);
            }
        }

        @Override
        public boolean mouseClicked(Click click, boolean doubled) {
            if (click.button() != 0) return false;
            for (int i = 0; i < rows() && i + scroll < Nebulax.MODS.size(); i++) {
                int y = py() + 24 + i * 16;
                if (Nebulax.inside(click.x(), click.y(), px() + 4, y, pw() - 8, 15)) {
                    Nebulax.Mod m = Nebulax.MODS.get(i + scroll);
                    m.on = !m.on;
                    Nebulax.save();
                    return true;
                }
            }
            return false;
        }

        @Override
        public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
            int max = Math.max(0, Nebulax.MODS.size() - rows());
            scroll = Math.max(0, Math.min(max, scroll - (int) Math.signum(vertical)));
            return true;
        }

        @Override
        public boolean shouldPause() {
            return false;
        }
    }
}
