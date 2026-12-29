package dev.cleavetime.ea;

import dev.cleavetime.combat.BeamHits;
import dev.cleavetime.world.TerrainDestruction;
import dev.cleavetime.sword.SwordForm;
import dev.cleavetime.world.LoadedBlockView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The server advances the released stroke from its original cast position. */
public final class EaRift {
    public static final int RANGE = 112;
    public static final int TRAVEL_TICKS = 28;
    public static final int FEED_TICKS = 108;
    public static final int BEAM_END = FEED_TICKS + 12;
    public static final int LIFETIME = BEAM_END + 4;

    private static final float DAMAGE = 48;
    private static final Vec3 WORLD_UP = new Vec3(0, 1, 0);
    private static final Map<ServerLevel, ArrayList<EaRift>> ACTIVE = new HashMap<>();

    // Share the expensive surface rows across concurrent casts without delaying combat or wind travel.
    private static final Map<ServerLevel, Integer> NEXT_GROUND = new HashMap<>();
    private static final int GROUND_CASTS_PER_TICK = 2;

    private final ServerPlayer caster;
    private final Vec3 origin;
    private final Vec3 direction;
    private final float power;
    private final double widthScale;
    private final float reach;
    private final Vec3 initialEye;
    private final net.minecraft.world.phys.BlockHitResult landfall;
    private boolean groundPressureSpent;
    private EaSignal.Lift support;
    private final EaScar scar;
    // Both the advancing front and sustained beam can overlap a mob on the same tick.
    // An accepted hit owns the rest of this cast, including the ground shock.
    private final BeamHits hits = new BeamHits();
    private int age;

    private EaRift(ServerPlayer caster, Vec3 origin, Vec3 direction, int windup, float power, float reach) {
        this.caster = caster;
        this.origin = origin;
        this.direction = direction;
        this.power = power;
        this.widthScale = widthScale(power);
        this.reach = reach;
        landfall = power <= 1 ? null : new LoadedBlockView(caster.serverLevel()).clip(new ClipContext(
                origin,origin.add(direction.scale(reach+.012)),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,caster));
        initialEye = caster.getEyePosition();
        this.scar = new EaScar(origin, direction, Vec3.directionFromRotation(0, caster.getYRot()).normalize(),power);
        this.age = -windup;
    }

    public static double front(double age) {
        return front(age, 1);
    }

    public static double range(double power) {
        double ceiling = SwordForm.MORGAN.range(SwordForm.MORGAN.fullChargeTicks());
        return RANGE + (ceiling - RANGE) * EaCast.overdrive(power);
    }

    public static float damage(double power) {
        double charge = Math.clamp(power, 1, SwordForm.MAX_POWER);
        double stored = (charge - 1) / (SwordForm.MAX_POWER - 1);
        return (float)(DAMAGE + stored * (SwordForm.MORGAN.damage * SwordForm.MAX_POWER - DAMAGE));
    }

    public static double front(double age, double power) {
        return Math.clamp(age / TRAVEL_TICKS, 0, 1) * range(power);
    }

    /** Bright all the way to the surface until feed stops; then the cutoff travels down the axis. */
    public static double feed(double age, double fraction) {
        if (age < 0) return 0;
        double off = Math.clamp((age - FEED_TICKS - 8 * Math.clamp(fraction, 0, 1)) / 4, 0, 1);
        return 1 - off * off * (3 - 2 * off);
    }

