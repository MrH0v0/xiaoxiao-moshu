package dev.cleavetime.flower;

import dev.cleavetime.world.LoadedBlockView;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Search the exposed surface, not a height map. A bridge, garden wall or unknown chunk ends a jump. */
public final class FlowerField {
    public static final int LIMIT = 512, REACH = 24, MAX_PLANTS = 24;
    private static final double HALF_ANGLE_COS = .5; // 60 degrees to either side of the caster
    public record Bloom(BlockPos at, Wildflower kind, int delay, boolean plant, BlockPos from) {}
    public record Plan(List<Bloom> blooms, int probes) {
        public int cost() { return (int) blooms.stream().filter(Bloom::plant).count(); }
    }
    private record Step(BlockPos at, int walked, double distance, boolean across, BlockPos jump) {}
    private final ServerLevel level;
    private final BlockPos root;
    private final Vec3 forward;
    private final Set<Long> columns = new HashSet<>();
    private final Set<Long> reached = new HashSet<>();
    private final PriorityQueue<Step> front = new PriorityQueue<>(Comparator.comparingDouble(Step::distance)
            .thenComparingLong(s -> s.at.asLong()));

    private FlowerField(ServerPlayer p) {
        level = p.serverLevel();
        root = p.blockPosition();
        double yaw = Math.toRadians(p.getYRot());
        forward = new Vec3(-Math.sin(yaw),0,Math.cos(yaw));
    }

