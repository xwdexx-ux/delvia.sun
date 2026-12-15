package delvia;

import com.google.gson.Gson;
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
    private final HttpClient http = HttpClient.newHttpClient();
    private int ticks;

    @Override
    public void onInitializeClient() {
        if (SITE.isEmpty()) return;
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.world == null || mc.player == null) return;
            ticks++;
            if (ticks % 400 == 20) load(mc);
            if (ticks % 3 != 0 || mc.isPaused()) return;
            for (var p : mc.world.getPlayers()) draw(mc, p);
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
            var list = JsonParser.parseString(r.body()).getAsJsonObject().getAsJsonObject("worn");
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
        if (on.contains("halo")) {
            for (int i = 0; i < 10; i++) {
                double a = i * Math.PI / 5;
                dot(mc, p.getX() + Math.cos(a) * 0.35, p.getY() + p.getHeight() + 0.3, p.getZ() + Math.sin(a) * 0.35, 0xFFD35A);
            }
        }
        if (on.contains("wings")) {
            for (int i = 1; i <= 6; i++) {
                double up = 1.1 + Math.sin(i / 6.0 * Math.PI) * 0.45;
                for (int side = -1; side <= 1; side += 2) {
                    behind(mc, p, yaw, 0.28, side * (0.1 + i * 0.13), up, 0xFF7A30);
                    behind(mc, p, yaw, 0.28, side * (0.1 + i * 0.1), up - 0.3, 0xFFB03A);
                }
            }
        }
        if (on.contains("cape")) {
            for (int i = 0; i < 5; i++) behind(mc, p, yaw, 0.35 + i * 0.05, 0, 1.3 - i * 0.22, 0x8A7BFF);
        }
    }

    private void behind(MinecraftClient mc, PlayerEntity p, double yaw, double back, double right, double up, int color) {
        double x = p.getX() + Math.sin(yaw) * back + Math.cos(yaw) * right;
        double z = p.getZ() - Math.cos(yaw) * back + Math.sin(yaw) * right;
        dot(mc, x, p.getY() + up, z, color);
    }

    private void dot(MinecraftClient mc, double x, double y, double z, int color) {
        mc.particleManager.addParticle(new DustParticleEffect(color, 0.6f), x, y, z, 0, 0, 0);
    }
}