    static float sightDistance(ServerPlayer caster, Vec3 origin, Vec3 unit, float power) {
        double limit = range(power);
        var hit = new LoadedBlockView(caster.serverLevel()).clip(new ClipContext(origin, origin.add(unit.scale(limit)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        return (float)Math.clamp(origin.distanceTo(hit.getLocation()), .08, limit);
    }

    public static Vec3 side(Vec3 unit) {
        Vec3 across = unit.cross(WORLD_UP);
        if (across.lengthSqr() < 1e-6) {
            // Project the fallback onto the cross-section to keep near-vertical casts orthogonal too.
            Vec3 right = new Vec3(1, 0, 0);
            across = right.subtract(unit.scale(unit.x));
        }
        return across.normalize();
    }

    public static Vec3 up(Vec3 unit) {
        return side(unit).cross(unit).normalize();
    }

    public static double radius(double distance) {
        return 1.4 + 5.6 * Math.clamp(distance / RANGE, 0, 1);
    }

    public static double widthScale(double power) {
        return 1 + (SwordForm.MORGAN.radius * SwordForm.MAX_POWER / radius(RANGE) - 1) * EaCast.overdrive(power);
    }

    public static void launch(ServerPlayer caster, Vec3 origin, Vec3 direction) {
        launch(caster, origin, direction, 0);
    }

    static void launch(ServerPlayer caster, Vec3 origin, Vec3 direction, int windup) {
        launch(caster, origin, direction, windup, 1);
    }

    static void launch(ServerPlayer caster, Vec3 origin, Vec3 direction, int windup, float power) {
        Vec3 unit = direction.normalize();
        if (!(unit.lengthSqr() > 0)) return;
        launch(caster, origin, unit, windup, power, sightDistance(caster, origin, unit, power));
    }

    static void launch(ServerPlayer caster, Vec3 origin, Vec3 unit, int windup, float power, float reach) {
        launch(caster,origin,unit,windup,power,reach,null);
    }

    static void launch(ServerPlayer caster, Vec3 origin, Vec3 unit, int windup, float power, float reach, EaSignal.Lift support) {
        var active = ACTIVE.computeIfAbsent(caster.serverLevel(), level -> new ArrayList<>());
        for (EaRift previous : active) if (previous.caster == caster) previous.support = null;
        var rift = new EaRift(caster, origin, unit, windup, power, reach);
        rift.support = support;
        active.add(rift);
    }

    public static void releaseSupport(ServerPlayer caster) {
        var rifts = ACTIVE.get(caster.serverLevel());
        if (rifts != null) for (var rift : rifts) if (rift.caster == caster) rift.support = null;
    }

    public static void tick(ServerLevel level) {
        var rifts = ACTIVE.get(level);
        if (rifts == null) return;
        // A damage callback can release another rift. It starts advancing on the next tick.
        int count = rifts.size();
        for (int i = 0; i < count; i++) rifts.get(i).advance(level);
        int index = Math.floorMod(NEXT_GROUND.getOrDefault(level, 0), count);
        int served = 0;
        for (int seen = 0; seen < count && served < GROUND_CASTS_PER_TICK; seen++) {
            EaRift rift = rifts.get(index);
            index = (index + 1) % count;
            if (!rift.finished(level) && rift.scar.propagating()) {
                rift.scar.propagate(level, rift.caster);
                served++;
            }
        }
        NEXT_GROUND.put(level, index);
        rifts.removeIf(rift -> rift.finished(level));
        if (rifts.isEmpty()) unload(level);
    }

    public static void unload(ServerLevel level) {
        ACTIVE.remove(level);
        NEXT_GROUND.remove(level);
    }

    private boolean finished(ServerLevel level) {
        return age >= BEAM_END && !scar.propagating() || !caster.isAlive() || caster.isRemoved() || caster.serverLevel() != level;
    }

    private void advance(ServerLevel level) {
        if (finished(level)) return;
        if (support != null && (age >= FEED_TICKS || !EaCast.supportDischarge(caster, support.baseY()))) support = null;
        double from = front(age, power);
        double to = front(++age, power);
        if (to > from) {
            strike(level, origin, direction, from, to);
            if (caster.serverLevel() != level || !caster.isAlive() || caster.isRemoved()) return;
            if (!groundPressureSpent && landfall!=null && landfall.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK
                    && to+.012>=origin.distanceTo(landfall.getLocation())) {
                groundPressureSpent=true;
                groundPressure(level);
            }
            if (TerrainDestruction.allowed(level) && caster.mayBuild() && !caster.isSpectator())
                scar.open(level, caster, from, to);
            EaImpact light = scar.unbrokenContact(level, from, to);
            if (light != null) light.broadcast(level);
        }
        if (age > 0 && age < BEAM_END) {
            Vec3 source = origin.add(caster.getEyePosition().subtract(initialEye));
            Vec3 toTarget = origin.add(direction.scale(reach)).subtract(source);
            double distance = toTarget.length();
            if (distance > .05) {
                Vec3 axis = toTarget.scale(1 / distance);
                Vec3 tip = source.add(axis.scale(to));
                Vec3 surface = new LoadedBlockView(level).clip(new ClipContext(source, tip, ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, caster)).getLocation();
                double end = source.distanceTo(surface);
                double start = end * Math.clamp((age - FEED_TICKS - 4) / 8., 0, 1);
                if (end > start) strike(level, source, axis, start, end);
            }
        }
        if (!TerrainDestruction.allowed(level) || !caster.mayBuild() || caster.isSpectator()) scar.cancelFault();
    }

    private void strike(ServerLevel level, Vec3 origin, Vec3 direction, double from, double to) {
        Vec3 start = origin.add(direction.scale(from));
        Vec3 end = origin.add(direction.scale(to));
        AABB bounds = new AABB(start, end).inflate(radius(to)*widthScale);
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, bounds, this::enemy)) {
            AABB box = entity.getBoundingBox();
            Vec3 center = box.getCenter();
            double axial = center.subtract(origin).dot(direction);
            double halfLength = (Math.abs(direction.x) * box.getXsize() + Math.abs(direction.y) * box.getYsize()
                    + Math.abs(direction.z) * box.getZsize()) / 2;
            double first = Math.max(from, axial - halfLength);
            double last = Math.min(to, axial + halfLength);
            if (first > last || !intersects(box, origin, direction, first, last)) continue;
            Vec3 velocity = entity.getDeltaMovement();
            if (damageTarget(level, entity, damage(power), false)) {
                Vec3 onAxis = origin.add(direction.scale(axial));
                Vec3 flank = center.subtract(onAxis);
                var entry = box.clip(origin, origin.add(direction.scale(range(power))));
                boolean central = entry.isPresent() || box.contains(origin);
                Vec3 point = entry.orElseGet(() -> new Vec3(Math.clamp(onAxis.x, box.minX, box.maxX),
                        Math.clamp(onAxis.y, box.minY, box.maxY), Math.clamp(onAxis.z, box.minZ, box.maxZ)));
                // The core drives through the target. A grazing hit also peels it off the passing bank.
                Vec3 impulse = central ? direction.scale(1.34).add(0, .28, 0)
                        : direction.scale(.74).add(flank.normalize().scale(.85)).add(0, .30, 0);
                double push = Math.clamp(1 - entity.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), 0, 1);
                entity.setDeltaMovement(velocity.add(impulse.scale(push * Math.sqrt(power))));
                entity.hurtMarked = true;
                float size = (float)Math.clamp(Math.max(box.getXsize(), box.getYsize() * .65), .35, 3);
                new EaHit(caster.getId(), entity.getId(), level.getGameTime(), point, direction, size, central).broadcast(level);
            }
        }
    }