    public static BlockPos aim(ServerPlayer player) {
        var eye = player.getEyePosition();
        var hit = new LoadedBlockView(player.serverLevel()).clip(new ClipContext(eye,
                eye.add(player.getLookAngle().scale(4)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos() : null;
    }

    static boolean soil(BlockState state) {
        return state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT) || state.is(Blocks.COARSE_DIRT)
                || state.is(Blocks.STONE) || state.is(Blocks.ANDESITE) || state.is(Blocks.GRAVEL);
    }

    public static boolean visible(BlockState state) {
        return state.isAir() || state.is(Blocks.SHORT_GRASS) || state.is(Blocks.TALL_GRASS);
    }

    private static boolean clear(BlockState state) { return visible(state) || Wildflower.growing(state)!=null; }

    private static long key(BlockPos at) { return ((long) at.getX()<<32) ^ (at.getZ() & 0xffffffffL); }

    private boolean probe(BlockPos at) {
        long k = key(at);
        if (!columns.contains(k) && columns.size() >= LIMIT) return false;
        columns.add(k);
        return level.isLoaded(at) && level.getWorldBorder().isWithinBounds(at);
    }

    // at is the flower cell, one above its support. Check +- one step without jumping over obstructions.
    private BlockPos surface(BlockPos at) {
        var here = level.getBlockState(at);
        if (soil(here)) return clear(level.getBlockState(at.above())) ? at.above() : null;
        if (!clear(here)) return null;
        var lower = level.getBlockState(at.below());
        if (soil(lower)) return at;
        if (clear(lower) && soil(level.getBlockState(at.below(2)))) return at.below();
        return null;
    }

    private boolean gap(BlockPos at) {
        if (!level.getBlockState(at.above()).isAir()) return false;
        var top = level.getBlockState(at);
        if (top.is(Blocks.WATER)) return true;
        if (!top.isAir()) return false;
        var below = level.getBlockState(at.below());
        var bottom = level.getBlockState(at.below(2));
        return below.is(Blocks.WATER) || below.isAir() && (bottom.isAir() || bottom.is(Blocks.WATER));
    }

    private void extend(Step step, Direction dir) {
        boolean jumped = false;
        for (int i=1; i<=7; i++) {
            BlockPos at = step.at.relative(dir,i);
            int x = at.getX()-root.getX(), z = at.getZ()-root.getZ();
            double depth = x*forward.x + z*forward.z;
            double radius = Math.sqrt(x*x+z*z);
            if (depth+1e-7 < radius*HALF_ANGLE_COS) {
                // A trunk directly under the crosshair must not seal the entire fan.
                // Test a clear shoulder before turning in. Never seed the shoulder itself.
                if (step.walked==0 && i==1 && depth>-.5 && probe(at)) {
                    BlockPos side = surface(at);
                    if (side!=null) {
                        var turn = new Step(side,1,1,false,null);
                        extend(turn,dir.getClockWise());
                        extend(turn,dir.getCounterClockWise());
                    }
                }
                return;
            }
            // A diagonal on open grass costs its radius. Each extra step spent
            // going around a wall still delays the wave and consumes its reach.
            int walked = step.walked+i;
            double distance = radius + (walked-Math.abs(x)-Math.abs(z));
            if (distance>REACH || reached.contains(key(at)) || !probe(at)) return;
            BlockPos next = surface(at);
            if (next != null) {
                if (jumped && !clear(level.getBlockState(next.above()))) return;
                front.add(new Step(next,walked,distance,step.across || jumped,jumped ? step.at : null));
                return;
            }
            // A shoulder is a turn only. Launch a crossing from a real bloom.
            if (step.across || !reached.contains(key(step.at)) || !gap(at)) return;
            jumped = true;
        }
    }

    public static Plan longCast(ServerPlayer p, Wildflower.Memory palette, int budget) {
        var walk = new FlowerField(p);
        var start = walk.root;
        if (!walk.probe(start) || !soil(walk.level.getBlockState(start.below()))) {
            start = start.relative(p.getDirection());
            if (!walk.probe(start)) return new Plan(List.of(),walk.columns.size());
        }
        start = walk.surface(start);
        if (start == null || palette.last() == null) return new Plan(List.of(),walk.columns.size());
        int offset = key(start)==key(walk.root) ? 0 : 1;
        walk.front.add(new Step(start,offset,0,false,null));
        var route = new ArrayList<Step>();
        while (!walk.front.isEmpty()) {
            var step = walk.front.remove();
            if (!walk.reached.add(key(step.at))) continue;
            route.add(step);
            for (var dir : Direction.Plane.HORIZONTAL) walk.extend(step, dir);
        }
        // Alternate banks and depth bands. Spend a small stack along the whole walk.
        List<List<Step>> beds = new ArrayList<>();
        for (int i=0; i<6; i++) beds.add(new ArrayList<>());
        for (var step : route) {
            if (budget == 0 || step.across && step.jump == null || step.distance == 0) continue;
            if (!plantable(p,step.at,palette.last())) continue;
            int band = Math.min(2,(int)step.distance/8);
            beds.get(band*2 + (step.across ? 1 : 0)).add(step);
        }
        Set<BlockPos> selected = new HashSet<>();
        for (int round=0; selected.size()<Math.min(MAX_PLANTS,budget); round++) {
            int before = selected.size();
            for (var bed : beds) {
                if (round < bed.size() && selected.size()<Math.min(MAX_PLANTS,budget))
                    selected.add(bed.get(round).at);
            }
            if (before == selected.size()) break;
        }
        var blooms = new ArrayList<Bloom>();
        for (var s : route) {
            int delay = (int)(s.distance*2.25) + (s.across ? 6 : 0);
            blooms.add(new Bloom(s.at,palette.at(walk.level,s.at,(int)s.distance),delay,selected.contains(s.at),s.jump));
        }
        return new Plan(List.copyOf(blooms), walk.columns.size());
    }

    public static Plan tap(ServerPlayer p, BlockPos ground, Wildflower kind, int budget) {
        var field = new FlowerField(p);
        var blooms = new ArrayList<Bloom>();
        var direction = p.getDirection();
        for (int i=0; i<3; i++) {
            BlockPos at = ground.above().relative(direction,i);
            if (!field.probe(at) || !soil(field.level.getBlockState(at.below()))) break;
            var target=field.level.getBlockState(at);
            if (!clear(target) || !target.isAir() && (i!=0 || budget>0)) break;
            boolean keep = i < budget && plantable(p,at,kind);
            if (i < budget && !keep) break;
            blooms.add(new Bloom(at,kind,i*3,keep,null));
            if (budget==0) {
                for (var d : Direction.Plane.HORIZONTAL) {
                    var side = at.relative(d);
                    if (field.probe(side) && soil(field.level.getBlockState(side.below())) && field.level.isEmptyBlock(side))
                        blooms.add(new Bloom(side,kind,4,false,null));
                }
                break;
            }
        }
        return new Plan(List.copyOf(blooms),field.columns.size());
    }

    static boolean plantable(ServerPlayer p, BlockPos at, Wildflower kind) {
        var l = p.serverLevel();
        return l.isLoaded(at) && !l.isOutsideBuildHeight(at) && l.getWorldBorder().isWithinBounds(at)
                && l.getBlockState(at.below()).is(Blocks.GRASS_BLOCK) && l.isEmptyBlock(at)
                && p.mayBuild() && p.mayInteract(l,at) && p.mayInteract(l,at.below())
                && kind.block.defaultBlockState().canSurvive(l,at);
    }
}
