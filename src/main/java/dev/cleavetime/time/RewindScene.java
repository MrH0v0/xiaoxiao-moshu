package dev.cleavetime.time;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Read-only scenery around the damaged part. Positions are always world coordinates. */
public final class RewindScene {
    private RewindScene() {}

    public static final int MODEL_LIMIT = 1280;
    public static final double WATER_TOP = 8.0 / 9 - .001;
    public static final int PENDULUM_TICK = 41; // 2.05 s into the recovery recording
    public static final int END_TICK = PENDULUM_TICK + 13;

    public static BlockPos focus(Level level, RewindMemory memory) {
        return memory.cells().keySet().stream().filter(p -> level.hasChunkAt(p))
                .filter(p -> memory.cells().get(p).getRenderShape() == RenderShape.MODEL)
                .min(Comparator.comparingInt((BlockPos p) -> memory.cells().get(p).getLightEmission(level,p) > 0 ? 0 : 1)
                        .thenComparingDouble(p -> p.distSqr(memory.center())).thenComparingLong(BlockPos::asLong))
                .orElse(null);
    }

    /** Only fill unchanged, connected masonry in the reflection. In air, show just the missing pieces. */
    public static Map<BlockPos,BlockState> models(Level level, RewindMemory memory, BlockPos focus, boolean reflected) {
        var models = new LinkedHashMap<BlockPos,BlockState>();
        memory.cells().keySet().stream().sorted(Comparator.comparingDouble((BlockPos p) -> p.distSqr(focus))
                .thenComparingLong(BlockPos::asLong)).forEach(p -> {
            var past = memory.cells().get(p);
            if (level.hasChunkAt(p) && past.getRenderShape() == RenderShape.MODEL) models.put(p,past);
        });
        if (!reflected) return models;
        var queue = new ArrayDeque<>(models.keySet());
        var seen = new HashSet<>(memory.cells().keySet()); // Includes places which used to be empty.
        while (!queue.isEmpty() && models.size() < MODEL_LIMIT) {
            var p = queue.removeFirst();
            for (Direction d : Direction.values()) {
                var next = p.relative(d);
                if (next.distSqr(focus) > 17*17 || !seen.add(next) || !level.hasChunkAt(next)) continue;
                var state = level.getBlockState(next);
                if (state.getRenderShape() != RenderShape.MODEL) continue;
                models.put(next,state);
                if (models.size() == MODEL_LIMIT) break;
                queue.addLast(next);
            }
        }
        return models;
    }

    public record Pool(BlockPos tile, Vec3 source) {
        public double height() { return tile.getY()+WATER_TOP; }
    }

    /** The eye-to-virtual-object ray crosses this point on the real lake. */
    public static Vec3 intersection(Vec3 eye, Vec3 object, double plane) {
        double a = eye.y-plane, b = object.y-plane;
        if (a <= .04 || b <= .04) return null;
        return eye.lerp(new Vec3(object.x,plane-b,object.z),a/(a+b));
    }

    public static Pool pool(Level level, Vec3 eye, Vec3 object) {
        int start = (int)Math.floor(Math.min(eye.y,object.y)-WATER_TOP);
        int bottom = Math.max(level.getMinBuildHeight(),(int)Math.floor(object.y)-20);
        for (int y=start;y>=bottom;y--) {
            Vec3 ray = intersection(eye,object,y+WATER_TOP);
            if (ray == null || ray.distanceToSqr(object) > 48*48) continue;
            BlockPos at = BlockPos.containing(ray.x,y,ray.z);
            int count = 0;
            BlockPos best = null;
            double nearest = Double.POSITIVE_INFINITY;
            for (int dx=-2;dx<=2;dx++) for (int dz=-2;dz<=2;dz++) {
                var tile = at.offset(dx,0,dz);
                if (!flat(level,tile)) continue;
                count++;
                double dist = Vec3.atCenterOf(tile).distanceToSqr(ray);
                if (dist < nearest) { nearest = dist; best = tile; }
            }
            if (count >= 4) {
                Vec3 source = best.equals(at) ? ray : Vec3.atBottomCenterOf(best).add(0,WATER_TOP,0);
                if (visible(level,eye,source.add(0,.015,0))) return new Pool(best,source);
            }
        }
        return null;
    }

