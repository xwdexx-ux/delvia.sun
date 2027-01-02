package delvia;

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
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.option.OptionsScreen;
import net.minecraft.client.gui.screen.world.SelectWorldScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.entity.TntEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.BowItem;
import net.minecraft.item.Item;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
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

public class Delvia implements ClientModInitializer {
    // Delvia palette: warm amber accent on dark-mirror glass
    static final int ACCENT = 0xFF3AFFE1, GOLD = 0xFF6BFFEB, EMBER = 0xFF3CFFD6;
    static final int WHITE = 0xFFF8F2E8, GREY = 0xFF9A93AE;
    static final int PANEL = 0xC4120E1C, CARD_ON = 0xD2301F2C, CARD_OFF = 0xAA181322;
    static final int SW_ON = 0xFF3AFFE1, SW_OFF = 0xFF3A3446;
    static final int INK = 0xFF120E1C;   // dark knob/cut-out colour on top of accents
    static final String[] TABS = {"Visuals", "HUD", "Utilities"};
    static final KeyBinding.Category CAT = KeyBinding.Category.create(Identifier.of("delvia", "main"));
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
        Setting[] settings;
        boolean on;
        int ox, oy, bx, by;
        float scale = 1f, anim;
        long seen, born;
        int[] box = new int[4], xb = new int[4], hb = new int[4];
        int bw, bh;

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
        if (hud) l.add(slider("alpha", "Background", 0, 100, 75));
        l.addAll(Arrays.asList(extra));
        Mod m = new Mod(id, name, tab, hud, movable, l.toArray(new Setting[0]));
        m.on = on;
        MODS.add(m);
        return m;
    }

    static final String[] COLORN = {"White", "Amber", "Red", "Green", "Aqua", "Yellow", "Pink", "Orange", "Blue", "Lime"};
    static final String[] FXN = {"Totem", "Flame", "Stars", "Hearts", "Crit", "Sparks", "Soul", "Glow", "Enchant", "Witch"};
    static final ParticleEffect[] FX = {ParticleTypes.TOTEM_OF_UNDYING, ParticleTypes.FLAME, ParticleTypes.END_ROD,
            ParticleTypes.HEART, ParticleTypes.CRIT, ParticleTypes.ELECTRIC_SPARK, ParticleTypes.SOUL_FIRE_FLAME,
            ParticleTypes.GLOW, ParticleTypes.ENCHANT, ParticleTypes.WITCH};

    // tab: 0 Visuals, 1 HUD, 2 Utilities
    static final Mod CROSSHAIR = mod("crosshair", "Crosshair", 0, false, false, false,
            mode("style", "Style", 0, "Cross", "Dot", "Circle", "T", "X", "Square", "Custom"),
            slider("size", "Size", 1, 20, 5), slider("gap", "Gap", 0, 10, 2),
            slider("thick", "Thickness", 1, 4, 1), bool("outline", "Outline", true),
            mode("color", "Color", 0, COLORN),
            bool("hitflash", "Hit flash", true), mode("hitcolor", "Hit color", 2, COLORN));
    static final Mod KILLFX = mod("killfx", "Kill Effect", 0, false, false, false,
            mode("fx", "Effect", 0, FXN), slider("count", "Particles", 10, 80, 40));
    static final Mod JUMP = mod("jump", "Jump Circles", 0, false, false, false,
            mode("fx", "Particle", 2, FXN), slider("radius", "Radius", 3, 20, 8));
    static final Mod TOTEMFX = mod("totemfx", "Totem Effect", 0, false, false, false,
            mode("fx", "Effect", 0, FXN), slider("count", "Particles", 10, 80, 40));
    static final Mod HITFX = mod("hitfx", "Hit Particles", 0, false, false, false,
            mode("fx", "Effect", 4, FXN), slider("count", "Particles", 3, 30, 10));
    static final Mod AUTUMN = mod("autumn", "Autumn", 0, false, false, false,
            mode("color", "Color", 3, "Orange", "Red", "Yellow", "Mix"), slider("amount", "Density", 1, 10, 4));
    static final Mod TRACERS = mod("tracers", "Tracers", 0, false, false, false,
            slider("range", "Range", 10, 128, 64), mode("from", "From", 0, "Center", "Bottom"),
            mode("color", "Color", 1, COLORN));
    static final Mod WATERMARK = mod("watermark", "Watermark", 1, true, true, true, bool("mirror", "Mirror", false), bool("nick", "Show nickname", true));
    static final Mod INVENTORY = mod("inventory", "Inventory", 1, true, true, false);
    static final Mod ARMOR = mod("armor", "Armor", 1, true, true, false, bool("pct", "Percent", true));
    static final Mod KEYS = mod("keys", "Keystrokes", 1, true, true, false);
    static final Mod POTIONS = mod("potions", "Potions", 1, true, true, false);
    static final Mod TARGET = mod("target", "Target", 1, true, true, false, slider("hold", "Hold, s", 0, 30, 3));
    static final Mod COOLDOWNS = mod("cooldowns", "Cooldowns", 1, true, true, false, bool("onitems", "Seconds on items", true), slider("size", "Text size", 50, 100, 70));
    static final Mod PICKUPS = mod("pickups", "Pickups", 1, true, true, false, slider("sec", "Seconds", 2, 10, 5));
    static final Mod HEAL = mod("heal", "Heal Items", 1, true, true, false);
    static final Mod ITEMOV = mod("itemov", "Item Overlay", 1, false, false, false,
            bool("ench", "Enchant glow", true), bool("dur", "Durability", true), mode("color", "Outline color", 1, COLORN));
    static final Mod ITEMHL = mod("itemhl", "New Item Glow", 1, false, false, false,
            slider("sec", "Seconds", 1, 10, 3), mode("color", "Color", 5, COLORN));
    static final String[] WPN = {"Snow", "Petals", "Ash", "Sparks", "Stars", "Spirals", "Beams"};
    static final ParticleEffect[] WPFX = {ParticleTypes.SNOWFLAKE, ParticleTypes.CHERRY_LEAVES, ParticleTypes.ASH, ParticleTypes.ELECTRIC_SPARK};
    static final SoundEvent[] HS = {SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, SoundEvents.ENTITY_PLAYER_ATTACK_CRIT,
            SoundEvents.BLOCK_ANVIL_LAND, SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundEvents.ENTITY_ARROW_HIT_PLAYER};
    static final Mod CHINAHAT = mod("chinahat", "China Hat", 0, false, false, false,
            mode("color", "Color", 1, COLORN), slider("size", "Size", 3, 12, 7));
    static final Mod NIMBUS = mod("nimbus", "Halo", 0, false, false, false, mode("color", "Color", 5, COLORN));
    static final Mod TRAILS = mod("trails", "Trails", 0, false, false, false,
            mode("color", "Color", 1, COLORN), slider("len", "Density", 1, 6, 3));
    static final Mod TARGETESP = mod("targetesp", "Target ESP", 0, false, false, false,
            mode("color", "Color", 1, COLORN));
    static final Mod HITBUBBLE = mod("hitbubble", "Hit Bubble", 0, false, false, false,
            mode("color", "Color", 1, COLORN), slider("size", "Size", 2, 10, 5));
    static final Mod HITSOUND = mod("hitsound", "Hit Sound", 0, false, false, false,
            mode("sound", "Sound", 0, "Orb", "Crit", "Anvil", "Amethyst", "Arrow"), slider("vol", "Volume", 10, 100, 60));
    static final Mod WORLDPART = mod("worldpart", "World Particles", 0, false, false, false,
            mode("type", "Type", 0, WPN), slider("amount", "Density", 1, 10, 3));
    static final Mod PREDICT = mod("predict", "Trajectory", 0, false, false, false, mode("color", "Color", 4, COLORN), slider("dot", "Dot size", 20, 150, 50), slider("ring", "Ring size", 1, 10, 3), mode("style", "Line style", 0, "Line", "Dashes", "Dots"), mode("mark", "End marker", 0, "Arrow", "Ring", "Both"), bool("warn", "Red on player", true));
    static final Mod SATURATION = mod("saturation", "Saturation", 1, false, false, true);
    static final Mod DEATH = mod("death", "Death Point", 1, true, true, false);
    static final Mod STREAMER = mod("streamer", "Streamer Mode", 2, false, false, false);
    static final Mod LOCKSLOT = mod("lockslot", "Lock Slot", 2, false, false, false);
    static final Mod NEARBY = mod("nearby", "Players Near", 1, true, true, false, slider("range", "Range", 16, 128, 64));
    static final Mod FALLDMG = mod("falldmg", "Fall Damage", 1, true, true, false);
    static final Mod TNT = mod("tnt", "TNT", 1, true, true, false);
    static final Mod USEPROG = mod("useprog", "Use Progress", 1, true, true, false);
    static final Mod TITLEMENU = mod("titlemenu", "Main Menu", 0, false, false, true);
    static final Mod ESCMENU = mod("escmenu", "Esc Menu", 0, true, false, true);
    static final Mod FULLBRIGHT = mod("fullbright", "Fullbright", 2, false, false, false);

    static final Mod FREELOOK = mod("freelook", "Free Look", 2, false, false, true);
    static final Mod OPTIMIZE = mod("optimize", "Optimization", 2, false, false, true);
    public static boolean freeLooking = false;
    public static float freeYaw, freePitch;
    static net.minecraft.client.option.Perspective oldView;

    static void tickFreeLook(MinecraftClient c, boolean held) {
        boolean want = held && FREELOOK.on && c.player != null && c.currentScreen == null;
        if (want && !freeLooking) {
            oldView = c.options.getPerspective();
            freeYaw = c.player.getYaw();
            freePitch = c.player.getPitch();
            c.options.setPerspective(net.minecraft.client.option.Perspective.THIRD_PERSON_BACK);
            freeLooking = true;
        } else if (!want && freeLooking) {
            c.options.setPerspective(oldView);
            freeLooking = false;
        }
    }

    static int bg(Mod m) { return ((int) m.s("alpha").val * 255 / 100 << 24) | 0x17161C; }

    static Mod grabbed = null;
    static double grabX, grabY;
    static final Properties saved = new Properties();
    static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("delvia.sunperties");

    static final Style[] UIS = new Style[7];
    static boolean inHud;
    static final java.util.Map<Integer, Style> FONTS = new java.util.HashMap<>();
    static int pix = 4;
    static int pixels(float scale) {
        int g = (int) MinecraftClient.getInstance().getWindow().getScaleFactor();
        return Math.max(4, Math.min(8, (int) (g * hudScale() * scale + 0.5f)));
    }
    public static Style ui() {
        // always the same 8x oversampled face: text width measured for a box equals the width that is drawn
        int o = Math.max(2, Math.min(32, Math.round((float) MinecraftClient.getInstance().getWindow().getScaleFactor() * textScale * 4f)));
        return FONTS.computeIfAbsent(o, k -> Style.EMPTY.withFont(new StyleSpriteSource.Font(Identifier.of("delvia", "ui" + k))));
    }
    static final Style UI_OLD = Style.EMPTY.withFont(new StyleSpriteSource.Font(Identifier.of("delvia", "ui")));
    static boolean ruLang = false;
    static final Map<String, String> RU = new HashMap<>();
    static {
        RU.put("Background", "Фон");
        RU.put("White", "Белый");
        RU.put("Amber", "Янтарный");
        RU.put("Red", "Красный");
        RU.put("Green", "Зелёный");
        RU.put("Aqua", "Голубой");
        RU.put("Yellow", "Жёлтый");
        RU.put("Totem", "Тотем");
        RU.put("Flame", "Огонь");
        RU.put("Stars", "Звёзды");
        RU.put("Hearts", "Сердца");
        RU.put("Crit", "Крит");
        RU.put("Sparks", "Искры");
        RU.put("Soul", "Душа");
        RU.put("Crosshair", "Прицел");
        RU.put("Style", "Стиль");
        RU.put("Cross", "Крест");
        RU.put("Dot", "Точка");
        RU.put("Circle", "Круг");
        RU.put("Size", "Размер");
        RU.put("Gap", "Зазор");
        RU.put("Thickness", "Толщина");
        RU.put("Outline", "Контур");
        RU.put("Color", "Цвет");
        RU.put("Hit flash", "Цвет при ударе");
        RU.put("Hit color", "Цвет удара");
        RU.put("Kill Effect", "Эффект убийства");
        RU.put("Effect", "Эффект");
        RU.put("Particles", "Частиц");
        RU.put("Jump Circles", "Круги прыжка");
        RU.put("Particle", "Частицы");
        RU.put("Radius", "Радиус");
        RU.put("Totem Effect", "Эффект тотема");
        RU.put("Hit Particles", "Частицы удара");
        RU.put("Autumn", "Осень");
        RU.put("Orange", "Оранжевый");
        RU.put("Mix", "Микс");
        RU.put("Density", "Плотность");
        RU.put("Tracers", "Трейсеры");
        RU.put("Range", "Дистанция");
        RU.put("From", "Откуда");
        RU.put("Center", "Центр");
        RU.put("Bottom", "Низ");
        RU.put("Watermark", "Ватермарк");
        RU.put("Inventory", "Инвентарь");
        RU.put("Armor", "Броня");
        RU.put("Percent", "Проценты");
        RU.put("Keystrokes", "Клавиши");
        RU.put("Potions", "Эффекты");
        RU.put("Target", "Цель");
        RU.put("Cooldowns", "Кулдауны");
        RU.put("Pickups", "Подбор");
        RU.put("Seconds", "Секунд");
        RU.put("Heal Items", "Лечение");
        RU.put("Item Overlay", "Оверлей предметов");
        RU.put("Enchant glow", "Подсветка чар");
        RU.put("Durability", "Прочность");
        RU.put("Outline color", "Цвет обводки");
        RU.put("New Item Glow", "Подсветка новых");
        RU.put("Snow", "Снег");
        RU.put("Petals", "Лепестки");
        RU.put("Ash", "Пепел");
        RU.put("Mode", "Режим");
        RU.put("Orbit", "Орбита");
        RU.put("Hit Sound", "Звук удара");
        RU.put("Sound", "Звук");
        RU.put("Orb", "Орб");
        RU.put("Anvil", "Наковальня");
        RU.put("Amethyst", "Аметист");
        RU.put("Arrow", "Стрела");
        RU.put("Volume", "Громкость");
        RU.put("World Particles", "Частицы мира");
        RU.put("Type", "Тип");
        RU.put("Trajectory", "Траектория");
        RU.put("Saturation", "Сытость");
        RU.put("Death Point", "Метка смерти");
        RU.put("Streamer Mode", "Стример мод");
        RU.put("Players Near", "Игроки рядом");
        RU.put("Fall Damage", "Урон падения");
        RU.put("Use Progress", "Прогресс");
        RU.put("Main Menu", "Главное меню");
        RU.put("Fullbright", "Фулбрайт");
        RU.put("LMB", "ЛКМ");
        RU.put("RMB", "ПКМ");
        RU.put("Player", "Игрок"); RU.put("Season", "Сезон"); RU.put("Screen Stars", "Звёзды на экране"); RU.put("Stars", "Звёзды"); RU.put("Winter", "Зима"); RU.put("Spring", "Весна"); RU.put("Summer", "Лето"); RU.put("Autumn", "Осень"); RU.put("Count", "Количество"); RU.put("Hold, s", "Держать, сек"); RU.put("Seconds on items", "Секунды на предметах"); RU.put("Text size", "Размер текста");
        RU.put("Speed 2", "Скорость 2");
        RU.put("Weakness", "Слабость");
        RU.put("Search", "Поиск");
        RU.put("Accounts", "Аккаунты");
        RU.put("Search...", "Поиск...");
        RU.put("Coming soon", "Скоро будут функции");
        RU.put("Nothing found", "Ничего не найдено");
        RU.put("Singleplayer", "Одиночная игра");
        RU.put("Multiplayer", "Сетевая игра");
        RU.put("Delvia Settings", "Настройки Delvia");
        RU.put("Options", "Настройки");
        RU.put("Settings", "Настройки");
        RU.put("Quit", "Выход");
        RU.put("Death: ", "Смерть: ");
        RU.put("Halo", "Нимб");
        RU.put("Trails", "Трейлы");
        RU.put("Free Look", "Фри лук");
        RU.put("HUD", "HUD");
        RU.put("Optimization", "Оптимизация"); RU.put("Main hand", "Основная рука"); RU.put("Off hand", "Вторая рука");
    }
    static String tr(String s) { return ruLang ? RU.getOrDefault(s, s) : s; }
    static Text t(String s) { return Text.literal(tr(s)).setStyle(ui()); }

    static final int[] COLORS = {0xFFFFFFFF, ACCENT, 0xFFFF5555, 0xFF55FF55, 0xFF55FFFF, 0xFF55F7FF, 0xFFFF7AC8, 0xFF40FFD9, 0xFF5577FF, 0xFFB6FF4A};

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
    static int tntFuse = -1;
    static double deathX, deathY, deathZ;
    static boolean hasDeath, wasDead;
    static final boolean[] LOCKED = new boolean[9];
    static final Map<Item, Long> recent = new HashMap<>();

    // Скруглённый прямоугольник: рисуется в 4 раза мельче пикселя GUI, чтобы углы были гладкими
    static final Identifier CIRCLE = Identifier.of("delvia", "textures/gui/circle.png");
    static final Identifier GLOW = Identifier.of("delvia", "textures/gui/glow.png");

    static void corner(DrawContext ctx, int x, int y, int r, int u, int v, int color) {
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, CIRCLE, x, y, u, v, r, r, 32, 32, 64, 64, color);
    }

    static boolean softRound;   // true only while drawing the watermark (it stays rounded)

    static void round(DrawContext ctx, int x, int y, int w, int h, int r, int color) {
        r = Math.min(Math.min(r, 2), Math.min(w, h) / 2);   // squared look: only the very corners are softened
        if (r < 1) { ctx.fill(x, y, x + w, y + h, color); return; }
        corner(ctx, x, y, r, 0, 0, color);
        corner(ctx, x + w - r, y, r, 32, 0, color);
        corner(ctx, x, y + h - r, r, 0, 32, color);
        corner(ctx, x + w - r, y + h - r, r, 32, 32, color);
        ctx.fill(x + r, y, x + w - r, y + r, color);
        ctx.fill(x, y + r, x + w, y + h - r, color);
        ctx.fill(x + r, y + h - r, x + w - r, y + h, color);
    }

    static void toggle(DrawContext ctx, int x, int y, boolean on) {
        round(ctx, x, y, 18, 10, 5, on ? SW_ON : SW_OFF);
        round(ctx, x + (on ? 9 : 1), y + 1, 8, 8, 4, WHITE);
    }

    static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    static boolean hit(int[] r, double mx, double my) {
        return r[2] > 0 && inside(mx, my, r[0], r[1], r[2], r[3]);
    }

    // Аватарка аккаунта сайта: лаунчер кладёт config/delvia_avatar.png (64x64), мод только показывает её
    static final Path AVATAR_FILE = FabricLoader.getInstance().getConfigDir().resolve("delvia_avatar.png");
    static final Identifier AVATAR_ID = Identifier.of("delvia", "dynamic/avatar");
    static long avatarStamp = -1;
    static boolean avatarOk = false;

    static void loadAvatar() {
        try {
            long stamp = Files.exists(AVATAR_FILE) ? Files.getLastModifiedTime(AVATAR_FILE).toMillis() : 0;
            if (stamp == avatarStamp) return;
            avatarStamp = stamp;
            var tm = MinecraftClient.getInstance().getTextureManager();
            if (avatarOk) { tm.destroyTexture(AVATAR_ID); avatarOk = false; }
            if (stamp == 0) return;
            try (InputStream in = Files.newInputStream(AVATAR_FILE)) {
                NativeImage img = NativeImage.read(in);
                tm.registerTexture(AVATAR_ID, new NativeImageBackedTexture(() -> "delvia avatar", img));
                avatarOk = true;
            }
        } catch (Exception e) {
            System.err.println("Delvia: avatar " + e);
        }
    }

    // квадратик с аватаркой (или буквой ника, если картинки нет). Это просто картинка: нажатий нет
    static void avatar(DrawContext ctx, MinecraftClient mc, int x, int y, int size) {
        round(ctx, x - 1, y - 1, size + 2, size + 2, 7, 0x24FFFFFF);
        if (avatarOk) {
            ctx.drawTexture(RenderPipelines.GUI_TEXTURED, AVATAR_ID, x, y, 0, 0, size, size, 64, 64, 64, 64, 0xFFFFFFFF);
            return;
        }
        round(ctx, x, y, size, size, 6, ACCENT);
        String name = mc.getSession().getUsername();
        String ch = name == null || name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase();
        ctx.drawText(mc.textRenderer, ch, x + size / 2 - mc.textRenderer.getWidth(ch) / 2, y + size / 2 - 4, 0xFF042A22, false);
    }

    // Logo: smooth flat "A" texture (generated in build.gradle); cx is the center, top is the upper edge
    static final Identifier LOGO = Identifier.of("delvia", "textures/gui/logo.png");        // 256x256 Orbital Sun
    static final Identifier WORD = Identifier.of("delvia", "textures/gui/wordmark.png");    // 512x128 "delvia.fun"

    // Orbital Sun: soft amber sphere with a slim tilted orbit ring (generated in build.gradle, anti-aliased)
    static void sun(DrawContext ctx, float cx, float cy, float size) {
        sprite(ctx, GLOW, cx, cy, size * 2.2f, 0x343AFFE1);
        sprite(ctx, LOGO, cx, cy, size, 0xFFFFFFFF, 256);
    }

    static void logo(DrawContext ctx, int cx, int top) { sun(ctx, cx, top + 5, 14); }

    static void word(DrawContext ctx, float cx, float cy, float width, int color) {
        float sc = width / 512f;
        var m = ctx.getMatrices();
        m.pushMatrix();
        m.translate(cx - width / 2f, cy - 64f * sc);
        m.scale(sc, sc);
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, WORD, 0, 0, 0, 0, 512, 128, 512, 128, 512, 128, color);
        m.popMatrix();
    }

    static final int[][] TICK = {{2, 5}, {3, 6}, {4, 7}, {5, 6}, {6, 5}, {7, 4}, {8, 3}};

    static void checkbox(DrawContext ctx, int x, int y, boolean on) {
        round(ctx, x, y, 10, 10, 3, on ? SW_ON : SW_OFF);
        if (on) for (int[] p : TICK) ctx.fill(x + p[0], y + p[1], x + p[0] + 1, y + p[1] + 1, WHITE);
    }

    // outline of a 9x9 drumstick
    static final String[] DRUM = {"..####...", ".#....#..", "#......#.", "#......#.", "#......#.",
            ".#....#..", "..####.#.", "......#.#", ".......#."};

    @Override
    public void onInitializeClient() {
        screens();
        anims();
        Extras.init();
        List<String> gone = List.of("nimbus", "wings", "accessory", "heal", "falldmg", "tnt",
                "useprog", "emotes", "phrases", "overlay", "tracers");
        MODS.removeIf(x -> { if (!gone.contains(x.id)) return false; x.on = false; return true; });
        Visuals.init();
        FakePlayer.init();
        load();
        KeyBinding key = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Delvia: Menu", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, CAT));
        KeyBinding zoom = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Delvia: Zoom", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_C, CAT));
        KeyBinding lockKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Delvia: Lock Slot", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_G, CAT));
        KeyBinding freeKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Delvia: Free Look", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_ALT, CAT));
        BINDS.put("Menu", key); BINDS.put("Zoom", zoom); BINDS.put("Lock slot", lockKey); BINDS.put("Free look", freeKey);
        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            if (client.player == null) return;
            int slot = client.player.getInventory().getSelectedSlot();
            boolean ok = client.currentScreen == null && slot >= 0 && slot < 9;
            while (lockKey.wasPressed()) {
                if (ok) { LOCKED[slot] = !LOCKED[slot]; save(); }
            }
            if (LOCKSLOT.on && ok && LOCKED[slot]) {
                while (client.options.dropKey.wasPressed()) { }
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (key.wasPressed()) client.setScreen(new Editor());
            zoomHeld = zoom.isPressed() && client.currentScreen == null;
            tickFreeLook(client, freeKey.isPressed());
            tickOptimize(client);
            tickPickups(client);
            tickWorld(client);
            tickFx(client);
            tickCosmetics(client);
            flushSave(false);
            Extras.tick(client);
            FakePlayer.tick(client);
            Visuals.tick(client);
        });
        ClientLifecycleEvents.CLIENT_STARTED.register(Delvia::hookScroll);
        ClientLifecycleEvents.CLIENT_STOPPING.register(c -> {
            flushSave(true);
            if (oldFov >= 0) c.options.getFov().setValue(oldFov);
        });
        ScreenEvents.AFTER_INIT.register((client, screen, sw, sh) -> {
            if (TITLEMENU.on && screen.getClass() == TitleScreen.class) {
                client.setScreen(new DelviaTitle());
                return;
            }
            if (screen.getClass() == TitleScreen.class) {
                var tb = net.fabricmc.fabric.api.client.screen.v1.Screens.getButtons(screen);
                tb.add(net.minecraft.client.gui.widget.ButtonWidget.builder(Text.literal(tr("Accounts")), x -> client.setScreen(new Accounts(screen)))
                        .dimensions(screen.width - 76, 6, 70, 16).build());
                tb.add(net.minecraft.client.gui.widget.ButtonWidget.builder(Text.literal("Menu: Minecraft"), x -> { TITLEMENU.on = true; save(); client.setScreen(new DelviaTitle()); })
                        .dimensions(screen.width - 76 - 96, 6, 90, 16).build());
                tb.add(net.minecraft.client.gui.widget.ButtonWidget.builder(Text.literal("Esc: " + (ESCMENU.on ? "Delvia" : "Minecraft")), x -> { ESCMENU.on = !ESCMENU.on; save(); x.setMessage(Text.literal("Esc: " + (ESCMENU.on ? "Delvia" : "Minecraft"))); })
                        .dimensions(screen.width - 76 - 192, 6, 90, 16).build());
            }
            if (!(screen instanceof ChatScreen)) return;
            ScreenMouseEvents.allowMouseClick(screen).register((sc, click) -> {
                Mod m = at(click.x(), click.y());
                if (click.button() == 0 && m != null) {
                    grabbed = m;
                    grabX = click.x() - m.box[0];
                    grabY = click.y() - m.box[1];
                    return false;
                }
                int reg = handRegion(sc, click.x(), click.y());
                if (reg != 0 && (click.button() == 0 || click.button() == 1)) {
                    VIEW.on = true;
                    handSide = reg; handBtn = click.button(); handX = click.x(); handY = click.y();
                    return false;
                }
                return true;
            });
            ScreenEvents.afterRender(screen).register((sc, ctx, mx, my, delta) -> {
                handHint(sc, ctx, mx, my);
                if (handSide != 0) {
                    moveHand(sc, handSide == 1, handBtn, mx - handX, my - handY);
                    handX = mx; handY = my;
                }
                if (grabbed == null) return;
                grabbed.ox = (int) (mx - grabX) - grabbed.bx;
                grabbed.oy = (int) (my - grabY) - grabbed.by;
            });
            ScreenMouseEvents.allowMouseRelease(screen).register((sc, click) -> {
                if (handSide != 0) { handSide = 0; save(); return false; }
                if (grabbed == null) return true;
                drop();
                return false;
            });
            ScreenEvents.remove(screen).register(sc -> { drop(); if (handSide != 0) { handSide = 0; save(); } });
        });
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (world.isClient() && entity instanceof LivingEntity le) {
                lastTarget = le;
                targetTimer = 80;
                hitTicks = 6;
                Visuals.onHit(le);
                if (HITBUBBLE.on) bubble(le.getX(), le.getBodyY(0.5), le.getZ());
                if (HITSOUND.on) hitSound();
            }
            return ActionResult.PASS;
        });
        HudRenderCallback.EVENT.register((ctx, tick) -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (!mc.options.hudHidden && !(mc.currentScreen instanceof Editor)) draw(ctx);
        });
        HudElementRegistry.attachElementAfter(VanillaHudElements.FOOD_BAR, Identifier.of("delvia", "saturation"), (ctx, tick) -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (!SATURATION.on || mc.player == null || mc.interactionManager == null || !mc.interactionManager.hasStatusBars()
                    || mc.player.getVehicle() instanceof LivingEntity) return;
            float sat = mc.player.getHungerManager().getSaturationLevel();
            for (int i = 0; i < 10 && sat > i * 2; i++) {
                int x = ctx.getScaledWindowWidth() / 2 + 91 - i * 8 - 9, y = ctx.getScaledWindowHeight() - 39;
                boolean half = sat - i * 2 <= 1;
                for (int py = 0; py < 9; py++) for (int px = half ? 4 : 0; px < 9; px++)
                    if (DRUM[py].charAt(px) == '#') ctx.fill(x + px, y + py, x + px + 1, y + py + 1, 0xFF3DFFF5);
            }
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

    // ---------- zoom: hold the key, scroll the wheel to zoom in / out ----------
    static boolean zoomHeld;
    static float zoomLevel = 0.4f, zoomCur = 1f;   // share of the normal field of view

    static void hookScroll(MinecraftClient c) {
        final org.lwjgl.glfw.GLFWScrollCallback[] prev = new org.lwjgl.glfw.GLFWScrollCallback[1];
        prev[0] = GLFW.glfwSetScrollCallback(c.getWindow().getHandle(), (win, dx, dy) -> {
            if (zoomHeld && c.currentScreen == null) {
                zoomLevel = Math.max(0.03f, Math.min(1f, zoomLevel * (float) Math.pow(0.86, dy)));
                return;
            }
            if (prev[0] != null) prev[0].invoke(win, dx, dy);
        });
    }

    // called from the field-of-view hook once per frame; returns the fov to use
    public static float zoomFov(float base) {
        float to = zoomHeld ? zoomLevel : 1f;
        zoomCur += (to - zoomCur) * step(0.35f);
        if (Math.abs(to - zoomCur) < 0.002f) zoomCur = to;
        return zoomCur >= 0.999f ? base : Math.max(1f, base * zoomCur);
    }

    // Applies FPS settings while the switch is on and restores the old ones when it is off
    static void tickOptimize(MinecraftClient c) {
        boolean applied = "1".equals(saved.getProperty("opt.applied"));
        if (OPTIMIZE.on == applied) return;
        var o = c.options;
        if (OPTIMIZE.on) {
            saved.setProperty("opt.shadows", String.valueOf(o.getEntityShadows().getValue()));
            saved.setProperty("opt.blend", String.valueOf(o.getBiomeBlendRadius().getValue()));
            saved.setProperty("opt.entity", String.valueOf(o.getEntityDistanceScaling().getValue()));
            saved.setProperty("opt.clouds", o.getCloudRenderMode().getValue().name());
            saved.setProperty("opt.vsync", String.valueOf(o.getEnableVsync().getValue()));
            saved.setProperty("opt.fps", String.valueOf(o.getMaxFps().getValue()));
            o.getEntityShadows().setValue(false);
            o.getBiomeBlendRadius().setValue(0);
            o.getEntityDistanceScaling().setValue(0.75);
            o.getCloudRenderMode().setValue(net.minecraft.client.option.CloudRenderMode.OFF);
            o.getEnableVsync().setValue(false);
            o.getMaxFps().setValue(260);
        } else {
            o.getEntityShadows().setValue(Boolean.parseBoolean(saved.getProperty("opt.shadows", "true")));
            o.getBiomeBlendRadius().setValue(Integer.parseInt(saved.getProperty("opt.blend", "2")));
            o.getEntityDistanceScaling().setValue(Double.parseDouble(saved.getProperty("opt.entity", "1.0")));
            o.getCloudRenderMode().setValue(net.minecraft.client.option.CloudRenderMode.valueOf(saved.getProperty("opt.clouds", "FANCY")));
            o.getEnableVsync().setValue(Boolean.parseBoolean(saved.getProperty("opt.vsync", "true")));
            o.getMaxFps().setValue(Integer.parseInt(saved.getProperty("opt.fps", "120")));
        }
        o.write();
        saved.setProperty("opt.applied", OPTIMIZE.on ? "1" : "0");
        save();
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
                    if (PICKS.size() > 12) PICKS.remove(PICKS.size() - 1);
                }
            }
        }
        lastInv = now;
        int life = PICKUPS.i("sec") * 20;
        PICKS.removeIf(p -> ++p.age > life);
    }

    static void tickWorld(MinecraftClient c) {
        tntFuse = -1;
        if (TNT.on && c.world != null && c.player != null) {
            double best = 1e9;
            for (TntEntity e : c.world.getEntitiesByClass(TntEntity.class, c.player.getBoundingBox().expand(32.0), x -> true)) {
                double d = e.squaredDistanceTo(c.player);
                if (d < best) { best = d; tntFuse = e.getFuse(); }
            }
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

    public static Vec3d camPos = Vec3d.ZERO;
    public static float camYaw, camPitch, camFov = 70;

    static class Dot {
        double x, y, z, vx, vy, vz;
        int color, age, life;
        float size;
    }
    static final List<Dot> DOTS = new ArrayList<>();

    static void dot(int color, float size, int life, double x, double y, double z, double vx, double vy, double vz) {
        if (DOTS.size() >= 250) return;
        Dot d = new Dot();
        d.x = x; d.y = y; d.z = z; d.vx = vx; d.vy = vy; d.vz = vz;
        d.color = color; d.size = size; d.life = life;
        DOTS.add(d);
    }

    static final int[] FXCOL = {0xFF7DFF9A, 0xFF3DFFD6, 0xFFFFFFFF, 0xFFFF5C8A, 0xFF66FFF7, 0xFF66E0FF, 0xFF4FD8E8, 0xFFA8FFF8, 0xFFB48CFF, 0xFFC25CFF};

    static void burst(double x, double y, double z, int fx, int n, double spd) {
        for (int i = 0; i < n / 2; i++) {
            double a = Math.random() * Math.PI * 2, b = (Math.random() - 0.5) * Math.PI;
            dot(FXCOL[fx], 5f, 18, x, y, z, Math.cos(a) * Math.cos(b) * spd * 0.6,
                    Math.sin(b) * spd * 0.6 + 0.03, Math.sin(a) * Math.cos(b) * spd * 0.6);
        }
    }

    static float[] project(double x, double y, double z, int sw, int sh) {
        double yaw = Math.toRadians(camYaw), pitch = Math.toRadians(camPitch);
        double fx = -Math.sin(yaw) * Math.cos(pitch), fy = -Math.sin(pitch), fz = Math.cos(yaw) * Math.cos(pitch);
        double rx = -Math.cos(yaw), rz = -Math.sin(yaw);
        double ux = -rz * fy, uy = rz * fx - rx * fz, uz = rx * fy;
        double dx = x - camPos.x, dy = y - camPos.y, dz = z - camPos.z;
        double depth = dx * fx + dy * fy + dz * fz;
        if (depth < 0.15) return null;
        double half = Math.tan(Math.toRadians(camFov) / 2), aspect = (double) sw / sh;
        double px = (dx * rx + dz * rz) / (depth * half * aspect), py = (dx * ux + dy * uy + dz * uz) / (depth * half);
        return new float[]{(float) ((px * 0.5 + 0.5) * sw), (float) ((0.5 - py * 0.5) * sh), (float) depth};
    }

    static void sprite(DrawContext ctx, Identifier tex, float x, float y, float size, int color) { sprite(ctx, tex, x, y, size, color, 64); }

    static void sprite(DrawContext ctx, Identifier tex, float x, float y, float size, int color, int ts) {
        var m = ctx.getMatrices();
        m.pushMatrix();
        m.translate(x - size / 2, y - size / 2);
        m.scale(size / ts, size / ts);
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, tex, 0, 0, 0, 0, ts, ts, ts, ts, color);
        m.popMatrix();
    }

    // dark-mirror glass plate: thin light border, translucent body, top sheen, warm glow on hover
    static void glass(DrawContext ctx, int x, int y, int w, int h, int r, float hv) {
        int border = net.minecraft.util.math.ColorHelper.lerp(hv, 0x30FFFFFF, 0xB03AFFE1);
        int body = net.minecraft.util.math.ColorHelper.lerp(hv, 0xEE150F20, 0xF42B2033);
        round(ctx, x, y, w, h, r, border);
        round(ctx, x + 1, y + 1, w - 2, h - 2, Math.max(1, r - 1), body);
        if (w > 2 * r + 2) ctx.fillGradient(x + r, y + 1, x + w - r, y + 1 + Math.max(2, h / 2 - 1), 0x16FFFFFF, 0x00FFFFFF);
        int g = (int) (hv * 0x60);
        if (g > 2 && w > 2 * r + 2) ctx.fillGradient(x + r, y + h - 4, x + w - r, y + h - 1, 0x003AFFE1, (g << 24) | 0x3AFFE1);
    }

    static void line(DrawContext ctx, float[] a, float[] b, int color) {
        if (a == null || b == null) return;
        float len = (float) Math.hypot(b[0] - a[0], b[1] - a[1]);
        if (len < 0.3f || len > 2000) return;
        var m = ctx.getMatrices();
        m.pushMatrix();
        m.translate(a[0], a[1]);
        m.rotate((float) Math.atan2(b[1] - a[1], b[0] - a[0]));
        m.scale(0.25f, 0.25f);
        ctx.fill(0, -2, (int) (len * 4) + 1, 2, color);
        m.popMatrix();
    }

    static void ring(DrawContext ctx, double x, double y, double z, double r, int color, int sw, int sh) {
        float[] prev = null;
        for (int i = 0; i <= 28; i++) {
            double a = i * Math.PI / 14;
            float[] cur = project(x + Math.cos(a) * r, y, z + Math.sin(a) * r, sw, sh);
            line(ctx, prev, cur, color);
            prev = cur;
        }
    }

    static class Wave {
        double x, y, z;
        long born;
    }
    static final List<Wave> WAVES = new ArrayList<>();

    static void effects(DrawContext ctx, MinecraftClient mc, int sw, int sh) {
        float td = mc.getRenderTickCounter().getTickProgress(false);
        var p = mc.player;
        Vec3d at = p.getLerpedPos(td);
        double top = at.y + p.getHeight() + 0.05, time = (tickCount + td) / 10.0;
        boolean third = !mc.options.getPerspective().isFirstPerson();
        if (third && CHINAHAT.on) {
            int col = COLORS[CHINAHAT.i("color")] & 0xFFFFFF;
            double r = CHINAHAT.i("size") / 10.0;
            ring(ctx, at.x, top - 0.1, at.z, r, 0xFF000000 | col, sw, sh);
            float[] peak = project(at.x, top + 0.25, at.z, sw, sh);
            for (int i = 0; i < 28; i++) {
                double a = i * Math.PI / 14;
                line(ctx, peak, project(at.x + Math.cos(a) * r, top - 0.1, at.z + Math.sin(a) * r, sw, sh), 0x70000000 | col);
            }
        }
        if (third && NIMBUS.on) {
            int col = COLORS[NIMBUS.i("color")] & 0xFFFFFF;
            double y = top + 0.3 + Math.sin(time) * 0.03;
            ring(ctx, at.x, y, at.z, 0.32, 0xFF000000 | col, sw, sh);
            ring(ctx, at.x, y + 0.02, at.z, 0.34, 0x60000000 | col, sw, sh);
        }
        for (Dot d : DOTS) {
            float[] q = project(d.x + d.vx * td, d.y + d.vy * td, d.z + d.vz * td, sw, sh);
            if (q == null) continue;
            int a = (int) (255 * Math.max(0f, 1f - d.age / (float) d.life));
            float size = Math.min(20f, d.size * 4 / Math.max(1f, q[2]) + 2);
            sprite(ctx, GLOW, q[0], q[1], size, (a << 24) | (d.color & 0xFFFFFF));
        }
    }

    static void tickFx(MinecraftClient c) {
        if (hitTicks > 0) hitTicks--;
        for (Dot d : DOTS) { d.x += d.vx; d.y += d.vy; d.z += d.vz; d.age++; }
        DOTS.removeIf(d -> d.age >= d.life);
        if (c.player == null || c.world == null) { lastTarget = null; return; }
        if (lastTarget != null) {
            if (--targetTimer <= 0) {
                lastTarget = null;
            } else if (lastTarget.isDead() || lastTarget.getHealth() <= 0f) {
                if (KILLFX.on) Visuals.kill(lastTarget);
                lastTarget = null;
            }
        }
        boolean g = c.player.isOnGround();
        if (JUMP.on && wasGround && !g && c.player.getVelocity().y > 0.1) Visuals.jump(c.player);
        wasGround = g;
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
            ctx.drawText(mc.textRenderer, t(Math.round(dist) + "m"), (int) sx + 5, (int) sy - 4, WHITE, false);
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
    static final float HUD_SCALE = 0.8f;

    static Screen lastScreen;
    static long lastSwap;
    static float textScale = 1f; // scale of the element being drawn; picks the matching font sharpness

    static void begin(DrawContext ctx, Mod m, int x, int y, int w, int h) {
        float sc = hudScale() * (m.movable ? m.scale : 1f);
        textScale = sc;
        pix = 8;
        int ox = m.movable ? m.ox : 0, oy = m.movable ? m.oy : 0;
        int sw = Math.round(w * sc), sh = Math.round(h * sc);
        m.bx = x;
        m.by = y;
        int px = Math.max(0, Math.min(ctx.getScaledWindowWidth() - sw, x + ox));
        int py = Math.max(0, Math.min(ctx.getScaledWindowHeight() - sh, y + oy));
        m.box[0] = px; m.box[1] = py; m.box[2] = sw; m.box[3] = sh;
        m.bw = w; m.bh = h;
        ctx.getMatrices().pushMatrix();
        long now = System.currentTimeMillis();
        if (now - m.seen > 200) m.born = now;
        m.seen = now;
        float t = Math.min(1f, (now - m.born) / 450f), e = 1f - (1f - t) * (1f - t) * (1f - t);
        ctx.getMatrices().translate(px + sw * (1f - e) * 0.2f, py + sh * (1f - e) * 0.2f);
        sc *= 0.6f + 0.4f * e;
        ctx.getMatrices().scale(sc, sc);
        if (m != POTIONS && m != COOLDOWNS && m != KEYBINDS && m != WATERMARK && m != TARGET && m != KEYS && m != INVENTORY) {
            Text title = t(m.name);
            int tw = MinecraftClient.getInstance().textRenderer.getWidth(title) + 24;
            int up = py > 16 ? -15 : h + 2;
            round(ctx, 0, up, tw, 13, 4, bg(m));
            hudIcon(ctx, m.name, 9, up + 1);
            ctx.drawText(MinecraftClient.getInstance().textRenderer, title, 19, up + 2, WHITE, false);
        }
    }

    // ---------- отрисовка HUD ----------
    // ---------- update notice: the launcher drops a file when a newer version is out ----------
    static boolean updatePending, updateDismissed;
    static long updatePolled;
    static final int[] UPD = new int[8]; // "Restart now" and "Later" rectangles (x, y, w, h)

    static void pollUpdate() {
        long now = System.currentTimeMillis();
        if (now - updatePolled < 3000) return;
        updatePolled = now;
        updatePending = java.nio.file.Files.exists(FabricLoader.getInstance().getGameDir().resolve("delvia-update.txt"));
    }

    static void updateBanner(DrawContext ctx, int sw, int y) {
        if (!updatePending || updateDismissed) return;
        textScale = 1f;
        var tr = MinecraftClient.getInstance().textRenderer;
        int w = 270, x = (sw - w) / 2;
        soft(ctx, x - 1, y - 1, w + 2, 30, 8, 0x902DD4BF);
        soft(ctx, x, y, w, 28, 7, 0xF2102A26);
        ctx.drawText(tr, t("Update ready"), x + 12, y + 10, WHITE, false);
        UPD[0] = x + 118; UPD[1] = y + 5; UPD[2] = 84; UPD[3] = 18;
        UPD[4] = x + 208; UPD[5] = y + 5; UPD[6] = 52; UPD[7] = 18;
        soft(ctx, UPD[0], UPD[1], UPD[2], UPD[3], 5, 0xFF2DD4BF);
        soft(ctx, UPD[4], UPD[5], UPD[6], UPD[7], 5, 0xFF2A3338);
        Text a = t("Restart now"), b = t("Later");
        ctx.drawText(tr, a, UPD[0] + (UPD[2] - tr.getWidth(a)) / 2, UPD[1] + 5, 0xFF04110E, false);
        ctx.drawText(tr, b, UPD[4] + (UPD[6] - tr.getWidth(b)) / 2, UPD[5] + 5, WHITE, false);
    }

    static boolean updateClick(double mx, double my) {
        if (!updatePending || updateDismissed) return false;
        if (mx >= UPD[0] && mx < UPD[0] + UPD[2] && my >= UPD[1] && my < UPD[1] + UPD[3]) { restartGame(); return true; }
        if (mx >= UPD[4] && mx < UPD[4] + UPD[6] && my >= UPD[5] && my < UPD[5] + UPD[7]) { updateDismissed = true; return true; }
        return false;
    }

    // the launcher sees the flag after the game closes and starts the game again with the new version
    static void restartGame() {
        try {
            java.nio.file.Files.writeString(FabricLoader.getInstance().getGameDir().resolve("delvia-restart.flag"), "1");
        } catch (Exception e) {
            return;
        }
        MinecraftClient.getInstance().scheduleStop();
    }

    static void draw(DrawContext ctx) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return;
        int sw = ctx.getScaledWindowWidth(), sh = ctx.getScaledWindowHeight();
        pollUpdate();
        if (updatePending && !updateDismissed && !(mc.currentScreen instanceof Editor)) {
            textScale = 1f;
            Text note = t("Delvia update ready - press Esc");
            int nw = mc.textRenderer.getWidth(note) + 16;
            soft(ctx, sw - nw - 6, 6, nw, 16, 6, 0xE0102A26);
            ctx.drawText(mc.textRenderer, note, sw - nw + 2, 10, ACCENT, false);
        }
        boolean demo = mc.currentScreen instanceof Editor || mc.currentScreen instanceof ChatScreen;
        for (Mod m : MODS) { Arrays.fill(m.box, 0); Arrays.fill(m.xb, 0); Arrays.fill(m.hb, 0); }
        inHud = true;
        pix = 8;
        Visuals.world(ctx, mc, sw, sh);
        effects(ctx, mc, sw, sh);
        extraHud(ctx, mc, sw, sh);
        if (PREDICT.on) predict(ctx, mc, sw, sh);
        if (WATERMARK.on) watermark(ctx, mc, sw);
        if (INVENTORY.on) inventory(ctx, mc, sw, sh);
        if (ARMOR.on) armor(ctx, mc, sw, sh);
        if (KEYS.on) keys(ctx, mc, sh);
        if (POTIONS.on) potions(ctx, mc, demo);
        if (TARGET.on) target(ctx, mc, sw, sh, demo);
        if (COOLDOWNS.on) cooldowns(ctx, mc, sh, demo);
        if (KEYBINDS.on) keybinds(ctx, mc, sw);
        if (PICKUPS.on) pickups(ctx, mc, sw, sh, demo);
        if (HEAL.on) heal(ctx, mc, sw, sh);
        if (NEARBY.on) nearby(ctx, mc, sw, demo);
        if (FALLDMG.on) falldmg(ctx, mc, sw, sh, demo);
        if (TNT.on) tnt(ctx, mc, sw, sh, demo);
        if (USEPROG.on) useprog(ctx, mc, sw, sh, demo);
        if (DEATH.on) deathMark(ctx, mc, sh, demo);
        if (LOCKSLOT.on) lockMarks(ctx, sw, sh);
        if (TRACERS.on) tracers(ctx, mc, sw, sh);
        Extras.draw(ctx, mc, sw, sh, demo);
        Visuals.hud(ctx, mc, sw, sh, demo);
        if (ITEMOV.on || ITEMHL.on) hotbar(ctx, mc, sw, sh);
        if (mc.currentScreen instanceof Editor) {
            for (Mod m : MODS) if (m.hud && m.movable && m.on && m.box[2] > 0) decorate(ctx, m);
        }
        inHud = false;
    }

    // widths of the ping / fps slots only ever grow, so the plate never changes size while numbers tick
    static int wmMs = 0, wmFps = 0;

    static void watermark(DrawContext ctx, MinecraftClient mc, int sw) {
        PlayerListEntry entry = mc.getNetworkHandler() == null ? null
                : mc.getNetworkHandler().getPlayerListEntry(mc.player.getUuid());
        String brand = WATERMARK.b("nick") ? mc.getSession().getUsername() : "", ms = (entry == null ? 0 : entry.getLatency()) + " ms", fps = mc.getCurrentFps() + " FPS";
        var tr = mc.textRenderer;
        float ts = 1.15f; // text is a little larger than the standard HUD text
        textScale = hudScale() * (WATERMARK.movable ? WATERMARK.scale : 1f) * ts;
        int bwid = Math.round(tr.getWidth(t(brand)) * ts), msW = Math.round(tr.getWidth(t(ms)) * ts), fpsW = Math.round(tr.getWidth(t(fps)) * ts);
        int g1 = brand.isEmpty() ? 0 : 7, w = 7 + 11 + 5 + bwid + g1 + msW + 5 + fpsW + 8, h = 17;
        boolean mir = WATERMARK.b("mirror");
        // centred on the real (scaled) width, and the saved drag offset is cancelled out so the plate always sits in the middle
        float sc = hudScale() * (WATERMARK.movable ? WATERMARK.scale : 1f);
        int ox = WATERMARK.movable ? WATERMARK.ox : 0;
        begin(ctx, WATERMARK, (sw - Math.round(w * sc)) / 2 - ox, 4, w, h);
        textScale = sc * ts;
        int a = (int) WATERMARK.s("alpha").val * 255 / 100;
        soft(ctx, 0, 0, w, h, 8, (Math.max(a, 225) << 24) | 0x15131C);
        sun(ctx, mir ? w - 12.5f : 12.5f, h / 2f, 11);
        int bx = mir ? 8 : 24, mx = bx + bwid + g1, fx = mx + msW + 5;
        float ty = (h - 8 * ts) / 2f + 0.5f;
        wmText(ctx, tr, t(brand), bx, ty, ts, WHITE);
        wmText(ctx, tr, t(ms), mx, ty, ts, 0xFFDAD8E4);
        wmText(ctx, tr, t(fps), fx, ty, ts, 0xFFDAD8E4);
        ctx.getMatrices().popMatrix();
    }

    static void wmText(DrawContext ctx, TextRenderer tr, Text text, float x, float y, float scale, int color) {
        var m = ctx.getMatrices();
        m.pushMatrix();
        m.translate(x, y);
        m.scale(scale, scale);
        ctx.drawText(tr, text, 0, 0, color, false);
        m.popMatrix();
    }

    // smooth rounded fill, drawn at 4x resolution so the corners are not stair-stepped
    static void soft(DrawContext ctx, int x, int y, int w, int h, int r, int color) {
        var m = ctx.getMatrices();
        m.pushMatrix();
        m.translate(x, y);
        m.scale(0.25f, 0.25f);
        int W = w * 4, H = h * 4, R = r * 4;
        ctx.fill(0, R, W, H - R, color);
        for (int i = 0; i < R; i++) {
            int d = (int) Math.round(R - Math.sqrt(R * R - (R - i - 0.5) * (R - i - 0.5)));
            ctx.fill(d, i, W - d, i + 1, color);
            ctx.fill(d, H - 1 - i, W - d, H - i, color);
        }
        m.popMatrix();
    }

    static void inventory(DrawContext ctx, MinecraftClient mc, int sw, int sh) {
        begin(ctx, INVENTORY, sw / 2 - 83, sh - 115, 166, 56);
        round(ctx, 0, 0, 166, 56, 7, bg(INVENTORY));
        Visuals.frame(ctx, INVENTORY, 166, 56);
        for (int i = 0; i < 27; i++) {
            item(ctx, mc.player.getInventory().getStack(i + 9), 2 + i % 9 * 18, 2 + i / 9 * 18);
        }
        ctx.getMatrices().popMatrix();
    }

    static void armor(DrawContext ctx, MinecraftClient mc, int sw, int sh) {
        Visuals.armor(ctx, mc, sw, sh);
    }

    static void keys(DrawContext ctx, MinecraftClient mc, int sh) {
        begin(ctx, KEYS, 6, sh / 2 - 39, 62, 78);
        GameOptions o = mc.options;
        key(ctx, mc, "W", 22, 4, 18, 18, o.forwardKey.isPressed());
        key(ctx, mc, "A", 2, 24, 18, 18, o.leftKey.isPressed());
        key(ctx, mc, "S", 22, 24, 18, 18, o.backKey.isPressed());
        key(ctx, mc, "D", 42, 24, 18, 18, o.rightKey.isPressed());
        key(ctx, mc, "LMB", 2, 44, 28, 18, o.attackKey.isPressed());
        key(ctx, mc, "RMB", 32, 44, 28, 18, o.useKey.isPressed());
        key(ctx, mc, "", 2, 64, 58, 10, o.jumpKey.isPressed());
        ctx.getMatrices().popMatrix();
    }

    static void key(DrawContext ctx, MinecraftClient mc, String label, int x, int y, int w, int h, boolean down) {
        round(ctx, x, y, w, h, 4, down ? SW_ON : CARD_ON);
        if (label.isEmpty()) return;
        int tw = mc.textRenderer.getWidth(t(label));
        ctx.drawText(mc.textRenderer, t(label), x + (w - tw) / 2, y + (h - 7) / 2, WHITE, false);
    }

    static String time(int sec) { return (sec / 60) + ":" + (sec % 60 < 10 ? "0" : "") + (sec % 60); }

    static void potions(DrawContext ctx, MinecraftClient mc, boolean demo) {
        List<StatusEffectInstance> list = new ArrayList<>();
        for (var e : mc.player.getStatusEffects()) if (!(FULLBRIGHT.on && e.getEffectType().equals(StatusEffects.NIGHT_VISION))) list.add(e);
        if (list.isEmpty() && demo) {
            list.add(new StatusEffectInstance(StatusEffects.SPEED, 1800, 1));
            list.add(new StatusEffectInstance(StatusEffects.WEAKNESS, 240));
        }
        if (list.isEmpty()) return;
        List<String> names = new ArrayList<>(), times = new ArrayList<>();
        int w = 90;
        for (var e : list) {
            String n = e.getEffectType().value().getName().getString() + (e.getAmplifier() > 0 ? " " + (e.getAmplifier() + 1) : "");
            int sec = e.getDuration() / 20;
            String d = e.isInfinite() ? "--" : sec >= 60 ? sec / 60 + "m" + sec % 60 + "s" : sec + "s";
            names.add(n); times.add(d);
            w = Math.max(w, mc.textRenderer.getWidth(t(n)) + mc.textRenderer.getWidth(t(d)) + 38);
        }
        int h = Math.round(smooth("potions", list.size() * 13 + 20));
        begin(ctx, POTIONS, 6, 6, w, h);
        round(ctx, 0, 0, w, h, 7, bg(POTIONS));
        header(ctx, mc, "Potions");
        for (int i = 0; i < list.size(); i++) {
            final int y = 18 + i * 13;
            if (y + 10 > h) break;
            var type = list.get(i).getEffectType();
            ctx.fill(4, y + 1, 5, y + 10, type.value().isBeneficial() ? 0xFF7CE38B : 0xFFFF6B6B);
            type.getKey().ifPresent(k -> ctx.drawGuiTexture(RenderPipelines.GUI_TEXTURED, k.getValue().withPrefixedPath("mob_effect/"), 8, y, 10, 10));
            ctx.drawText(mc.textRenderer, t(names.get(i)), 21, y + 1, type.value().isBeneficial() ? WHITE : 0xFFFF6B6B, false);
            int tw = mc.textRenderer.getWidth(t(times.get(i)));
            round(ctx, w - tw - 10, y, tw + 6, 11, 3, 0xFF2A2833);
            ctx.drawText(mc.textRenderer, t(times.get(i)), w - tw - 7, y + 1, WHITE, false);
        }
        ctx.getMatrices().popMatrix();
    }

    static void target(DrawContext ctx, MinecraftClient mc, int sw, int sh, boolean demo) {
        LivingEntity tg = mc.targetedEntity instanceof LivingEntity le ? le : null;
        long now = System.currentTimeMillis();
        if (tg != null) { held = tg; heldUntil = now + (long) (TARGET.s("hold").val * 1000); }
        else if (held != null && now < heldUntil && !held.isRemoved() && held.isAlive()) tg = held;
        if (tg == null && !demo) return;
        String name = tg == null ? "Steve" : tg.getName().getString();
        float hp = tg == null ? 20f : tg.getHealth(), max = tg == null ? 20f : Math.max(1f, tg.getMaxHealth());
        int w = Math.max(120, mc.textRenderer.getWidth(Text.literal(name)) + 42);
        begin(ctx, TARGET, sw / 2 - w / 2, sh / 2 + 20, w, 34);
        round(ctx, 0, 0, w, 34, 7, bg(TARGET));
        PlayerListEntry en = tg == null || mc.getNetworkHandler() == null ? null : mc.getNetworkHandler().getPlayerListEntry(tg.getUuid());
        if (en != null) PlayerSkinDrawer.draw(ctx, en.getSkinTextures(), 5, 5, 24);
        else { round(ctx, 5, 5, 24, 24, 5, 0xFF2A2833); logo(ctx, 17, 11); }
        ctx.drawText(mc.textRenderer, Text.literal(name), 34, 5, WHITE, false);
        ctx.drawText(mc.textRenderer, t(Math.round(hp * 10) / 10.0 + " hp"), 34, 15, GREY, false);
        float f = smooth("hp", Math.min(1f, hp / max));
        round(ctx, 34, 26, w - 40, 4, 2, 0xFF33303F);
        round(ctx, 34, 26, Math.max(4, Math.round((w - 40) * f)), 4, 2, f < 0.3f ? 0xFFFF5555 : ACCENT);
        ctx.getMatrices().popMatrix();
    }

    static final java.util.Map<String, double[]> SMOOTH = new java.util.HashMap<>();
    // frame-rate independent easing: 1 - e^(-k*20*dt); dt is measured once per frame
    private static long dtLast = System.nanoTime();
    private static float dtCache = 0.016f;
    static float dt() {
        long n = System.nanoTime();
        if (n - dtLast > 2_000_000L) { dtCache = Math.min(0.05f, (n - dtLast) / 1e9f); dtLast = n; }
        return dtCache;
    }
    static float step(float k) { return 1f - (float) Math.exp(-k * 20f * dt()); }

    static float smooth(String key, float target) {
        long now = System.currentTimeMillis();
        double[] a = SMOOTH.computeIfAbsent(key, x -> new double[]{target, now});
        a[0] += (target - a[0]) * (1 - Math.exp(-(now - a[1]) / 110.0));
        a[1] = now;
        return (float) a[0];
    }

    static final Mod ASPECT = mod("aspect", "Aspect Ratio", 0, false, false, false,
            mode("ratio", "Ratio", 0, "Stretch", "4:3", "5:4", "3:2", "16:10", "16:9", "21:9", "32:9", "1:1", "Custom"),
            slider("stretch", "Stretch, %", 50, 180, 130), slider("custom", "Custom ratio, x100", 100, 400, 177));
    static float aspectNow = 1f;
    static final Mod TWEAKS = mod("tweaks", "Render Tweaks", 0, false, false, false, bool("hurt", "No hurt shake", true), bool("fire", "No fire overlay", true),
            bool("hearts", "Normal hearts", true), bool("icons", "Hide effect icons", true), bool("nausea", "No nausea/portal", true), bool("vignette", "No vignette", false));
    public static boolean tweak(String key) { return TWEAKS.on && TWEAKS.b(key); }
    static final Mod VIEW = mod("viewmodel", "View Model", 0, false, false, false,
            slider("mx", "Main X", -200, 200, 0), slider("my", "Main Y", -200, 200, 0), slider("ms", "Main size", 10, 300, 100),
            slider("ox", "Off X", -200, 200, 0), slider("oy", "Off Y", -200, 200, 0), slider("os", "Off size", 10, 300, 100));

    public static float aspect() {
        float target = 1f;
        if (ASPECT.on) {
            int r = ASPECT.i("ratio");
            if (r == 0) target = (float) (100.0 / ASPECT.s("stretch").val);
            else {
                double[] presets = {0, 4 / 3.0, 5 / 4.0, 3 / 2.0, 16 / 10.0, 16 / 9.0, 21 / 9.0, 32 / 9.0, 1.0};
                double want = r >= presets.length ? ASPECT.s("custom").val / 100.0 : presets[r];
                var w = MinecraftClient.getInstance().getWindow();
                double cur = w.getFramebufferWidth() / (double) Math.max(1, w.getFramebufferHeight());
                target = (float) (cur / Math.max(0.3, want));
            }
        }
        aspectNow += (target - aspectNow) * 0.18f;
        if (Math.abs(target - aspectNow) < 0.002f) aspectNow = target;
        return aspectNow;
    }
    public static boolean noHurt() { return TWEAKS.on && TWEAKS.b("hurt"); }
    static void stars(DrawContext ctx, int w, int h) {
        int wt = Extras.WEATHER.i("type");
        int type = Extras.WEATHER.on && wt >= 5 ? new int[]{0, 2, 3, 4, 5}[wt - 5] : 0, count = Extras.WEATHER.i("count");
        double speed = Extras.WEATHER.s("speed").val / 100.0, size = Extras.WEATHER.s("size").val / 100.0;
        long time = System.currentTimeMillis() % 10000000L;
        for (int i = 0; i < count; i++) {
            int y = (int) ((time * (12 + i % 5 * 4) / 1000.0 * speed + i * 97) % (h + 20)) - 10;
            if (type == 3) y = h - y;
            int sway = type == 0 ? 0 : (int) (Math.sin(time / 700.0 + i) * 9);
            int x = Math.floorMod(i * 131 + 37 + sway, Math.max(1, w));
            int r = Math.max(1, (int) Math.round((1 + i % 3) * size));
            int a = type == 3 ? 60 + (int) (150 * Math.abs(Math.sin(time / 500.0 + i))) : 90 + i % 4 * 35;
            int rgb = type == 1 ? 0xFFFFFF : type == 2 ? 0xFF9EC7 : type == 3 ? 0x6BFFFA
                    : type == 5 ? (i % 2 == 0 ? 0x18FFC8 : 0x9B5DE5) : type == 4 ? (i % 2 == 0 ? 0x2BFFD0 : 0x1FC997) : 0xC9B4FF;
            int c = (a << 24) | rgb;
            if (type == 0) {
                ctx.fill(x - r, y, x + r + 1, y + 1, c);
                ctx.fill(x, y - r, x + 1, y + r + 1, c);
            } else if (type == 1 || type == 3) {
                ctx.fill(x, y, x + r + 1, y + r + 1, c);
            } else if (type == 5) {
                // летучая мышь: два крыла, которые машут
                float flap = (float) Math.sin(time / 120.0 + i * 1.3);
                int wing = Math.max(2, r + 2), up = (int) (flap * (r + 1));
                ctx.fill(x - wing, y + up - 1, x, y + up + 1, c);
                ctx.fill(x + 1, y + up - 1, x + wing + 1, y + up + 1, c);
                ctx.fill(x, y - 1, x + 1, y + 2, c);
            } else {
                ctx.getMatrices().pushMatrix();
                ctx.getMatrices().translate(x, y);
                ctx.getMatrices().rotate((float) (time / 600.0 + i));
                ctx.fill(-r - 1, -r / 2 - 1, r + 2, r / 2 + 1, c);
                ctx.getMatrices().popMatrix();
            }
        }
    }

    static final Mod KEYBINDS = mod("keybinds", "Keybinds", 1, true, true, false);
    static final java.util.Map<String, KeyBinding> BINDS = new java.util.LinkedHashMap<>();

    static float hudScale() { return 0.6f; }

    static void keybinds(DrawContext ctx, MinecraftClient mc, int sw) {
        Visuals.hotkeys(ctx, mc, sw);
    }

    static long splashT0, splashFade;

    // Shared scene for the start-up splash and the connect / world loading screens
    static void loadingScene(DrawContext ctx, int w, int h, float fade) {
        long now = System.currentTimeMillis();
        int A = ((int) (Math.max(0f, Math.min(1f, fade)) * 255)) << 24;
        ctx.fillGradient(0, 0, w, h, A | 0x150C28, A | 0x06040C);
        int fa = (int) (fade * 255);
        sprite(ctx, GLOW, w * 0.22f, h * 0.30f, Math.max(w, h) * 0.8f, ((fa * 0x26 / 255) << 24) | 0x5A3DB0);
        sprite(ctx, GLOW, w * 0.5f, h * 1.05f, w * 1.0f, ((fa * 0x22 / 255) << 24) | 0x3AFFE1);
        fallingStars(ctx, 0, 0, w, h, 0.95 * fade, Math.max(36, Math.min(120, w * h / 6500)));
        double pulse = 0.5 + 0.5 * Math.sin(now / 1300.0);
        float cx = w / 2f, cy = h / 2f - 16;
        sprite(ctx, GLOW, cx, cy, (float) (96 + 12 * pulse), (((int) ((0x30 + 0x18 * pulse) * fade)) << 24) | 0x3AFFE1);
        sprite(ctx, LOGO, cx, cy, 52, (fa << 24) | 0xFFFFFF, 256);
        word(ctx, cx, cy + 40, 104, (fa << 24) | 0xFFFFFF);
        int bw = 90, bx = (int) cx - bw / 2, by = (int) cy + 62;
        ctx.fill(bx, by, bx + bw, by + 1, ((fa * 0x30 / 255) << 24) | 0xFFFFFF);
        double ph = (now % 1600) / 1600.0, e = ph * ph * (3 - 2 * ph);
        int sx = bx + (int) (e * (bw + 28)) - 28, x0 = Math.max(bx, sx), x1 = Math.min(bx + bw, sx + 28);
        if (x1 > x0) ctx.fillGradient(x0, by, x1, by + 1, (fa << 24) | 0x3AFFE1, (fa << 24) | 0x3AFFE1);
    }

    public static void splash(DrawContext ctx) {
        MinecraftClient mc = MinecraftClient.getInstance();
        long now = System.currentTimeMillis();
        if (splashT0 == 0) splashT0 = now;
        float fade = 1f;
        if (mc.currentScreen != null) {          // the game is fading its overlay out: fade ours with it
            if (splashFade == 0) splashFade = now;
            float q = Math.min(1f, (now - splashFade) / 700f);
            fade = 1f - q * q * (3 - 2 * q);
        }
        if (fade <= 0.01f) return;
        loadingScene(ctx, ctx.getScaledWindowWidth(), ctx.getScaledWindowHeight(), fade);
    }

    static boolean resizeHud(double mx, double my, double v) {
        Mod m = at(mx, my);
        if (m == null || !m.movable) return false;
        m.scale = (float) Math.max(0.5, Math.min(2.5, m.scale + Math.signum(v) * 0.1));
        save();
        return true;
    }

    // ---------- hands in chat: drag with the mouse (left = move, right = tilt, wheel = size) ----------
    static int handSide, handBtn;       // 0 none, 1 main hand, 2 off hand
    static double handX, handY;

    static boolean ctrlDown() {
        long w = MinecraftClient.getInstance().getWindow().getHandle();
        return GLFW.glfwGetKey(w, GLFW.GLFW_KEY_LEFT_CONTROL) == GLFW.GLFW_PRESS
                || GLFW.glfwGetKey(w, GLFW.GLFW_KEY_RIGHT_CONTROL) == GLFW.GLFW_PRESS;
    }

    // right part of the screen = main hand (hold Ctrl for the off hand), left part = off hand once it is enabled
    static int handRegion(Screen s, double mx, double my) {
        if (my <= s.height * 0.45 || my >= s.height - 16) return 0;
        if (mx > s.width * 0.65) return ctrlDown() ? 2 : 1;
        if (VIEW.on && mx < s.width * 0.35) return 2;
        return 0;
    }

    static void addView(String key, double d) {
        Setting st = VIEW.s(key);
        st.val = Math.max(st.min, Math.min(st.max, st.val + d));
    }

    static void moveHand(Screen s, boolean main, int btn, double dx, double dy) {
        String p = main ? "m" : "o";
        double u = 200.0 / Math.max(1, s.height);
        if (btn == 0) {
            addView(p + "x", (main ? 1 : -1) * dx * u);
            addView(p + "y", -dy * u);
        } else {
            addView(p + "ry", dx * 0.6);
            addView(p + "rx", dy * 0.6);
        }
    }

    static void handHint(Screen s, DrawContext ctx, int mx, int my) {
        int reg = handSide != 0 ? handSide : handRegion(s, mx, my);
        if (reg == 0) return;
        boolean right = reg == 1 || mx > s.width * 0.65;
        int x0 = right ? (int) (s.width * 0.65) : 4, x1 = right ? s.width - 4 : (int) (s.width * 0.35);
        int y0 = (int) (s.height * 0.45), y1 = s.height - 18;
        outline(ctx, x0, y0, x1 - x0, y1 - y0, 0x503AFFE1);
        String a = reg == 1 ? "Main hand" : "Off hand";
        Text l1 = t(a), l2 = Text.literal(ruLang ? "ЛКМ — двигать · ПКМ — наклон · колесо — размер" : "LMB move · RMB tilt · wheel size").setStyle(ui());
        var tr = MinecraftClient.getInstance().textRenderer;
        ctx.drawText(tr, l1, x0 + 4, y0 + 4, WHITE, false);
        ctx.drawText(tr, l2, x0 + 4, y0 + 14, GREY, false);
    }

    static boolean chatScroll(Screen s, double mx, double my, double v) {
        if (resizeHud(mx, my, v)) return false;
        if (my > s.height * 0.45 && (mx > s.width * 0.65 || VIEW.on && mx < s.width * 0.35)) {
            VIEW.on = true;
            boolean main = mx > s.width / 2.0 && !ctrlDown();
            boolean shift = org.lwjgl.glfw.GLFW.glfwGetKey(MinecraftClient.getInstance().getWindow().getHandle(), 340) == 1;
            Setting set = VIEW.s(shift ? (main ? "my" : "oy") : (main ? "ms" : "os"));
            set.val = Math.max(set.min, Math.min(set.max, set.val + Math.signum(v) * 5));
        } else return true;
        save();
        return false;
    }

    static void anims() {
        ScreenEvents.AFTER_INIT.register((mc, screen, sw, sh) -> {
            if (!(screen instanceof Editor || screen instanceof Accounts || screen instanceof net.minecraft.client.gui.screen.GameMenuScreen
                    || screen instanceof net.minecraft.client.gui.screen.ingame.HandledScreen<?>)) return;
            long born = System.currentTimeMillis();
            ScreenEvents.beforeRender(screen).register((s, ctx, mx, my, delta) -> {
                float q = Math.min(1f, (System.currentTimeMillis() - born) / (float) ANIM.s("speed").val) - 1f;
                int type = ANIM.i("type");
                float k = !ANIM.on || type == 1 ? 1f : type == 0 ? 0.92f + 0.08f * (1f + q * q * q) : 1f + 0.3f * q * q;
                ctx.getMatrices().pushMatrix();
                ctx.getMatrices().translate(s.width / 2f * (1 - k), s.height / 2f * (1 - k) + (ANIM.on && type == 1 ? -q * q * q * 60f : 0));
                ctx.getMatrices().scale(k, k);
            });
            ScreenEvents.afterRender(screen).register((s, ctx, mx, my, delta) -> ctx.getMatrices().popMatrix());
        });
    }

    static final Mod ANIM = mod("menuanim", "Menu Animations", 0, false, false, true,
            mode("type", "Style", 0, "Smooth", "Slide up", "Zoom"), slider("speed", "Time, ms", 150, 800, 350));
    static final Mod HITMARK = mod("hitmark", "Hit Marker", 0, false, false, false);
    static final Mod LOWHP = mod("lowhp", "Low HP Glow", 0, false, false, false, slider("hp", "Below HP", 2, 16, 8));
    static final Mod INFO = mod("info", "Info", 1, true, true, false);
    public static boolean noFire() { return TWEAKS.on && TWEAKS.b("fire"); }

    static final Mod COMPASS = mod("compass", "Compass", 1, true, true, false);

    static void compass(DrawContext ctx, MinecraftClient mc, int sw) {
        int w = 160;
        begin(ctx, COMPASS, sw / 2 - w / 2, 34, w, 18);
        round(ctx, 0, 0, w, 18, 7, bg(COMPASS));
        String[] sides = {"S", "W", "N", "E"};
        for (int deg = 0; deg < 360; deg += 15) {
            float d = net.minecraft.util.math.MathHelper.wrapDegrees(deg - mc.player.getYaw());
            if (Math.abs(d) > 70) continue;
            int x = Math.round(w / 2f + d * w / 150f);
            if (deg % 90 == 0) {
                Text side = t(sides[deg / 90]);
                ctx.drawText(mc.textRenderer, side, x - mc.textRenderer.getWidth(side) / 2, 5, WHITE, false);
            } else ctx.fill(x, 7, x + 1, 11, GREY);
        }
        ctx.fill(w / 2, 1, w / 2 + 1, 4, ACCENT);
        ctx.getMatrices().popMatrix();
    }

    static void extraHud(DrawContext ctx, MinecraftClient mc, int sw, int sh) {
        if (COMPASS.on) compass(ctx, mc, sw);
        if (HITMARK.on && hitTicks > 0) {
            int cx = sw / 2, cy = sh / 2, c = (Math.min(255, hitTicks * 45) << 24) | 0xFFFFFF;
            for (int i = 3; i < 7; i++) for (int a = -1; a <= 1; a += 2) for (int b = -1; b <= 1; b += 2)
                ctx.fill(cx + a * i, cy + b * i, cx + a * i + 1, cy + b * i + 1, c);
        }
        if (INFO.on) {
            String xyz = (int) Math.floor(mc.player.getX()) + " " + (int) Math.floor(mc.player.getY()) + " " + (int) Math.floor(mc.player.getZ());
            double dx = mc.player.getVelocity().x, dz = mc.player.getVelocity().z;
            String bps = String.format(java.util.Locale.ROOT, "%.1f b/s", Math.hypot(dx, dz) * 20);
            int w = Math.max(70, Math.max(mc.textRenderer.getWidth(t(xyz)), mc.textRenderer.getWidth(t(bps))) + 12);
            begin(ctx, INFO, 6, sh - 130, w, 26);
            round(ctx, 0, 0, w, 26, 6, bg(INFO));
            ctx.drawText(mc.textRenderer, t(xyz), 6, 3, WHITE, false);
            ctx.drawText(mc.textRenderer, t(bps), 6, 14, GREY, false);
            ctx.getMatrices().popMatrix();
        }
    }

    static Object lastSet, lastPick;
    static long setT, listT, pickT;
    static String listKey = "";
    static final java.util.Map<Mod, Float> HOVER = new java.util.HashMap<>();

    static float ease(long start) {
        if (!ANIM.on) return 1f;
        float q = Math.max(0f, Math.min(1f, (System.currentTimeMillis() - start) / (float) ANIM.s("speed").val));
        return 1f - (1f - q) * (1f - q) * (1f - q);
    }

    static int sw(Screen s) { return s.width; }

    static final Mod BACKDROP = mod("backdrop", "Menu Background", 0, false, false, true,
            mode("style", "Style", 3, "Summer", "Autumn", "Winter", "Forest", "Spring", "Sunset", "Space"));

    static final int[] STAR_COLS = {0xFFA0FFF6, 0xFF6BFFEB, 0xFF3AFFE1, 0xFFD8FFFA, 0xFF8AFFED, 0xFF5AFFDB};

    // Falling stars: float positions on a diagonal, soft glow head, fading trail.
    // The path spawns outside the visible rectangle, so nothing wraps or pops in view.
    static void fallingStars(DrawContext ctx, int x, int y, int w, int h, double alpha, int count) {
        if (w < 8 || h < 8 || alpha <= 0.01) return;
        boolean clip = x != 0 || y != 0 || w < ctx.getScaledWindowWidth() || h < ctx.getScaledWindowHeight();
        if (clip) ctx.enableScissor(x, y, x + w, y + h);
        double t = System.currentTimeMillis() % 3_600_000L / 1000.0;
        final double slope = 0.42, norm = Math.sqrt(1 + slope * slope);
        double cyc = h + 80, span = w + slope * cyc;
        for (int i = 0; i < count; i++) {
            double r1 = Math.abs(Math.sin(i * 12.9898) * 43758.5453) % 1;
            double r2 = Math.abs(Math.sin(i * 78.233 + 1.7) * 24634.6345) % 1;
            double r3 = Math.abs(Math.sin(i * 39.346 + 4.1) * 15731.7431) % 1;
            double fy = (t * (14 + r3 * 30) + r2 * cyc) % cyc - 40;
            double fx = r1 * span - slope * cyc + slope * fy;
            double edge = Math.min(1.0, Math.min((fy + 40) / 40.0, (cyc - 40 - fy) / 40.0));
            if (edge <= 0 || fx < -12 || fx > w + 12) continue;
            double tw = 0.6 + 0.4 * Math.sin(t * (0.9 + r3 * 1.6) + i);
            double a = Math.min(1.0, alpha * edge * tw * (0.4 + 0.6 * r3));
            int rgb = STAR_COLS[i % STAR_COLS.length] & 0xFFFFFF;
            float px = (float) (x + fx), py = (float) (y + fy), size = (float) (2.2 + r3 * 2.6);
            sprite(ctx, GLOW, px, py, size * 2.4f, (((int) (a * 120)) << 24) | rgb);
            sprite(ctx, GLOW, px, py, size, (((int) (Math.min(1.0, a * 1.7) * 255)) << 24) | rgb);
            if (r3 > 0.5) {
                int n = 3 + (int) (r3 * 6);
                float step = (float) (3 + r3 * 3);
                for (int k = 1; k <= n; k++) {
                    double f = 1.0 - k / (double) (n + 1);
                    sprite(ctx, GLOW, px - (float) (slope / norm) * k * step, py - (float) (1 / norm) * k * step,
                            size * (float) (0.4 + 0.6 * f), (((int) (a * f * f * 190)) << 24) | rgb);
                }
            }
        }
        if (clip) ctx.disableScissor();
    }

    // top, bottom, glow (rgb), particles (rgb), speed
    static final int[][] FLAT = {
        {0xFF2B1B45, 0xFF7A3424, 0xFF8A3A, 0xFFD9A0, -7},
        {0xFF0A2238, 0xFF03101C, 0x2A9AD0, 0x9FE6FF, -10},
        {0xFF2A0808, 0xFF100303, 0xFF4A14, 0xFF8A30, -18},
        {0xFF120A1E, 0xFF050308, 0x8A4BD0, 0xD7A8FF, -6},
        {0xFF1B2A3E, 0xFF0C121C, 0xA8D0FF, 0xFFFFFF, 22},
        {0xFF35182E, 0xFF140A14, 0xFF7AB0, 0xFFB7D2, 16},
        {0xFF0B2A1E, 0xFF04110C, 0x20C070, 0x9CFFC8, -8},
        {0xFF2E0C16, 0xFF0E0408, 0xD01840, 0xFF8098, -9},
        {0xFF2A2148, 0xFF100C20, 0x9A8CFF, 0xD8D0FF, 5},
        {0xFF1E2024, 0xFF0A0B0D, 0x808890, 0xC8CCD4, 5}};

    // slow drifting mist: soft light patches that float across the picture (every theme uses it)
    static void mist(DrawContext ctx, int w, int h, int rgb, int alpha) {
        double t = System.currentTimeMillis() / 1000.0;
        for (int i = 0; i < 4; i++) {
            float x = (float) (((i * 0.31 + t * (0.004 + i * 0.0015)) % 1.3) - 0.15) * w;
            float y = h * (0.42f + 0.16f * i) + (float) Math.sin(t * 0.2 + i) * h * 0.02f;
            sprite(ctx, GLOW, x, y, w * 0.6f, (alpha << 24) | rgb);
        }
    }

    static final String[] THEME_NAMES = {"Summer", "Autumn", "Winter", "Forest", "Spring", "Sunset", "Space"};
    static final String[] THEME_KEYS = {"summer", "autumn", "winter", null, "spring", "sunset", "space"};
    static final float[] THEME_WIND = {1f, 1f, 0.5f, 0f, 1.2f, 0.8f, 0f};
    private static final java.util.Map<String, Identifier> TEXS = new java.util.HashMap<>();

    static Identifier tex(String name) {
        return TEXS.computeIfAbsent(name, n -> Identifier.of("delvia", "textures/gui/" + n + ".png"));
    }

    static void backdrop(DrawContext ctx, int w, int h) {
        int style = Math.max(0, Math.min(THEME_NAMES.length - 1, BACKDROP.i("style")));
        ctx.fillGradient(0, 0, w, h, 0xFF0B1216, 0xFF05080A);
        if (!BACKDROP.on) {
            fallingStars(ctx, 0, 0, w, h, 0.95, Math.max(30, Math.min(110, w * h / 7000)));
            return;
        }
        var m = ctx.getMatrices();
        double t = System.currentTimeMillis() / 1000.0;
        var P = RenderPipelines.GUI_TEXTURED;
        if (style == 3) { // Forest: a photo-like scene, the trees sway in the wind
            float k = Math.max(w / 1440f, h / 610f) * (1.05f + 0.012f * (float) Math.sin(t * 0.18));
            m.pushMatrix();
            m.translate((w - 1440 * k) / 2 + (float) Math.sin(t * 0.11) * w * 0.006f, (h - 610 * k) / 2 + (float) Math.cos(t * 0.13) * h * 0.004f);
            m.scale(k, k);
            Identifier tx = tex("bg_forest");
            for (int i = 0; i < 24; i++) {
                int sy = i * 610 / 24, sh = Math.min(610 - sy, (i + 1) * 610 / 24 - sy + 1);
                float up = 1f - (i + 0.5f) / 24f;
                float sway = (float) (Math.sin(t * 0.8 + i * 0.32) * 9.0 + Math.sin(t * 1.7 + i * 0.17) * 3.0) * up * up;
                ctx.drawTexture(P, tx, Math.round(sway), sy, 0, sy, 1440, sh, 1440, 610);
            }
            m.popMatrix();
            mist(ctx, w, h, 0xFFFFFF, 0x14);
            return;
        }
        // painted scenes: sky and ground picture, drifting clouds, trees swaying in the wind
        String key = THEME_KEYS[style];
        float k = Math.max(w / 1280f, h / 720f) * 1.04f;
        m.pushMatrix();
        m.translate((w - 1280 * k) / 2 + (float) Math.sin(t * 0.11) * w * 0.004f, (h - 720 * k) / 2);
        m.scale(k, k);
        ctx.drawTexture(P, tex("bg_" + key), 0, 0, 0, 0, 1280, 720, 1280, 720);
        float off = (float) ((t * (style == 6 ? 5.0 : 8.0)) % 2560.0);
        int u = (int) off;
        m.pushMatrix();
        m.translate(-(off - u), 0);
        Identifier cl = tex("clouds_" + key);
        if (u + 1280 <= 2560) {
            ctx.drawTexture(P, cl, 0, 0, u, 0, 1280, 324, 2560, 324);
        } else {
            int a1 = 2560 - u;
            ctx.drawTexture(P, cl, 0, 0, u, 0, a1, 324, 2560, 324);
            ctx.drawTexture(P, cl, a1, 0, 0, 0, 1280 - a1, 324, 2560, 324);
        }
        m.popMatrix();
        if (THEME_WIND[style] > 0f) {
            Identifier tr = tex("trees_" + key);
            for (int i = 0; i < 24; i++) {
                int sy = i * 720 / 24, sh = (i + 1) * 720 / 24 - sy;
                float up = 1f - (i + 0.5f) / 24f;
                float sway = (float) (Math.sin(t * 0.9 + i * 0.3) * 7.0 + Math.sin(t * 1.9 + i * 0.15) * 2.5) * up * up * THEME_WIND[style];
                ctx.drawTexture(P, tr, Math.round(sway), sy, 0, sy, 1280, sh, 1280, 720);
            }
        }
        m.popMatrix();
        if (style == 6) { // twinkling stars and a shooting star
            for (int i = 0; i < 90; i++) {
                int hash = (i + 1) * 0x9E3779B1;
                int x = (hash >>> 16) % Math.max(1, w), y = ((hash * 0x85EBCA6B) >>> 16) % Math.max(1, h);
                int al = 0x30 + (int) (0x80 * (0.5 + 0.5 * Math.sin(t * (0.6 + i % 5 * 0.3) + i)));
                ctx.fill(x, y, x + 1, y + 1, (al << 24) | 0xFFFFFF);
            }
            fallingStars(ctx, 0, 0, w, h, 0.95, 4);
        } else {
            mist(ctx, w, h, 0xFFFFFF, 0x10);
        }
    }

    // pause menu: crisp stars are drawn after the vanilla blur, under the (restyled) buttons
    static void pauseOverlay(DrawContext ctx, int w, int h) {
        ctx.fillGradient(0, 0, w, h, 0x78120A24, 0x96060410);
        sprite(ctx, GLOW, w * 0.5f, h * 1.05f, w * 1.0f, 0x283AFFE1);
        fallingStars(ctx, 0, 0, w, h, 0.9, Math.max(24, Math.min(90, w * h / 8000)));
    }

    static final java.nio.file.Path ACC = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("delvia_accounts.txt");

    static void useNick(String nick) {
        var session = MinecraftClient.getInstance().getSession();
        String old = session.getUsername();
        try {
            for (var f : session.getClass().getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                if (f.getType() == String.class && old.equals(f.get(session))) f.set(session, nick);
                else if (f.getType() == java.util.UUID.class) f.set(session, java.util.UUID.nameUUIDFromBytes(
                        ("OfflinePlayer:" + nick).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            }
        } catch (Exception ignored) {
        }
    }

    static class Accounts extends Screen {
        private final Screen parent;
        private net.minecraft.client.gui.widget.TextFieldWidget field;

        Accounts(Screen parent) { super(Text.literal("Accounts")); this.parent = parent; }

        private List<String> read() {
            try { return new ArrayList<>(java.nio.file.Files.readAllLines(ACC)); }
            catch (Exception e) { return new ArrayList<>(); }
        }

        private void write(List<String> list) {
            try { java.nio.file.Files.write(ACC, list); } catch (Exception ignored) { }
        }

        private void button(String label, int x, int y, int w, Runnable run) {
            addDrawableChild(net.minecraft.client.gui.widget.ButtonWidget.builder(Text.literal(label), b -> run.run())
                    .dimensions(x, y, w, 20).build());
        }

        @Override
        protected void init() {
            int x = width / 2 - 100;
            field = addDrawableChild(new net.minecraft.client.gui.widget.TextFieldWidget(textRenderer, x, 44, 134, 20, Text.literal("Nick")));
            field.setMaxLength(16);
            button("Добавить", x + 140, 44, 60, () -> {
                String nick = field.getText().trim();
                if (!nick.matches("[A-Za-z0-9_]{3,16}")) return;
                List<String> list = read();
                if (!list.contains(nick)) { list.add(nick); write(list); }
                useNick(nick);
                clearAndInit();
            });
            List<String> list = read();
            for (int i = 0; i < Math.min(6, list.size()); i++) {
                String nick = list.get(i);
                button(nick, x, 72 + i * 24, 164, () -> useNick(nick));
                button("×", x + 168, 72 + i * 24, 32, () -> { List<String> l = read(); l.remove(nick); write(l); clearAndInit(); });
            }
            button("Назад", x, height - 30, 200, () -> client.setScreen(parent));
        }

        @Override
        public void renderBackground(DrawContext ctx, int mx, int my, float delta) { backdrop(ctx, width, height); }

        @Override
        public void render(DrawContext ctx, int mx, int my, float delta) {
            textScale = 1f;
            super.render(ctx, mx, my, delta);
            Text now = Text.literal("Сейчас: " + client.getSession().getUsername());
            ctx.drawText(textRenderer, now, (width - textRenderer.getWidth(now)) / 2, 24, WHITE, false);
        }

        @Override
        public void close() { client.setScreen(parent); }
    }

    static final java.util.Map<Object, Float> BTN_HOVER = new java.util.WeakHashMap<>();

    static void screens() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            boolean load = screen instanceof net.minecraft.client.gui.screen.multiplayer.ConnectScreen
                    || screen instanceof net.minecraft.client.gui.screen.world.LevelLoadingScreen;
            if (screen instanceof ChatScreen) ScreenMouseEvents.allowMouseScroll(screen).register((s, mx, my, hor, ver) -> chatScroll(s, mx, my, ver));
            String cn = screen.getClass().getName().toLowerCase();
            if (cn.contains("sodium") && (cn.contains("option") || cn.contains("video") || cn.contains("settings") || cn.contains("gui")) && lastScreen != null && System.currentTimeMillis() - lastSwap > 800) {
                lastSwap = System.currentTimeMillis();
                Screen parent = lastScreen;
                mc.execute(() -> mc.setScreen(new net.minecraft.client.gui.screen.option.VideoOptionsScreen(parent, mc, mc.options)));
                return;
            }
            if (!cn.contains("sodium")) lastScreen = screen;
            boolean esc = screen instanceof net.minecraft.client.gui.screen.GameMenuScreen && ESCMENU.on;
            if (!load && !esc && !(screen instanceof DelviaTitle) && !(screen instanceof Accounts)) return;
            if (!load) {
                var btns = net.fabricmc.fabric.api.client.screen.v1.Screens.getButtons(screen);
                if (screen instanceof DelviaTitle) {
                    for (var b : btns) { b.setWidth(72); b.setHeight(14); b.setX(screen.width - 78); b.setY(8); }
                } else {
                    // the whole button block shrinks uniformly around its top row, so rows and columns stay aligned
                    final double f = esc ? Math.max(1.0, Math.min(1.15, screen.height / 450.0)) : 0.74, cx0 = screen.width / 2.0;
                    double pivot = Double.MAX_VALUE;
                    for (var b : btns) if (b instanceof net.minecraft.client.gui.widget.ButtonWidget && b.getWidth() > 30)
                        pivot = Math.min(pivot, b.getY() + b.getHeight() / 2.0);
                    for (var b : btns) {
                        if (!(b instanceof net.minecraft.client.gui.widget.ButtonWidget) || b.getWidth() <= 30) continue;
                        double bcx = b.getX() + b.getWidth() / 2.0, bcy = b.getY() + b.getHeight() / 2.0;
                        int nw = Math.max(40, (int) Math.round(b.getWidth() * f)), nh = esc ? (int) Math.round(20 * f) : 14;
                        b.setWidth(nw);
                        b.setHeight(nh);
                        b.setX((int) Math.round(cx0 + (bcx - cx0) * f - nw / 2.0));
                        b.setY((int) Math.round(pivot + (bcy - pivot) * f - nh / 2.0));
                        b.setAlpha(0f); // the original look is hidden, the Delvia look is drawn over it
                    }
                }
            }
            if (esc) ScreenMouseEvents.allowMouseClick(screen).register((sc, click) -> !(click.button() == 0 && updateClick(click.x(), click.y())));
            ScreenEvents.afterRender(screen).register((s, ctx, mx, my, delta) -> {
                textScale = 1f;
                if (load) loadingScene(ctx, s.width, s.height, 1f);
                else if (esc) { pauseOverlay(ctx, s.width, s.height); pollUpdate(); updateBanner(ctx, s.width, 8); }
                for (var b : net.fabricmc.fabric.api.client.screen.v1.Screens.getButtons(s)) {
                    if (!b.visible) continue;
                    if (load) b.render(ctx, mx, my, delta);
                    else if (!load && b instanceof net.minecraft.client.gui.widget.ButtonWidget && b.getWidth() > 30) {
                        float cur = BTN_HOVER.getOrDefault(b, 0f);
                        cur += ((b.isHovered() && b.active ? 1f : 0f) - cur) * step(0.45f);
                        BTN_HOVER.put(b, cur);
                        if (esc) {
                            soft(ctx, b.getX(), b.getY(), b.getWidth(), b.getHeight(), 5, net.minecraft.util.math.ColorHelper.lerp(cur, 0xEE0F1317, 0xF22A3338));
                            if (cur > 0.03f) ctx.fill(b.getX() + 1, b.getY() + 6, b.getX() + 3, b.getY() + b.getHeight() - 6, ((int) (255 * cur) << 24) | 0x2DD4BF);
                        } else glass(ctx, b.getX(), b.getY(), b.getWidth(), b.getHeight(), 2, cur);
                        float ts = esc ? (float) Math.max(1.0, Math.min(1.15, s.height / 450.0)) : 1f;
                        textScale = ts;
                        Text label = Text.literal(b.getMessage().getString()).setStyle(ui());
                        float lw = mc.textRenderer.getWidth(label) * ts;
                        wmText(ctx, mc.textRenderer, label, b.getX() + (b.getWidth() - lw) / 2f, b.getY() + (b.getHeight() - 8 * ts) / 2f + 0.5f, ts, b.active ? WHITE : 0xFF6E6880);
                    }
                }
            });
        });
    }

    // small themed icon for HUD headers (a flask for potions, a clock for cooldowns, ...)
    static void hudIcon(DrawContext ctx, String name, int cx, int top) {
        String n = name.toLowerCase();
        int cy = top + 5, c = ACCENT;
        if (n.contains("potion")) {
            ctx.fill(cx - 2, top, cx + 3, top + 1, c);
            ctx.fill(cx - 1, top + 1, cx + 2, top + 4, c);
            round(ctx, cx - 4, top + 3, 9, 8, 4, c);
            round(ctx, cx - 3, top + 7, 7, 3, 1, 0xFFFF6A9A);
        } else if (n.contains("cool")) {
            round(ctx, cx - 5, cy - 5, 11, 11, 5, c);
            round(ctx, cx - 4, cy - 4, 9, 9, 4, INK);
            ctx.fill(cx, cy - 3, cx + 1, cy + 1, c);
            ctx.fill(cx, cy, cx + 3, cy + 1, c);
        } else if (n.contains("armor")) {
            round(ctx, cx - 4, top, 9, 10, 3, c);
            ctx.fill(cx - 1, top + 3, cx + 2, top + 8, INK);
        } else if (n.contains("inventory") || n.contains("item")) {
            for (int a = 0; a < 2; a++) for (int b = 0; b < 2; b++) round(ctx, cx - 5 + a * 6, top + b * 6, 4, 4, 1, c);
        } else if (n.contains("key")) {
            round(ctx, cx - 5, top + 1, 11, 9, 2, c);
            round(ctx, cx - 4, top + 2, 9, 7, 1, INK);
            ctx.fill(cx - 2, top + 5, cx + 3, top + 6, c);
        } else if (n.contains("target")) {
            round(ctx, cx - 5, cy - 5, 11, 11, 5, c);
            round(ctx, cx - 4, cy - 4, 9, 9, 4, INK);
            round(ctx, cx - 1, cy - 1, 3, 3, 1, c);
        } else if (n.contains("pickup")) {
            ctx.fill(cx, top, cx + 1, top + 8, c);
            ctx.fill(cx - 3, top + 5, cx + 4, top + 6, c);
            ctx.fill(cx - 2, top + 6, cx + 3, top + 7, c);
            ctx.fill(cx - 1, top + 7, cx + 2, top + 8, c);
            ctx.fill(cx - 4, top + 9, cx + 5, top + 10, c);
        } else if (n.contains("glow")) {
            ctx.fill(cx, top, cx + 1, top + 11, c);
            ctx.fill(cx - 5, cy, cx + 6, cy + 1, c);
            ctx.fill(cx - 1, cy - 1, cx + 2, cy + 2, c);
        } else {
            logo(ctx, cx, top);
        }
    }

    static void header(DrawContext ctx, MinecraftClient mc, String title) {
        hudIcon(ctx, title, 10, 3);
        ctx.drawText(mc.textRenderer, Text.literal(title).setStyle(ui()), 20, 4, WHITE, false);
    }

    static final java.util.Map<Item, double[]> CD = new java.util.HashMap<>();
    static int cdSec(Item it, float p) {
        long now = System.currentTimeMillis();
        double[] a = CD.get(it);
        if (a == null || p > a[2] + 0.001) { CD.put(it, new double[]{now, p, p}); return -1; }
        a[2] = p;
        if (a[1] - p < 0.002) return -1;
        return (int) Math.ceil(p * (now - a[0]) / (a[1] - p) / 1000.0);
    }

    public static void itemCooldown(DrawContext ctx, ItemStack s, int x, int y) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (s.isEmpty() || mc.player == null || !COOLDOWNS.b("onitems")) return;
        float p = mc.player.getItemCooldownManager().getCooldownProgress(s, 0f);
        if (p <= 0f) { CD.remove(s.getItem()); return; }
        int sec = cdSec(s.getItem(), p);
        if (sec < 0) return;
        Text text;
        float g = (float) mc.getWindow().getScaleFactor();
        float tsc = 0.7f * (float) COOLDOWNS.s("size").val / 100f;
        text = Text.literal(sec + "s").setStyle(ui());
        ctx.getMatrices().pushMatrix();
        ctx.getMatrices().translate(x + 8, y + 8);
        ctx.getMatrices().scale(tsc, tsc);
        ctx.drawText(mc.textRenderer, text, -mc.textRenderer.getWidth(text) / 2, -4, WHITE, true);
        ctx.getMatrices().popMatrix();
    }

    static LivingEntity held;
    static long heldUntil;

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
        int w = 100;
        for (ItemStack s : stacks) w = Math.max(w, mc.textRenderer.getWidth(t(s.getName().getString())) + 56);
        int h = Math.round(smooth("cooldowns", stacks.size() * 18 + 18));
        begin(ctx, COOLDOWNS, 6, sh - 90, w, h);
        round(ctx, 0, 0, w, h, 7, bg(COOLDOWNS));
        header(ctx, mc, "Cooldowns");
        for (int i = 0; i < stacks.size(); i++) {
            int y = 16 + i * 18, sec = cdSec(stacks.get(i).getItem(), progs.get(i));
            String left = sec < 0 ? "..." : sec + "s";
            if (y + 14 > h) break;
            ctx.fill(2, y + 3, 3, y + 13, progs.get(i) > 0.3f ? 0xFFFF6B6B : 0xFF7CE38B);
            ctx.drawItem(stacks.get(i), 5, y);
            round(ctx, w - 9 - mc.textRenderer.getWidth(t(left)), y + 3, mc.textRenderer.getWidth(t(left)) + 6, 11, 3, 0xFF2A2833);
            ctx.drawText(mc.textRenderer, t(stacks.get(i).getName().getString()), 23, y + 4, WHITE, false);
            ctx.drawText(mc.textRenderer, t(left), w - 5 - mc.textRenderer.getWidth(t(left)), y + 4, GREY, false);
        }
        ctx.getMatrices().popMatrix();
    }

    static void pickups(DrawContext ctx, MinecraftClient mc, int sw, int sh, boolean demo) {
        List<Item> items = new ArrayList<>();
        List<String> texts = new ArrayList<>();
        for (Pick p : PICKS) {
            items.add(p.item);
            texts.add(Visuals.pickText(p));
            if (items.size() >= PICKUPS.i("rows")) break;
        }
        if (items.isEmpty() && demo) { items.add(Items.DIAMOND); texts.add("+3 " + Items.DIAMOND.getName().getString()); }
        if (items.isEmpty()) return;
        int tw = 0;
        for (String s : texts) tw = Math.max(tw, mc.textRenderer.getWidth(t(s)));
        int w = tw + 32, h = items.size() * 18 + 4;
        begin(ctx, PICKUPS, sw - w - 6, sh / 2 - h / 2, w, h);
        round(ctx, 0, 0, w, h, 7, bg(PICKUPS));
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
        round(ctx, 0, 0, 106, 22, 7, bg(HEAL));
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

    static void dust(MinecraftClient c, int colorIdx, float scale, double x, double y, double z, double vx, double vy, double vz) {
        dot(COLORS[colorIdx], scale * 5, 14, x, y, z, vx, vy, vz);
    }

    static void bubble(double x, double y, double z) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null) return;
        double sp = HITBUBBLE.i("size") / 40.0;
        for (int i = 0; i < 14; i++) {
            double a = Math.random() * Math.PI * 2, b = Math.acos(2 * Math.random() - 1);
            double dx = Math.sin(b) * Math.cos(a), dy = Math.cos(b), dz = Math.sin(b) * Math.sin(a);
            dust(mc, HITBUBBLE.i("color"), 0.8f, x + dx * 0.2, y + dy * 0.2, z + dz * 0.2, dx * sp, dy * sp, dz * sp);
        }
    }

    static void hitSound() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player != null) mc.player.playSound(HS[HITSOUND.i("sound")], HITSOUND.i("vol") / 100f, 1f);
    }

    static void tickCosmetics(MinecraftClient c) {
        if (c.player == null || c.world == null) return;
        var p = c.player;
        if (p.isDead() || p.getHealth() <= 0f) {
            if (!wasDead) { wasDead = true; hasDeath = true; deathX = p.getX(); deathY = p.getY(); deathZ = p.getZ(); }
        } else {
            wasDead = false;
        }
    }

    // Траектория броска: точки частицами вдоль расчётного пути
    static void predict(DrawContext ctx, MinecraftClient c, int sw, int sh) {
        var p = c.player;
        ItemStack held = p.getMainHandStack();
        Item it = held.getItem();
        double speed, grav;
        if (it == Items.ENDER_PEARL || it == Items.SNOWBALL || it == Items.EGG) { speed = 1.5; grav = 0.03; }
        else if (it == Items.SPLASH_POTION || it == Items.LINGERING_POTION) { speed = 0.5; grav = 0.05; }
        else if (it == Items.EXPERIENCE_BOTTLE) { speed = 0.7; grav = 0.07; }
        else if (it == Items.WIND_CHARGE) { speed = 1.5; grav = 0; }
        else if (it == Items.CROSSBOW && net.minecraft.item.CrossbowItem.isCharged(held)) { speed = 3.15; grav = 0.05; }
        else if (it == Items.TRIDENT && p.isUsingItem()) { speed = 2.5; grav = 0.05; }
        else if (it == Items.BOW && p.isUsingItem()) {
            speed = BowItem.getPullProgress(p.getItemUseTime()) * 3.0;
            grav = 0.05;
            if (speed < 0.3) return;
        } else return;
        float td = c.getRenderTickCounter().getTickProgress(false);
        Vec3d pos = p.getCameraPosVec(td), vel = p.getRotationVec(td).multiply(speed), end = null;
        List<Vec3d> path = new ArrayList<>();
        path.add(pos.add(vel.multiply(0.5)));
        boolean player = false;
        for (int i = 0; i < 80 && end == null; i++) {
            Vec3d next = pos.add(vel);
            var hit = c.world.raycast(new RaycastContext(pos, next, RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE, p));
            if (hit.getType() != HitResult.Type.MISS) next = end = hit.getPos();
            for (var e : c.world.getOtherEntities(p, new net.minecraft.util.math.Box(pos, next).expand(1))) {
                if (!(e instanceof LivingEntity)) continue;
                var at = e.getBoundingBox().expand(0.3).raycast(pos, next);
                if (at.isPresent()) { next = end = at.get(); player = true; }
            }
            if (i > 0) path.add(next);
            pos = next;
            vel = vel.multiply(0.99).subtract(0, grav, 0);
        }
        int col = player && PREDICT.b("warn") ? 0xFFFF5555 : 0xFF000000 | (COLORS[PREDICT.i("color")] & 0xFFFFFF);
        int style = PREDICT.i("style"), dot = Math.max(1, PREDICT.i("dot") / 30);
        for (int i = 1; i < path.size(); i++) {
            Vec3d u = path.get(i - 1), v = path.get(i);
            float[] from = project(u.x, u.y, u.z, sw, sh), to = project(v.x, v.y, v.z, sw, sh);
            if (from == null || to == null) continue;
            if (style == 0 || style == 1 && i % 2 == 0) Visuals.predictSegment(ctx, from, to, col, i, path.size());
            else if (style == 2) ctx.fill((int) to[0] - dot, (int) to[1] - dot, (int) to[0] + dot, (int) to[1] + dot, col);
        }
        if (end == null) return;
        int mark = PREDICT.i("mark");
        if (mark > 0) ring(ctx, end.x, end.y + 0.05, end.z, PREDICT.s("ring").val / 10, col, sw, sh);
        if (mark == 1) return;
        double bob = Math.sin(System.currentTimeMillis() % 100000 / 180.0) * 0.15;
        float[] q = project(end.x, end.y + 0.9 + bob, end.z, sw, sh);
        if (q == null) return;
        int x = (int) q[0], y = (int) q[1];
        ctx.fill(x - 2, y - 8, x + 2, y - 2, col);
        for (int k = 0; k < 6; k++) ctx.fill(x - 6 + k, y - 2 + k, x + 6 - k, y - 1 + k, col);
        Text far = t((int) new Vec3d(p.getX(), p.getY(), p.getZ()).distanceTo(end) + "m" + (PREDICT.b("eta") ? " " + Math.round(path.size() / 2.0) / 10.0 + "s" : ""));
        ctx.drawText(c.textRenderer, far, x - c.textRenderer.getWidth(far) / 2, y - 18, WHITE, true);
    }


    static void deathMark(DrawContext ctx, MinecraftClient mc, int sh, boolean demo) {
        if (!hasDeath && !demo) return;
        double x = hasDeath ? deathX : 100, y = hasDeath ? deathY : 64, z = hasDeath ? deathZ : -50;
        String a = tr("Death: ") + Math.round(x) + " " + Math.round(y) + " " + Math.round(z);
        String b = Math.round(Math.sqrt(mc.player.squaredDistanceTo(x, y, z))) + "m";
        int aw = mc.textRenderer.getWidth(t(a)), bwid = mc.textRenderer.getWidth(t(b));
        int w = aw + bwid + 18;
        begin(ctx, DEATH, 6, sh / 2 - 40, w, 16);
        round(ctx, 0, 0, w, 16, 7, bg(DEATH));
        ctx.drawText(mc.textRenderer, t(a), 6, 5, WHITE, false);
        ctx.drawText(mc.textRenderer, t(b), 12 + aw, 5, GREY, false);
        ctx.getMatrices().popMatrix();
    }

    static void lockMarks(DrawContext ctx, int sw, int sh) {
        for (int i = 0; i < 9; i++) {
            if (!LOCKED[i]) continue;
            int x = sw / 2 - 88 + i * 20, y = sh - 19;
            ctx.fill(x + 11, y, x + 16, y + 5, 0xFFFF5555);
        }
    }

    static void nearby(DrawContext ctx, MinecraftClient mc, int sw, boolean demo) {
        List<String> left = new ArrayList<>(), right = new ArrayList<>();
        if (mc.world != null) {
            List<PlayerEntity> ps = new ArrayList<>(mc.world.getPlayers());
            ps.sort((a, b) -> Double.compare(a.squaredDistanceTo(mc.player), b.squaredDistanceTo(mc.player)));
            double r = NEARBY.i("range");
            for (PlayerEntity p : ps) {
                if (p == mc.player) continue;
                double d = Math.sqrt(p.squaredDistanceTo(mc.player));
                if (d > r || left.size() >= 8) break;
                left.add(p.getName().getString());
                right.add(Math.round(d) + "m");
            }
        }
        if (left.isEmpty() && demo) { left.add("Steve"); right.add("12m"); }
        if (left.isEmpty()) return;
        int lw = 0, rw = 0;
        for (int i = 0; i < left.size(); i++) {
            lw = Math.max(lw, mc.textRenderer.getWidth(Text.literal(left.get(i))));
            rw = Math.max(rw, mc.textRenderer.getWidth(t(right.get(i))));
        }
        int w = Math.max(70, lw + rw + 20), h = left.size() * 11 + 6;
        begin(ctx, NEARBY, sw - w - 6, 6, w, h);
        round(ctx, 0, 0, w, h, 7, bg(NEARBY));
        for (int i = 0; i < left.size(); i++) {
            ctx.drawText(mc.textRenderer, Text.literal(left.get(i)), 5, 4 + i * 11, WHITE, false);
            int tw = mc.textRenderer.getWidth(t(right.get(i)));
            ctx.drawText(mc.textRenderer, t(right.get(i)), w - 5 - tw, 4 + i * 11, GREY, false);
        }
        ctx.getMatrices().popMatrix();
    }

    static void falldmg(DrawContext ctx, MinecraftClient mc, int sw, int sh, boolean demo) {
        double fd = mc.player.fallDistance;
        if (fd <= 3.0 && !demo) return;
        if (fd <= 3.0) fd = 23.5;
        String a = (Math.round(fd * 10) / 10.0) + "m", b = "-" + (int) Math.ceil(fd - 3.0) + "hp";
        int aw = mc.textRenderer.getWidth(t(a)), bwid = mc.textRenderer.getWidth(t(b));
        int w = aw + bwid + 18;
        begin(ctx, FALLDMG, sw / 2 - w / 2, sh / 2 + 46, w, 16);
        round(ctx, 0, 0, w, 16, 7, bg(FALLDMG));
        ctx.drawText(mc.textRenderer, t(a), 6, 4, WHITE, false);
        ctx.drawText(mc.textRenderer, t(b), 12 + aw, 4, 0xFFFF6B6B, false);
        ctx.getMatrices().popMatrix();
    }

    static void tnt(DrawContext ctx, MinecraftClient mc, int sw, int sh, boolean demo) {
        int f = tntFuse;
        if (f < 0 && !demo) return;
        if (f < 0) f = 34;
        String s = (Math.round(f / 2.0) / 10.0) + "s";
        int w = mc.textRenderer.getWidth(t(s)) + 30;
        begin(ctx, TNT, sw / 2 - w / 2, sh / 2 - 60, w, 20);
        round(ctx, 0, 0, w, 20, 7, bg(TNT));
        ctx.drawItem(new ItemStack(Items.TNT), 2, 2);
        ctx.drawText(mc.textRenderer, t(s), 22, 6, WHITE, false);
        ctx.getMatrices().popMatrix();
    }

    static void useprog(DrawContext ctx, MinecraftClient mc, int sw, int sh, boolean demo) {
        float p;
        if (mc.player.isUsingItem()) {
            int max = mc.player.getActiveItem().getMaxUseTime(mc.player);
            int used = mc.player.getItemUseTime();
            p = max > 3600 ? Math.min(1f, used / 20f) : max > 0 ? Math.min(1f, used / (float) max) : 0f;
        } else if (demo) {
            p = 0.6f;
        } else {
            return;
        }
        int w = 64;
        begin(ctx, USEPROG, sw / 2 - w / 2, sh / 2 + 70, w, 12);
        round(ctx, 0, 0, w, 12, 7, bg(USEPROG));
        round(ctx, 4, 4, w - 8, 4, 2, 0xFF33303F);
        round(ctx, 4, 4, Math.max(4, Math.round((w - 8) * p)), 4, 2, ACCENT);
        ctx.getMatrices().popMatrix();
    }

    // Подпись, крестик и ручка масштаба — только в редакторе HUD
    static void decorate(DrawContext ctx, Mod m) {
        textScale = 1f;
        var tr = MinecraftClient.getInstance().textRenderer;
        int[] b = m.box;
        outline(ctx, b[0] - 1, b[1] - 1, b[2] + 2, b[3] + 2, 0x66A675FF);
        int cw = tr.getWidth(t(m.name)) + 22, cy = Math.max(0, b[1] - 12);
        round(ctx, b[0], cy, cw, 11, 5, 0xE6120F1C);
        ctx.drawText(tr, t(m.name), b[0] + 5, cy + 2, WHITE, false);
        ctx.drawText(tr, t("×"), b[0] + cw - 10, cy + 2, GREY, false);
        m.xb[0] = b[0] + cw - 12; m.xb[1] = cy; m.xb[2] = 12; m.xb[3] = 11;
        round(ctx, b[0] + b[2] - 3, b[1] + b[3] - 3, 7, 7, 3, ACCENT);
        m.hb[0] = b[0] + b[2] - 4; m.hb[1] = b[1] + b[3] - 4; m.hb[2] = 9; m.hb[3] = 9;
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
                    int col = left > 50 ? 0xFF55FF55 : left > 20 ? 0xFF55F7FF : 0xFFFF5555;
                    ctx.drawText(mc.textRenderer, t(left + "%"), x, y + 9, col, false);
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
        if (m.b("dot")) {
            int d = m.i("dotsize");
            ctx.fill(cx - d / 2, cy - d / 2, cx - d / 2 + d, cy - d / 2 + d, col);
        }
        if (style > 2) { Visuals.crosshairExtra(ctx, cx, cy, style, size, gap, th, out, col); return; }
        if (style == 2) {
            int r = size + gap + 2;
            for (int pass = 0; pass < 2; pass++) {
                if (pass == 0 && !out) continue;
                for (int a = 0; a < 24; a++) {
                    int px = cx + (int) Math.round(r * Math.cos(a * Math.PI / 12));
                    int py = cy + (int) Math.round(r * Math.sin(a * Math.PI / 12));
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
                    {x0 - gap - size, y0, x0 - gap, y1}, {x1 + gap, y0, x1 + gap + size, y1},
                    {x0, y0 - gap - size, x1, y0 - gap}, {x0, y1 + gap, x1, y1 + gap + size}};
        } else {
            int r = Math.max(1, size / 4);
            rects = new int[][]{{cx - r, cy - r, cx + r, cy + r}};
        }
        if (out) for (int[] r : rects) ctx.fill(r[0] - 1, r[1] - 1, r[2] + 1, r[3] + 1, 0xFF000000);
        for (int[] r : rects) ctx.fill(r[0], r[1], r[2], r[3], col);
    }

    // ---------- конфиг ----------
    static double num(String key, double def) {
        try { return Double.parseDouble(saved.getProperty(key, String.valueOf(def))); }
        catch (NumberFormatException e) { return def; }   // one broken value must not reset every other module
    }

    static void load() {
        try {
            Path old = FabricLoader.getInstance().getConfigDir().resolve("nebulax.properties");
            if (!Files.exists(FILE) && Files.exists(old)) Files.copy(old, FILE);   // keep settings from the previous build
        } catch (IOException ignored) { }
        try (InputStream in = Files.newInputStream(FILE)) {
            saved.load(in);
        } catch (IOException ignored) {
        }
        for (Mod m : MODS) {
            m.on = Boolean.parseBoolean(saved.getProperty(m.id + ".on", String.valueOf(m.on)));
            m.ox = (int) num(m.id + ".x", 0);
            m.oy = (int) num(m.id + ".y", 0);
            m.scale = (float) Math.max(0.5, Math.min(2.5, num(m.id + ".s", 1)));
            for (Setting s : m.settings) {
                s.val = Math.max(s.min, Math.min(s.max, num(m.id + "." + s.key, s.val)));
            }
        }
        ruLang = "ru".equals(saved.getProperty("lang"));
        String lk = saved.getProperty("locks", "");
        for (int i = 0; i < 9 && i < lk.length(); i++) LOCKED[i] = lk.charAt(i) == '1';
        for (Mod m : MODS) {
            if (!m.movable) { m.ox = 0; m.oy = 0; m.scale = 1f; }
        }
    }

    // save() only marks the config dirty; the file is written once the burst of changes is over
    static volatile boolean dirty;
    static long dirtyAt;
    static void save() { dirty = true; dirtyAt = System.currentTimeMillis(); }
    static void flushSave(boolean force) {
        if (!dirty || (!force && System.currentTimeMillis() - dirtyAt < 400)) return;
        dirty = false;
        saveNow();
    }

    static synchronized void saveNow() {
        for (Mod m : MODS) {
            saved.setProperty(m.id + ".on", String.valueOf(m.on));
            saved.setProperty(m.id + ".x", String.valueOf(m.ox));
            saved.setProperty(m.id + ".y", String.valueOf(m.oy));
            saved.setProperty(m.id + ".s", String.valueOf(m.scale));
            for (Setting s : m.settings) saved.setProperty(m.id + "." + s.key, String.valueOf(s.val));
        }
        StringBuilder lb = new StringBuilder();
        for (boolean l : LOCKED) lb.append(l ? '1' : '0');
        saved.setProperty("lang", ruLang ? "ru" : "en");
        saved.setProperty("locks", lb.toString());
        Path tmp = FILE.resolveSibling(FILE.getFileName() + ".tmp");
        try (OutputStream out = Files.newOutputStream(tmp)) {
            saved.store(out, "Delvia");
        } catch (IOException ignored) {
            return;
        }
        try {
            Files.move(tmp, FILE, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            try { Files.move(tmp, FILE, java.nio.file.StandardCopyOption.REPLACE_EXISTING); } catch (IOException ignored) { }
        }
    }

    // ---------- меню ----------
    static int rowH(Setting s) { return s.type == 1 ? 26 : s.type == 2 ? 30 : 18; }

    static int[] rowYs(Mod m) {
        int[] ys = new int[m.settings.length];
        int y = 28;
        for (int i = 0; i < ys.length; i++) { ys[i] = y; y += rowH(m.settings[i]); }
        return ys;
    }

    static int panelH(Mod m) {
        int h = 34;
        for (Setting s : m.settings) h += rowH(s);
        return h + (m == CROSSHAIR ? 46 : 0);
    }

    static class Editor extends Screen {
        private static final int SP = 130, DW = 316, DH = 198, ROW = 27, CH = 22;
        private static int tab = 1, page = 0, setScroll;
        private static float scrollPos, scrollTarget;
        private int rsX;
        private Mod settingsMod, dragMod, resizeMod;
        private float setAnim, slideY;
        private double wheelAcc, setWheel;
        private int sc() { return Math.round(setAnim); }
        private int viewH(Mod m) { return Math.min(panelH(m), vh() - 4); }
        private Setting sliding;
        private double restX, restY;
        private String query = "";
        private TextFieldWidget search;

        Editor() {
            super(Text.literal("Delvia"));
        }

        @Override
        protected void init() {
            loadAvatar();
            search = new TextFieldWidget(textRenderer, 0, 0, 52, 12, Text.literal("Search"));
            search.setDrawsBackground(false);
            search.setMaxLength(24);
            search.setText(query);
            search.setChangedListener(s -> { query = s.trim().toLowerCase(); scrollPos = scrollTarget = 0; });
            addDrawableChild(search);
        }

        // the window is drawn at a fixed share of the screen (about 46% of its height, like Pulse)
        private float k() {
            // compact: the window takes about a third of the screen height and never exceeds the screen
            float k = Math.max(0.5f, Math.min(1.8f, 0.5f * height / DH));
            return Math.min(k, Math.min((height - 6f) / DH, (width - 6f) / DW));
        }
        private boolean closing, shiftArmed, shiftDown, closeQueued;
        @Override
        public void close() { closing = true; }
        private Setting picking;
        private int pickY;
        private float open;
        private static final Map<String, String> HELP = Map.ofEntries(
                Map.entry("predict", "Траектория стрел и бросков"), Map.entry("saturation", "Сытость прямо на полоске голода"), Map.entry("killfx", "Эффект при убийстве"), Map.entry("totemfx", "Эффект при срабатывании тотема"), Map.entry("jump", "Круги при прыжке"), Map.entry("worldpart", "Частицы вокруг тебя"), Map.entry("trails", "След за игроком"), Map.entry("hitbubble", "Пузырь при ударе"), Map.entry("bodyglow", "Свечение вокруг тела"), Map.entry("weather", "Дождь, гроза, снег, ветер и дымка"), Map.entry("atmos", "Цвет неба: сумерки, закат, ночь и звёзды"), Map.entry("arrowtag", "Метки над стрелами"), Map.entry("inventory", "Инвентарь на экране"), Map.entry("pickups", "Что ты подобрал"), Map.entry("itemov", "Подсветка предметов"), Map.entry("itemhl", "Свечение новых предметов"), Map.entry("death", "Место смерти"), Map.entry("nearby", "Игроки поблизости"), Map.entry("hitrange", "Дистанция удара"), Map.entry("mace", "Помощник с булавой"), Map.entry("streamer", "Режим для стрима"), Map.entry("lockslot", "Блокирует слот на G"), Map.entry("autocmd", "Команды по расписанию"), Map.entry("sounds", "Свои звуки"), 
                Map.entry("colorfx", "Оттенок и цветокоррекция экрана"), Map.entry("crosshair", "Свой прицел: форма, размер, цвет"), Map.entry("targetesp", "Подсвечивает цель, по которой бьёшь"),
                Map.entry("chinahat", "Шляпа над головой"), Map.entry("hitfx", "Частицы при ударе"),
                Map.entry("hitsound", "Звук при попадании"), Map.entry("watermark", "Плашка Delvia на экране"),
                Map.entry("armor", "Прочность надетой брони"), Map.entry("potions", "Активные эффекты и их время"),
                Map.entry("keys", "Показывает нажатые клавиши"), Map.entry("target", "Информация о цели"),
                Map.entry("cooldowns", "Перезарядка предметов"), Map.entry("fullbright", "Светло даже в темноте"),
                Map.entry("freelook", "Осмотр вокруг на левый Alt"), Map.entry("fthelper", "Зоны и таймеры трапок и пластов"),
                Map.entry("optimize", "Настройки для большего FPS"), Map.entry("titlemenu", "Главное меню Delvia"), Map.entry("fakeplayer", "Клиентская цель для проверки эффектов"));
        private int vw() { return (int) (width / k()); }
        private int vh() { return (int) (height / k()); }
        private int W() { return DW; }
        private int H() { return DH; }
        private int colW() { return (DW - 18) / 2; }
        private int left() { return vw() / 2 - DW / 2; }
        private int top() { return vh() / 2 - DH / 2; }
        private int cardX(int n) { return left() + 6 + n % 2 * (colW() + 6); }
        private int cardY(int n) { return top() + 34 + n / 2 * ROW; }
        private int cardYAt(int n) { return top() + 34 + n / 2 * ROW - Math.round(scrollPos); }
        private int tabX(int idx) {
            int x = left() + 32;
            for (int i = 0; i < idx; i++) x += textRenderer.getWidth(t(TABS[i])) + 10;
            return x;
        }
        private int cap() { return Math.max(1, (DH - 34 - 28) / ROW) * 2; }
        private int spX() {
            int x = left();
            return x - SP - 4 >= 2 ? x - SP - 4 : Math.min(vw() - SP - 2, x + DW + 4);
        }
        private int spY(Mod m) { return Math.max(2, Math.min(top(), vh() - viewH(m) - 2)); }
        private int barX() { return left() + DW / 2 - (5 * 22 + 6) / 2; }
        private int barY() { return top() + DH - 26; }
        private List<Mod> list() {
            List<Mod> l = new ArrayList<>();
            if (query.isEmpty() && page != 0) return l;
            for (Mod m : MODS) {
                if (query.isEmpty() ? m.tab == tab : tr(m.name).toLowerCase().contains(query)) l.add(m);
            }
            return l;
        }
        private static boolean in(double mx, double my, int x, int y, int w, int h) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }

        // thin line icons, one style: modules, cosmetics, profile, configs, settings
        private void icon(DrawContext ctx, int i, int cx, int cy, int c) {
            switch (i) {
                case 0 -> {
                    int[] kx = {-2, 2, -3};
                    for (int r = 0; r < 3; r++) {
                        ctx.fill(cx - 5, cy - 4 + r * 4, cx + 6, cy - 3 + r * 4, c);
                        round(ctx, cx + kx[r] - 1, cy - 5 + r * 4, 3, 3, 1, c);
                    }
                }
                case 1 -> {
                    ctx.fill(cx, cy - 5, cx + 1, cy + 6, c);
                    ctx.fill(cx - 5, cy, cx + 6, cy + 1, c);
                    ctx.fill(cx - 1, cy - 1, cx + 2, cy + 2, c);
                    ctx.fill(cx - 3, cy - 3, cx - 2, cy - 2, c);
                    ctx.fill(cx + 3, cy - 3, cx + 4, cy - 2, c);
                    ctx.fill(cx - 3, cy + 3, cx - 2, cy + 4, c);
                    ctx.fill(cx + 3, cy + 3, cx + 4, cy + 4, c);
                }
                case 2 -> {
                    round(ctx, cx - 2, cy - 5, 5, 5, 2, c);
                    round(ctx, cx - 4, cy + 1, 9, 5, 2, c);
                }
                case 3 -> {
                    round(ctx, cx - 5, cy - 5, 4, 3, 1, c);
                    round(ctx, cx - 5, cy - 3, 11, 8, 1, c);
                    ctx.fill(cx - 4, cy - 1, cx + 5, cy, INK);
                }
                default -> {
                    round(ctx, cx - 4, cy - 4, 8, 8, 4, c);
                    round(ctx, cx - 2, cy - 2, 4, 4, 2, INK);
                    ctx.fill(cx - 1, cy - 6, cx + 1, cy - 4, c);
                    ctx.fill(cx - 1, cy + 4, cx + 1, cy + 6, c);
                    ctx.fill(cx - 6, cy - 1, cx - 4, cy + 1, c);
                    ctx.fill(cx + 4, cy - 1, cx + 6, cy + 1, c);
                }
            }
        }

        @Override
        public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        }

        @Override
        public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
            draw(ctx);
            open += ((closing ? 0f : 1f) - open) * step(closing ? 0.45f : 0.5f);
            // Right Shift closes the menu as well as opens it (armed only after the opening key was released)
            long win = client.getWindow().getHandle();
            shiftDown = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_RIGHT_SHIFT) == GLFW.GLFW_PRESS;
            if (!shiftDown) shiftArmed = true;
            else if (shiftArmed && !closing && !(search != null && search.isFocused())) closing = true;
            if (closing && open < 0.03f && !closeQueued) { closeQueued = true; client.execute(() -> client.setScreen(null)); }
            ctx.fill(0, 0, width, height, ((int) (0x70 * Math.max(0f, Math.min(1f, open))) << 24) | 0x100A18);
            fallingStars(ctx, 0, 0, width, height, 0.5 * open, Math.max(20, Math.min(60, width * height / 12000)));
            float k = k();
            textScale = k;
            var mt = ctx.getMatrices();
            mt.pushMatrix();
            mt.scale(k, k);
            mt.translate(0, (1 - open) * 14);
            int x = left(), y = top(), W = DW, cw = colW();
            round(ctx, x - 1, y - 1, W + 2, DH + 2, 11, 0x30A0FFF1);
            round(ctx, x, y, W, DH, 10, PANEL);
            ctx.fillGradient(x + 8, y + 1, x + W - 8, y + DH / 3, 0x18FFFFFF, 0x00FFFFFF);
            fallingStars(ctx, x + 4, y + 30, W - 8, DH - 34, 0.22, 20);
            ctx.fill(x + 14, y, x + W - 14, y + 1, 0xB03AFFE1);
            ctx.fillGradient(x + 14, y + 1, x + W - 14, y + 6, 0x283AFFE1, 0x003AFFE1);
            logo(ctx, x + 14, y + 9);
            for (int i = 0; i < TABS.length; i++) {
                int tx = tabX(i);
                boolean sel = i == tab && query.isEmpty() && page == 0;
                ctx.drawText(textRenderer, t(TABS[i]), tx, y + 10, sel ? WHITE : GREY, false);
            }
            if (query.isEmpty() && page == 0)
                round(ctx, Math.round(smooth("tabline", tabX(tab))), y + 20,
                        Math.round(smooth("tabw", textRenderer.getWidth(t(TABS[tab])))), 2, 1, ACCENT);
            int sx = x + W - 100;
            avatar(ctx, client, sx - 24, y + 5, 18);
            round(ctx, sx, y + 6, 70, 16, 7, 0x24FFFFFF);
            round(ctx, sx + 1, y + 7, 68, 14, 6, CARD_OFF);
            round(ctx, sx + 6, y + 10, 7, 7, 3, GREY);
            round(ctx, sx + 7, y + 11, 5, 5, 2, 0xFF1B1626);
            ctx.fill(sx + 12, y + 16, sx + 14, y + 18, GREY);
            String typed = search.getText();
            if (typed.isEmpty() && !search.isFocused()) {
                ctx.drawText(textRenderer, t("Search..."), sx + 18, y + 10, GREY, false);
            } else {
                String shown = typed;
                while (shown.length() > 1 && textRenderer.getWidth(t(shown)) > 40) shown = shown.substring(1);
                ctx.drawText(textRenderer, t(shown), sx + 18, y + 10, WHITE, false);
                if (search.isFocused() && (System.currentTimeMillis() / 500) % 2 == 0) {
                    int cx = sx + 19 + textRenderer.getWidth(t(shown));
                    ctx.fill(cx, y + 9, cx + 1, y + 19, WHITE);
                }
            }
            round(ctx, x + W - 24, y + 5, 18, 18, 7, 0x24FFFFFF);
            round(ctx, x + W - 23, y + 6, 16, 16, 6, CARD_OFF);
            ctx.drawText(textRenderer, t("×"), x + W - 15 - textRenderer.getWidth(t("×")) / 2, y + 10, WHITE, false);
            List<Mod> list = list();
            String key = tab + ":" + page + ":" + query;
            if (!key.equals(listKey)) { listKey = key; listT = System.currentTimeMillis(); }
            if (list.isEmpty()) {
                ctx.drawText(textRenderer, t(query.isEmpty() ? "Coming soon" : "Nothing found"), x + 12, y + 42, GREY, false);
            }
            scrollPos += (scrollTarget - scrollPos) * step(0.3f);
            if (Math.abs(scrollTarget - scrollPos) < 0.3f) scrollPos = scrollTarget;
            int viewTop = top() + 34, viewH = cap() / 2 * ROW - 5;
            ctx.enableScissor(x + 2, viewTop, x + W - 8, viewTop + viewH);
            for (int n = 0; n < list.size(); n++) {
                Mod m = list.get(n);
                int rx = cardX(n), ry = cardYAt(n);
                if (ry + CH < viewTop - 2 || ry > viewTop + viewH + 2) continue;
                m.anim += ((m.on ? 1 : 0) - m.anim) * step(0.3f);
                float hv = HOVER.getOrDefault(m, 0f);
                hv += ((in(mouseX / k, mouseY / k, rx, ry, cw, CH) && mouseY / k >= viewTop && mouseY / k < viewTop + viewH ? 1f : 0f) - hv) * step(0.35f);
                HOVER.put(m, hv);
                mt.pushMatrix();
                mt.translate(0, (1f - ease(listT + Math.min(n, 12) * 30L)) * 16f);
                if (hv > 0.02f) round(ctx, rx - 1, ry - 1, cw + 2, CH + 2, 8, ((int) (hv * 0x55) << 24) | 0xA0FFF1);
                round(ctx, rx, ry, cw, CH, 7, net.minecraft.util.math.ColorHelper.lerp(hv * 0.6f,
                        net.minecraft.util.math.ColorHelper.lerp(m.anim, CARD_OFF, CARD_ON), 0xFF342C4C));
                ctx.drawText(textRenderer, t(m.name), rx + 8, ry + 8, m.on ? WHITE : GREY, false);
                if (m.settings.length > 0) {
                    round(ctx, rx + cw - 50, ry + 5, 16, 12, 4, settingsMod == m ? 0x553AFFE1 : 0x26FFFFFF);
                    for (int dd = 0; dd < 3; dd++) ctx.fill(rx + cw - 46 + dd * 4, ry + 10, rx + cw - 44 + dd * 4, ry + 12, settingsMod == m ? ACCENT : WHITE);
                }
                round(ctx, rx + cw - 28, ry + 6, 18, 10, 5, net.minecraft.util.math.ColorHelper.lerp(m.anim, SW_OFF, SW_ON));
                round(ctx, rx + cw - 27 + Math.round(8 * m.anim), ry + 7, 8, 8, 4, WHITE);
                mt.popMatrix();
            }
            ctx.disableScissor();
            int rowsAll = (list.size() + 1) / 2, rowsVis = cap() / 2;
            if (rowsAll > rowsVis) {
                int bx2 = x + W - 5, bh = viewH;
                float maxPx = (rowsAll - rowsVis) * ROW;
                float thumbH = Math.max(14f, bh * (float) rowsVis / rowsAll);
                float pos = maxPx <= 0 ? 0f : scrollPos / maxPx;
                round(ctx, bx2, viewTop, 3, bh, 1, 0x30FFFFFF);
                round(ctx, bx2, viewTop + Math.round((bh - thumbH) * Math.max(0f, Math.min(1f, pos))), 3, Math.round(thumbH), 1, ACCENT);
            }
            int by = barY(), iw = (W - 12) / 5;
            String[] pn = {"Modules", "Cosmetics", "Profile", "Configs", "Settings"};
            ctx.fill(x + 8, by - 4, x + W - 8, by - 3, 0x26FFFFFF);
            int hx = Math.round(smooth("pageline", x + 6 + page * iw));
            round(ctx, hx + 1, by, iw - 2, 22, 7, ACCENT);
            round(ctx, hx + 2, by + 1, iw - 4, 20, 6, 0xFF1C3831);
            for (int i = 0; i < 5; i++) {
                int tw = textRenderer.getWidth(t(pn[i])), ix = x + 6 + i * iw + (iw - (14 + tw)) / 2;
                icon(ctx, i, ix + 5, by + 11, i == page ? ACCENT : GREY);
                ctx.drawText(textRenderer, t(pn[i]), ix + 14, by + 7, i == page ? WHITE : GREY, false);
            }
            if (page != 0 && query.isEmpty()) {
                Text ph = t(pn[page] + " - coming soon");
                ctx.drawText(textRenderer, ph, x + (W - textRenderer.getWidth(ph)) / 2, y + 90, GREY, false);
            }
            if (settingsMod != lastSet) { lastSet = settingsMod; setT = System.currentTimeMillis(); setScroll = 0; setAnim = 0; }
            setAnim += (setScroll - setAnim) * step(0.35f);
            if (settingsMod != null) {
                float sa = ease(setT), ox = spX(), oy = spY(settingsMod), sk = 0.85f + 0.15f * sa;
                mt.pushMatrix();
                mt.translate(ox + (1f - sa) * 20f, oy);
                mt.scale(sk, sk);
                mt.translate(-ox, -oy);
                renderSettings(ctx, spX(), spY(settingsMod));
                mt.popMatrix();
            }
            if (picking != lastPick) { lastPick = picking; pickT = System.currentTimeMillis(); }
            double mx = mouseX / k, my = mouseY / k;
            if (picking != null && settingsMod != null) {
                int px = spX(), py = popY();
                int ph = Math.max(14, Math.round((picking.modes.length * 14 + 6) * ease(pickT)));
                round(ctx, px, py, SP, ph, 7, 0xFF1D1929);
                for (int i = 0; i < picking.modes.length; i++) {
                    int iy = py + 3 + i * 14;
                    if (iy + 11 > py + ph) break;
                    if (in(mx, my, px, iy, SP, 14)) round(ctx, px + 3, iy, SP - 6, 14, 4, CARD_ON);
                    boolean color = picking.modes == COLORN;
                    if (color) round(ctx, px + 8, iy + 3, 8, 8, 4, COLORS[i]);
                    ctx.drawText(textRenderer, t(picking.modes[i]), px + (color ? 22 : 8), iy + 3, i == picking.i() ? ACCENT : WHITE, false);
                }
            } else {
                List<Mod> l = list();
                for (int n = 0; n < l.size(); n++) {
                    String h = HELP.get(l.get(n).id);
                    if (h == null || my < top() + 34 || my > top() + 34 + cap() / 2 * ROW - 5 || !in(mx, my, cardX(n), cardYAt(n), colW(), CH)) continue;
                    Text tip = Text.literal(h).setStyle(ui());
                    int w = textRenderer.getWidth(tip) + 12, tx = (int) Math.min(mx + 8, vw() - w - 2), ty = (int) my + 10;
                    round(ctx, tx, ty, w, 15, 5, 0xF52A2340);
                    ctx.drawText(textRenderer, tip, tx + 6, ty + 4, WHITE, false);
                }
            }
            mt.popMatrix();
        }

        private void renderSettings(DrawContext ctx, int sx, int sy) {
            Mod m = settingsMod;
            round(ctx, sx, sy, SP, viewH(m), 10, PANEL);
            // заголовок как у Pulse: значок-шестерёнка и «Название Settings»
            round(ctx, sx + 8, sy + 8, 9, 9, 4, GREY);
            round(ctx, sx + 10, sy + 10, 5, 5, 2, INK);
            String title = tr(m.name) + (ruLang ? " — настройки" : " Settings");
            if (textRenderer.getWidth(t(title)) > SP - 34) title = tr(m.name);
            ctx.drawText(textRenderer, t(title), sx + 22, sy + 9, WHITE, false);
            ctx.fill(sx + 8, sy + 23, sx + SP - 8, sy + 24, 0xFF1E1A2B);
            int[] ys = rowYs(m);
            for (int i = 0; i < m.settings.length; i++) {
                Setting s = m.settings[i];
                int ry = sy + ys[i] - sc();
                if (ry < sy + 26 || ry + rowH(s) > sy + viewH(m)) continue;
                if (s.type == 0) {
                    ctx.drawText(textRenderer, t(s.label), sx + 8, ry + 2, s.b() ? WHITE : GREY, false);
                    checkbox(ctx, sx + 112, ry, s.b());
                } else if (s.type == 1) {
                    ctx.drawText(textRenderer, t(s.label), sx + 8, ry, 0xFFC9C5D6, false);
                    Text v = t(String.valueOf(s.i()));
                    ctx.drawText(textRenderer, v, sx + 122 - textRenderer.getWidth(v), ry, ACCENT, false);
                    int tx = sx + 8, tw = 114;
                    int kx = tx + (int) ((s.val - s.min) / (s.max - s.min) * tw);
                    round(ctx, tx, ry + 14, tw, 3, 1, SW_OFF);
                    if (kx > tx) round(ctx, tx, ry + 14, kx - tx, 3, 1, SW_ON);
                    int th = Math.max(tx + 4, Math.min(tx + tw - 4, kx));
                    round(ctx, th - 4, ry + 11, 9, 9, 4, ACCENT);
                    round(ctx, th - 2, ry + 13, 5, 5, 2, INK);
                } else {
                    ctx.drawText(textRenderer, t(s.label), sx + 8, ry, 0xFFC9C5D6, false);
                    round(ctx, sx + 8, ry + 11, 114, 15, 5, CARD_OFF);
                    ctx.drawText(textRenderer, t(s.modes[s.i()]), sx + 14, ry + 15, WHITE, false);
                    int cx = sx + 111, cy = ry + 17;
                    for (int d = 0; d < 4; d++) {
                        ctx.fill(cx + d, cy + d, cx + d + 1, cy + d + 1, GREY);
                        ctx.fill(cx + 6 - d, cy + d, cx + 7 - d, cy + d + 1, GREY);
                    }
                }
            }
            if (m == CROSSHAIR) {
                int py = sy + panelH(m) - 46 - sc();
                if (py >= sy + 26 && py + 40 <= sy + viewH(m)) {
                    round(ctx, sx + 8, py, 114, 40, 4, CARD_OFF);
                    crosshair(ctx, sx + 65, py + 20);
                }
            }
        }

        private int popY() { return Math.max(2, Math.min(pickY, vh() - picking.modes.length * 14 - 8)); }

        private void slide(double mx) {
            double v = sliding.min + (mx - (spX() + 8)) / 114.0 * (sliding.max - sliding.min);
            sliding.val = Math.round(Math.max(sliding.min, Math.min(sliding.max, v)));
        }

        @Override
        public boolean mouseClicked(Click click, boolean doubled) {
            double rmx = click.x(), rmy = click.y();
            if (click.button() > 1) return false;
            float k = k();
            double mx = rmx / k, my = rmy / k;
            if (picking != null) {
                int i = (int) Math.floor((my - popY() - 3) / 14);
                if (mx >= spX() && mx < spX() + SP && i >= 0 && i < picking.modes.length) { picking.val = i; save(); }
                picking = null;
                return true;
            }
            int x = left(), y = top();
            boolean inSearch = in(mx, my, x + W() - 100, y + 6, 70, 16);
            if (inSearch) {
                setFocused(search);
                search.setFocused(true);
                return true;
            }
            if (search != null) search.setFocused(false);
            if (settingsMod != null && in(mx, my, spX(), spY(settingsMod), SP, viewH(settingsMod))) {
                int[] ys = rowYs(settingsMod);
                int spy = spY(settingsMod);
                if (settingsMod == CROSSHAIR && in(mx, my, spX(), spy + panelH(settingsMod) - 46 - sc(), SP, 40)) {
                    client.setScreen(new Visuals.CrosshairEditor(this));
                    return true;
                }
                for (int i = 0; i < ys.length; i++) {
                    Setting s = settingsMod.settings[i];
                    int ry = spy + ys[i] - sc();
                    if (ry < spy + 26 || ry + rowH(s) > spy + viewH(settingsMod)) continue;
                    if (!in(mx, my, spX(), ry - 2, SP, rowH(s))) continue;
                    if (s.type == 0) s.val = s.b() ? 0 : 1;
                    else if (s.type == 1) { sliding = s; slide(mx); }
                    else { picking = s; pickY = ry + 27; }
                    save();
                    break;
                }
                return true;
            }
            if (in(mx, my, x, y, W(), H())) {
                for (int i = 0; i < TABS.length; i++) {
                    if (in(mx, my, tabX(i) - 3, y + 2, textRenderer.getWidth(t(TABS[i])) + 6, 22)) {
                        tab = i;
                        page = 0;
                        scrollPos = scrollTarget = 0;
                        settingsMod = null;
                        query = "";
                        search.setText("");
                    }
                }
                for (int i = 0; i < 5; i++) {
                    if (in(mx, my, left() + 6 + i * ((DW - 12) / 5), barY(), (DW - 12) / 5, 22)) {
                        page = i;
                        scrollPos = scrollTarget = 0;
                        settingsMod = null;
                        query = "";
                        search.setText("");
                    }
                }
                List<Mod> list = list();
                int cw = colW();
                for (int n = 0; n < list.size(); n++) {
                    Mod m = list.get(n);
                    int rx = cardX(n), ry = cardYAt(n);
                    if (my < top() + 34 || my > top() + 34 + cap() / 2 * ROW - 5 || !in(mx, my, rx, ry, cw, CH)) continue;
                    if (m.settings.length > 0 && (click.button() == 1 || mx >= rx + cw - 52 && mx < rx + cw - 30)) {
                        settingsMod = settingsMod == m ? null : m;
                    } else if (click.button() == 0) {
                        m.on = !m.on;
                        save();
                    }
                }
                return true;
            }
            for (Mod m : MODS) {
                if (!m.hud || !m.movable || !m.on || m.box[2] <= 0) continue;
                if (hit(m.xb, rmx, rmy)) {
                    m.on = false;
                    save();
                    return true;
                }
                if (hit(m.hb, rmx, rmy)) {
                    resizeMod = m;
                    rsX = m.box[0];
                    return true;
                }
            }
            Mod g = at(rmx, rmy);
            if (g != null) {
                dragMod = g;
                restX = 0;
                restY = 0;
                return true;
            }
            return false;
        }

        @Override
        public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
            if (settingsMod != null && in(mx / k(), my / k(), spX(), spY(settingsMod), SP, viewH(settingsMod))) {
                int most = panelH(settingsMod) - viewH(settingsMod);
                setWheel += vertical;
                int steps = (int) setWheel;
                if (steps == 0) return true;
                setWheel -= steps;
                setScroll = Math.max(0, Math.min(most, setScroll - steps * 12));
                picking = null;
                return true;
            }
            if (resizeHud(mx, my, vertical)) return true;
            int rowsAll2 = (list().size() + 1) / 2, rowsVis2 = cap() / 2;
            float maxPx2 = Math.max(0, (rowsAll2 - rowsVis2) * ROW);
            scrollTarget = Math.max(0f, Math.min(maxPx2, scrollTarget - (float) vertical * 34f));
            return true;
        }

        @Override
        public boolean mouseDragged(Click click, double dx, double dy) {
            if (sliding != null) {
                slide(click.x() / k());
                return true;
            }
            if (resizeMod != null) {
                float sc = (float) ((click.x() - rsX) / Math.max(1, resizeMod.bw) / hudScale());
                resizeMod.scale = Math.max(0.5f, Math.min(2f, sc));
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
            if (sliding != null || resizeMod != null) save();
            dragMod = null;
            sliding = null;
            resizeMod = null;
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

    static class DelviaTitle extends Screen {
        DelviaTitle() { super(Text.literal("Delvia")); }
        private static final String[] THEMES = THEME_NAMES;
        private final float[] hov = new float[8];

        private float s() { return Math.max(0.5f, Math.min(1.6f, Math.min(height / 360f, width / 400f))); }
        private int oy() { return Math.max(0, (int) ((height / s() - 360) / 2)); }
        // 0 multiplayer, 1 singleplayer, 2 theme, 3 options, 4 exit, 5 accounts
        private int[] rect(int i) {
            int w = (int) (width / s()), c = w / 2, y = 160 + oy();
            if (i < 3) return new int[]{c - 65, y + i * 18, 130, 14};
            if (i < 5) return new int[]{i == 3 ? c - 65 : c + 2, y + 54, 63, 14};
            if (i == 5) return new int[]{w - 62, 8, 54, 13};
            return new int[]{w - 62 - 86 * (i - 5), 8, 80, 13}; // 6: main menu style, 7: Esc style
        }

        @Override
        public boolean shouldCloseOnEsc() { return false; }

        @Override
        public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) { }

        private void center(DrawContext ctx, String str, float cx, float y, float scale, int color) {
            textScale = s() * scale;
            Text text = t(str);
            var m = ctx.getMatrices();
            m.pushMatrix();
            m.translate(cx - textRenderer.getWidth(text) * scale / 2f, y);
            m.scale(scale, scale);
            ctx.drawText(textRenderer, text, 0, 0, color, false);
            m.popMatrix();
        }

        @Override
        public void render(DrawContext ctx, int mx, int my, float delta) {
            textScale = 1f;
            backdrop(ctx, width, height);
            var m = ctx.getMatrices();
            m.pushMatrix();
            m.scale(s(), s());
            int w = (int) (width / s()), c = w / 2, bot = (int) (height / s()) - 13;
            center(ctx, "Welcome to Delvia!", c, 132 + oy(), 1.3f, WHITE);
            center(ctx, "Good to see you. Have a nice game!", c, 146 + oy(), 0.8f, 0xFFB9BCC8);
            String[] label = {"Multiplayer", "Singleplayer", "Theme: " + THEMES[Math.max(0, Math.min(THEMES.length - 1, BACKDROP.i("style")))], "Options", "Exit", "Accounts", "Menu: Delvia", "Esc: " + (ESCMENU.on ? "Delvia" : "Minecraft")};
            for (int i = 0; i < 8; i++) {
                int[] r = rect(i);
                hov[i] += ((inside(mx / s(), my / s(), r[0], r[1], r[2], r[3]) ? 1 : 0) - hov[i]) * step(0.5f);
                soft(ctx, r[0], r[1], r[2], r[3], 4, net.minecraft.util.math.ColorHelper.lerp(hov[i], 0xA812141C, 0xD82C303C));
                center(ctx, label[i], r[0] + r[2] / 2f, r[1] + 3, 0.9f, 0xFFE6E6EE);
            }
            textScale = s();
            ctx.drawText(textRenderer, t(client.getSession().getUsername()), 8, 10, 0xFFC9CAD4, false);
            center(ctx, "delvia.fun", c, 10, 0.9f, 0xFFC9CAD4);
            String time = java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
            center(ctx, time, w - 20, bot, 0.9f, 0xFF9EA0AC);
            m.popMatrix();
            pollUpdate();
            updateBanner(ctx, width, 36);
        }

        @Override
        public boolean mouseClicked(Click click, boolean doubled) {
            if (click.button() == 0 && updateClick(click.x(), click.y())) return true;
            boolean back = click.button() == 1;
            if (click.button() != 0 && !back) return false;
            for (int i = 0; i < 8; i++) {
                int[] r = rect(i);
                if (!inside(click.x() / s(), click.y() / s(), r[0], r[1], r[2], r[3])) continue;
                if (back && i != 2) return false;
                switch (i) {
                    case 0 -> client.setScreen(new MultiplayerScreen(this));
                    case 1 -> client.setScreen(new SelectWorldScreen(this));
                    case 2 -> {
                        BACKDROP.s("style").val = BACKDROP.on ? (BACKDROP.i("style") + (back ? THEMES.length - 1 : 1)) % THEMES.length : 3;
                        BACKDROP.on = true;
                        save();
                    }
                    case 3 -> client.setScreen(new OptionsScreen(this, client.options));
                    case 4 -> client.scheduleStop();
                    case 6 -> { TITLEMENU.on = false; save(); client.setScreen(new TitleScreen()); }
                    case 7 -> { ESCMENU.on = !ESCMENU.on; save(); }
                    default -> client.setScreen(new Accounts(this));
                }
                return true;
            }
            return false;
        }
    }
}
