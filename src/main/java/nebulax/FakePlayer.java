package delvia;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.OtherClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Fake Player: a purely client-side dummy player placed in front of you, handy for testing
 * Target ESP, Hit Particles, Kill Effect, Target HUD, Trails and so on without anybody around.
 * The entity exists only in your own client world, it is never sent to a server.
 * Toggle it in Utilities, or use /fakeplayer [name] and /fakeplayer remove.
 */
final class FakePlayer {
    static final Delvia.Mod MOD = Delvia.mod("fakeplayer", "Fake Player", 2, false, false, false);
    private static final int ID = -7777;   // negative id can never collide with a real server entity
    private static OtherClientPlayerEntity fake;
    private static ClientWorld world;
    static String name = "Delvia";

    private FakePlayer() { }

    static void init() { Delvia.RU.put("Fake Player", "Фейк-игрок"); }

    static void spawn(MinecraftClient c) {
        remove(c);
        if (c.world == null || c.player == null) return;
        GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes(("DelviaFake:" + name).getBytes(StandardCharsets.UTF_8)), name);
        OtherClientPlayerEntity e = new OtherClientPlayerEntity(c.world, profile);
        Vec3d at = c.player.getEyePos().add(c.player.getRotationVec(1f).multiply(3.0));
        e.setId(ID);
        e.setPosition(at.x, c.player.getY(), at.z);
        e.setYaw(c.player.getYaw() + 180f);
        e.setHeadYaw(c.player.getYaw() + 180f);
        e.setBodyYaw(c.player.getYaw() + 180f);
        e.setPitch(0f);
        c.world.addEntity(e);
        fake = e;
        world = c.world;
    }

    static void remove(MinecraftClient c) {
        if (fake != null && c.world != null && c.world == world) c.world.removeEntity(ID, Entity.RemovalReason.DISCARDED);
        fake = null;
        world = null;
    }

    static void tick(MinecraftClient c) {
        boolean want = MOD.on && c.world != null && c.player != null;
        if (!want) {
            if (fake != null) remove(c);
            if (c.world == null) { fake = null; world = null; }
            return;
        }
        if (fake == null || fake.isRemoved() || world != c.world) spawn(c);
    }
}
