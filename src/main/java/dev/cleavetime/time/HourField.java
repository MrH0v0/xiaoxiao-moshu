package dev.cleavetime.time;

import dev.cleavetime.CleaveTime;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Spatial or single-body clock. Client and server use the same game-time beat. */
@EventBusSubscriber(modid="cleavetime")
public record HourField(UUID owner,int hour,int entity,Vec3 center,long opened,long end,int period)
        implements CustomPacketPayload {
    public static final int SMALL_RADIUS=5, COURT_RADIUS=16;
    private static final Map<Level,List<HourField>> FIELDS=Collections.synchronizedMap(new WeakHashMap<>());
    private static final Type<HourField> TYPE=new Type<>(CleaveTime.id("hour_field"));
    private static final StreamCodec<FriendlyByteBuf,HourField> CODEC=StreamCodec.of((b,v)->{
        b.writeUUID(v.owner); b.writeByte(v.hour); b.writeVarInt(v.entity); b.writeVec3(v.center);
        b.writeVarLong(v.opened); b.writeVarLong(v.end); b.writeByte(v.period);
    },b->new HourField(b.readUUID(),b.readUnsignedByte(),b.readVarInt(),b.readVec3(),b.readVarLong(),b.readVarLong(),b.readByte()));
    public Type<HourField> type() { return TYPE; }
    public static void register(PayloadRegistrar r) {
        r.playToClient(TYPE,CODEC,(v,ctx)->v.apply(ctx.player().level()));
    }
    public static HourField cast(ServerPlayer p,int hour,Entity target,Vec3 at,int duration,int period) {
        long now=p.level().getGameTime();
        // A self-centred slow field keeps its hourglass at the rim even after the caster walks away.
        int id=target!=null?target.getId():hour==2 && at.distanceToSqr(p.position())<1?-2:-1;
        var field=new HourField(p.getUUID(),hour,id,at,now,now+duration,period);
        field.broadcast(p.serverLevel());
        return field;
    }
    private void broadcast(ServerLevel l) {
        apply(l);
        for(var p:l.players()) if(p.connection.hasChannel(TYPE)) PacketDistributor.sendToPlayer(p,this);
    }
    private void apply(Level l) {
        var list=FIELDS.computeIfAbsent(l,k->new ArrayList<>());
        list.removeIf(f->(f.hour==hour && f.owner.equals(owner) && (hour!=5 || entity==f.entity)) || f.end<=l.getGameTime());
        if(end>l.getGameTime()) list.add(this);
    }
    public static void endCourt(ServerPlayer p) {
        for(var f:List.copyOf(in(p.level()))) if (f.hour==10 && f.owner.equals(p.getUUID()))
            f.stop(p.serverLevel());
    }
    void stop(ServerLevel l) {
        new HourField(owner,hour,entity,center,opened,0,0).broadcast(l);
    }
    public static List<HourField> in(Level l) { return FIELDS.getOrDefault(l,List.of()); }
    public static void syncTo(ServerPlayer p) {
        if(p.connection.hasChannel(TYPE)) for(var f:in(p.level()))
            if(f.end>p.level().getGameTime()) PacketDistributor.sendToPlayer(p,f);
    }
    public static void expire(Level l) {
        var list=FIELDS.get(l);
        if(list!=null) list.removeIf(f->f.end<=l.getGameTime());
        if (l instanceof ServerLevel && !freed.isEmpty()) freed.entrySet().removeIf(entry -> {
            var p=entry.getKey();
            if (p.isRemoved() || !p.isAlive()) return true;
            if (p.level()!=l) return false;
            entry.getValue().removeIf(f -> f.end<=l.getGameTime() || list==null || !list.contains(f));
            return entry.getValue().isEmpty();
        });
    }
    public static void unload(Level l) {
        FIELDS.remove(l);
        if (l instanceof ServerLevel) freed.keySet().removeIf(p -> p.level()==l);
    }
    private boolean contains(Vec3 p) {
        return (hour==2 || hour==10) && center.distanceToSqr(p) <= (hour==2?SMALL_RADIUS*SMALL_RADIUS:COURT_RADIUS*COURT_RADIUS);
    }
    private boolean affects(Entity e) {
        return entity>=0?e.getId()==entity:!owner.equals(e.getUUID()) && contains(e.position());
    }
    // Keep connection/player ticks running. Only motion and actual play inputs are held.
    // Use the field instance, so a second casting by the same owner never inherits an escape.
    private static final Map<ServerPlayer,Set<HourField>> freed = new WeakHashMap<>();

    private boolean holds(ServerPlayer p) {
        if (hour!=10 || end<=p.level().getGameTime() || !affects(p) || !p.isAlive() || p.isRemoved()
                || p.isCreative() || p.isSpectator() || freed.getOrDefault(p,Set.of()).contains(this)) return false;
        var caster=p.serverLevel().getPlayerByUUID(owner);
        return caster instanceof ServerPlayer s && s.isAlive() && !s.isSpectator()
                && !s.isAlliedTo(p) && !p.isAlliedTo(s) && s.canHarmPlayer(p);
    }

    public static boolean stopped(Player p) {
        if (p instanceof ServerPlayer s) {
            for (var f:in(s.level())) if (f.holds(s)) return true;
            return false;
        }
        var signal=dev.cleavetime.avenger.EmberSignal.state(p.getId());
        return signal!=null && (signal.restraints() & dev.cleavetime.avenger.EmberSignal.STOP)!=0;
    }

    public static void escape(ServerPlayer p) {
        for (var f:in(p.level())) if (f.holds(p))
            freed.computeIfAbsent(p, ignored -> Collections.newSetFromMap(new IdentityHashMap<>())).add(f);
    }
    public static void forget(ServerPlayer p) { freed.remove(p); }

    private static int period(Entity e) {
        if(e instanceof Player) return 1;
        int slow=1; boolean fast=false;
        for(var f:in(e.level())) {
            if(f.end<=e.level().getGameTime() || !f.affects(e)) continue;
            if(f.period==0) return 0;
            if(f.period<0) fast=true; else slow=Math.max(slow,f.period);
        }
        return slow>1?slow:fast?-1:1;
    }
    public static boolean skip(Entity e) {
        int pace=period(e);
        return pace==0 || pace>1 && e.level().getGameTime()%pace!=0;
    }
    @SubscribeEvent public static void secondBeat(EntityTickEvent.Post event) {
        Entity e=event.getEntity();
        if(!e.isRemoved() && period(e)<0) {
            e.tickCount++;
            e.tick();
        }
    }
    /** Delay already-queued block and fluid ticks until the local clock next opens. */
    public static int waitAt(ServerLevel l, BlockPos at) {
        long now=l.getGameTime(); int wait=0;
        for(var f:in(l)) if(f.end>now && f.contains(Vec3.atCenterOf(at))) {
            // X can end on a second cast. Recheck pending ticks instead of sleeping past release.
            long d=f.period==0?1:Math.min(f.end-now,Math.floorMod(-now,f.period));
            wait=Math.max(wait,(int)d);
        }
        return wait;
    }
    public static int scheduledDelay(ServerLevel l,BlockPos at,int vanillaDelay) {
        int delay=vanillaDelay; long now=l.getGameTime();
        for(var f:in(l)) if(f.end>now && f.contains(Vec3.atCenterOf(at))) {
            // Once the field expires the remainder of the scheduled delay runs at full speed.
            long left=f.end-now;
            long extra=f.period==0?0:Math.min((long)vanillaDelay*(f.period-1),left-left/f.period);
            delay=Math.max(delay,(int)Math.min(Integer.MAX_VALUE,vanillaDelay+extra));
        }
        return delay;
    }
}
