package dev.cleavetime.avenger;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.avenger.EmberSignal.Beat;
import dev.cleavetime.avenger.EmberSignal.Line;
import dev.cleavetime.avenger.EmberSignal.Move;
import java.util.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.world.level.Level;

/** Visual state only. Retain the yaw and push-off of each real step, including for late observers. */
public record EmberCue(int actor, long start, long until, Move move, Beat beat, int broken,
                       float yaw, float pitch, List<Print> prints, List<Line> attacks, List<Vec3> contacts) implements CustomPacketPayload {
    public record Print(Vec3 from,Vec3 to,long tick,float yaw,boolean shortStep) {}
    static final Type<EmberCue> TYPE=new Type<>(CleaveTime.id("avenger_motion"));
    public static final StreamCodec<FriendlyByteBuf,EmberCue> CODEC=StreamCodec.of((b,v)->{
        b.writeVarInt(v.actor); b.writeLong(v.start); b.writeLong(v.until);
        b.writeEnum(v.move); b.writeEnum(v.beat); b.writeByte(v.broken);
        b.writeFloat(v.yaw); b.writeFloat(v.pitch);
        b.writeByte(v.prints.size());
        for (Print s:v.prints) {
            b.writeVec3(s.from); b.writeVec3(s.to); b.writeLong(s.tick);
            b.writeFloat(s.yaw); b.writeBoolean(s.shortStep);
        }
        b.writeByte(v.attacks.size());
        for (Line l:v.attacks) { b.writeVec3(l.from()); b.writeVec3(l.to()); }
        b.writeByte(v.contacts.size());
        for (Vec3 point:v.contacts) b.writeVec3(point);
    },b->{
        int actor=b.readVarInt();
        long start=b.readLong(), until=b.readLong();
        Move move=b.readEnum(Move.class);
        Beat beat=b.readEnum(Beat.class);
        int broken=b.readUnsignedByte();
        float yaw=b.readFloat(), pitch=b.readFloat();
        int count=b.readUnsignedByte();
        if (count>3) throw new IllegalArgumentException("Avenger step count");
        var steps=new ArrayList<Print>(count);
        for (int i=0;i<count;i++) steps.add(new Print(b.readVec3(),b.readVec3(),b.readLong(),b.readFloat(),b.readBoolean()));
        count=b.readUnsignedByte();
        if (count>(move==Move.RELEASE?EmberRelease.MAX_LINES:3)) throw new IllegalArgumentException("Avenger strike count");
        var lines=new ArrayList<Line>(count);
        for (int i=0;i<count;i++) lines.add(new Line(b.readVec3(),b.readVec3()));
        count=b.readUnsignedByte();
        if (count>(move==Move.RELEASE?EmberRelease.SHOWN:8)) throw new IllegalArgumentException("Avenger impact count");
        var points=new ArrayList<Vec3>(count);
        for (int i=0;i<count;i++) points.add(b.readVec3());
        return new EmberCue(actor,start,until,move,beat,broken,yaw,pitch,List.copyOf(steps),List.copyOf(lines),List.copyOf(points));
    });
    public Type<EmberCue> type() { return TYPE; }
    private static final Map<Integer,EmberCue> active=new HashMap<>();
    void receive(Level level) {
        EmberSignal.bind(level);
        active.put(actor,this);
    }
    static void clear() { active.clear(); }
    static void remove(int actor) { active.remove(actor); }
    static void expire(long now) { active.values().removeIf(v->now>=v.until); }
    public static EmberCue get(int actor) { return active.get(actor); }
    public static Collection<EmberCue> all() { return active.values(); }
    void send(ServerPlayer p) {
        for (var viewer:p.serverLevel().players()) {
            if ((viewer==p || viewer.distanceToSqr(p)<96*96) && viewer.connection.hasChannel(TYPE))
                PacketDistributor.sendToPlayer(viewer,this);
        }
    }
}
