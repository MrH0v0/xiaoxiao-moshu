package dev.cleavetime.vault;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.vault.VaultPattern.Frame;
import dev.cleavetime.vault.VaultPattern.Shot;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
                          Horizon horizon, Anchor anchor, VaultTreasure featured) implements CustomPacketPayload {
    public VaultSignal(int actor,long opened,long stamp,Stage stage,List<Shot> shots,Horizon horizon,Anchor anchor) {
        this(actor,opened,stamp,stage,shots,horizon,anchor,null);
    }

    /** No promotion when geometry clips the head gate. The flanks never qualify. */
    public VaultTreasure feature(int slot) {
        return slot == (canopy() ? VaultPattern.SKY_FIRST : 0) ? featured : null;
    }
    public record Anchor(Vec3 feet, boolean queued) {
        public double remaining(Vec3 position) {
            return Math.max(0,VaultPattern.STATION_RANGE-position.distanceTo(feet));
        }
    }

    public VaultSignal(int actor,long opened,long stamp,Stage stage,List<Shot> shots,Horizon horizon) {
        this(actor,opened,stamp,stage,shots,horizon,null);
    }
    /** The server selects the clear slots. Their geometry is deterministic in this frozen frame. */
    public record Horizon(Frame frame, Vec3 aim) {
        public Vec3 eye() { return frame.eye(); }
        public Vec3 right() { return frame.right(); }
        public Vec3 forward() { return new Vec3(right().z,0,-right().x); }
    }

    public VaultSignal(int actor,long opened,long stamp,Stage stage,List<Shot> shots) {
        this(actor,opened,stamp,stage,shots,null);
    }

    public VaultSignal {
        if (stage.hasFrame()!=(horizon!=null)) throw new IllegalArgumentException("vault horizon");
        if (stage.hasAnchor()!=(anchor!=null)) throw new IllegalArgumentException("vault anchor");
    }

    public enum Stage {
        OPEN, FLANK, SALVO, CANCEL, DISMISS, AIM_CHAIN, AIM_SKY, RELEASE_SKY, WITHDRAW,
        PARK, PARK_SKY, FIRE, FIRE_SKY, UNPARK, PULSE;
        boolean hasAnchor() { return parked() || this==PULSE; }
        public boolean parked() { return this==PARK || this==PARK_SKY; }
        public boolean detached() { return this==FIRE || this==FIRE_SKY; }
        boolean hasFrame() { return this==RELEASE_SKY || this==PARK_SKY || this==FIRE_SKY; }
    }
    public boolean canopy() { return stage==Stage.AIM_SKY || stage.hasFrame(); }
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

    static void send(ServerLevel level, Vec3 origin, CustomPacketPayload packet) {
        for (var viewer : level.players()) if (viewer.position().distanceToSqr(origin) < 168*168
                && viewer.connection.hasChannel(packet.type())) PacketDistributor.sendToPlayer(viewer, packet);
    }

    // The sender remembers only entity ids, never player objects. A new viewer receives
    // the complete frozen frame. Established viewers reuse their immutable shot lists.
    void syncStation(ServerLevel level,Vec3 eye,Set<Integer> viewers) {
        var pulse=new VaultSignal(actor,opened,stamp,Stage.PULSE,List.of(),null,anchor);
        var present=new java.util.HashSet<Integer>();
        for (var viewer:level.players()) {
            if (viewer.position().distanceToSqr(eye)>=168*168 || !viewer.connection.hasChannel(TYPE)) continue;
            int id=viewer.getId();
            present.add(id);
            PacketDistributor.sendToPlayer(viewer,viewers.contains(id) ? pulse : this);
        }
        viewers.retainAll(present);
        viewers.addAll(present);
    }

    public VaultSignal refresh(VaultSignal update) {
        if (update.stage!=Stage.PULSE || !stage.parked() || actor!=update.actor
                || opened!=update.opened || update.stamp<stamp) return this;
        return new VaultSignal(actor,opened,update.stamp,stage,shots,horizon,update.anchor,featured);
    }

    public static final StreamCodec<FriendlyByteBuf, VaultSignal> CODEC = StreamCodec.of((b, v) -> {
        b.writeVarInt(v.actor).writeVarLong(v.opened).writeVarLong(v.stamp).writeEnum(v.stage);
        if (v.anchor!=null) {
            b.writeVec3(v.anchor.feet);
            b.writeBoolean(v.anchor.queued);
            if (v.stage==Stage.PULSE) return;
        }
        b.writeBoolean(v.featured!=null);
        if (v.featured!=null) b.writeResourceLocation(v.featured.id());
        if (v.horizon!=null) {
            var f=v.horizon.frame;
            b.writeVec3(f.eye());
            b.writeVec3(f.forward());
            b.writeVec3(f.right());
            b.writeVec3(f.up());
            b.writeBoolean(f.hand()==1);
            b.writeVec3(v.horizon.aim);
            b.writeCollection(v.shots,(buf,s)->buf.writeVarInt(s.slot()));
            return;
        }
        b.writeCollection(v.shots, (buf, s) -> {
            buf.writeVarInt(s.slot());
            buf.writeVec3(s.gate());
            buf.writeVec3(s.axis());
            buf.writeByte(s.delay());
        });
    }, b -> {
        int owner=b.readVarInt();
        long opened=b.readVarLong(), stamp=b.readVarLong();
        var stage=b.readEnum(Stage.class);
        Anchor anchor=stage.hasAnchor()?new Anchor(b.readVec3(),b.readBoolean()):null;
        if (stage==Stage.PULSE) return new VaultSignal(owner,opened,stamp,stage,List.of(),null,anchor);
        var featured=b.readBoolean()?VaultTreasure.byId(b.readResourceLocation()):null;
        if (stage.hasFrame()) {
            Frame f=new Frame(b.readVec3(),b.readVec3(),b.readVec3(),b.readVec3(),b.readBoolean()?1:-1);
            Vec3 aim=b.readVec3();
            var shots=b.readList(buf -> f.skyShot(buf.readVarInt(),aim));
            return new VaultSignal(owner,opened,stamp,stage,shots,new Horizon(f,aim),anchor,featured);
        }
        var shots=b.readList(buf -> new Shot(buf.readVarInt(),buf.readVec3(),buf.readVec3(),buf.readUnsignedByte()));
        return new VaultSignal(owner,opened,stamp,stage,shots,null,anchor,featured);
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
    private static final Map<Integer,VaultSignal> stations=new HashMap<>();
    private static final List<VaultSignal> retiring=new ArrayList<>();
    public static Iterable<VaultSignal> retiring() { return retiring; }
    public static VaultSignal station(int actor) { return stations.get(actor); }
    public static Iterable<VaultSignal> stations() { return stations.values(); }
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
        stations.clear();
        retiring.clear();
        tethers.clear();
        impacts.clear();
        VaultGesture.clear();
    }

    private static void receive(Level level, VaultSignal v) {
        bind(level);
        if (v.stage==Stage.PULSE) {
            stations.computeIfPresent(v.actor,(id,bank)->bank.refresh(v));
            return;
        }
        if (v.stage.parked()) {
            // Heartbeats let a later observer see a standing bank without restarting the opening.
            stations.put(v.actor,v);
            return;
        }
        if (v.stage.detached() || v.stage==Stage.UNPARK) {
            var bank=stations.remove(v.actor);
            if (v.stage==Stage.UNPARK && bank!=null && bank.opened==v.opened)
                retiring.add(new VaultSignal(v.actor,v.opened,v.stamp,bank.stage,bank.shots,bank.horizon,bank.anchor,bank.featured));
            if (v.stage.detached() && !v.shots.isEmpty()) waves.add(v);
            return;
        }
        if (v.stage == Stage.DISMISS) {
            stations.remove(v.actor);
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
        VaultGesture.expire(t);
        stations.values().removeIf(v -> t-v.stamp>50);
        retiring.removeIf(v -> t-v.stamp>6);
        held.values().removeIf(v -> t-v.stamp > 36);
        tethers.values().removeIf(v -> t-v.end > 6);
        waves.removeIf(v -> t-v.stamp > (v.canopy()?120:71));
        impacts.keySet().removeIf(k -> t-k.stamp > (k.slot>=VaultPattern.SKY_FIRST?120:71));
    }

    public static VaultSignal held(int actor) { return held.get(actor); }
    public static Iterable<VaultSignal> banks() { return held.values(); }
    public static List<VaultSignal> waves() { return waves; }
    public Impact impact(int slot) { return impacts.get(new Key(actor, stamp, slot)); }
}
