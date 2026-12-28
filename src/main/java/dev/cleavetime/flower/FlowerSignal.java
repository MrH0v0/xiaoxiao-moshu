package dev.cleavetime.flower;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.flower.FlowerField.Bloom;
import java.util.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** The client supplies gestures only. Every visible cell and planting decision comes from the server. */
public record FlowerSignal(Stage stage, int actor, int serial, long start, Wildflower kind, List<Bloom> blooms)
        implements CustomPacketPayload {
    public enum Gesture { PRESS, PLANT, TAP, RELEASE, CANCEL }
    public enum Stage { HAND, PREVIEW, SHORT, FIELD, CROWN, STOP, WIND, STUDY, SETTLE }
    public record Input(Gesture gesture, int serial) implements CustomPacketPayload {
        private static final Type<Input> TYPE = new Type<>(CleaveTime.id("flower_input"));
        public static final StreamCodec<FriendlyByteBuf,Input> CODEC = StreamCodec.of(
                (b,v) -> { b.writeEnum(v.gesture); b.writeVarInt(v.serial); },
                b -> new Input(b.readEnum(Gesture.class),b.readVarInt()));
        @Override public Type<Input> type() { return TYPE; }
        public void send() { PacketDistributor.sendToServer(this); }
    }
    private static final Type<FlowerSignal> TYPE = new Type<>(CleaveTime.id("flower_field"));
    public static final StreamCodec<FriendlyByteBuf,FlowerSignal> CODEC = StreamCodec.of((b,s) -> {
        b.writeEnum(s.stage); b.writeVarInt(s.actor); b.writeVarInt(s.serial); b.writeVarLong(s.start); b.writeEnum(s.kind);
        b.writeCollection(s.blooms,(buf,v) -> {
            buf.writeBlockPos(v.at()); buf.writeEnum(v.kind()); buf.writeByte(v.delay()); buf.writeBoolean(v.plant());
            buf.writeBoolean(v.from()!=null);
            if (v.from()!=null) buf.writeBlockPos(v.from());
        });
    }, b -> new FlowerSignal(b.readEnum(Stage.class),b.readVarInt(),b.readVarInt(),b.readVarLong(),b.readEnum(Wildflower.class),
            b.readCollection(FriendlyByteBuf.limitValue(ArrayList::new,FlowerField.LIMIT),
                    buf -> new Bloom(buf.readBlockPos(),buf.readEnum(Wildflower.class),buf.readUnsignedByte(),
                            buf.readBoolean(),buf.readBoolean()?buf.readBlockPos():null))));
    @Override public Type<FlowerSignal> type() { return TYPE; }

    public static void register(PayloadRegistrar r) {
        r.playToServer(Input.TYPE,Input.CODEC,(v,ctx) -> FlowerSpell.input((ServerPlayer)ctx.player(),v));
        r.playToClient(TYPE,CODEC,(v,ctx) -> v.receive(ctx.player().level()));
    }

    public int lifetime() {
        return switch(stage) {
            case HAND, PREVIEW, WIND -> FlowerSpell.TIMEOUT;
            case FIELD -> 236;
            case SHORT, STUDY -> 64;
            case SETTLE -> 10;
            case CROWN -> 400;
            case STOP -> 0;
        };
    }

    private static Level world;
    private static final List<FlowerSignal> visible = new ArrayList<>();
    private static final Map<Integer,Long> intake = new HashMap<>();

    public static void clear() { world=null; visible.clear(); intake.clear(); }

    public static List<FlowerSignal> on(Level level) {
        if (level!=world) return List.of();
        return visible;
    }

    public static void expire(Level level) {
        if (level==world) {
            visible.removeIf(s -> level.getGameTime()-s.start>=s.lifetime());
            intake.values().removeIf(t -> level.getGameTime()-t > FlowerSpell.TIMEOUT+40);
        }
    }

    public boolean hand() { return stage==Stage.HAND || stage==Stage.PREVIEW || stage==Stage.WIND; }
    public boolean brief() { return stage==Stage.SHORT || stage==Stage.STUDY; }
    public long intakeStart() {
        // A bystander who missed PRESS still saw a committed long cast. Its load
        // cannot be shorter than the server's readiness window.
        long fallback=stage==Stage.PREVIEW || stage==Stage.FIELD?start-FlowerSpell.READY:start;
        return intake.getOrDefault(actor,fallback);
    }

    public void receive(Level level) {
        if (level!=world) { clear(); world=level; }
        if (stage==Stage.HAND || stage==Stage.WIND) intake.put(actor,start);
        boolean dropped=visible.removeIf(s -> s.actor==actor && (s.hand() || s.stage==stage
                || s.stage==Stage.SETTLE || hand() && s.brief()));
        // A crown acknowledgement already consumed the hand. Only fade an interrupted hold.
        if (stage==Stage.STOP && !dropped) return;
        if (visible.size()>=96) visible.removeFirst();
        visible.add(stage==Stage.STOP ? new FlowerSignal(Stage.SETTLE,actor,serial,start,kind,List.of()) : this);
    }

    void show(ServerPlayer caster) {
        for (var p:caster.serverLevel().players()) {
            if ((p==caster || stage!=Stage.PREVIEW && p.distanceToSqr(caster)<64*64) && p.connection.hasChannel(TYPE))
                PacketDistributor.sendToPlayer(p,this);
        }
    }
}
