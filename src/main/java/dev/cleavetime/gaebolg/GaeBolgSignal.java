package dev.cleavetime.gaebolg;

import dev.cleavetime.CleaveTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/** A warning followed by one verdict. Only the server supplies target, time and geometry. */
public record GaeBolgSignal(long id, int actor, int target, long opened, long tick,
                            Result result, Vec3 grip, Vec3 point) implements CustomPacketPayload {
    // Keep the original six wire ordinals. DRAW with no entity is the raised javelin.
    public enum Result { DRAW, HIT, MISS, WARD, LUCK, RESIST, HURL, REND, BURST, PARRY, FADE, SHATTER }
    public static final int FREE_AIM=-1, WINDUP=3, RANGE=30;
    public static final double SPEED=3.0, BLAST=8.0;
    // A throw has no entity target. Use its existing negative sentinel space to carry the
    // number of stored ticks, so every contact has the same power even after a late join.
    public static int throwTag(long held) {
        return FREE_AIM-(int)Math.clamp(held-GaeBolg.READY,0L,GaeBolgCharge.FULL-GaeBolg.READY);
    }
    public boolean thrown() { return target<=FREE_AIM; }
    public int storedTicks() {
        return (int)Math.clamp((long)FREE_AIM-target,0L,GaeBolgCharge.FULL-GaeBolg.READY);
    }
    public double power() { return GaeBolgCharge.power(GaeBolg.READY+storedTicks()); }
    public boolean flying() { return result==Result.HURL || result==Result.REND; }
    public static final Type<GaeBolgSignal> TYPE = new Type<>(CleaveTime.id("gae_bolg"));
    public static final StreamCodec<FriendlyByteBuf, GaeBolgSignal> CODEC = StreamCodec.of((b,s) -> {
        b.writeVarLong(s.id);
        b.writeVarInt(s.actor);
        b.writeVarInt(s.target);
        b.writeVarLong(s.opened);
        b.writeVarLong(s.tick);
        b.writeEnum(s.result);
        b.writeVec3(s.grip);
        b.writeVec3(s.point);
    }, b -> new GaeBolgSignal(b.readVarLong(),b.readVarInt(),b.readVarInt(),b.readVarLong(),
            b.readVarLong(),b.readEnum(Result.class),b.readVec3(),b.readVec3()));
    @Override public Type<GaeBolgSignal> type() { return TYPE; }

    public record Confirm(long id) implements CustomPacketPayload {
        public static final Type<Confirm> TYPE = new Type<>(CleaveTime.id("gae_bolg_confirm"));
        public static final StreamCodec<FriendlyByteBuf,Confirm> CODEC = StreamCodec.of(
                (b,c) -> b.writeVarLong(c.id), b -> new Confirm(b.readVarLong()));
        @Override public Type<Confirm> type() { return TYPE; }
    }

    void broadcast(ServerLevel level) {
        for (var p:level.players()) {
            if ((p.getId()==actor || p.getId()==target || p.distanceToSqr(grip)<=48*48
                    || thrown() && result!=Result.DRAW && p.distanceToSqr(point)<=48*48)
                    && p.connection!=null && p.connection.hasChannel(TYPE))
                PacketDistributor.sendToPlayer(p,this);
        }
    }

    // Client main thread only. Keep a finished cast through its cooldown for late/duplicate packets.
    private static final Map<Integer,GaeBolgSignal> views = new HashMap<>();
    // A long draw can outlast the original cooldown. A new draw must not swallow the
    // previous airborne spear or its impact. The hands still follow only the newest id.
    private static final Map<Long,GaeBolgSignal> live = new HashMap<>();
    private static Level world;
    public void receive(Level level) {
        if (world!=level) { clear(); world=level; }
        // A rescue is independent of the caster's hand pose, flight and return.
        // It may reach the observer before HIT, or after BURST and a newer draw.
        if (result==Result.SHATTER) {
            if (!thrown() && !expired(level)) live.putIfAbsent(id,this);
            return;
        }
        var current=views.get(actor);
        var old=live.get(id);
        if (current!=null && current.id>id && (old==null || !old.flying())) return;
        if (old!=null) {
            if (old.actor!=actor || old.thrown()!=thrown() || tick<old.tick) return;
            if (result==Result.DRAW && (old.result!=Result.DRAW || !thrown() || tick==old.tick)) return;
            if (old.result!=Result.DRAW && (!old.flying() || tick==old.tick || target!=old.target)) return;
        }
        if (current==null || current.id<=id) {
            if (current!=null && current.id<id && current.result==Result.DRAW) live.remove(current.id);
            views.put(actor,this);
        }
        live.put(id,this);
    }
    public static GaeBolgSignal of(Player p) { return p.level()==world ? views.get(p.getId()) : null; }
    public static Collection<GaeBolgSignal> in(Level level) {
        return level==world ? live.values() : java.util.List.of();
    }
    public static boolean expired(Level level,long opened) {
        return level.getGameTime()-opened>=GaeBolg.COOLDOWN+4;
    }
    public boolean expired(Level level) {
        return expired(level,opened) && (!thrown() || level.getGameTime()-tick>GaeBolg.COOLDOWN);
    }
    public static void expire(Level level) {
        if (world!=level) clear();
        else {
            live.values().removeIf(s -> s.expired(level));
            views.values().removeIf(s -> !live.containsKey(s.id));
        }
    }
    public static void clear() { world=null; views.clear(); live.clear(); }
}
