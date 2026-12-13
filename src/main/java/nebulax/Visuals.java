package com.nebulax.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.Decoder;
import javazoom.jl.decoder.SampleBuffer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.*;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import org.joml.Matrix4f;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import java.io.InputStream;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Модуль визуалов Nebulax в стиле Pulse Visuals.
 * Названия модулей/категорий — строго на английском, подписи/настройки — на русском.
 */
public class Visuals {

    private static final MinecraftClient MC = MinecraftClient.getInstance();
    private static final ExecutorService AUDIO_POOL = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "Nebulax-Audio-Worker");
        t.setDaemon(true);
        return t;
    });

    private static volatile boolean playingAudio = false;
    private static long lastTotemSoundMs = 0L;
    private static long lastHeartbeatSoundMs = 0L;

    public static final Map<String, ModuleConfig> MODULES = new LinkedHashMap<>();

    static {
        // World & Sky
        register("Target ESP", "Visuals", "Smooth ring around target with breathing, gradient, and glow")
                .setting("mode", "Mode", "Ring")
                .setting("radius", "Radius", 0.85f)
                .setting("heightOffset", "Height Offset", 0.15f)
                .setting("thickness", "Thickness", 3.2f)
                .setting("speed", "Animation Speed", 2.4f)
                .setting("pulseAmplitude", "Pulse Amplitude", 0.18f)
                .setting("glow", "Glow", true)
                .setting("colorPrimary", "Primary Color", 0xFF7C5CFF)
                .setting("colorSecondary", "Secondary Color", 0xFF00E5FF)
                .setting("alpha", "Alpha", 0.92f);

        register("Custom Hand", "Visuals", "Custom hand position, scale, rotation, and hand/item shaders")
                .setting("posX", "Pos X", 0.0f)
                .setting("posY", "Pos Y", 0.0f)
                .setting("posZ", "Pos Z", 0.0f)
                .setting("scale", "Scale", 1.0f)
                .setting("rotX", "Rot X", 0.0f)
                .setting("rotY", "Rot Y", 0.0f)
                .setting("rotZ", "Rot Z", 0.0f)
                .setting("disableSwingAnim", "Disable Swing Anim", false)
                .setting("handAlpha", "Hand Alpha", 1.0f)
                .setting("outlineGlow", "Outline Glow", true)
                .setting("shaderMode", "Shader Mode", "Pulse") // None, Pulse, Cobweb, Energy, Gradient
                .setting("shaderSpeed", "Shader Speed", 1.6f)
                .setting("shaderIntensity", "Shader Intensity", 0.75f)
                .setting("shaderColorA", "Shader Color 1", 0xFF9B5CFF)
                .setting("shaderColorB", "Shader Color 2", 0xFF38BDF8);

        register("Sky & Weather", "Visuals", "Custom sky shader, weather, and seasonal themes")
                .setting("skyMode", "Sky Mode", "Nebula") // Vanilla, Nebula, Aurora, Sunset, Starfield
                .setting("weatherMode", "Weather Mode", "Clear") // Clear, Rain, Snow, Storm
                .setting("seasonMode", "Season Theme", "Default") // Default, Spring, Autumn, Halloween
                .setting("intensity", "Intensity", 0.7f)
                .setting("animSpeed", "Anim Speed", 1.0f)
                .setting("skyTopColor", "Sky Top Color", 0xFF0B0E24)
                .setting("skyHorizonColor", "Sky Horizon Color", 0xFF3B2878)
                .setting("tintColor", "Environment Tint", 0xFFFFFFFF);

        register("Aspect Ratio", "Visuals", "Screen aspect ratio and percentage stretch")
                .setting("preset", "Preset", "16:9") // 4:3, 5:4, 16:9, 16:10, 21:9, Custom
                .setting("customRatio", "Custom Ratio", 1.7778f)
                .setting("stretchPercent", "Stretch (%)", 100.0f)
                .setting("smoothApply", "Smooth Apply", true);

        register("Color Correction", "Visuals", "Global color correction, hue shift, and tint")
                .setting("brightness", "Brightness", 1.0f)
                .setting("contrast", "Contrast", 1.0f)
                .setting("saturation", "Saturation", 1.0f)
                .setting("hueShift", "Hue Shift", 0.0f)
                .setting("tint", "Tint Color", 0xFFFFFFFF)
                .setting("tintStrength", "Tint Strength", 0.0f);

        register("Keystrokes", "HUD", "Keystrokes display with no background box")
                .setting("scale", "Scale", 1.0f)
                .setting("activeColor", "Active Color", 0xFF8B5CF6)
                .setting("idleColor", "Idle Color", 0xFFE2E8F0)
                .setting("smoothFade", "Smooth Fade", true);

        register("Inventory HUD", "HUD", "Compact inventory window with no top title")
                .setting("scale", "Scale", 1.0f)
                .setting("bgAlpha", "Background Alpha", 0.45f)
                .setting("borderGlow", "Border Glow", true);

        register("Fog Blur", "World", "Soft fog and atmosphere depth")
                .setting("density", "Density", 0.35f)
                .setting("color", "Fog Color", 0xFF1E1B4B);

        register("World Particles", "World", "Ambient particles in the world")
                .setting("count", "Count", 48)
                .setting("speed", "Speed", 1.0f)
                .setting("color", "Particle Color", 0xFFC084FC);

        register("Hit Range", "Combat", "Hit distance indicator")
                .setting("range", "Range", 3.0f)
                .setting("showRing", "Show Ring", true);
    }

    public static ModuleConfig register(String englishName, String category, String description) {
        ModuleConfig cfg = new ModuleConfig(englishName, category, description);
        MODULES.put(englishName, cfg);
        return cfg;
    }

    public static ModuleConfig get(String englishName) {
        return MODULES.get(englishName);
    }

    /**
     * Исправленный метод воспроизведения MP3 без создания неуправляемых потоков при каждом кадре
     * и с защитой от наложения звуков.
     */
    public static void playMp3Safe(String resourcePath, long cooldownMs) {
        long now = System.currentTimeMillis();
        if (playingAudio) return;
        if (cooldownMs > 0 && (now - lastTotemSoundMs) < cooldownMs) return;
        lastTotemSoundMs = now;

        AUDIO_POOL.submit(() -> {
            playingAudio = true;
            SourceDataLine line = null;
            try (InputStream in = Visuals.class.getResourceAsStream(resourcePath)) {
                if (in == null) return;
                Bitstream bitstream = new Bitstream(in);
                Decoder decoder = new Decoder();
                boolean initialized = false;

                while (true) {
                    var header = bitstream.readFrame();
                    if (header == null) break;
                    SampleBuffer output = (SampleBuffer) decoder.decodeFrame(header, bitstream);
                    if (!initialized) {
                        AudioFormat format = new AudioFormat(
                                output.getSampleFrequency(),
                                16,
                                output.getChannelCount(),
                                true,
                                false
                        );
                        line = AudioSystem.getSourceDataLine(format);
                        line.open(format);
                        line.start();
                        initialized = true;
                    }
                    short[] samples = output.getBuffer();
                    byte[] pcm = new byte[samples.length * 2];
                    for (int i = 0; i < samples.length; i++) {
                        pcm[i * 2] = (byte) (samples[i] & 0xFF);
                        pcm[i * 2 + 1] = (byte) ((samples[i] >> 8) & 0xFF);
                    }
                    line.write(pcm, 0, pcm.length);
                    bitstream.closeFrame();
                }
                if (line != null) {
                    line.drain();
                }
            } catch (Exception ignored) {
            } finally {
                if (line != null) {
                    try {
                        line.stop();
                        line.close();
                    } catch (Exception ignored) {
                    }
                }
                playingAudio = false;
            }
        });
    }

    public static void totem() {
        playMp3Safe("/assets/nebulax/sounds/totem.mp3", 450L);
    }

    public static void heartbeat() {
        long now = System.currentTimeMillis();
        if (now - lastHeartbeatSoundMs < 650L) return;
        lastHeartbeatSoundMs = now;
        playMp3Safe("/assets/nebulax/sounds/heartbeat.mp3", 650L);
    }

    /**
     * Обновление текстур (включая оверлей и зачарование) без утечек памяти.
     */
    public static void textures() {
        if (MC == null || MC.getTextureManager() == null) return;
        try {
            if (OverlayHolder.texture == null) {
                NativeImage img = new NativeImage(16, 16, true);
                for (int x = 0; x < 16; x++) {
                    for (int y = 0; y < 16; y++) {
                        img.setColor(x, y, 0x24A855F7);
                    }
                }
                OverlayHolder.texture = new NativeImageBackedTexture(img);
                Identifier id = Identifier.of("nebulax", "dynamic/overlay");
                MC.getTextureManager().registerTexture(id, OverlayHolder.texture);
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * Строго сбалансированный рендер Target ESP (только режим Ring — гладкое кольцо в стиле Pulse Visuals).
     */
    public static void renderTargetRing(MatrixStack matrices, Camera camera, Entity target, float tickDelta) {
        ModuleConfig cfg = get("Target ESP");
        if (cfg == null || !cfg.enabled || !(target instanceof LivingEntity living) || !living.isAlive()) {
            return;
        }

        float radiusBase = cfg.getFloat("radius", 0.85f);
        float heightOffset = cfg.getFloat("heightOffset", 0.15f);
        float thickness = Math.max(1.0f, cfg.getFloat("thickness", 3.2f));
        float speed = cfg.getFloat("speed", 2.4f);
        float pulseAmp = cfg.getFloat("pulseAmplitude", 0.18f);
        boolean glow = cfg.getBool("glow", true);
        int colorA = cfg.getInt("colorPrimary", 0xFF7C5CFF);
        int colorB = cfg.getInt("colorSecondary", 0xFF00E5FF);
        float alpha = MathHelper.clamp(cfg.getFloat("alpha", 0.92f), 0.05f, 1.0f);

        double x = MathHelper.lerp(tickDelta, living.prevX, living.getX()) - camera.getPos().x;
        double y = MathHelper.lerp(tickDelta, living.prevY, living.getY()) - camera.getPos().y + heightOffset;
        double z = MathHelper.lerp(tickDelta, living.prevZ, living.getZ()) - camera.getPos().z;

        double timeSec = (System.nanoTime() / 1_000_000_000.0) * speed;
        float breath = (float) Math.sin(timeSec * 2.2) * pulseAmp;
        float radius = Math.max(0.2f, radiusBase * (1.0f + breath));
        float bobY = (float) Math.sin(timeSec * 1.6) * 0.08f;

        matrices.push();
        try {
            matrices.translate(x, y + bobY, z);
            matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float) (timeSec * 0.85)));

            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.depthMask(false);
            RenderSystem.setShader(GameRenderer::getPositionColorProgram);

            int segments = 64;
            Matrix4f posMat = matrices.peek().getPositionMatrix();

            // Внешнее мягкое свечение (если включено)
            if (glow) {
                RenderSystem.lineWidth(thickness * 2.4f);
                BufferBuilder glowBuf = Tessellator.getInstance().begin(VertexFormat.DrawMode.DEBUG_LINE_STRIP, VertexFormats.POSITION_COLOR);
                for (int i = 0; i <= segments; i++) {
                    float t = (float) i / segments;
                    double ang = t * Math.PI * 2.0;
                    float vx = (float) (Math.cos(ang) * radius);
                    float vz = (float) (Math.sin(ang) * radius);
                    int col = lerpColor(colorA, colorB, (float) (0.5 + 0.5 * Math.sin(timeSec * 2.0 + t * Math.PI * 2.0)));
                    int gCol = applyAlpha(col, alpha * 0.28f);
                    glowBuf.vertex(posMat, vx, 0.0f, vz).color(gCol);
                }
                BufferRenderer.drawWithGlobalProgram(glowBuf.end());
            }

            // Основное гладкое кольцо
            RenderSystem.lineWidth(thickness);
            BufferBuilder ringBuf = Tessellator.getInstance().begin(VertexFormat.DrawMode.DEBUG_LINE_STRIP, VertexFormats.POSITION_COLOR);
            for (int i = 0; i <= segments; i++) {
                float t = (float) i / segments;
                double ang = t * Math.PI * 2.0;
                float vx = (float) (Math.cos(ang) * radius);
                float vz = (float) (Math.sin(ang) * radius);
                int col = lerpColor(colorA, colorB, (float) (0.5 + 0.5 * Math.sin(timeSec * 2.0 + t * Math.PI * 2.0)));
                ringBuf.vertex(posMat, vx, 0.0f, vz).color(applyAlpha(col, alpha));
            }
            BufferRenderer.drawWithGlobalProgram(ringBuf.end());
        } finally {
            RenderSystem.lineWidth(1.0f);
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            matrices.pop(); // Строго парный pop() на каждый push()
        }
    }

    /**
     * Применение трансформаций Custom Hand к матрице руки/предмета с гарантированным балансом push/pop.
     */
    public static void applyCustomHandTransform(MatrixStack matrices) {
        ModuleConfig cfg = get("Custom Hand");
        if (cfg == null || !cfg.enabled) return;

        float px = cfg.getFloat("posX", 0.0f);
        float py = cfg.getFloat("posY", 0.0f);
        float pz = cfg.getFloat("posZ", 0.0f);
        float scale = Math.max(0.1f, cfg.getFloat("scale", 1.0f));
        float rx = cfg.getFloat("rotX", 0.0f);
        float ry = cfg.getFloat("rotY", 0.0f);
        float rz = cfg.getFloat("rotZ", 0.0f);

        matrices.translate(px, py, pz);
        matrices.scale(scale, scale, scale);
        if (rx != 0.0f) matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(rx));
        if (ry != 0.0f) matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(ry));
        if (rz != 0.0f) matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(rz));
    }

    /**
     * Рендер шейдерного оверлея поверх руки или предмета (Pulse, Cobweb, Energy, Gradient).
     */
    public static void renderHandShaderOverlay(DrawContext ctx, int x, int y, int w, int h) {
        ModuleConfig cfg = get("Custom Hand");
        if (cfg == null || !cfg.enabled) return;

        String mode = cfg.getString("shaderMode", "Pulse");
        if ("None".equalsIgnoreCase(mode)) return;

        float speed = cfg.getFloat("shaderSpeed", 1.6f);
        float intensity = MathHelper.clamp(cfg.getFloat("shaderIntensity", 0.75f), 0.0f, 1.0f);
        int colA = cfg.getInt("shaderColorA", 0xFF9B5CFF);
        int colB = cfg.getInt("shaderColorB", 0xFF38BDF8);
        float t = (float) ((System.nanoTime() / 1_000_000_000.0) * speed);

        MatrixStack m = ctx.getMatrices();
        m.push();
        try {
            switch (mode) {
                case "Cobweb" -> {
                    // Эффект паутины/нитей с плавной пульсацией
                    int webCol = applyAlpha(colA, 0.35f * intensity);
                    int cx = x + w / 2;
                    int cy = y + h / 2;
                    int maxR = Math.max(w, h) / 2;
                    for (int r = 1; r <= 3; r++) {
                        int rad = (int) ((maxR * r / 3.0f) * (0.94f + 0.06f * Math.sin(t * 2.0f + r)));
                        drawRing2D(ctx, cx - rad, cy - rad, rad * 2, rad * 2, webCol);
                    }
                    for (int k = 0; k < 6; k++) {
                        double ang = k * Math.PI / 3.0 + Math.sin(t) * 0.05;
                        int ex = cx + (int) (Math.cos(ang) * maxR);
                        int ey = cy + (int) (Math.sin(ang) * maxR);
                        drawLine2D(ctx, cx, cy, ex, ey, webCol);
                    }
                }
                case "Energy" -> {
                    float wave = 0.5f + 0.5f * (float) Math.sin(t * 3.0f);
                    int c = applyAlpha(lerpColor(colA, colB, wave), 0.32f * intensity);
                    ctx.fill(x, y, x + w, y + h, c);
                }
                case "Gradient" -> {
                    int c1 = applyAlpha(colA, 0.35f * intensity);
                    int c2 = applyAlpha(colB, 0.35f * intensity);
                    ctx.fillGradient(x, y, x + w, y + h, c1, c2);
                }
                case "Pulse" -> {
                }
                default -> {
                    float pulse = 0.5f + 0.5f * (float) Math.sin(t * 2.4f);
                    int c = applyAlpha(lerpColor(colA, colB, pulse), 0.28f * intensity);
                    ctx.fill(x, y, x + w, y + h, c);
                }
            }
        } finally {
            m.pop();
        }
    }

    /**
     * Вычисление целевого соотношения сторон с учётом пресетов и растяга экрана (%).
     */
    public static float computeTargetAspectRatio(float fallbackAspect) {
        ModuleConfig cfg = get("Aspect Ratio");
        if (cfg == null || !cfg.enabled) return fallbackAspect;

        String preset = cfg.getString("preset", "16:9");
        float ratio = switch (preset) {
            case "4:3" -> 4.0f / 3.0f;
            case "5:4" -> 5.0f / 4.0f;
            case "16:9" -> 16.0f / 9.0f;
            case "16:10" -> 16.0f / 10.0f;
            case "21:9" -> 21.0f / 9.0f;
            case "Custom" -> Math.max(0.4f, cfg.getFloat("customRatio", fallbackAspect));
            default -> fallbackAspect;
        };

        float stretchPercent = MathHelper.clamp(cfg.getFloat("stretchPercent", 100.0f), 50.0f, 180.0f);
        float stretchFactor = stretchPercent / 100.0f;
        return Math.max(0.35f, ratio * stretchFactor);
    }

    private static void drawRing2D(DrawContext ctx, int x1, int y1, int x2, int y2, int color) {
        ctx.fill(x1, y1, x2, y1 + 1, color);
        ctx.fill(x1, y2 - 1, x2, y2, color);
        ctx.fill(x1, y1, x1 + 1, y2, color);
        ctx.fill(x2 - 1, y1, x2, y2, color);
    }

    private static void drawLine2D(DrawContext ctx, int x0, int y0, int x1, int y1, int color) {
        int steps = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
        if (steps <= 0) return;
        for (int i = 0; i <= steps; i++) {
            float t = (float) i / steps;
            int px = Math.round(MathHelper.lerp(t, x0, x1));
            int py = Math.round(MathHelper.lerp(t, y0, y1));
            ctx.fill(px, py, px + 1, py + 1, color);
        }
    }

    public static int applyAlpha(int argb, float alphaFactor) {
        int baseA = (argb >>> 24) & 0xFF;
        int newA = MathHelper.clamp(Math.round(baseA * alphaFactor), 0, 255);
        return (newA << 24) | (argb & 0x00FFFFFF);
    }

    public static int lerpColor(int c1, int c2, float t) {
        t = MathHelper.clamp(t, 0.0f, 1.0f);
        int a = Math.round(MathHelper.lerp(t, (c1 >>> 24) & 0xFF, (c2 >>> 24) & 0xFF));
        int r = Math.round(MathHelper.lerp(t, (c1 >>> 16) & 0xFF, (c2 >>> 16) & 0xFF));
        int g = Math.round(MathHelper.lerp(t, (c1 >>> 8) & 0xFF, (c2 >>> 8) & 0xFF));
        int b = Math.round(MathHelper.lerp(t, c1 & 0xFF, c2 & 0xFF));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    public static final class OverlayHolder {
        public static NativeImageBackedTexture texture;
    }

    public static final class ModuleConfig {
        public final String name;
        public final String category;
        public final String description;
        public boolean enabled = false;
        public final Map<String, Object> values = new LinkedHashMap<>();
        public final Map<String, String> labels = new LinkedHashMap<>();

        public ModuleConfig(String name, String category, String description) {
            this.name = name;
            this.category = category;
            this.description = description;
        }

        public ModuleConfig setting(String key, String enLabel, Object defaultValue) {
            values.put(key, defaultValue);
            labels.put(key, ruLabel);
            return this;
        }

        public float getFloat(String key, float def) {
            Object v = values.get(key);
            if (v instanceof Number n) return n.floatValue();
            return def;
        }

        public int getInt(String key, int def) {
            Object v = values.get(key);
            if (v instanceof Number n) return n.intValue();
            return def;
        }

        public boolean getBool(String key, boolean def) {
            Object v = values.get(key);
            if (v instanceof Boolean b) return b;
            return def;
        }

        public String getString(String key, String def) {
            Object v = values.get(key);
            if (v != null) return String.valueOf(v);
            return def;
        }
    }
}
