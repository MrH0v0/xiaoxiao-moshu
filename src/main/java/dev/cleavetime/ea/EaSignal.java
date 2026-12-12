package dev.cleavetime.ea;

import dev.cleavetime.CleaveTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** The hold is tied to an actor. A released fault keeps its own world-space axis. */
public record EaSignal(int actor, Stage stage, long started, Vec3 origin, Vec3 direction,
                       boolean summoning, Lift lift, int chargedTicks, float reach) implements CustomPacketPayload {
    public enum Stage { HOLD, RELEASE, CANCEL }
    public record Lift(long started, double baseY) {}
    public EaSignal(int actor, Stage stage, long started, Vec3 origin, Vec3 direction,
                    boolean summoning, Lift lift, int chargedTicks) {
        this(actor, stage, started, origin, direction, summoning, lift, chargedTicks, (float)EaRift.range(EaCast.powerAt(chargedTicks,summoning)));
    }
    public Vec3 target() { return origin.add(direction.scale(reach)); }
    public Vec3 source(Level level, float partial) {
        var player = level.getEntity(actor);
        return player == null ? origin : player.getEyePosition(partial).add(direction.scale(.08));
    }
    public EaSignal(int actor, Stage stage, long started, Vec3 origin, Vec3 direction) {
        this(actor, stage, started, origin, direction, false, null);
    }
    public EaSignal(int actor, Stage stage, long started, Vec3 origin, Vec3 direction, boolean summoning, Lift lift) {
        this(actor, stage, started, origin, direction, summoning, lift, stage == Stage.RELEASE ? EaCast.readyTicks(summoning) : 0);
    }
    public int readyTicks() { return EaCast.readyTicks(summoning); }
    public float powerAt(double heldTicks) { return EaCast.powerAt(heldTicks, summoning); }
    public float power() { return powerAt(chargedTicks); }
    public static final Type<EaSignal> TYPE = new Type<>(CleaveTime.id("ea_cast"));
    public static final StreamCodec<FriendlyByteBuf, EaSignal> CODEC = StreamCodec.of((buf, s) -> {
        buf.writeVarInt(s.actor);
        buf.writeEnum(s.stage);
        buf.writeVarLong(s.started);
        buf.writeVec3(s.origin);
        buf.writeVec3(s.direction);
        if (s.stage == Stage.HOLD) {
            buf.writeBoolean(s.summoning);
            buf.writeNullable(s.lift, (out, rise) -> {
                out.writeVarLong(rise.started);
                out.writeDouble(rise.baseY);
            });
        } else if (s.stage == Stage.RELEASE) {
            buf.writeBoolean(s.summoning);
            buf.writeVarInt(s.chargedTicks);
            buf.writeFloat(s.reach);
            buf.writeNullable(s.lift, (out, hold) -> out.writeDouble(hold.baseY));
        }
    }, buf -> {
        int actor = buf.readVarInt();
        Stage stage = buf.readEnum(Stage.class);
        long started = buf.readVarLong();
        Vec3 origin = buf.readVec3(), direction = buf.readVec3();
        if (stage == Stage.RELEASE) {
            boolean summoning = buf.readBoolean();
            int charged = buf.readVarInt();
            float reach = buf.readFloat();
            Lift support = buf.readNullable(in -> new Lift(started, in.readDouble()));
            return new EaSignal(actor, stage, started, origin, direction, summoning, support, charged, reach);
        }
        if (stage == Stage.CANCEL) return new EaSignal(actor, stage, started, origin, direction);
        return new EaSignal(actor, stage, started, origin, direction, buf.readBoolean(),
                buf.readNullable(in -> new Lift(in.readVarLong(), in.readDouble())));
    });

    @Override public Type<EaSignal> type() { return TYPE; }

    public static void register(PayloadRegistrar registrar) {
        registrar.playToClient(TYPE, CODEC, (s, ctx) -> s.receive(ctx.player().level()));
        registrar.optional().playToClient(EaImpact.TYPE, EaImpact.CODEC, (part, ctx) -> accept(ctx.player().level(), part));
        registrar.optional().playToClient(EaHit.TYPE, EaHit.CODEC, (hit, ctx) -> accept(ctx.player().level(), hit));
        registrar.optional().playToClient(EaFault.TYPE, EaFault.CODEC, (fault, ctx) -> accept(ctx.player().level(), fault));
    }

    void broadcast(ServerLevel level, Vec3 audienceCenter) {
        for (var viewer : level.players()) {
            Vec3 near = audienceCenter;
            if (stage == Stage.RELEASE) {
                double along = Math.clamp(viewer.position().subtract(origin).dot(direction),0,EaRift.range(power()));
                near = origin.add(direction.scale(along));
            }
            if (viewer.position().distanceToSqr(near) < 256 * 256 && viewer.connection.hasChannel(TYPE))
                PacketDistributor.sendToPlayer(viewer, this);
        }
    }

    private record Hold(EaSignal signal, long refreshed) {}
    private static final Map<Integer, Hold> holds = new HashMap<>();
    private static final Map<Integer, EaSignal> recovering = new HashMap<>();
    private static final Map<Integer, Long> dismissed = new HashMap<>();
    private static final List<EaSignal> waves = new ArrayList<>();
    private static final List<EaImpact> impacts = new ArrayList<>();
    private static final List<EaHit> hits = new ArrayList<>();
    private static final List<EaFault> faults = new ArrayList<>();
    private static final List<EaFault> faultView = java.util.Collections.unmodifiableList(faults);
    private static Level clientLevel;

    public static void bind(Level level) {
        if (clientLevel == level) return;
        holds.clear();
        recovering.clear();
        waves.clear();
        impacts.clear();
        hits.clear();
        faults.clear();
        dismissed.clear();
        clientLevel = level;
    }

    public void receive(Level level) {
        bind(level);
        if (stage == Stage.HOLD) {
            if (dismissed.getOrDefault(actor, Long.MIN_VALUE) == started) return;
            dismissed.remove(actor);
            recovering.remove(actor);
            holds.put(actor, new Hold(this, level.getGameTime()));
        } else {
            holds.remove(actor);
            dismissed.remove(actor);
            if (stage == Stage.RELEASE) {
                recovering.put(actor, this);
                if (!waves.contains(this)) waves.add(this);
            } else recovering.remove(actor);
        }
    }

    public static void dismissHold(Level level, int actor) {
        bind(level);
        Hold old = holds.remove(actor);
        recovering.remove(actor);
        if (old != null) dismissed.put(actor, old.signal.started);
    }

    public static void expire(Level level) {
        bind(level);
        if (level == null) return;
        long now = level.getGameTime();
        holds.values().removeIf(h -> now - h.refreshed > 65);
        recovering.values().removeIf(s -> now - s.started >= EaCast.RECOVERY_TICKS);
        waves.removeIf(s -> now - s.started - EaCast.IGNITION_TICKS >= EaRift.LIFETIME);
        impacts.removeIf(f -> now - f.started() >= EaImpact.LIFETIME);
        hits.removeIf(h -> now - h.started() >= EaHit.LIFETIME);
        faults.removeIf(f -> now - f.started() >= EaFault.LIFETIME);
    }

    public static EaSignal held(Level level, int actor) {
        bind(level);
        Hold hold = holds.get(actor);
        return hold == null ? null : hold.signal;
    }

    public static List<EaSignal> releases(Level level) {
        bind(level);
        return java.util.Collections.unmodifiableList(waves);
    }

    public static List<EaImpact> impacts(Level level) {
        bind(level);
        return java.util.Collections.unmodifiableList(impacts);
    }

    static void accept(Level level, EaImpact part) {
        bind(level);
        if (impacts.size() >= 128) impacts.removeFirst();
        impacts.add(part);
    }

    public static EaSignal latestRelease(Level level, int actor) {
        bind(level);
        return recovering.get(actor);
    }

    public static List<EaHit> hits(Level level) {
        bind(level);
        return java.util.Collections.unmodifiableList(hits);
    }

    static void accept(Level level, EaHit hit) {
        bind(level);
        if (hits.contains(hit)) return;
        if (hits.size() >= 96) hits.removeFirst();
        hits.add(hit);
    }

    public static List<EaFault> faults(Level level) {
        bind(level);
        return faultView;
    }

    static void accept(Level level, EaFault fault) {
        bind(level);
        if (faults.contains(fault)) return;
        if (faults.size() >= 256) faults.removeFirst();
        faults.add(fault);
    }
}
