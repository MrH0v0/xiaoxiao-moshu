package dev.cleavetime.rhongo;

import dev.cleavetime.combat.SpellDamage;
import dev.cleavetime.sword.SwordExcavation;
import dev.cleavetime.ward.RhoAias;
import dev.cleavetime.world.LoadedBlockView;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** A read-only collision view shared by the blade, the lock and the impact. */
final class LanceGround {
    private final ServerLevel level;
    private final LoadedBlockView blocks;
    private final ServerPlayer owner;

    private final SwordExcavation.BreachCover cover;

    LanceGround(ServerPlayer player) { this(player,null); }

    LanceGround(ServerPlayer player,SwordExcavation.BreachCover cover) {
        this.cover=cover;
        owner = player;
        level = player.serverLevel();
        blocks = new LoadedBlockView(level);
    }

    boolean loaded(BlockPos pos) {
        return !level.isOutsideBuildHeight(pos) && level.getWorldBorder().isWithinBounds(pos) && blocks.chunk(pos) != null;
    }

    record Stop(Vec3 at, BlockPos block, boolean top) {}
    private Stop clip(Vec3 start, Vec3 end) {
        return BlockGetter.traverseBlocks(start, end, CollisionContext.of(owner), (ctx, pos) -> {
            if (!loaded(pos)) return new Stop(start, null, false);
            // A new wall still stops the ray. So does a wall broken by an earlier
            // strip of this same cast, even after its section has become air.
            if (cover!=null) {
                var original=cover.shape(pos);
                var old=original==null?null:original.clip(start,end,pos);
                if (old!=null) return new Stop(old.getLocation(),pos.immutable(),old.getDirection()==Direction.UP);
            }
            var state = blocks.getBlockState(pos);
            if (state.isAir()) return null;
            var shape = state.getCollisionShape(blocks, pos, ctx);
            var hit = shape.clip(start, end, pos);
            return hit == null ? null : new Stop(hit.getLocation(), pos.immutable(), hit.getDirection() == Direction.UP);
        }, ctx -> null);
    }

    // Planting is a local action. It never consults (or loads) a distant target.
    boolean footing(Vec3 at) {
        Stop hit=clip(at.add(0,.17,0),at.add(0,-.38,0));
        return hit!=null && hit.top;
    }

    boolean withinGrasp(Vec3 at) {
        if (at==null || !footing(at)) return false;
        double size=owner.getScale();
        Vec3 grip=at.add(0,Rhongomyniad.HANDLE*size,0), eye=owner.getEyePosition();
        Vec3 offset=grip.subtract(eye);
        if (offset.horizontalDistance()>1.18*size || Math.abs(offset.y)>(owner.isPassenger()?1.95:.85)*size)
            return false;
        Vec3 forward=Rhongomyniad.sight(owner.getYRot(),0);
        return (offset.horizontalDistance()<.25*size || offset.dot(forward)>.56*offset.horizontalDistance())
                && clip(eye,grip)==null;
    }

    Vec3 socket(Vec3 at) {
        // Capture the contact once. A turn, a delayed observer and a change of
        // hand cannot rotate the planted point around the caster afterwards.
        double size=owner.getScale();
        Vec3 front=Rhongomyniad.offset(owner,owner.getYRot());
        for (int i=4;i>=0;i--) {
            Vec3 p=at.add(front.scale(i*.25));
            if (footing(p) && clip(p.add(0,.06,0),p.add(0,Math.max(.12,size*1.5),0))==null) return p;
        }
        return null;
    }

    boolean openSky(BlockPos at,int clearance) {
        return clearance>=4 && level.dimensionType().hasSkyLight() && !level.dimensionType().hasCeiling()
                && at.getY()+1+clearance==level.getMaxBuildHeight();
    }

    BlockPos pick(int reach) {
        var eye = owner.getEyePosition();
        var stop = clip(eye, eye.add(Rhongomyniad.sight(owner.getYRot(),owner.getXRot()).scale(reach+1.e-6)));
        return stop != null && stop.top ? stop.block : null;
    }

    int height(BlockPos pos) {
        if (!loaded(pos) || !blocks.getBlockState(pos).isFaceSturdy(blocks, pos, Direction.UP)) return 0;
        int max = level.getMaxBuildHeight();
        int h = 0;
        for (var p = pos.above(); p.getY() < max; p = p.above()) {
            if (!blocks.getBlockState(p).getCollisionShape(blocks, p).isEmpty()) break;
            h++;
        }
        return h;
    }

    private boolean enemy(LivingEntity e) {
        return e != owner && e.isAlive() && !e.isSpectator() && e.isPickable() && !e.isPassengerOfSameVehicle(owner)
                && !(e instanceof net.minecraft.world.entity.decoration.ArmorStand)
                && !owner.isAlliedTo(e) && !e.isAlliedTo(owner)
                && !(e instanceof Player p && (p.isCreative() || !owner.canHarmPlayer(p)));
    }

