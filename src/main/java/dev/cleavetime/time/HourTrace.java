package dev.cleavetime.time;

import dev.cleavetime.CleaveTime;
import java.util.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public record HourTrace(int hour,int subject,long start,int duration,List<Vec3> path) implements CustomPacketPayload {
    private static final Type<HourTrace> TYPE=new Type<>(CleaveTime.id("hour_trace"));
    private static final StreamCodec<FriendlyByteBuf,HourTrace> CODEC=StreamCodec.of((b,v)->{
        b.writeByte(v.hour); b.writeVarInt(v.subject); b.writeVarLong(v.start); b.writeVarInt(v.duration);
        b.writeCollection(v.path,FriendlyByteBuf::writeVec3);
    },b->new HourTrace(b.readUnsignedByte(),b.readVarInt(),b.readVarLong(),b.readVarInt(),
            b.readCollection(FriendlyByteBuf.limitValue(ArrayList::new,96),FriendlyByteBuf::readVec3)));
    private record Active(Level level,List<HourTrace> traces) {}
    private static Active client;
    // For VI a negative subject is the arrival burst, paired with the same owner's original mark.
    public int doorOwner() { return subject < 0 ? -2-subject : subject; }
    public Type<HourTrace> type() { return TYPE; }
    public static void register(PayloadRegistrar r) {
        r.playToClient(TYPE,CODEC,(v,ctx)->{
            var l=ctx.player().level();
            if(client==null || client.level!=l) client=new Active(l,new ArrayList<>());
            var traces=client.traces;
            traces.removeIf(t->l.getGameTime()>=t.start+t.duration);
            // A new door supersedes this player's brief afterimage, even on a rapid recast.
            if (v.hour==6) traces.removeIf(t->t.hour==6 && t.doorOwner()==v.doorOwner());
            if(v.duration==0) {
                traces.removeIf(t->t.hour==v.hour && t.subject==v.subject);
                return;
            }
            if(traces.size()>=128) traces.removeFirst();
            traces.add(v);
        });
    }
    public static List<HourTrace> on(Level l) { return client!=null && client.level==l?client.traces:List.of(); }
    public static void clearClient() { client=null; }
    public static void expire(Level l) {
        if(client!=null && client.level==l) client.traces.removeIf(t->l.getGameTime()>=t.start+t.duration);
    }
    public static void show(ServerLevel l,int h,int subject,int duration,List<Vec3> path) {
        if(path.isEmpty()) return;
        var trace=new HourTrace(h,subject,l.getGameTime(),duration,List.copyOf(path.subList(0,Math.min(96,path.size()))));
        for(var p:l.players()) if(p.distanceToSqr(path.getFirst())<128*128 && p.connection.hasChannel(TYPE))
            PacketDistributor.sendToPlayer(p,trace);
    }
}
