package dev.cleavetime.explosion;

import dev.cleavetime.CleaveTime;
import java.util.Collection;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** The aimed surface and the clocks are the same for the caster, the observers and the crater. */
public record ExplosionCast(UUID owner, Vec3 feet, Vec3 forward, Vec3 target, long opened, Stage stage, long changed)
        implements CustomPacketPayload {
    public enum Stage { CHANT, RELEASE, CANCEL }
    public static final int PROJECTION = 56; // 2.8 seconds before the original chant
    public static final int CHARGE = 160;
    public static final int POINT = 67;            // F2326 to F2426 at the source cadence
    public static final int IMPACT = POINT + 9;    // F2439, the first fire after the negative
    public static final int END = IMPACT + 260;   // visual tail only
    public static final int CANCEL_TAIL = 8;
    public static final double WAVE_SPEED = 3.4; // blocks per tick
    /** Signed time relative to the instant the expanding front reaches this point. */
    public double waveAge(Vec3 point,double now) {
        return now-changed-IMPACT-point.distanceTo(target)/WAVE_SPEED;
    }
    public static final Type<ExplosionCast> TYPE = new Type<>(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(CleaveTime.ID,"explosion_cast"));
    public static final StreamCodec<FriendlyByteBuf, ExplosionCast> CODEC = StreamCodec.of((b,c) -> {
        b.writeUUID(c.owner); b.writeVec3(c.feet); b.writeVec3(c.forward); b.writeVec3(c.target);
        b.writeVarLong(c.opened); b.writeEnum(c.stage); b.writeVarLong(c.changed);
    }, b -> new ExplosionCast(b.readUUID(), b.readVec3(), b.readVec3(), b.readVec3(),
            b.readVarLong(), b.readEnum(Stage.class), b.readVarLong()));
    @Override public Type<ExplosionCast> type() { return TYPE; }
    public boolean expired(double now) {
        return now - changed >= switch (stage) {
            case CHANT -> 60; // active casts refresh their observers every second
            case RELEASE -> END;
            case CANCEL -> CANCEL_TAIL;
        };
    }
    private static final Map<Level, List<ExplosionCast>> views = new WeakHashMap<>();
    // Visuals may expire between heartbeats. A local voice follows the accepted
    // cast and the projected item, never a client clock that can be set backwards.
    private static final Map<Level,ExplosionCast> chants = new WeakHashMap<>();
    public void receive(Player viewer) {
        Level level=viewer.level();
        receive(level);
        if (!owner.equals(viewer.getUUID())) return;
        if (stage==Stage.CHANT && changed>=opened) chants.put(level,this);
        else chants.remove(level);
    }
    public static long chantStart(Player viewer) {
        if (viewer==null || !viewer.isAlive() || !viewer.getMainHandItem().is(CleaveTime.EXPLOSION_STAFF.get()))
            return -1;
        var chant=chants.get(viewer.level());
        return chant!=null && chant.owner.equals(viewer.getUUID()) ? chant.opened : -1;
    }
    public void receive(Level level) {
        var live = views.computeIfAbsent(level, ignored -> new ArrayList<>());
        // One held spell per caster. Earlier releases continue in world space even during another chant.
        live.removeIf(c -> c.expired(level.getGameTime()) ||
                c.owner.equals(owner) && (c.opened == opened || c.stage != Stage.RELEASE));
        live.add(this);
    }
    public static Collection<ExplosionCast> visible(Level level) {
        var active = views.get(level);
        if (active == null) return List.of();
        active.removeIf(c -> c.expired(level.getGameTime()));
        return active;
    }
    public static ExplosionCast get(Level level, UUID owner) {
        var active = views.get(level);
        if (active==null) return null;
        for (int i=active.size()-1; i>=0; i--) {
            var c=active.get(i);
            if (c.owner.equals(owner) && !c.expired(level.getGameTime())) return c;
        }
        return null;
    }
}
