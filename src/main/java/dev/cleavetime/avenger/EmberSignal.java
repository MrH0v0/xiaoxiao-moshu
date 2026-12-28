package dev.cleavetime.avenger;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.net.SpellNet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Inputs carry no coordinates or targets. The server issues a fresh ticket after each decision. */
public record EmberSignal(int actor, long ticket, long tick, int sparks, long refill, long until,
                          int restraints, Beat beat, List<Line> lines) implements CustomPacketPayload {
    public enum Move { STEP, SHORT, ESCAPE, GATHER, SWEEP, RELEASE }
    public enum Beat { STATE, DASH, BREAK, DRAW, PUNCH, CLEAR }
    public record Line(Vec3 from, Vec3 to) {}
    public static final int LOCK = 1, STOP = 2;
    public record Input(long ticket, int slot, Move move, int forward, int right, long tick,
                        float yaw, float pitch) implements CustomPacketPayload {
        public static final Type<Input> TYPE = new Type<>(CleaveTime.id("avenger_input"));
        public static final StreamCodec<FriendlyByteBuf,Input> CODEC = StreamCodec.of((b,v) -> {
            b.writeLong(v.ticket); b.writeByte(v.slot); b.writeEnum(v.move);
            b.writeByte(v.forward); b.writeByte(v.right);
            b.writeLong(v.tick); b.writeFloat(v.yaw); b.writeFloat(v.pitch);
        }, b -> new Input(b.readLong(),b.readByte(),b.readEnum(Move.class),b.readByte(),b.readByte(),
                b.readLong(),b.readFloat(),b.readFloat()));
        @Override public Type<Input> type() { return TYPE; }
        public void send() { PacketDistributor.sendToServer(this); }
    }
    public static final Type<EmberSignal> TYPE = new Type<>(CleaveTime.id("avenger_embers"));
    public static final StreamCodec<FriendlyByteBuf,EmberSignal> CODEC = StreamCodec.of((b,v) -> {
        b.writeInt(v.actor); b.writeLong(v.ticket); b.writeLong(v.tick); b.writeByte(v.sparks);
        b.writeLong(v.refill); b.writeLong(v.until); b.writeByte(v.restraints); b.writeEnum(v.beat);
        b.writeByte(v.lines.size());
        for (Line line : v.lines) { b.writeVec3(line.from); b.writeVec3(line.to); }
    }, b -> {
        int actor=b.readInt(); long ticket=b.readLong(), tick=b.readLong();
        int sparks=b.readUnsignedByte(); long refill=b.readLong(), until=b.readLong();
        int restraints=b.readUnsignedByte(); Beat beat=b.readEnum(Beat.class);
        int count=b.readUnsignedByte();
        if (count>3 || sparks>3) throw new IllegalArgumentException("Invalid ember count");
        var lines=new ArrayList<Line>(count);
        for (int i=0;i<count;i++) lines.add(new Line(b.readVec3(),b.readVec3()));
        return new EmberSignal(actor,ticket,tick,sparks,refill,until,restraints,beat,List.copyOf(lines));
    });
    @Override public Type<EmberSignal> type() { return TYPE; }
    public static void register(PayloadRegistrar r) {
        r.playToClient(EmberCue.TYPE,EmberCue.CODEC,(v,ctx) -> v.receive(ctx.player().level()));
        r.playToServer(Input.TYPE,Input.CODEC,(v,ctx) -> SpellNet.avenger((ServerPlayer)ctx.player(),v));
        r.playToClient(TYPE,CODEC,(v,ctx) -> v.receive(ctx.player().level()));
    }
    void send(ServerPlayer p) {
        if (p.connection.hasChannel(TYPE)) PacketDistributor.sendToPlayer(p,this);
        if (beat==Beat.STATE) return;
        for (var viewer:p.serverLevel().players()) {
            if (viewer!=p && viewer.distanceToSqr(p)<96*96 && viewer.connection.hasChannel(TYPE))
                PacketDistributor.sendToPlayer(viewer,this);
        }
    }

    private static Level world;
    private static final Map<Integer,EmberSignal> states=new HashMap<>(), effects=new HashMap<>();
    public static void bind(Level level) {
        if (world!=level) { world=level; states.clear(); effects.clear(); EmberCue.clear(); }
    }
    private void receive(Level level) {
        bind(level);
        var old=states.get(actor);
        if (old!=null && old.tick>tick) return;
        states.put(actor,this);
        if (beat==Beat.CLEAR) { effects.remove(actor); EmberCue.remove(actor); }
        else if (beat!=Beat.STATE) effects.put(actor,this);
    }
    public static EmberSignal state(int id) { return states.get(id); }
    public static EmberSignal effect(int id) { return effects.get(id); }
    public static Iterable<EmberSignal> effects() { return effects.values(); }
    public static void expire(Level level, int local) {
        bind(level);
        long now=level.getGameTime();
        EmberCue.expire(now);
        effects.values().removeIf(v -> now>=v.until);
        states.values().removeIf(v -> v.actor!=local && now-v.tick>64);
    }
}
