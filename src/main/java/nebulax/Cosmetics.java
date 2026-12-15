package delvia;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.DustParticleEffect;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Косметика с сайта: нимб, крылья и шлейф из частиц. Видна игрокам с Delvia. */
public class Cosmetics implements ClientModInitializer {
    private static final String SITE = System.getProperty("delvia.site", "");
    private final Map<String, String> worn = new ConcurrentHashMap<>();
    private final Map<String, JsonObject> art = new ConcurrentHashMap<>();
    private final HttpClient http = HttpClient.newHttpClient();
    private int ticks;

    @Override
    public void onInitializeClient() {
        if (SITE.isEmpty()) return;
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.world == null || mc.player == null) return;
            ticks++;
            if (ticks % 400 == 20) load(mc);
            if (ticks % 4 != 0 || mc.isPaused()) return;
            for (var p : mc.world.getPlayers()) if (p.squaredDistanceTo(mc.player) < 32 * 32) draw(mc, p);
        });
    }

    private void load(MinecraftClient mc) {
        var nicks = mc.world.getPlayers().stream().map(p -> p.getNameForScoreboard())
                .filter(n -> n.matches("[A-Za-z0-9_]{3,16}")).limit(40).toList();
        var request = HttpRequest.newBuilder(URI.create(SITE + "/api/wear"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(new Gson().toJson(Map.of("nicks", nicks))))
                .build();
        http.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenAccept(r -> {
            if (r.statusCode() != 200) return;
            var body = JsonParser.parseString(r.body()).getAsJsonObject();
            var list = body.getAsJsonObject("worn");
            body.getAsJsonObject("art").entrySet().forEach(e -> art.put(e.getKey(), e.getValue().getAsJsonObject()));
            worn.clear();
            list.entrySet().forEach(e -> worn.put(e.getKey(), e.getValue().getAsString()));
        }).exceptionally(e -> null);
    }

    private void draw(MinecraftClient mc, PlayerEntity p) {
        String on = worn.get(p.getNameForScoreboard().toLowerCase(Locale.ROOT));
        if (on == null || p.isInvisible()) return;
        // от первого лица свою косметику не рисуем, чтобы не мешала обзору
        if (p == mc.player && mc.options.getPerspective().isFirstPerson()) return;
        double yaw = Math.toRadians(p.bodyYaw);
        for (String id : on.split(",")) {
            var item = art.get(id);
            if (item == null) continue;
            var colors = item.getAsJsonObject("c");
            String type = item.get("t").getAsString();
            if (type.equals("halo")) {
                for (int i = 0; i < 12; i++) {
                    double a = i * Math.PI / 6;
                    dot(mc, p.getX() + Math.cos(a) * 0.35, p.getY() + p.getHeight() + 0.3, p.getZ() + Math.sin(a) * 0.35, rgb(colors, 'a'));
                }
                continue;
            }
            var rows = item.getAsJsonArray("r");
            for (int y = 0; y < rows.size(); y++) {
                String row = rows.get(y).getAsString();
                for (int x = 0; x < row.length(); x++) {
                    if (row.charAt(x) == '.') continue;
                    int color = rgb(colors, row.charAt(x));
                    if (type.equals("cape")) {
                        behind(mc, p, yaw, 0.2 + y * 0.012, (3.5 - x) * 0.075, 1.4 - y * 0.075, color);
                    } else {
                        behind(mc, p, yaw, 0.22, 0.12 + x * 0.11, 1.55 - y * 0.11, color);
                        behind(mc, p, yaw, 0.22, -0.12 - x * 0.11, 1.55 - y * 0.11, color);
                    }
                }
            }
        }
    }

    private static int rgb(JsonObject colors, char key) {
        return Integer.parseInt(colors.get(String.valueOf(key)).getAsString().substring(1), 16);
    }

    private void behind(MinecraftClient mc, PlayerEntity p, double yaw, double back, double right, double up, int color) {
        double x = p.getX() + Math.sin(yaw) * back + Math.cos(yaw) * right;
        double z = p.getZ() - Math.cos(yaw) * back + Math.sin(yaw) * right;
        dot(mc, x, p.getY() + up, z, color);
    }

    private void dot(MinecraftClient mc, double x, double y, double z, int color) {
        mc.particleManager.addParticle(new DustParticleEffect(color, 0.45f), x, y, z, 0, 0, 0);
    }
}