    private void groundPressure(ServerLevel level) {
        double radius=EaPlateRupture.radius(power);
        if (radius<1) return;
        Vec3 center=landfall.getLocation();
        Vec3 source=center.add(Vec3.atLowerCornerOf(landfall.getDirection().getNormal()).scale(.06));
        var view=new LoadedBlockView(level);
        double depth=SwordForm.MORGAN.blastDepth*Math.sqrt(power);
        double crown=.76*SwordForm.MORGAN.blastRadius*Math.sqrt(power);
        for (var entity : level.getEntitiesOfClass(LivingEntity.class,new AABB(center,center).inflate(radius,Math.max(depth,crown),radius),this::enemy)) {
            AABB box=entity.getBoundingBox();
            double dx=Math.clamp(center.x,box.minX,box.maxX)-center.x, dz=Math.clamp(center.z,box.minZ,box.maxZ)-center.z;
            double dy=Math.clamp(center.y,box.minY,box.maxY)-center.y;
            double y=dy/(dy<0 ? depth : crown);
            double force=1-(dx*dx+dz*dz)/(radius*radius)-y*y;
            if (force<=0 || view.clip(new ClipContext(source,box.getCenter(),ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,caster)).getType()!=net.minecraft.world.phys.HitResult.Type.MISS) continue;
            if (damageTarget(level, entity, (float)(damage(power)*force), true)) {
                Vec3 kick=box.getCenter().subtract(center).normalize().scale(force*Math.sqrt(power)*SwordForm.MORGAN.blastRadius/7.);
                entity.push(kick.x,Math.max(.45*force*Math.sqrt(power),kick.y),kick.z);
                entity.hurtMarked=true;
            }
        }
    }

    private boolean damageTarget(ServerLevel level, LivingEntity entity, float amount, boolean explosion) {
        var source = explosion ? level.damageSources().explosion(null, caster)
                : level.damageSources().indirectMagic(caster, caster);
        return hits.strike(level, entity, source, amount, age);
    }

    private boolean enemy(LivingEntity entity) {
        return entity != caster && entity.isAlive() && !entity.isSpectator() && !entity.isAlliedTo(caster)
                && !(entity instanceof Player player && (player.isCreative() || !caster.canHarmPlayer(player)))
                && !(entity instanceof ArmorStand) && hits.ready(entity, age);
    }

    private boolean intersects(AABB box, Vec3 origin, Vec3 direction, double first, double last) {
        if (clearance(box, origin, direction, first) <= 0 || clearance(box, origin, direction, last) <= 0) return true;
        // Point-to-box distance is convex along a segment. The radius grows linearly over that segment.
        // Find its minimum between the end planes so a small target between ticks can still be struck.
        for (int i = 0; i < 16; i++) {
            double left = first + (last - first) / 3;
            double right = last - (last - first) / 3;
            double leftClearance = clearance(box, origin, direction, left);
            double rightClearance = clearance(box, origin, direction, right);
            if (leftClearance <= 0 || rightClearance <= 0) return true;
            if (leftClearance <= rightClearance) last = right;
            else first = left;
        }
        return clearance(box, origin, direction, (first + last) / 2) <= 0;
    }

    private double clearance(AABB box, Vec3 origin, Vec3 direction, double distance) {
        Vec3 sample = origin.add(direction.scale(distance));
        double dx = sample.x - Math.clamp(sample.x, box.minX, box.maxX);
        double dy = sample.y - Math.clamp(sample.y, box.minY, box.maxY);
        double dz = sample.z - Math.clamp(sample.z, box.minZ, box.maxZ);
        return Math.sqrt(dx * dx + dy * dy + dz * dz) - radius(distance)*widthScale;
    }
}
