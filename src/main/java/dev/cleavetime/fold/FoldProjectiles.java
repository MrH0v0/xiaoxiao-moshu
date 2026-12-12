package dev.cleavetime.fold;

import dev.cleavetime.mixin.FoldProjectileAccess;
import java.util.Collection;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

@EventBusSubscriber(modid="cleavetime")
public final class FoldProjectiles {
    private static final double STANDOFF = 3;

    public interface ArrowState {
        boolean cleavetime$embedded();
    }

    /** Local render cue, emitted only on ticks this fold actually suspends. */
    public static final class Suspended extends Event {
        public final Projectile shot;

        private Suspended(Projectile shot) { this.shot = shot; }
    }

    private FoldProjectiles() {}

    @SubscribeEvent public static void beforeFlight(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof Projectile shot)) return;
        var fields = FoldField.in(shot.level());
        if (fields.isEmpty()) return;
        if (shot instanceof AbstractArrow arrow && (arrow.isNoPhysics() || ((ArrowState)arrow).cleavetime$embedded())) return;
        Vec3 speed = shot.getDeltaMovement();
        if (speed.lengthSqr() < 1e-12) return;
        double first = firstEntry(shot,speed,fields);
        if (first > 1) return;
        if (first * speed.length() > 1e-5) {
            // Arrows must run their native swept impacts up to the boundary, including piercing multiple entities.
            if (shot instanceof AbstractArrow) return;
            Vec3 start = shot.position();
            Vec3 contact = start.add(speed.scale(first));
            var level = shot.level();
            if (level.clip(new ClipContext(start,contact,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,shot)).getType()
                    != HitResult.Type.MISS) return;
            var swept = shot.getBoundingBox().expandTowards(contact.subtract(start)).inflate(1);
            if (ProjectileUtil.getEntityHitResult(level,shot,start,contact,swept,
                    ((FoldProjectileAccess)shot)::cleavetime$canHit) != null) return;
            shot.setPos(contact);
        }
        // Keep its native velocity, gravity, owner and contents. The first unguarded tick resumes the flight.
        event.setCanceled(true);
        if (shot.level().isClientSide()) NeoForge.EVENT_BUS.post(new Suspended(shot));
    }

    static Vec3 clipArrow(AbstractArrow shot, Vec3 folded, Collection<FoldField> fields) {
        if (shot.isNoPhysics() || ((ArrowState)shot).cleavetime$embedded()) return folded;
        double first = firstEntry(shot,folded,fields);
        return first < 1 ? folded.scale(first) : folded;
    }

    private static double firstEntry(Projectile shot, Vec3 step, Collection<FoldField> fields) {
        var owner = shot.getOwner();
        long now = shot.level().getGameTime();
        double first = Double.POSITIVE_INFINITY;
        for (FoldField field : fields) {
            if (field.live(now) && (owner == null || !field.owner().equals(owner.getUUID()))) {
                first = Math.min(first,entry(field,shot.position(),step));
            }
        }
        return first;
    }

    private static double entry(FoldField field, Vec3 start, Vec3 step) {
        Vec3 outward = start.subtract(field.origin());
        double inward = -outward.dot(step);
        if (inward <= 0) return Double.POSITIVE_INFINITY;
        double lengthSqr = step.lengthSqr();
        double outside = outward.lengthSqr() - STANDOFF*STANDOFF;
        double discriminant = inward*inward - lengthSqr*outside;
        if (discriminant <= 0) return Double.POSITIVE_INFINITY;
        // This form of the first ray/sphere root is stable for shots starting at the boundary.
        double crossing = outside / (inward + Math.sqrt(discriminant));
        double t = Math.max(0,crossing);
        if (t > 1 || field.automatic()) return t;
        // A slow shot that already passed outside the selected arc must not get caught
        // just because every inward ray eventually gets close to the lane's axis.
        Vec3 entry = outward.add(step.scale(crossing));
        for (Vec3 end : field.ends()) {
            Vec3 axis = end.subtract(field.origin()).normalize();
            double along = entry.dot(axis);
            if (along>0 && entry.distanceToSqr(axis.scale(along)) <= FoldField.RADIUS*FoldField.RADIUS) return t;
        }
        return Double.POSITIVE_INFINITY;
    }
}
