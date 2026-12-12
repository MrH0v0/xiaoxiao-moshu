package dev.cleavetime.vault;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.vault.VaultPattern.Shot;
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

/** A release commits world coordinates once. Only actual contacts need a subsequent update. */
public record VaultSignal(int actor, long opened, long stamp, Stage stage, List<Shot> shots,
                          Horizon horizon) implements CustomPacketPayload {
    /** Only full release needs the caster's horizontal basis after the player has turned away. */
    public record Horizon(Vec3 eye, Vec3 right, Vec3 aim) {
        public Vec3 forward() { return new Vec3(right.z,0,-right.x); }
    }

    public VaultSignal(int actor,long opened,long stamp,Stage stage,List<Shot> shots) {
        this(actor,opened,stamp,stage,shots,null);
    }

    public VaultSignal {
        if ((stage==Stage.RELEASE_SKY)!=(horizon!=null)) throw new IllegalArgumentException("vault horizon");
    }

    public enum Stage { OPEN, FLANK, SALVO, CANCEL, DISMISS, AIM_CHAIN, AIM_SKY, RELEASE_SKY, WITHDRAW }
    public boolean canopy() { return stage==Stage.AIM_SKY || stage==Stage.RELEASE_SKY; }
    public enum Surface { BLOCK, BODY, SHIELD, END }

    /** A flank shot is attached to this cast until its own launch tick. */
    public boolean primedFlank(int owner, long start, long now) {
        return stage == Stage.FLANK && actor == owner && opened == start && !shots.isEmpty()
                && now < stamp + shots.getFirst().delay();
    }
    public record Hit(int slot, Vec3 position, Vec3 normal, Surface surface) {}
    public record Contacts(int actor, long stamp, long when, List<Hit> hits) implements CustomPacketPayload {
        private static final Type<Contacts> TYPE = new Type<>(CleaveTime.id("vault_contact"));
        @Override public Type<Contacts> type() { return TYPE; }
        public void broadcast(ServerLevel level, Vec3 origin) { send(level, origin, this); }
    }

    /** Anchors stay in world space. The target id supplies the moving end between updates. */
    public record Tether(int owner, int target, long start, long end, Vec3 center, int mask, List<Vec3> anchors)
            implements CustomPacketPayload {
        // Keep the original two leading and four surrounding gate identities even
        // when a wall removes a gate from the transmitted anchor list.
        public Tether {
            if ((mask & ~63)!=0 || anchors.size()<2 || Integer.bitCount(mask)!=anchors.size())
                throw new IllegalArgumentException("chain anchor mask");
        }
        private static final Type<Tether> TYPE = new Type<>(CleaveTime.id("vault_chain"));
        @Override public Type<Tether> type() { return TYPE; }
        public void broadcast(ServerLevel level) { send(level, center, this); }
        public Tether until(long tick) { return new Tether(owner,target,start,tick,center,mask,anchors); }
        public static final StreamCodec<FriendlyByteBuf,Tether> CODEC=StreamCodec.of((buf,v)->{
            buf.writeVarInt(v.owner).writeVarInt(v.target).writeVarLong(v.start).writeVarLong(v.end);
            buf.writeVec3(v.center);
            buf.writeByte(v.mask);
            buf.writeCollection(v.anchors,(b,p)->b.writeVec3(p));
        },b->new Tether(b.readVarInt(),b.readVarInt(),b.readVarLong(),b.readVarLong(),
                b.readVec3(),b.readUnsignedByte(),List.copyOf(b.readList(buf->buf.readVec3()))));
    }

    private static final Type<VaultSignal> TYPE = new Type<>(CleaveTime.id("vault"));
    @Override public Type<VaultSignal> type() { return TYPE; }
    public void broadcast(ServerLevel level, Vec3 origin) { send(level, origin, this); }

    private static void send(ServerLevel level, Vec3 origin, CustomPacketPayload packet) {
        for (var viewer : level.players()) if (viewer.position().distanceToSqr(origin) < 168*168
                && viewer.connection.hasChannel(packet.type())) PacketDistributor.sendToPlayer(viewer, packet);
    }

    public static final StreamCodec<FriendlyByteBuf, VaultSignal> CODEC = StreamCodec.of((b, v) -> {
        b.writeVarInt(v.actor).writeVarLong(v.opened).writeVarLong(v.stamp).writeEnum(v.stage);
        b.writeCollection(v.shots, (buf, s) -> {
            buf.writeVarInt(s.slot());
            buf.writeVec3(s.gate());
            buf.writeVec3(s.axis());
            buf.writeByte(s.delay());
        });
        if (v.horizon!=null) {
            b.writeVec3(v.horizon.eye);
            b.writeVec3(v.horizon.right);
            b.writeVec3(v.horizon.aim);
        }
    }, b -> {
        int owner=b.readVarInt();
        long opened=b.readVarLong(), stamp=b.readVarLong();
        var stage=b.readEnum(Stage.class);
        var shots=b.readList(buf -> new Shot(buf.readVarInt(),buf.readVec3(),buf.readVec3(),buf.readUnsignedByte()));
        Horizon sky=stage==Stage.RELEASE_SKY ? new Horizon(b.readVec3(),b.readVec3(),b.readVec3()) : null;
        return new VaultSignal(owner,opened,stamp,stage,shots,sky);
    });
    public static final StreamCodec<FriendlyByteBuf, Contacts> HIT_CODEC = StreamCodec.of((b, v) -> {
        b.writeVarInt(v.actor).writeVarLong(v.stamp).writeVarLong(v.when);
        b.writeCollection(v.hits, (buf, h) -> {
            buf.writeVarInt(h.slot);
            buf.writeVec3(h.position);
            buf.writeVec3(h.normal);
            buf.writeEnum(h.surface);
        });
    }, b -> new Contacts(b.readVarInt(), b.readVarLong(), b.readVarLong(),
            b.readList(buf -> new Hit(buf.readVarInt(), buf.readVec3(), buf.readVec3(), buf.readEnum(Surface.class)))));

    public static void register(PayloadRegistrar registrar) {
        registrar.playToClient(TYPE, CODEC, (v, ctx) -> receive(ctx.player().level(), v));
        registrar.playToClient(Tether.TYPE,Tether.CODEC,(v,ctx)->{
            bind(ctx.player().level());
            tethers.put(v.owner,v);
        });
        registrar.playToClient(Contacts.TYPE, HIT_CODEC, (v, ctx) -> {
            bind(ctx.player().level());
            for (var h : v.hits) impacts.put(new Key(v.actor, v.stamp, h.slot), new Impact(v.when, h));
        });
    }

    public record Impact(long when, Hit hit) {}
    private record Key(int actor, long stamp, int slot) {}
    private static Level world;
    private static final Map<Integer, VaultSignal> held = new HashMap<>();
    private static final Map<Integer,Tether> tethers=new HashMap<>();
    public static Iterable<Tether> tethers() { return tethers.values(); }
    public static Tether tether(int owner) { return tethers.get(owner); }
    private static final List<VaultSignal> waves = new ArrayList<>();
    private static final Map<Key, Impact> impacts = new HashMap<>();

    public static void bind(Level level) {
        if (world == level) return;
        world = level;
        waves.clear();
        held.clear();
        tethers.clear();
        impacts.clear();
    }

    private static void receive(Level level, VaultSignal v) {
        bind(level);
        if (v.stage == Stage.DISMISS) {
            held.remove(v.actor);
            waves.removeIf(w -> w.actor == v.actor);
            impacts.keySet().removeIf(k -> k.actor == v.actor);
            return;
        }
        if (v.stage == Stage.WITHDRAW) {
            held.remove(v.actor);
            return;
        }
        if (v.stage == Stage.OPEN || v.stage == Stage.AIM_CHAIN || v.stage == Stage.AIM_SKY) {
            held.put(v.actor, v);
            return;
        }
        if (v.stage == Stage.CANCEL) waves.removeIf(w -> w.primedFlank(v.actor, v.opened, v.stamp));
        if (v.stage != Stage.FLANK) held.remove(v.actor);
        waves.add(v);
    }

    public static void expire(Level level) {
        bind(level);
        if (level == null) return;
        long t = level.getGameTime();
        held.values().removeIf(v -> t-v.stamp > 36);
        tethers.values().removeIf(v -> t-v.end > 6);
        waves.removeIf(v -> t-v.stamp > (v.canopy()?105:71));
        impacts.keySet().removeIf(k -> t-k.stamp > (k.slot>=VaultPattern.SKY_FIRST?105:71));
    }

    public static VaultSignal held(int actor) { return held.get(actor); }
    public static Iterable<VaultSignal> banks() { return held.values(); }
    public static List<VaultSignal> waves() { return waves; }
    public Impact impact(int slot) { return impacts.get(new Key(actor, stamp, slot)); }
}