    private static boolean visible(Level level, Vec3 eye, Vec3 point) {
        return level.clip(new ClipContext(eye,point,ClipContext.Block.VISUAL,ClipContext.Fluid.NONE,
                CollisionContext.empty())).getType() == HitResult.Type.MISS;
    }

    /** An isolated falling stream, a submerged top, a waterlogged block and a sloping edge
     * do not share a mirror plane. Solid shores do not lower the four corner heights. */
    public static boolean flat(Level level, BlockPos tile) {
        if (!level.hasChunkAt(tile) || !source(level.getBlockState(tile)) || !level.getBlockState(tile.above()).isAir())
            return false;
        var cursor = new BlockPos.MutableBlockPos();
        for (int x=-1;x<=1;x++) for (int z=-1;z<=1;z++) {
            if (x == 0 && z == 0) continue;
            cursor.setWithOffset(tile,x,0,z);
            if (!level.hasChunkAt(cursor)) return false;
            var neighbor = level.getBlockState(cursor);
            if (source(neighbor)) {
                if (!level.getFluidState(cursor.move(Direction.UP)).isEmpty()) return false;
            } else if (!neighbor.isSolid() || !neighbor.getFluidState().isEmpty()) return false;
        }
        return true;
    }

    private static boolean source(BlockState state) {
        return state.is(Blocks.WATER) && state.getFluidState().isSource();
    }

    public record Coda(Vec3 start, Vec3 end, Vec3 side, boolean water, boolean lit) {
        public Vec3 point(double progress) {
            double u = Math.clamp(progress,0,1);
            double t = u*u*(3-2*u);
            double rise = Math.sin(Math.PI*t);
            return start.lerp(end,t).add(side.scale(rise*.27)).add(0,rise*(water ? .53 : .16),0);
        }
    }

    /** Resolve at the end of the monochrome interval so vanilla block updates have arrived.
     * A removed block or an entity-only rewind can always return to the seal itself. */
    public static Coda coda(Level level, Vec3 eye, Vec3 anchor, RewindMemory landing, List<BlockPos> samples) {
        BlockPos pos = landing == null ? null : focus(level,landing);
        if (pos != null && (level.getBlockState(pos) != landing.cells().get(pos) || !reachable(level,eye,pos))) pos = null;
        if (pos == null) pos = samples.stream().filter(level::hasChunkAt)
                .filter(p -> level.getBlockState(p).getRenderShape() == RenderShape.MODEL)
                .filter(p -> reachable(level,eye,p))
                .min(Comparator.comparingInt(p -> level.getBlockState(p).getLightEmission(level,p) > 0 ? 0 : 1))
                .orElse(null);
        Vec3 end = anchor.add(0,.16,0);
        Vec3 object = end;
        boolean lit = false;
        if (pos != null) {
            var state = level.getBlockState(pos);
            var shape = state.getShape(level,pos);
            var box = shape.isEmpty() ? new AABB(pos) : shape.bounds().move(pos);
            lit = state.getLightEmission(level,pos) > 0;
            object = box.getCenter();
            Vec3 aim = lit ? object : new Vec3(object.x,box.maxY-.025,object.z);
            end = box.inflate(.042).clip(eye,aim).orElse(aim);
        }
        Vec3 toEye = eye.subtract(end).normalize();
        Vec3 side = toEye.cross(new Vec3(0,1,0)).normalize();
        var pool = pool(level,eye,object);
        Vec3 start = pool == null ? end.add(0,1.32,0).add(side.scale(-.65)).add(toEye.scale(.47))
                : pool.source.add(0,.04,0);
        return new Coda(start,end,side,pool != null,lit);
    }

    private static boolean reachable(Level level, Vec3 eye, BlockPos p) {
        var hit = level.clip(new ClipContext(eye,Vec3.atCenterOf(p),ClipContext.Block.VISUAL,
                ClipContext.Fluid.NONE,CollisionContext.empty()));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(p);
    }
}
