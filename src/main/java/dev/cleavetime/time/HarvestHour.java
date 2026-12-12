package dev.cleavetime.time;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;

/** IV. The server and the sun hand share a sweep plane, including for diagonal casts. */
public final class HarvestHour {
    private static final int REACH = 12;
    public static final int RISE = 14, SWEEP = 64, DURATION = RISE + SWEEP + 16;

    // Three world points travel on the existing trace channel: spindle, right foot, near edge.
    public record Dial(Vec3 center, Vec3 right, Vec3 forward, double radius, double depth) {
        public static Dial read(List<Vec3> points) {
            Vec3 x = points.get(1).subtract(points.getFirst());
            Vec3 z = points.getFirst().subtract(points.get(2));
            return new Dial(points.getFirst(), x.normalize(), z.normalize(), x.length(), z.length());
        }

        List<Vec3> points() {
            return List.of(center, center.add(right.scale(radius)), center.subtract(forward.scale(depth)));
        }

        int when(Vec3 point) {
            double fraction = .5 + point.subtract(center).dot(right) / (2 * radius);
            return RISE + (int)Math.round(SWEEP * Math.clamp(fraction, 0, 1));
        }
    }

    private record Growth(BlockPos pos, BlockState seed, int tick) {}
    private final ServerPlayer caster;
    private final long start;
    private final Dial dial;
    private final Queue<Growth> rows;

    private HarvestHour(ServerPlayer caster, Dial dial, List<Growth> rows) {
        this.caster = caster;
        this.start = caster.level().getGameTime();
        this.dial = dial;
        rows.sort(Comparator.comparingInt(Growth::tick));
        this.rows = new ArrayDeque<>(rows);
    }

    static HarvestHour cast(ServerPlayer p) {
        var l = p.serverLevel();
        var eye = p.getEyePosition();
        var hit = l.clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(48)),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
        if (hit.getType() != HitResult.Type.BLOCK) return null;
        BlockPos seed = hit.getBlockPos();
        if (l.getBlockState(seed).getBlock() instanceof CropBlock) seed = seed.below();
        if (!l.getBlockState(seed).is(Blocks.FARMLAND)) return null;

        // Flood only connected, already loaded soil. A single irrigation channel can join two beds.
        var field = new ArrayList<BlockPos>();
        var work = new ArrayDeque<BlockPos>();
        var seen = new HashSet<BlockPos>();
        work.add(seed);
        while (!work.isEmpty()) {
            var at = work.remove();
            if (Math.abs(at.getX() - seed.getX()) > REACH || Math.abs(at.getZ() - seed.getZ()) > REACH
                    || !seen.add(at) || !l.isLoaded(at) || !l.getBlockState(at).is(Blocks.FARMLAND)) continue;
            field.add(at.above());
            for (var d : Direction.Plane.HORIZONTAL) {
                var next = at.relative(d);
                if (l.isLoaded(next) && l.getBlockState(next).is(Blocks.WATER)) next = next.relative(d);
                work.add(next);
            }
        }
        if (field.isEmpty()) return null;
        Vec3 f = Vec3.directionFromRotation(0, p.getYRot()).normalize(), r = new Vec3(-f.z, 0, f.x);
        Vec3 base = Vec3.atBottomCenterOf(seed.above());
        double left = 0, right = 0, back = 0, front = 0;
        for (var at : field) {
            var delta = Vec3.atBottomCenterOf(at).subtract(base);
            left = Math.min(left, delta.dot(r)); right = Math.max(right, delta.dot(r));
            back = Math.max(back, delta.dot(f)); front = Math.min(front, delta.dot(f));
        }
        double radius = Math.max(3, (right - left) / 2 + .65);
        // Keep the arch beyond the plants even when aiming straight down beside one's feet.
        back = Math.max(back + .6, p.position().subtract(base).dot(f) + Math.max(5, radius * 1.24));
        var dial = new Dial(base.add(r.scale((left + right) * .5)).add(f.scale(back)), r, f, radius, back - front + .5);
        var rows = new ArrayList<Growth>();
        for (var pos : field) {
            var state = l.getBlockState(pos);
            if (state.getBlock() instanceof CropBlock crop && !crop.isMaxAge(state)
                    && crop.getStateDefinition().getProperty("age") instanceof IntegerProperty age
                    && age.getPossibleValues().contains(crop.getMaxAge())
                    && crop.getStateForAge(crop.getMaxAge()).is(crop) && p.mayInteract(l, pos)) {
                rows.add(new Growth(pos, state, dial.when(Vec3.atCenterOf(pos))));
            }
        }
        if (rows.isEmpty()) return null;
        HourTrace.show(l, 4, p.getId(), DURATION, dial.points());
        l.playSound(null, seed, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, .72f, 1.6f);
        return new HarvestHour(p, dial, rows);
    }

    boolean finished(ServerLevel l) {
        if (caster.isRemoved() || !caster.isAlive() || caster.level() != l) return true;
        int age = (int)(l.getGameTime() - start);
        while (!rows.isEmpty() && rows.peek().tick <= age) {
            var row = rows.remove();
            var pos = row.pos;
            if (!l.isLoaded(pos) || !caster.mayInteract(l, pos) || !l.getBlockState(pos.below()).is(Blocks.FARMLAND)) continue;
            var state = l.getBlockState(pos);
            if (!state.is(row.seed.getBlock()) || !state.canSurvive(l, pos)) continue;
            var crop = (CropBlock)state.getBlock();
            if (crop.isMaxAge(state) || crop.getAge(state) < crop.getAge(row.seed)) continue;
            if (!CommonHooks.canCropGrow(l, pos, state, true) || l.getBlockState(pos) != state) continue;
            // Preserve any extra properties on a crop. Never harvest, drop items or change block types.
            var mature = state.setValue((IntegerProperty)crop.getStateDefinition().getProperty("age"), crop.getMaxAge());
            if (l.setBlock(pos, mature, Block.UPDATE_CLIENTS)) CommonHooks.fireCropGrowPost(l, pos, state);
        }
        if (age >= RISE && age <= RISE + SWEEP && (age - RISE) % 8 == 0) {
            int note = (age - RISE) / 8;
            Vec3 chime = dial.center.add(dial.right.scale(dial.radius * (note / 4.0 - 1)))
                    .subtract(dial.forward.scale(.45 * dial.depth));
            l.playSound(null, BlockPos.containing(chime), SoundEvents.NOTE_BLOCK_BELL.value(),
                    SoundSource.PLAYERS, .63f, (float)Math.pow(2, (note - 4) / 6.0));
        }
        return age >= DURATION;
    }
}
