package dev.cleavetime.rhongo;

import dev.cleavetime.CleaveTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Absolute times let a late observer catch up without replaying the cast or every beat. */
public record RhongoSignal(int actor, long stamp, int rings, int combo, long comboEnd, boolean couched,
                           int sequence, LanceMove move, long strikeAt, Vec3 facing,
                           Phase phase, long started, BlockPos base, int height, int spent, long readyAt, Contact contact, Vec3 launchOffset,
                           boolean manifested, Vec3 socket, boolean openSky)
        implements CustomPacketPayload {
    public record Contact(int beat, long tick, Vec3 at, boolean blocked) {}
    public enum Phase { IDLE, PROJECT, AIM, LOCK, FALL, FLASH, MANIFEST, TAKE, REPLANT }
    public static final Type<RhongoSignal> TYPE = new Type<>(CleaveTime.id("rhongomyniad"));
    @Override public Type<RhongoSignal> type() { return TYPE; }

    public static final StreamCodec<FriendlyByteBuf,RhongoSignal> CODEC = StreamCodec.of((b,s) -> {
        b.writeVarInt(s.actor).writeVarLong(s.stamp);
        b.writeByte(s.rings).writeByte(s.combo).writeVarLong(s.comboEnd);
        b.writeBoolean(s.couched).writeVarInt(s.sequence);
        b.writeEnum(s.move).writeVarLong(s.strikeAt);
        b.writeVec3(s.facing);
        b.writeEnum(s.phase).writeVarLong(s.started);
        b.writeNullable(s.base, (buf, pos) -> buf.writeBlockPos(pos));
        b.writeVarInt(s.height).writeByte(s.spent).writeVarLong(s.readyAt);
        b.writeNullable(s.contact, (buf, hit) -> {
            buf.writeByte(hit.beat).writeVarLong(hit.tick);
            buf.writeVec3(hit.at);
            buf.writeBoolean(hit.blocked);
        });
        b.writeNullable(s.launchOffset, (buf, start) -> buf.writeVec3(start));
        b.writeBoolean(s.manifested);
        b.writeNullable(s.socket, (buf, socket) -> buf.writeVec3(socket));
        b.writeBoolean(s.openSky);
    }, b -> new RhongoSignal(b.readVarInt(), b.readVarLong(), b.readUnsignedByte(), b.readUnsignedByte(),
            b.readVarLong(), b.readBoolean(), b.readVarInt(), b.readEnum(LanceMove.class), b.readVarLong(),
            b.readVec3(), b.readEnum(Phase.class), b.readVarLong(), b.readNullable(buf -> buf.readBlockPos()),
            b.readVarInt(), b.readUnsignedByte(), b.readVarLong(),
            b.readNullable(buf -> new Contact(buf.readUnsignedByte(), buf.readVarLong(), buf.readVec3(), buf.readBoolean())),
            b.readNullable(buf -> buf.readVec3()), b.readBoolean(), b.readNullable(buf -> buf.readVec3()),
            b.readBoolean()));

    public static void register(PayloadRegistrar registrar) {
        registrar.playToClient(TYPE, CODEC, (signal, context) -> signal.receive(context.player().level()));
    }

    /** The seals belong to the wielder, not the combo or the animation clock. */
    public boolean unsealed() { return rings == 13; }
    public int flight() { return Rhongomyniad.flight(spent); }

    /** Hold the first or last confirmed frame while a packet and the render clock straddle a tick.
     * FLASH is a terminal fade. Never advance damage, contact timestamps or the server phase here. */
    public double effectAge(double elapsed) {
        double age=Math.max(0,elapsed);
        return switch (phase) {
            case AIM -> Math.min(age,Rhongomyniad.AIM);
            case LOCK -> Math.min(age,Rhongomyniad.HOLD);
            case FALL -> Math.min(age,flight());
            default -> age;
        };
    }

    /** A new strike cancels only the wielder's gesture. Never restore it after recovery. */
    public boolean hasFollowup() {
        if (phase!=Phase.FALL && phase!=Phase.FLASH) return false;
        long commit=phase==Phase.FALL ? started : started-flight();
        return sequence>0 && strikeAt>=commit;
    }
    public boolean noble() { return spent == 13 && (phase == Phase.FALL || phase == Phase.FLASH); }

    // The terrain receives one leading blow and a delayed travelling compression front.
    // The camera, travelling sound and tall dust wall use exactly the same front speed.
    public static double shockTime(double distance,double radius) {
        double u=Math.max(0,distance)/Math.max(1,radius);
        return u<=1?u*15.5:u>=1.323?Double.POSITIVE_INFINITY:15.5-Math.log(1-(u-1)/.323)/.152;
    }

    public static double shockRadius(double age,double radius) {
        return radius*(age<15.5 ? Math.max(0,age)/15.5 : 1+.323*(1-Math.exp(-.152*(age-15.5))));
    }

    public static int echoTick(double distance,double radius) {
        double time=shockTime(distance,radius);
        return (int)Math.round(Math.clamp(time,3,36));
    }

    public static final int CLOUD_HEIGHT = 400;
    public static final double LEAN = -.193;
    // The cloud is light above the world, not 400 more blocks of simulated space.
    // Keep the measured physical headroom for the strike and for every ceiling test.
    public int skyLimit() { return openSky ? Math.max(CLOUD_HEIGHT + 80, height) : height; }
    /** There is one lance. Before the catch it belongs to the level. Afterwards it belongs to the fist. */
    public boolean planting() { return phase==Phase.MANIFEST || phase==Phase.REPLANT; }
    public boolean planted() {
        return socket!=null && (planting() || manifested || noble() && !hasFollowup())
                && (phase!=Phase.TAKE || stamp-started<Rhongomyniad.CATCH);
    }
    public boolean onGround(double now) {
        return planted() && (phase!=Phase.TAKE || now-started<Rhongomyniad.CATCH)
                && (phase!=Phase.FLASH || now-started<9);
    }
    public double plantAge(double now) {
        return phase==Phase.TAKE ? Rhongomyniad.RETRIEVE-(now-started) : now-started;
    }
    public static double cloudBase(int clearance) {
        double free=Math.max(0,clearance-.2);
        return Math.min(CLOUD_HEIGHT,free*(.895+.105*Math.clamp((clearance-360.)/40,0,1)));
    }

    /** Fraction of the fall completed. The rim lights up before the point leaves the cloud. */
    public static double descent(double t) {
        double plunge=Math.clamp((t-.84)/.16,0,1);
        return .147*ease((t-.12)/.291)+.404*ease((t-.28)/.39)+.253*ease((t-.55)/.32)+.196*plunge*plunge;
    }
    private static double ease(double x) {
        x=Math.clamp(x,0,1);
        return x*x*(3-2*x);
    }

    public void send(ServerPlayer viewer) {
        if (viewer.connection.hasChannel(TYPE)) PacketDistributor.sendToPlayer(viewer, this);
    }

    private static final Map<Integer, RhongoSignal> CACHE = new HashMap<>();
    private static final Map<Integer, RhongoSignal> MOTION = new HashMap<>();
    private static Level world;
    private static void bind(Level level) {
        if (world != level) { CACHE.clear(); MOTION.clear(); world = level; }
    }
    private void receive(Level level) {
        bind(level);
        var old = CACHE.get(actor);
        if (old != null && old.stamp > stamp) return;
        CACHE.put(actor, this);
        if (move != LanceMove.REST) {
            MOTION.put(actor, this);
        } else {
            var last = MOTION.get(actor);
            // An early REST without an impact is a cancelled stroke, not the end of the fifth cut.
            boolean cancelled = last != null && last.move == LanceMove.EXTRA && stamp-last.strikeAt < last.move.last()
                    && (contact == null || !contact.blocked);
            if (phase == Phase.PROJECT || planting() || phase == Phase.TAKE || phase == Phase.AIM || cancelled) MOTION.remove(actor);
        }
    }
    public static RhongoSignal get(Level level, int id) {
        bind(level);
        var s = CACHE.get(id);
        return s != null && level.getGameTime() - s.stamp < 65 ? s : null;
    }
    public static RhongoSignal motion(Level level, int actor) {
        bind(level);
        var s = MOTION.get(actor);
        return s != null && level.getGameTime() - s.strikeAt <= s.move.last()+s.move.recovery() ? s : null;
    }
    public static Collection<RhongoSignal> active(Level level) {
        bind(level);
        MOTION.values().removeIf(s -> level.getGameTime()-s.strikeAt > s.move.last()+s.move.recovery());
        CACHE.values().removeIf(s -> level.getGameTime() - s.stamp >= 65);
        return CACHE.values();
    }
    public static void clear() { bind(null); }
}
