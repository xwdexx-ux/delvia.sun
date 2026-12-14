package delvia;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.text.Style;
import net.minecraft.text.Text;

import java.util.Locale;

/**
 * Chat control of both hands (and the items in them).
 *
 *   /hand                            – help
 *   /hand main|off|both              – show current values
 *   /hand main x 20                  – set a value      (x, y, z, scale, rx, ry, rz)
 *   /hand off scale add -10          – change by a step
 *   /hand both reset                 – back to default
 *
 * The same tree is also available as /delvia hand ... . Client commands are handled locally,
 * nothing is sent to the server. Values are eased every frame, so changes never jump.
 */
final class Commands {
    private static final String[] PROPS = {"x", "y", "z", "scale", "rx", "ry", "rz"};
    private static final String[] KEYS = {"x", "y", "z", "s", "rx", "ry", "rz"};
    private static final String[] SIDES = {"main", "off", "both"};
    private static final double[] DEFAULTS = {0, 0, 0, 100, 0, 0, 0};

    private Commands() { }

    static void init() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(handTree("hand"));
            dispatcher.register(ClientCommandManager.literal("fakeplayer")
                    .executes(c -> fake(c.getSource(), null))
                    .then(ClientCommandManager.literal("remove").executes(c -> fake(c.getSource(), "")))
                    .then(ClientCommandManager.argument("name", StringArgumentType.word())
                            .executes(c -> fake(c.getSource(), StringArgumentType.getString(c, "name")))));
            dispatcher.register(ClientCommandManager.literal("delvia")
                    .executes(c -> help(c.getSource()))
                    .then(handTree("hand")));
        });
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> handTree(String name) {
        LiteralArgumentBuilder<FabricClientCommandSource> root = ClientCommandManager.literal(name);
        root.executes(c -> help(c.getSource()));
        root.then(ClientCommandManager.literal("help").executes(c -> help(c.getSource())));
        for (String side : SIDES) {
            LiteralArgumentBuilder<FabricClientCommandSource> s = ClientCommandManager.literal(side);
            s.executes(c -> show(c.getSource(), side));
            s.then(ClientCommandManager.literal("reset").executes(c -> reset(c.getSource(), side)));
            for (int i = 0; i < PROPS.length; i++) {
                final int idx = i;
                s.then(ClientCommandManager.literal(PROPS[i])
                        .then(ClientCommandManager.literal("add")
                                .then(ClientCommandManager.argument("step", DoubleArgumentType.doubleArg())
                                        .executes(c -> change(c.getSource(), side, idx, DoubleArgumentType.getDouble(c, "step"), true))))
                        .then(ClientCommandManager.argument("value", DoubleArgumentType.doubleArg())
                                .executes(c -> change(c.getSource(), side, idx, DoubleArgumentType.getDouble(c, "value"), false))));
            }
            root.then(s);
        }
        return root;
    }

    // ---------- helpers ----------
    private static boolean ru() { return Delvia.ruLang; }

    private static Text msg(String body) {
        return Text.literal("Delvia ").setStyle(Style.EMPTY.withColor(0xFFB03A))
                .append(Text.literal("› ").setStyle(Style.EMPTY.withColor(0x9A93AE)))
                .append(Text.literal(body).setStyle(Style.EMPTY.withColor(0xF8F2E8)));
    }

    private static Text err(String body) {
        return Text.literal("Delvia › " + body).setStyle(Style.EMPTY.withColor(0xFF6B6B));
    }

    private static String sideName(String side) {
        return switch (side) {
            case "main" -> ru() ? "основная рука" : "main hand";
            case "off" -> ru() ? "вторая рука" : "off hand";
            default -> ru() ? "обе руки" : "both hands";
        };
    }

    private static String fmt(double v) {
        return Math.abs(v - Math.rint(v)) < 0.005 ? String.valueOf((long) Math.rint(v)) : String.format(Locale.ROOT, "%.1f", v);
    }

    private static Delvia.Setting setting(String side, int prop) {
        // main -> mx my mz ms mrx mry mrz ; off -> ox oy oz os orx ory orz
        return Delvia.VIEW.s((side.equals("main") ? "m" : "o") + KEYS[prop]);
    }

    private static String[] targets(String side) {
        return side.equals("both") ? new String[]{"main", "off"} : new String[]{side};
    }

    // ---------- commands ----------
    private static int fake(FabricClientCommandSource src, String arg) {
        var mc = net.minecraft.client.MinecraftClient.getInstance();
        if (arg != null && arg.isEmpty()) {
            FakePlayer.MOD.on = false;
            FakePlayer.remove(mc);
            src.sendFeedback(msg(ru() ? "Фейк-игрок убран" : "Fake player removed"));
        } else {
            if (arg != null) FakePlayer.name = arg.length() > 16 ? arg.substring(0, 16) : arg;
            FakePlayer.MOD.on = true;
            FakePlayer.spawn(mc);
            src.sendFeedback(msg((ru() ? "Фейк-игрок создан: " : "Fake player spawned: ") + FakePlayer.name));
        }
        Delvia.save();
        return 1;
    }

    private static int help(FabricClientCommandSource src) {
        src.sendFeedback(msg(ru() ? "Управление руками и предметами в них:" : "Hand and held-item control:"));
        src.sendFeedback(msg("/hand <main|off|both> <x|y|z|scale|rx|ry|rz> <" + (ru() ? "число" : "value") + ">"));
        src.sendFeedback(msg("/hand <main|off|both> <prop> add <" + (ru() ? "шаг" : "step") + ">"));
        src.sendFeedback(msg("/hand <main|off|both> reset   ·   /hand <main|off|both>"));
        src.sendFeedback(msg(ru()
                ? "x, y, z — смещение (100 = пол блока), scale — размер в %, rx/ry/rz — наклон в градусах"
                : "x, y, z — offset (100 = half a block), scale — size in %, rx/ry/rz — tilt in degrees"));
        return 1;
    }

    private static int show(FabricClientCommandSource src, String side) {
        for (String t : targets(side)) {
            StringBuilder sb = new StringBuilder(sideName(t)).append(": ");
            for (int i = 0; i < PROPS.length; i++) {
                if (i > 0) sb.append("  ");
                sb.append(PROPS[i]).append(' ').append(fmt(setting(t, i).val));
            }
            src.sendFeedback(msg(sb.toString()));
        }
        return 1;
    }

    private static int change(FabricClientCommandSource src, String side, int prop, double value, boolean add) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            src.sendError(err(ru() ? "Некорректное число" : "Invalid number"));
            return 0;
        }
        Delvia.VIEW.on = true;
        for (String t : targets(side)) {
            Delvia.Setting s = setting(t, prop);
            double next = add ? s.val + value : value;
            double clamped = Math.max(s.min, Math.min(s.max, next));
            s.val = clamped;
            String note = clamped != next ? (ru() ? "  (предел " : "  (limit ") + fmt(clamped) + ")" : "";
            src.sendFeedback(msg(sideName(t) + " · " + PROPS[prop] + " = " + fmt(clamped) + note));
        }
        Delvia.save();
        return 1;
    }

    private static int reset(FabricClientCommandSource src, String side) {
        for (String t : targets(side)) {
            for (int i = 0; i < PROPS.length; i++) setting(t, i).val = DEFAULTS[i];
            src.sendFeedback(msg(sideName(t) + (ru() ? ": сброшено" : ": reset")));
        }
        Delvia.save();
        return 1;
    }
}
