package dev.cleavetime.cleave;

import dev.cleavetime.CleaveConfig;
import dev.cleavetime.time.LocalTime;
import dev.cleavetime.world.TerrainDestruction;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Cleave {
    private Cleave() {}

    public static int range(boolean unbound) {
        return unbound ? 100 : CleaveConfig.rangeBlocks();
    }

    public static Component cast(ServerLevel level, Vec3 eye, Vec3 startRay, Vec3 endRay) {
        return cast(level, eye, startRay, endRay, null);
    }

    public static Component cast(ServerLevel level, Vec3 eye, Vec3 startRay, Vec3 endRay, @Nullable ServerPlayer caster) {
        return castPath(level, eye, List.of(startRay, endRay), caster);
    }

    static final class Segment {
        final Vec3 start, end, normal, swipe, forward;
        final TerrainCut terrain;
        final List<TerrainCut.Wound> wounds = new ArrayList<>();
        final Map<BlockPos,TerrainCut.Sample> samples = new LinkedHashMap<>();
        final List<Vec3> mobContacts = new ArrayList<>();
        CleaveEffects.Impact impact;

        Segment(ServerLevel level, Vec3 eye, Vec3 start, Vec3 end, int range) {
            this.start = start;
            this.end = end;
            Vec3 winding = start.cross(end).normalize();
            // Fix the sign for vertical planes too, so retracing a line keeps the same side.
            normal = (winding.y < 0 || winding.y == 0 && (winding.x < 0 || winding.x == 0 && winding.z < 0))
                ? winding.reverse() : winding;
            swipe = end.subtract(start).normalize();
            forward = start.add(end).normalize();
            terrain = new TerrainCut(level, eye, normal, range);
        }

        void locate(ServerLevel level, Vec3 eye, int range, Map<BlockPos,BlockState> opening) {
            List<CleaveEffects.Contact> hits = new ArrayList<>();
            for (var sample : samples.entrySet()) {
                BlockState state = opening.get(sample.getKey());
                if (state != null) hits.add(new CleaveEffects.Contact(sample.getValue().point(), state));
            }
            impact = CleaveEffects.locateSegment(level, eye, swipe, start, end, range, hits, opening);
            if (!mobContacts.isEmpty()) impact = CleaveEffects.includeMobs(eye, swipe, impact, mobContacts);
        }
    }

    public static Component castPath(ServerLevel level, Vec3 eye, List<Vec3> rays, @Nullable ServerPlayer caster) {
        return castPath(level,eye,rays,caster,false);
    }

    public static Component castPath(ServerLevel level, Vec3 eye, List<Vec3> rays, @Nullable ServerPlayer caster, boolean unbound) {
        return castPath(level,eye,rays,caster,unbound,false);
    }

    public static Component castPath(ServerLevel level, Vec3 eye, List<Vec3> rays, @Nullable ServerPlayer caster,
                                     boolean unbound, boolean sky) {
        unbound |= sky;
        int range = sky ? 256 : range(unbound);
        List<Segment> segments = new ArrayList<>();
        List<TerrainCut.Wound> planned = new ArrayList<>();
        for (int i = 1; i < rays.size(); i++) {
            Vec3 start = rays.get(i-1).normalize(), end = rays.get(i).normalize();
            if (!(start.cross(end).lengthSqr() >= 1e-8)) continue;
            Segment segment = new Segment(level, eye, start, end, range);
            segments.add(segment);
        }
        if (sky) {
            Component celestial=SkyCut.tryCut(level,eye,segments,caster);
            if (celestial!=null) return celestial;
        }
        for (Segment segment : segments) {
            segment.terrain.trace(segment.start, segment.end, segment.samples);
            if (!unbound) segment.terrain.planOpenings(segment.samples.keySet(), segment.swipe, segment.forward, segment.wounds);
            planned.addAll(segment.wounds);
        }
        if (segments.isEmpty()) return Component.translatable("message.cleavetime.short_swipe");

        Map<BlockPos,BlockState> opening = new LinkedHashMap<>();
        if (unbound) {
            // trace already enforces reach, loaded chunks and block protection.
            for (Segment segment : segments)
                for (BlockPos p : segment.samples.keySet()) opening.computeIfAbsent(p,level::getBlockState);
        } else for (var wound : TerrainCut.allocate(level, eye, range, planned)) opening.putAll(wound);
        boolean carve = TerrainDestruction.allowed(level);
        if (carve && !opening.isEmpty()) {
            AABB bounds = new AABB(opening.keySet().iterator().next());
            for (BlockPos pos : opening.keySet()) bounds = bounds.minmax(new AABB(pos));
            LocalTime.transaction(level, bounds);
        }

        int killed = 0;
        for (MobCut.Target target : MobCut.plan(level, eye, range, segments)) {
            var slices = CleaveEffects.Slices.from(target);
            if (!MobCut.kill(target, caster)) continue;
            killed++;
            PacketDistributor.sendToPlayersTrackingEntity(target.mob(), slices);
            for (MobCut.Hit hit : target.hits()) hit.segment().mobContacts.add(hit.contact());
        }
        if (killed == 0 && opening.isEmpty()) return Component.translatable("message.cleavetime.no_cut");

        // Raycast against the original surfaces before the blocks are removed.
        for (Segment segment : segments) segment.locate(level, eye, range, opening);
        if (carve) TerrainCut.apply(level, opening, true);
        boolean firstHit = true;
        for (Segment segment : segments) {
            if (segment.impact == null) continue;
            Map<BlockPos,BlockState> local = new LinkedHashMap<>();
            if (carve) for (var wound : segment.wounds) local.putAll(wound.opened);
            if (carve && unbound) {
                // Only surface contacts need lip effects, even for a mountain-sized opening.
                for (var hit : segment.impact.stroke().hits()) {
                    BlockPos p=BlockPos.containing(hit.point().add(segment.forward.scale(0.01)));
                    if (opening.containsKey(p)) local.put(p,opening.get(p));
                }
                if (local.isEmpty() && !segment.samples.isEmpty()) {
                    BlockPos p=segment.samples.keySet().iterator().next();
                    local.put(p,opening.get(p));
                }
            }
            CleaveEffects.strike(level, eye, segment.start, segment.swipe, segment.impact, local, caster, firstHit,
                unbound ? CleaveEffects.Disc.of(eye,segment,sky) : null);
            firstHit = false;
        }
        if (killed == 0) return carve ? Component.translatable("message.cleavetime.gash", opening.size())
                : Component.translatable("message.cleavetime.terrain_protected");
        if (!carve || opening.isEmpty()) return Component.translatable("message.cleavetime.mob_cut", killed);
        return Component.translatable("message.cleavetime.mob_gash", opening.size(), killed);
    }
}
