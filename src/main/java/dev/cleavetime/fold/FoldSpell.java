package dev.cleavetime.fold;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid="cleavetime")
public final class FoldSpell {
    public record Aim(UUID target) {} // A null target is the automatic form.
    private record Stop(long tick, Vec3 point) {}
    private record Cast(ServerPlayer caster, Vec3 sight, Vec3 preferredExit, Aim aim, FoldField field,
                        Map<Projectile, Stop> held) {}
    private static final Map<ServerLevel, Map<UUID, Cast>> CASTS = new HashMap<>();

    private FoldSpell() {}

    public static Aim aim(ServerPlayer player, boolean automatic) {
        if (automatic) return new Aim(null);
        LivingEntity picked = pick(player);
        return picked == null ? null : new Aim(picked.getUUID());
    }

    /** HUD and authoritative release use the same ray, range and cover test. */
    public static LivingEntity pick(Player player) {
        Vec3 eye = player.getEyePosition(), far = eye.add(player.getLookAngle().scale(FoldField.RANGE));
        Level level = player.level();
        var wall = level.clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        Vec3 limit = wall.getLocation();
        double nearest = eye.distanceToSqr(limit);
        LivingEntity picked = null;
        for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class, new AABB(eye,limit).inflate(.6),
                e -> e != player && e.isAlive() && !e.isSpectator() && e.isPickable())) {
            var box = candidate.getBoundingBox().inflate(.12);
            Vec3 hit = box.contains(eye) ? eye : box.clip(eye, limit).orElse(null);
            if (hit != null && eye.distanceToSqr(hit) <= nearest) {
                nearest = eye.distanceToSqr(hit);
                picked = candidate;
            }
        }
        return picked != null && visible(player, picked, player.getBoundingBox().getCenter(), eye) ? picked : null;
    }

    public static boolean open(ServerPlayer player, Aim aim) {
        return configure(player, aim, null);
    }

    public static boolean switchMode(ServerPlayer player, boolean automatic) {
        var level = player.serverLevel();
        var casts = CASTS.get(level);
        Cast previous = casts == null ? null : casts.get(player.getUUID());
        if (previous == null || !previous.field.live(level.getGameTime()) || previous.field.automatic() == automatic)
            return true;
        Aim aim = aim(player,automatic);
        return aim != null && configure(player,aim,previous);
    }

    private static boolean configure(ServerPlayer player, Aim aim, Cast previous) {
        ServerLevel level = player.serverLevel();
        Vec3 origin = previous == null ? player.getBoundingBox().getCenter() : previous.field.origin();
        Vec3 sight = previous == null ? player.getEyePosition() : previous.sight;
        boolean automatic = aim.target == null;
        Vec3 preferred;
        List<Vec3> ends;
        List<LivingEntity> subjects;
        if (automatic) {
            subjects = nearbyTargets(player, origin);
            ends = lanes(origin, subjects);
            Vec3 motion = player.getKnownMovement().multiply(1,0,1);
            preferred = motion.horizontalDistanceSqr() > .0025 ? motion : player.getLookAngle().reverse();
        } else {
            LivingEntity target = selectedTarget(player, aim.target, origin, sight);
            if (target == null) return false;
            Vec3 end = endpoint(origin, target);
            subjects = List.of(target);
            ends = List.of(end);
            preferred = origin.subtract(end);
        }
        preferred = preferred.multiply(1,0,1).normalize();
        if (preferred.lengthSqr() < .5) preferred = Vec3.directionFromRotation(0, player.getYRot()).reverse();
        Vec3 exit = retreat(player, origin, preferred, ends, automatic);
        long opened = previous == null ? level.getGameTime() : previous.field.opened();
        var field = new FoldField(level.dimension().location(), player.getUUID(), opened, origin, automatic, ends, exit, FoldGait.snapshot(subjects));
        CASTS.computeIfAbsent(level, l -> new HashMap<>()).put(player.getUUID(),
                new Cast(player, sight, preferred, aim, field, previous == null ? new HashMap<>() : previous.held));
        publish(level, field);
        if (previous == null)
            level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.1f, .68f);
        return true;
    }

    static void suspended(ServerLevel level, FoldField field, Projectile shot) {
        var casts = CASTS.get(level);
        Cast cast = casts == null ? null : casts.get(field.owner());
        if (cast != null && cast.field == field)
            cast.held.put(shot, new Stop(level.getGameTime(), shot.position()));
    }

    public static boolean dispel(ServerPlayer player) {
        var casts = CASTS.get(player.serverLevel());
        Cast cast = casts == null ? null : casts.remove(player.getUUID());
        if (cast == null) return false;
        var level = player.serverLevel();
        long now = level.getGameTime();
        if (!cast.field.live(now)) {
            close(level, cast.field, false);
            return false; // At the deadline this press belongs to a new cast.
        }
        boolean turned = false;
        if (player.isShiftKeyDown()) {
            for (var entry : cast.held.entrySet()) {
                Projectile shot = entry.getKey();
                Stop stop = entry.getValue();
                if (now-stop.tick <= 1 && shot.level() == level && shot.position().equals(stop.point))
                    turned |= FoldProjectiles.turn(shot, cast.field);
            }
        }
        close(level, cast.field, turned);
        if (turned) level.playSound(null,BlockPos.containing(cast.field.origin()),SoundEvents.TRIDENT_RETURN,
                SoundSource.PLAYERS,.68f,1.55f);
        return true;
    }

    private static boolean clear(Player player, Vec3 from, Vec3 to) {
        return player.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS;
    }

    private static Vec3 endpoint(Vec3 origin, LivingEntity target) {
        Vec3 at = target.getBoundingBox().getCenter();
        return Math.abs(at.y-origin.y) < .85 ? new Vec3(at.x,origin.y,at.z) : at;
    }

    private static LivingEntity selectedTarget(ServerPlayer caster, UUID id, Vec3 origin, Vec3 sight) {
        if (!(caster.serverLevel().getEntity(id) instanceof LivingEntity target)
                || !target.isAlive() || target.isSpectator()) return null;
        return visible(caster, target, origin, sight) ? target : null;
    }

    private static boolean visible(Player caster, LivingEntity target, Vec3 origin, Vec3 sight) {
        Vec3 center = target.getBoundingBox().getCenter();
        return origin.distanceTo(center) <= FoldField.RANGE + .25 && clear(caster, sight, center);
    }

    private static List<LivingEntity> nearbyTargets(ServerPlayer caster, Vec3 origin) {
        var area = AABB.ofSize(origin, FoldField.RANGE*2, FoldField.RANGE*2, FoldField.RANGE*2);
        var mobs = caster.serverLevel().getEntitiesOfClass(LivingEntity.class, area, e -> e instanceof Enemy
                && e.isAlive() && !caster.isAlliedTo(e) && e.getBoundingBox().getCenter().distanceToSqr(origin) <= FoldField.RANGE*FoldField.RANGE);
        mobs.sort(Comparator.comparingDouble((LivingEntity e) -> e.distanceToSqr(origin)).reversed().thenComparingInt(LivingEntity::getId));
        return mobs.stream().filter(mob -> {
            Vec3 end = endpoint(origin, mob);
            return end.distanceToSqr(origin) >= .04 && clear(caster, origin, end);
        }).limit(FoldField.MAX_ENDS).toList();
    }

    private static List<Vec3> lanes(Vec3 origin, List<LivingEntity> subjects) {
        List<Vec3> ends = new ArrayList<>();
        for (LivingEntity mob : subjects) {
            Vec3 end = endpoint(origin, mob);
            Vec3 delta = end.subtract(origin);
            boolean covered = ends.stream().anyMatch(other -> {
                Vec3 axis = other.subtract(origin).normalize();
                return axis.dot(delta.normalize()) > .92 && delta.cross(axis).lengthSqr() <= FoldField.RADIUS*FoldField.RADIUS;
            });
            if (!covered) ends.add(end);
        }
        return ends;
    }

    private static Vec3 retreat(ServerPlayer player, Vec3 origin, Vec3 preferred, List<Vec3> ends, boolean automatic) {
        // Try the intended movement first, then fan out alternately to either side.
        Vec3 best = null;
        for (int i=0; i<(automatic ? 8 : 1); i++) {
            int eighths = (i+1)/2 * (i%2 == 0 ? -1 : 1);
            Vec3 dir = preferred.yRot((float)(eighths*Math.PI/4));
            if (ends.stream().anyMatch(end -> end.subtract(origin).normalize().dot(dir) > .68)) continue;
            Vec3 candidate = walkableEnd(player, origin, dir);
            if (candidate != null && (best == null || origin.distanceToSqr(candidate) > origin.distanceToSqr(best))) best = candidate;
            if (best != null && origin.distanceToSqr(best) >= 24.999) break;
        }
        return best;
    }

    private static Vec3 walkableEnd(ServerPlayer player, Vec3 origin, Vec3 direction) {
        var level = player.serverLevel();
        double height = player.getBbHeight(), radius = player.getBbWidth()*.5;
        Vec3 last = null;
        for (int i=1; i<=20; i++) {
            Vec3 at = origin.add(direction.scale(i*.25));
            double floor = at.y-height*.5;
            AABB body = new AABB(at.x-radius, floor+.001, at.z-radius, at.x+radius, floor+height, at.z+radius);
            BlockPos pos = BlockPos.containing(at.x, floor, at.z);
            if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(body) || !level.noCollision(player, body)
                    || !level.getBlockCollisions(player, new AABB(at.x-.14,floor-.18,at.z-.14,at.x+.14,floor+.001,at.z+.14)).iterator().hasNext()) break;
            if (i >= 4) last = at;
        }
        return last;
    }

    private static void publish(ServerLevel level, FoldField field) {
        field.apply(level);
        for (var observer : level.players()) {
            if ((field.opened() < 0 || observer.distanceToSqr(field.origin()) < 96*96) && observer.connection.hasChannel(FoldField.TYPE))
                PacketDistributor.sendToPlayer(observer, field);
        }
    }

    private static void close(ServerLevel level, FoldField field, boolean turned) {
        publish(level, field.closing(turned));
        level.playSound(null, BlockPos.containing(field.origin()), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, .8f, 1.35f);
    }

    @SubscribeEvent public static void tick(LevelTickEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var casts = CASTS.get(level);
        if (casts == null || casts.isEmpty()) return;
        long now = level.getGameTime();
        for (var it = casts.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            Cast cast = entry.getValue();
            FoldField old = cast.field;
            if (!old.live(now) || cast.caster.level() != level || !cast.caster.isAlive() || cast.caster.isRemoved()) {
                close(level, old, false);
                it.remove();
            } else if ((now-old.opened()) % 4 == 0) {
                boolean automatic = old.automatic();
                List<LivingEntity> subjects;
                Vec3 preferred = cast.preferredExit;
                if (automatic) {
                    subjects = nearbyTargets(cast.caster, old.origin());
                } else {
                    // Use the same eye ray as the cast, even after the caster takes the short exit.
                    LivingEntity target = selectedTarget(cast.caster, cast.aim.target, old.origin(), cast.sight);
                    if (target == null) {
                        close(level, old, false);
                        it.remove();
                        continue;
                    }
                    subjects = List.of(target);
                    Vec3 away = old.origin().subtract(target.getBoundingBox().getCenter()).multiply(1,0,1);
                    if (away.lengthSqr() > 1e-6) preferred = away.normalize();
                }
                List<Vec3> ends = lanes(old.origin(), subjects);
                Vec3 exit = retreat(cast.caster, old.origin(), preferred, ends, automatic);
                var next = new FoldField(old.dimension(), old.owner(), old.opened(), old.origin(), automatic, ends, exit, FoldGait.snapshot(subjects));
                if (!next.equals(old) || (now-old.opened()) % 16 == 0) {
                    entry.setValue(new Cast(cast.caster, cast.sight, cast.preferredExit, cast.aim, next, cast.held));
                    publish(level, next);
                }
            }
        }
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level) FoldField.unload(level);
        if (event.getLevel() instanceof ServerLevel level) CASTS.remove(level);
    }
}
