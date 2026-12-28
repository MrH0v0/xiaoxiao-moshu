package dev.cleavetime.vault;

import dev.cleavetime.CleaveTime;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Visual acknowledgements only. No inventory data or client-to-server requests. */
public record VaultGesture(int actor,long stamp,Kind kind,VaultTreasure weapon,Vec3 center,Vec3 vector)
        implements CustomPacketPayload {
    public enum Kind { DRAW, STOW, STRIKE, HAND, MARK, BREAK, CONTACT, STOW_OFFHAND }
    private static final Type<VaultGesture> TYPE=new Type<>(CleaveTime.id("vault_gesture"));
    @Override public Type<VaultGesture> type() { return TYPE; }
    static final StreamCodec<FriendlyByteBuf,VaultGesture> CODEC=StreamCodec.of((b,v)->{
        b.writeVarInt(v.actor).writeVarLong(v.stamp).writeEnum(v.kind);
        b.writeResourceLocation(v.weapon.id());
        if (v.effect()) { b.writeVec3(v.center); b.writeVec3(v.vector); }
    },b->{
        int id=b.readVarInt();
        long time=b.readVarLong();
        Kind action=b.readEnum(Kind.class);
        VaultTreasure w=VaultTreasure.byId(b.readResourceLocation());
        boolean effect=effect(action);
        return new VaultGesture(id,time,action,w,effect?b.readVec3():Vec3.ZERO,effect?b.readVec3():Vec3.ZERO);
    });

    private static boolean effect(Kind k) { return k==Kind.HAND || k==Kind.MARK || k==Kind.BREAK || k==Kind.CONTACT; }
    boolean effect() { return effect(kind); }
    public static void move(ServerPlayer actor,Kind kind,VaultTreasure w) {
        var level=actor.serverLevel();
        VaultSignal.send(level,actor.position(),new VaultGesture(actor.getId(),level.getGameTime(),kind,w,Vec3.ZERO,Vec3.ZERO));
    }
    public static void contact(ServerPlayer attacker,LivingEntity target,VaultTreasure weapon) {
        // Sample the near face of the actual victim before knockback moves it away.
        var box=target.getBoundingBox();
        Vec3 source=attacker.getEyePosition().add(0,-.36,0);
        Vec3 center=box.getCenter().add(0,.15*box.getYsize(),0);
        Vec3 point=box.clip(source,center).orElse(center);
        mark(attacker.serverLevel(),attacker,Kind.CONTACT,weapon,point,center.subtract(source).normalize());
    }
    static void mark(ServerLevel level,LivingEntity who,Kind kind,VaultTreasure w,Vec3 point,Vec3 vector) {
        VaultSignal.send(level,point,new VaultGesture(who.getId(),level.getGameTime(),kind,w,point,vector));
    }

    private static final Map<Integer,VaultGesture> actors=new HashMap<>();
    private static final ArrayDeque<VaultGesture> marks=new ArrayDeque<>();
    public static void register(PayloadRegistrar registrar) {
        registrar.playToClient(TYPE,CODEC,(v,ctx)->receive(ctx.player().level(),v));
    }
    static void receive(Level level,VaultGesture v) {
        VaultSignal.bind(level);
        if (v.weapon==null) return;
        // Keep the complete gesture visible across latency and a client clock correction.
        long t=level.getGameTime();
        var local=new VaultGesture(v.actor,Math.clamp(v.stamp,t-1,t),v.kind,v.weapon,v.center,v.vector);
        if (v.effect()) {
            if (marks.size()>=24) marks.removeFirst();
            marks.addLast(local);
        } else actors.put(v.actor,local);
    }
    static void clear() { actors.clear(); marks.clear(); }
    static void expire(long now) {
        actors.values().removeIf(v->now-v.stamp>16 || v.stamp>now+1);
        marks.removeIf(v->now-v.stamp>22 || v.stamp>now+1);
    }
    public static VaultGesture active(int id) { return actors.get(id); }
    public static Iterable<VaultGesture> marks() { return marks; }
    public static boolean hasMarks() { return !marks.isEmpty(); }
}
