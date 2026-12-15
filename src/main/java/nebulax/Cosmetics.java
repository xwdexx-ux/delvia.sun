package delvia;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Items;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Косметика с сайта: текстурные крылья, плащ и нимб на модели игрока. Видна игрокам с Delvia. */
public class Cosmetics implements ClientModInitializer {
    private static final String SITE = System.getProperty("delvia.site", "");
    private final Map<String, String> worn = new ConcurrentHashMap<>();
    private final Map<String, JsonObject> art = new ConcurrentHashMap<>();
    private final HttpClient http = HttpClient.newHttpClient();
    private int ticks;
    /** ники игроков с Delvia, для значка */
    public static final java.util.Set<String> USERS = ConcurrentHashMap.newKeySet();

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void onInitializeClient() {
        if (SITE.isEmpty()) return;
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.world == null || mc.player == null) return;
            if (++ticks % 400 == 20) load(mc);
        });
        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof PlayerEntityRenderer<?> r) helper.register((FeatureRenderer) new Layer(r));
        });
    }

    private void load(MinecraftClient mc) {
        var nicks = mc.world.getPlayers().stream().map(p -> p.getNameForScoreboard())
                .filter(n -> n.matches("[A-Za-z0-9_]{3,16}")).limit(40).toList();
        var request = HttpRequest.newBuilder(URI.create(SITE + "/api/wear"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(new Gson().toJson(Map.of("nicks", nicks, "me", mc.player.getNameForScoreboard()))))
                .build();
        http.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenAccept(r -> {
            if (r.statusCode() != 200) return;
            var body = JsonParser.parseString(r.body()).getAsJsonObject();
            var list = body.getAsJsonObject("worn");
            body.getAsJsonObject("art").entrySet().forEach(e -> art.put(e.getKey(), e.getValue().getAsJsonObject()));
            USERS.clear();
            if (body.has("users")) body.getAsJsonArray("users").forEach(u -> USERS.add(u.getAsString()));
            worn.clear();
            list.entrySet().forEach(e -> worn.put(e.getKey(), e.getValue().getAsString()));
        }).exceptionally(e -> null);
    }

    private class Layer extends FeatureRenderer<PlayerEntityRenderState, PlayerEntityModel> {
        Layer(FeatureRendererContext<PlayerEntityRenderState, PlayerEntityModel> context) {
            super(context);
        }

        @Override
        public void render(MatrixStack m, OrderedRenderCommandQueue queue, int light,
                           PlayerEntityRenderState state, float limbAngle, float limbDistance) {
            var world = MinecraftClient.getInstance().world;
            if (state.invisible || world == null || !(world.getEntityById(state.id) instanceof PlayerEntity p)) return;
            String on = worn.get(p.getNameForScoreboard().toLowerCase(Locale.ROOT));
            if (on == null) return;
            boolean elytra = state.equippedChestStack.isOf(Items.ELYTRA);
            float px = 1f / 16f;
            for (String id : on.split(",")) {
                var item = art.get(id);
                if (item == null) continue;
                String type = item.get("t").getAsString();
                var tex = Identifier.of("delvia", "textures/cosmetics/" + id + ".png");
                if (type.equals("halo")) {
                    m.push();
                    getContextModel().head.applyTransform(m);
                    m.translate(0, (-11.5f + Math.sin(state.age * 0.08f) * 0.5f) * px, 0);
                    m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(state.age * 2f));
                    m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(90));
                    // нимб светится в темноте
                    quad(m, queue, tex, -6 * px, -6 * px, 6 * px, 6 * px, 0, 1, 0xF000F0);
                    m.pop();
                } else if (!elytra && type.equals("cape")) {
                    m.push();
                    getContextModel().body.applyTransform(m);
                    m.translate(0, 0, 2.4f * px);
                    m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(
                            6 + limbDistance * 45 + (float) Math.sin(state.age * 0.07f) * 2));
                    quad(m, queue, tex, -5 * px, 0, 5 * px, 16 * px, 0, 1, light);
                    m.pop();
                } else if (!elytra && type.equals("wings")) {
                    float flap = 22 + (float) Math.sin(state.age * 0.12f) * 14;
                    for (int side = -1; side <= 1; side += 2) {
                        m.push();
                        getContextModel().body.applyTransform(m);
                        m.translate(side * px, 4 * px, 2.5f * px);
                        m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-side * flap));
                        // три слоя дают крылу толщину
                        for (int layer = -1; layer <= 1; layer++) {
                            m.push();
                            m.translate(0, 0, layer * 0.25f * px);
                            quad(m, queue, tex, 0, -11 * px, side * 19 * px, 8 * px, 0, 1, light);
                            m.pop();
                        }
                        m.pop();
                    }
                }
            }
        }
    }

    private static void quad(MatrixStack m, OrderedRenderCommandQueue queue, Identifier tex,
                             float x0, float y0, float x1, float y1, float u0, float u1, int light) {
        queue.submitCustom(m, RenderLayers.entityCutoutNoCull(tex), (entry, vc) -> {
            float[][] v = {{x0, y0, u0, 0}, {x0, y1, u0, 1}, {x1, y1, u1, 1}, {x1, y0, u1, 0}};
            for (float[] c : v) {
                vc.vertex(entry, c[0], c[1], 0).color(-1).texture(c[2], c[3])
                        .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0, -1, 0);
            }
        });
    }
}
