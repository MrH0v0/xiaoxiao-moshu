package dev.cleavetime.cleave;

import dev.cleavetime.mixin.LivingDeathAccessor;
import dev.cleavetime.time.LocalTime;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;

final class MobCut {
    private static final double EPS = 1e-8;

    record Hit(Cleave.Segment segment, Vec3 contact, Vec3 point, Vec3 normal) {}
    record Target(Mob mob, List<Hit> hits) {}

    private MobCut() {}

    static List<Target> plan(ServerLevel level, Vec3 eye, int range, List<Cleave.Segment> segments) {
        AABB search = new AABB(eye,eye).inflate(range + EPS);
        var mobs = new LinkedHashSet<>(level.getEntitiesOfClass(Mob.class,search,Mob::isAlive));
        // A dragon's head or tail can be in range while its parent is outside.
        for (var part : level.getPartEntities()) {
            if (part.getParent() instanceof Mob mob && mob.isAlive() && search.intersects(part.getBoundingBox()))
                mobs.add(mob);
        }
        List<Target> targets = new ArrayList<>();
        for (Mob mob : mobs) {
            var boxes = mob.isMultipartEntity()
                    ? Arrays.stream(mob.getParts()).map(Entity::getBoundingBox).toList()
                    : List.of(mob.getBoundingBox());
            List<Hit> hits = new ArrayList<>();
            for (Cleave.Segment segment : segments) {
                if (segment.normal.lengthSqr() < EPS) continue;
                for (AABB box : boxes) {
                    Hit hit = intersect(segment,eye,range,box);
                    if (hit != null) addPlane(hits,hit,eye);
                }
            }
            if (!hits.isEmpty()) targets.add(new Target(mob,List.copyOf(hits)));
        }
        return targets;
    }

    // All original planes pass through the eye. If several pen samples or body
    // parts share a plane, prefer a real crossing over a shifted fringe hit.
    private static void addPlane(List<Hit> hits, Hit hit, Vec3 eye) {
        for (int i=0; i<hits.size(); i++) {
            Hit earlier = hits.get(i);
            if (Math.abs(earlier.normal.dot(hit.normal)) < 1-1e-10) continue;
            double oldShift = Math.abs(earlier.point.subtract(eye).dot(earlier.normal));
            double newShift = Math.abs(hit.point.subtract(eye).dot(hit.normal));
            if (newShift < oldShift-EPS || Math.abs(newShift-oldShift) < EPS &&
                    hit.contact.distanceToSqr(eye) < earlier.contact.distanceToSqr(eye))
                hits.set(i,hit);
            return;
        }
        hits.add(hit);
    }

    static boolean kill(Target target, @Nullable ServerPlayer caster) {
        Mob mob = target.mob;
        if (!mob.isAlive()) return false;
        LocalTime.transaction((ServerLevel)mob.level(),mob.getBoundingBox());
        DamageSource source = mob.damageSources().genericKill();
        if (caster != null) {
            source = new DamageSource(source.typeHolder(),caster);
            mob.setLastHurtByPlayer(caster);
            // In 1.21.1 the setter uses tickCount, which can be zero on a new mob.
            // Match LivingEntity.hurt's actual player-credit window for loot and XP.
            ((LivingDeathAccessor)mob).cleavetime$setLastHurtByPlayerTime(100);
        }
        // Enter vanilla death directly. Damage reduction, totems and boss hurt
        // overrides cannot save a severed body. die still runs loot and death hooks.
        mob.setHealth(0);
        mob.die(source);
        return !mob.isAlive();
    }

    private static double radius(Vec3 halfSize, Vec3 axis) {
        return halfSize.x*Math.abs(axis.x) + halfSize.y*Math.abs(axis.y) + halfSize.z*Math.abs(axis.z);
    }

