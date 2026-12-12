package dev.cleavetime.fold;

import dev.cleavetime.CleaveTime;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;

/** The same finite lengths drive movement, arrows and the world-space refraction. */
public record FoldField(ResourceLocation dimension, UUID owner, long opened, Vec3 origin, boolean automatic,
                        List<Vec3> ends, Vec3 retreat, Map<Integer, Integer> targets) implements CustomPacketPayload {
    public static final int DURATION_SECONDS = 10;
    public static final int DURATION = DURATION_SECONDS * 20;
    public static final int RANGE = 16;
    public static final double RADIUS = 1.55;
    public static final double SCALE = 5;
    // Negative opening times are close notices. Both forms close a field on older clients.
    private static final long CLOSED = -1, RETURNED = -2;

    public static final class StarReturn extends Event {
        public final FoldField previous;
        private StarReturn(FoldField previous) { this.previous = previous; }
    }
    static final int MAX_ENDS = 96;
    private static final double EPS = 1e-7;
    private static final Map<Level, Map<UUID, FoldField>> FIELDS = new ConcurrentHashMap<>();

    public FoldField {
        ends = List.copyOf(ends);
        targets = Map.copyOf(targets);
    }

    // A different required payload ID keeps clients with the old lane-only format out of this handshake.
    public static final Type<FoldField> TYPE = new Type<>(CleaveTime.id("abyss_fold_v3"));
    public static final StreamCodec<FriendlyByteBuf, FoldField> CODEC = StreamCodec.of((buf, field) -> {
        buf.writeResourceLocation(field.dimension);
        buf.writeUUID(field.owner);
        buf.writeLong(field.opened);
        buf.writeVec3(field.origin);
        buf.writeBoolean(field.automatic);
        buf.writeVarInt(field.ends.size());
        for (Vec3 end : field.ends) buf.writeVec3(end);
        buf.writeNullable(field.retreat, FriendlyByteBuf::writeVec3);
        buf.writeVarInt(field.targets.size());
        field.targets.forEach((id, stride) -> { buf.writeVarInt(id); buf.writeByte(stride); });
    }, buf -> {
        var dimension = buf.readResourceLocation();
        var owner = buf.readUUID();
        long opened = buf.readLong();
        Vec3 origin = buf.readVec3();
        boolean automatic = buf.readBoolean();
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_ENDS) throw new DecoderException("Invalid fold lane count");
        List<Vec3> ends = new ArrayList<>(count);
        for (int i = 0; i < count; i++) ends.add(buf.readVec3());
        Vec3 retreat = buf.readNullable(FriendlyByteBuf::readVec3);
        int targetCount = buf.readVarInt();
        if (targetCount < 0 || targetCount > MAX_ENDS) throw new DecoderException("Invalid fold target count");
        var targets = new HashMap<Integer, Integer>();
        for (int i = 0; i < targetCount; i++) targets.put(buf.readVarInt(), (int)buf.readUnsignedByte());
        return new FoldField(dimension, owner, opened, origin, automatic, ends, retreat, targets);
    });

    @Override public Type<FoldField> type() { return TYPE; }

    public int remainingTicks(long tick) {
        return opened < 0 ? 0 : (int)Math.clamp(opened + DURATION - tick, 0L, (long)DURATION);
    }

    public boolean live(long tick) { return remainingTicks(tick) > 0; }

    public static FoldField active(Entity owner) {
        var level = owner.level();
        var fields = FIELDS.get(level);
        FoldField field = fields == null ? null : fields.get(owner.getUUID());
        return field != null && field.live(level.getGameTime()) ? field : null;
    }

    public FoldField closing(boolean turned) {
        return new FoldField(dimension,owner,turned ? RETURNED : CLOSED,origin,automatic,List.of(),null,Map.of());
    }

    public void apply(Level level) {
        if (!level.dimension().location().equals(dimension)) return;
        if (live(level.getGameTime())) FIELDS.computeIfAbsent(level, l -> new ConcurrentHashMap<>()).put(owner, this);
        else {
            var fields = FIELDS.get(level);
            FoldField previous = fields == null ? null : fields.remove(owner);
            if (opened == RETURNED && previous != null && level.isClientSide())
                NeoForge.EVENT_BUS.post(new StarReturn(previous));
        }
    }

    public static Collection<FoldField> in(Level level) {
        var fields = FIELDS.get(level);
        return fields == null ? List.of() : fields.values();
    }

    public static void unload(Level level) { FIELDS.remove(level); }

    public static Vec3 travel(Entity entity, Vec3 step) {
        var fields = FIELDS.get(entity.level());
        if (fields == null || fields.isEmpty() || step.lengthSqr() < EPS*EPS) return step;
        Vec3 folded = foldedStep(entity,step,fields.values());
        return entity instanceof AbstractArrow shot ? FoldProjectiles.clipArrow(shot,folded,fields.values()) : folded;
    }

    private static Vec3 foldedStep(Entity entity, Vec3 step, Collection<FoldField> fields) {
        Vec3 start = entity.getBoundingBox().getCenter();
        if (entity instanceof LivingEntity living && step.horizontalDistanceSqr() > EPS*EPS) {
            long now = entity.level().getGameTime();
            for (FoldField field : fields) {
                if (!field.live(now) || !field.targets.containsKey(entity.getId())) continue;
                double outward = (start.x-field.origin.x)*step.x + (start.z-field.origin.z)*step.z;
                // A hit may carry the target away, but its hurt animation must not let it run in.
                if (FoldGait.onFoot(living) || outward < 0) {
                    step = new Vec3(0,step.y,0);
                    if (Math.abs(step.y) < EPS) return step;
                    break;
                }
            }
        }
        double budget = step.length();
        Vec3 direction = step.scale(1 / budget);
        double reach = budget * SCALE;
        List<Span> spans = null;
        for (FoldField field : fields) {
            // The caster steers normally on both of their roads, even while sprinting.
            // Other fields, travelers and projectiles still use the folded distances.
            if (field.owner.equals(entity.getUUID()) || !field.live(entity.level().getGameTime()) ||
                    start.distanceTo(field.origin) > RANGE + RADIUS + reach + 1) continue;
            if (spans == null) spans = new ArrayList<>();
            for (Vec3 end : field.ends) field.intersect(start, direction, end, SCALE, reach, spans);
            if (field.retreat != null) field.intersect(start, direction, field.retreat, 1/SCALE, reach, spans);
        }
        if (spans == null || spans.isEmpty()) return step;
        // Integrate physical distance along the requested ray. Crossing the end of a short
        // lane consumes the remaining step at ordinary scale. Overlaps never multiply.
        double at = 0;
        while (budget > EPS && at < reach) {
            double next = reach, cost = 1, bestAlignment = -1;
            for (Span span : spans) {
                if (span.from > at+EPS) next = Math.min(next, span.from);
                else if (span.to > at+EPS) {
                    next = Math.min(next, span.to);
                    if (span.alignment > bestAlignment || span.alignment == bestAlignment && span.cost > cost) {
                        bestAlignment = span.alignment;
                        cost = span.cost;
                    }
                }
            }
            double spent = (next-at)*cost;
            if (spent >= budget) return direction.scale(at + budget/cost);
            budget -= spent;
            at = next;
        }
        return direction.scale(at);
    }

    private record Span(double from, double to, double alignment, double cost) {}

    private void intersect(Vec3 start, Vec3 ray, Vec3 end, double scale, double reach, List<Span> out) {
        Vec3 lane = end.subtract(origin);
        double length = lane.length();
        if (length < EPS) return;
        Vec3 axis = lane.scale(1/length), delta = start.subtract(origin);
        double axial = ray.dot(axis), offset = delta.dot(axis);
        if (Math.abs(axial) < EPS) return; // Transverse movement keeps its ordinary length.
        double a = -offset/axial, b = (length-offset)/axial;
        double lo = Math.max(0, Math.min(a,b)), hi = Math.min(reach, Math.max(a,b));
        if (hi <= lo) return;
        Vec3 radial = ray.subtract(axis.scale(axial)), fromAxis = delta.subtract(axis.scale(offset));
        double aa = radial.lengthSqr(), cc = fromAxis.lengthSqr()-RADIUS*RADIUS;
        if (aa < EPS*EPS) {
            if (cc > 0) return;
        } else {
            double bb = fromAxis.dot(radial), disc = bb*bb-aa*cc;
            if (disc <= 0) return;
            double root = Math.sqrt(disc);
            lo = Math.max(lo, (-bb-root)/aa);
            hi = Math.min(hi, (-bb+root)/aa);
        }
        if (hi > lo+EPS) out.add(new Span(lo, hi, Math.abs(axial),
                Math.sqrt(Math.max(0, 1-axial*axial) + scale*scale*axial*axial)));
    }
}