    enum Result { MISS, HIT, STOP }
    record Strike(Result result, Vec3 point) {}
    Strike thrust(Vec3 start, Vec3 end, double padding, float damage, Set<Integer> touched) {
        Stop wall = clip(start, end);
        Vec3 limit = wall == null ? end : wall.at;
        double best = start.distanceToSqr(limit);
        LivingEntity first = null;
        Vec3 point = limit;
        for (var e : level.getEntitiesOfClass(LivingEntity.class, new AABB(start, limit).inflate(padding), this::enemy)) {
            var box = e.getBoundingBox().inflate(padding);
            var contact = box.contains(start) ? start : box.clip(start, limit).orElse(null);
            if (contact == null || start.distanceToSqr(contact) >= best) continue;
            best = start.distanceToSqr(contact);
            first = e;
            point = contact;
        }
        var ward = RhoAias.interceptProjection(level, start, point, damage);
        if (ward != null) return new Strike(Result.STOP, ward);
        if (first == null) return new Strike(wall == null ? Result.MISS : Result.STOP, limit);
        // A target already struck still occludes bodies behind it. Never zero vanilla hurt timers.
        if (!touched.add(first.getId())) return new Strike(Result.MISS, point);
        float before = first.getHealth() + first.getAbsorptionAmount();
        boolean dealt = SpellDamage.hit(level, first, level.damageSources().playerAttack(owner), damage);
        boolean hit = dealt && first.getHealth() + first.getAbsorptionAmount() < before;
        return new Strike(hit ? Result.HIT : Result.STOP, point);
    }

    boolean clearShot(Vec3 from, BlockPos pos,int seals) {
        var target = Vec3.atBottomCenterOf(pos.above()).add(0,.16,0);
        int reach=Rhongomyniad.reach(seals)+1;
        return from.distanceToSqr(target) <= reach*reach && clip(from,target) == null;
    }

    // Advance only the newly lit segment. An enemy may cross the spent wake in safety.
    // The last block resolves with the announced burst, including any upward ward.
    boolean pierce(Vec3 launch, BlockPos pos, int spent, int height, int age, Set<Integer> pierced) {
        Vec3 end=Vec3.atBottomCenterOf(pos.above()).add(0,.16,0);
        double length=launch.distanceTo(end);
        double a=Rhongomyniad.frontAt(age-1,length), b=Rhongomyniad.frontAt(age,length);
        Vec3 start=launch.lerp(end,a), front=launch.lerp(end,b);
        float damage=Rhongomyniad.damage(spent);
        if (RhoAias.interceptProjection(level,start,front,damage)!=null) return false;
        if (length<=1) return true;
        Vec3 ray=end.subtract(launch).normalize();
        double width=Rhongomyniad.bank(spent);
        for (var e:level.getEntitiesOfClass(LivingEntity.class,new AABB(start,front).inflate(width),this::enemy)) {
            if (pierced.contains(e.getId())) continue;
            var box=e.getBoundingBox();
            double along=box.getCenter().subtract(launch).dot(ray);
            if (along<=2.6 || along<length*a || along>length*b || along>length-1) continue;
            Vec3 axis=launch.add(ray.scale(along));
            Vec3 body=new Vec3(e.getX(),Math.clamp(axis.y,box.minY+.01,box.maxY-.01),e.getZ());
            double bank=Rhongomyniad.bankAt(spent,along,height);
            double offset=Math.max(0,axis.distanceTo(body)-e.getBbWidth()*.5);
            if (offset>=bank || clip(axis,body)!=null || clip(launch,body)!=null) continue;
            double core=Rhongomyniad.beamWidth(spent);
            double fringe=Math.clamp((offset-core)/Math.max(.01,bank-core),0,1);
            float amount=offset<=core ? damage : (float)(damage*(.08+.42*(1-fringe)*(1-fringe)));
            pierced.add(e.getId());
            SpellDamage.magic(level, e, owner, amount);
        }
        return true;
    }

    boolean impact(BlockPos pos, int height, int spent, Set<Integer> pierced,Vec3 launch) {
        Vec3 base = Vec3.atBottomCenterOf(pos.above());
        double ceiling=Math.min(height,spent==13 ? RhongoSignal.CLOUD_HEIGHT : Rhongomyniad.armyCrown(spent));
        Vec3 top = base.add(0,ceiling-.005,0);
        float damage=Rhongomyniad.damage(spent);
        if (RhoAias.interceptProjection(level, top, base, damage) != null) return false;
        double radius=Rhongomyniad.radius(spent,height);
        double cap = ceiling-.01;
        var area = new AABB(base.add(-radius,0,-radius), base.add(radius,cap,radius));
        Vec3 back=launch==null?Vec3.ZERO:launch.subtract(base);
        for (var e : level.getEntitiesOfClass(LivingEntity.class, area, this::enemy)) {
            if (pierced.contains(e.getId())) continue;
            var center = e.position().subtract(base);
            double distance=center.horizontalDistanceSqr();
            if (spent<13) {
                distance=LanceCrater.blastDistanceSqr(back,radius,center.x,center.z);
                // A spent section is safe even if a target steps into the wake
                // or the final blast now extends back across that section.
                double run=back.horizontalDistance();
                double fromEnd=(center.x*back.x+center.z*back.z)/Math.max(.01,run);
                double side=Math.abs(center.x*back.z-center.z*back.x)/Math.max(.01,run);
                if (fromEnd>1 && fromEnd<run && side<Rhongomyniad.bankAt(spent,run-fromEnd,height)+e.getBbWidth()*.5) continue;
            }
            if (distance > radius*radius) continue;
            double y = Math.clamp(e.getEyeY() - base.y, .02, cap);
            Vec3 axis = base.add(0, y, 0), body = axis.add(center.x, 0, center.z);
            if (clip(axis, body) != null || clip(body.add(0, cap-y, 0), body) != null) continue;
            float strength=spent==13 ? damage : (float)(damage*Math.max(0,1-distance/(radius*radius)
                    -Math.pow(Math.max(0,center.y)/ceiling,2)));
            if (strength>0) SpellDamage.magic(level, e, owner, strength);
        }
        return true;
    }
}
