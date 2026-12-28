package dev.cleavetime.moon;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.net.MoonRiver;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** One snapshot per stream. Only the swimmer receives the next authoritative step. */
public record MoonSignal(int caster, long cast, Stage stage, long since, Vec3 source, int phase,
                         MoonPath path, boolean open, List<Rider> swimmers) implements CustomPacketPayload {
    public enum Stage { HOLD, RIVER, RAIN, END }
    public record Rider(int actor, long joined) {}
    public static final Type<MoonSignal> TYPE = new Type<>(CleaveTime.id("moon_river"));
    public static final StreamCodec<FriendlyByteBuf,MoonSignal> CODEC = StreamCodec.of((b,v)-> {
        b.writeVarInt(v.caster); b.writeLong(v.cast); b.writeEnum(v.stage); b.writeLong(v.since);
        b.writeVec3(v.source); b.writeByte(v.phase); b.writeVec3(v.path.start()); b.writeVec3(v.path.end());
        b.writeBoolean(v.open);
        b.writeCollection(v.swimmers,(buf,r)->{buf.writeVarInt(r.actor);buf.writeLong(r.joined);});
    }, b->new MoonSignal(b.readVarInt(),b.readLong(),b.readEnum(Stage.class),b.readLong(),b.readVec3(),
            b.readByte(),MoonPath.between(b.readVec3(),b.readVec3()),b.readBoolean(),
            b.readList(buf->new Rider(buf.readVarInt(),buf.readLong()))));
    public Type<MoonSignal> type() { return TYPE; }
    public Rider rider(int actor) {
        for (var r : swimmers) if (r.actor==actor) return r;
        return null;
    }
    /** Draw the lead fish by the rearmost swimmer, including when the caster has left. */
    public int guide(Level level) {
        int actor=-1;
        double last=Double.MAX_VALUE;
        for (var r:swimmers) {
            var p=level.getEntity(r.actor);
            if (p==null) continue;
            double progress=path.progress(p.position());
            if (progress<last) { actor=r.actor; last=progress; }
        }
        return actor;
    }
    public void show(ServerLevel level) {
        for (ServerPlayer p:level.players()) if (p.distanceToSqr(path.start())<96*96 && p.connection.hasChannel(TYPE))
            PacketDistributor.sendToPlayer(p,this);
    }
    public enum Command { JOIN, PADDLE, EXIT }
    public record Input(int caster, long cast, Command command, int forward, int left) implements CustomPacketPayload {
        public static final Type<Input> TYPE=new Type<>(CleaveTime.id("moon_paddle"));
        public static final StreamCodec<FriendlyByteBuf,Input> CODEC=StreamCodec.of((b,v)->{
            b.writeVarInt(v.caster); b.writeLong(v.cast); b.writeEnum(v.command);
            b.writeByte(v.forward); b.writeByte(v.left);
        },b->new Input(b.readVarInt(),b.readLong(),b.readEnum(Command.class),b.readByte(),b.readByte()));
        public Type<Input> type(){ return TYPE; }
    }
    public record Step(int caster, long cast, Vec3 at) implements CustomPacketPayload {
        public static final Type<Step> TYPE=new Type<>(CleaveTime.id("moon_step"));
        static final StreamCodec<FriendlyByteBuf,Step> CODEC=StreamCodec.of((b,v)->{
            b.writeVarInt(v.caster); b.writeLong(v.cast); b.writeVec3(v.at);
        },b->new Step(b.readVarInt(),b.readLong(),b.readVec3()));
        public Type<Step> type(){ return TYPE; }
        public void send(ServerPlayer p) {
            if (p.connection.hasChannel(TYPE)) PacketDistributor.sendToPlayer(p,this);
        }
    }
    public static void register(PayloadRegistrar registrar) {
        registrar.playToServer(Input.TYPE,Input.CODEC,(v,ctx)->MoonRiver.input((ServerPlayer)ctx.player(),v));
        registrar.playToClient(TYPE,CODEC,(v,ctx)->v.receive(ctx.player().level()));
        registrar.playToClient(Step.TYPE,Step.CODEC,(v,ctx)->{
            var s=on(ctx.player().level()).get(v.caster);
            if (s!=null && s.cast==v.cast && s.rider(ctx.player().getId())!=null) step=v;
        });
    }
    private static Level world;
    private static final Map<Integer,MoonSignal> rivers=new HashMap<>();
    private static Step step;
    public static Map<Integer,MoonSignal> on(Level l) {
        if (world!=l) { rivers.clear(); step=null; world=l; }
        return rivers;
    }
    private void receive(Level l) {
        var map=on(l);
        if (stage==Stage.END) map.remove(caster);
        else map.put(caster,this);
    }
    public static void expire(Level l) {
        on(l).values().removeIf(s->l.getGameTime()-s.since > switch(s.stage){
            case RAIN -> MoonPath.RAIN; case RIVER -> MoonPath.JOIN+MoonPath.SWIM+5; default -> 220;
        });
    }
    public static Vec3 step(MoonSignal s) {
        return step!=null && step.caster==s.caster && step.cast==s.cast ? step.at : null;
    }
}