    private static Hit intersect(Cleave.Segment s, Vec3 eye, int range, AABB body) {
        if (body.distanceToSqr(eye) > range*range) return null;
        AABB box = body.move(eye.reverse());
        Vec3 center = box.getCenter(), halfSize = box.getMaxPosition().subtract(center);
        Vec3 n = s.normal;
        double signed = center.dot(n), gap = Math.abs(signed)-radius(halfSize,n);
        if (gap > 2 || center.dot(s.forward)+radius(halfSize,s.forward) <= 0) return null;

        // Two inward half-spaces bound the actual angular tips. Canonical order
        // makes the same contact survive a backwards stroke, even on a box edge.
        boolean positive = s.start.cross(s.end).dot(n) > 0;
        Vec3 left = n.cross(positive ? s.start : s.end);
        Vec3 right = (positive ? s.end : s.start).cross(n);
        if (center.dot(left)+radius(halfSize,left) < -EPS ||
                center.dot(right)+radius(halfSize,right) < -EPS) return null;

        Sector sector = new Sector(s,left,right,range*range);
        if (gap < -EPS) {
            Vec3 cut = sector.contact(box,0);
            if (cut != null) return new Hit(s,eye.add(cut),eye.add(cut),n);
        }
        // The band widens perpendicular to the path only. Check the actual
        // tier at the contact, including the ripple shared with terrain.
        for (double half=1; half<=2; half+=0.5) {
            if (gap > half+EPS) continue;
            Vec3 cut = sector.contact(box,half);
            if (cut == null) continue;
            // Only the fringe hit. Keep the stroke's angle and slice just to
            // the near side of the body's middle so both pieces have volume.
            Vec3 point = center.subtract(n.multiply(halfSize).scale(Math.signum(signed)*0.3));
            return new Hit(s,eye.add(cut),eye.add(point),n);
        }
        return null;
    }

    private static final int[][] FACES = {
            {0,2,6,4}, {1,3,7,5}, {0,1,5,4}, {2,3,7,6}, {0,1,3,2}, {4,5,7,6}
    };

    private record Sector(Cleave.Segment segment, Vec3 left, Vec3 right, double rangeSq) {
        private boolean inRange(Vec3 p) {
            double r2 = p.lengthSqr();
            return r2 <= rangeSq+EPS && Math.abs(p.dot(segment.normal)) <=
                    segment.terrain.width(p,r2)*0.5+EPS;
        }

        // Prefer the nearest surface point. If the box straddles an angular tip,
        // the nearest point on a clipped face lies on one of its clipped edges.
        Vec3 contact(AABB box, double half) {
            Vec3 n = segment.normal;
            Vec3 nearest = new Vec3(Math.clamp(0d,box.minX,box.maxX),Math.clamp(0d,box.minY,box.maxY),
                    Math.clamp(0d,box.minZ,box.maxZ));
            if (nearest.dot(left) >= -EPS && nearest.dot(right) >= -EPS &&
                    Math.abs(nearest.dot(n)) <= half+EPS && inRange(nearest)) return nearest;
            Vec3[] corners = new Vec3[8];
            for (int i=0; i<8; i++)
                corners[i] = new Vec3((i&1)==0 ? box.minX : box.maxX, (i&2)==0 ? box.minY : box.maxY,
                        (i&4)==0 ? box.minZ : box.maxZ);
            Vec3 best = null;
            for (int[] face : FACES) {
                List<Vec3> polygon = List.of(corners[face[0]],corners[face[1]],corners[face[2]],corners[face[3]]);
                polygon = clip(clip(polygon,left,0),right,0);
                polygon = clip(clip(polygon,n,half),n.reverse(),half);
                if (polygon.isEmpty()) continue;
                Vec3 a = polygon.getLast();
                for (Vec3 b : polygon) {
                    Vec3 edge = b.subtract(a);
                    double t = edge.lengthSqr() == 0 ? 0 : Math.clamp(-a.dot(edge)/edge.lengthSqr(),0,1);
                    Vec3 p = a.lerp(b,t);
                    if ((best == null || p.lengthSqr() < best.lengthSqr()) && inRange(p)) best = p;
                    if ((best == null || b.lengthSqr() < best.lengthSqr()) && inRange(b)) best = b;
                    a = b;
                }
            }
            return best;
        }
    }

    private static List<Vec3> clip(List<Vec3> polygon, Vec3 inward, double offset) {
        if (polygon.isEmpty()) return polygon;
        List<Vec3> out = new ArrayList<>(polygon.size()+1);
        Vec3 a = polygon.getLast();
        double da = a.dot(inward)+offset;
        for (Vec3 b : polygon) {
            double db = b.dot(inward)+offset;
            if (da > EPS && db < -EPS || da < -EPS && db > EPS)
                out.add(a.lerp(b,da/(da-db)));
            if (db >= -EPS) out.add(b);
            a = b;
            da = db;
        }
        return out;
    }
}
