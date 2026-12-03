package dev.cleavetime.sword;

import dev.cleavetime.CleaveTime;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/** A remote viewer can see an active charge even outside the player's normal model tracking range. */
public record SwordSignal(int actor, @Nullable SwordForm form, long started, Vec3 feet, float yaw)
        implements CustomPacketPayload {
    public static final Type<SwordSignal> TYPE = new Type<>(CleaveTime.id("sword_hold"));
    public static final StreamCodec<FriendlyByteBuf,SwordSignal> CODEC = StreamCodec.of((b,s) -> {
        b.writeVarInt(s.actor); b.writeNullable(s.form,(buf,f) -> buf.writeEnum(f));
        b.writeLong(s.started); b.writeVec3(s.feet); b.writeFloat(s.yaw);
    }, b -> new SwordSignal(b.readVarInt(),b.readNullable(buf -> buf.readEnum(SwordForm.class)),
            b.readLong(),b.readVec3(),b.readFloat()));
    @Override public Type<SwordSignal> type() { return TYPE; }

    public static void broadcast(ServerPlayer caster, CustomPacketPayload packet, boolean includeCaster) {
        // Use the unshortened reach for every revision. A viewer near the far end must
        // still receive the correction when a moving mob intercepts the wave early.
        Vec3 source = packet instanceof SwordBeam beam ? beam.origin() : caster.position();
        double range = packet instanceof SwordBeam beam
                ? Math.max(256, beam.form().range(beam.held()) + SwordTremor.radius(beam) + beam.form().radius*beam.power() + 8) : 256;
        for (ServerPlayer viewer : caster.serverLevel().players()) {
            if ((!includeCaster && viewer == caster) || viewer.position().distanceToSqr(source) > range * range) continue;
            if (viewer.connection.hasChannel(packet.type())) PacketDistributor.sendToPlayer(viewer, packet);
        }
    }

    private static final Map<Integer,SwordSignal> observed = new HashMap<>();
    private static final Map<Integer,Long> starts = new HashMap<>();
    private static final Map<Integer,Long> refreshed = new HashMap<>();
    private static final ArrayDeque<SwordBeam> waves = new ArrayDeque<>();
    private static Level clientLevel;
    public static void bind(Level current) {
        if (clientLevel == current) return;
        observed.clear(); refreshed.clear(); starts.clear(); waves.clear(); clientLevel = current;
    }
    public void receive(Level current) {
        bind(current);
        observed.put(actor,this);
        refreshed.put(actor,current.getGameTime());
        if(started>=0)starts.put(actor,started);
    }
    public static void receive(Level current, SwordBeam beam) { bind(current); waves.addLast(beam); }
    public static SwordBeam poll() { return waves.pollFirst(); }
    public static long lastStart(int actor) { return starts.getOrDefault(actor,Long.MIN_VALUE); }
    public static SwordSignal of(int actor) { return observed.get(actor); }
    public static Iterable<SwordSignal> observers(long now) {
        refreshed.entrySet().removeIf(e -> {
            if (now - e.getValue() <= 85) return false;
            observed.remove(e.getKey()); starts.remove(e.getKey());
            return true;
        });
        return observed.values();
    }
}
