package dev.cleavetime.ea;

import dev.cleavetime.cleave.TerrainCut;
import dev.cleavetime.world.LoadedBlockView;
import dev.cleavetime.world.TerrainDestruction;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.Vec3;

/** Opens the directional wind contact and starts a separate ground fracture on the first exposed stratum. */
final class EaScar {
    private static final double MAX_ACROSS = 4.35;
    private static final double MAX_HEIGHT = 2.7;
    private static final int MAX_LIFTS = 2;
    private static final int MAX_PARTICLE_SOURCES = 4;

    private final Vec3 origin;
    private final Vec3 direction;
    private final Vec3 side;
    private final Vec3 up;
    private boolean surfaceReached;
    private final Vec3 heading;
    private final double widthScale;
    private final double power;
    private EaFaultTerrain fault;
    private boolean faultSpent;

    EaScar(Vec3 origin, Vec3 direction) {
        this(origin, direction, new Vec3(1, 0, 0),1);
    }

    EaScar(Vec3 origin, Vec3 direction, Vec3 verticalHeading, double power) {
        this.power = power;
        this.widthScale = 1 + 1.10 * EaCast.overdrive(power);
        double horizontal = direction.horizontalDistance();
        this.heading = horizontal < 1e-6 ? verticalHeading : new Vec3(direction.x / horizontal, 0, direction.z / horizontal);
        this.origin = origin;
        this.direction = direction;
        this.side = EaRift.side(direction);
        this.up = EaRift.up(direction);
    }

    void open(ServerLevel level, ServerPlayer caster, double from, double to) {
        Vec3 start = origin.add(direction.scale(from));
        Vec3 end = origin.add(direction.scale(to));
        // Scan only the incoming slice, using the same cross-section as insideScar.
        AABB bounds = new AABB(start, end).inflate(
                widthScale*(Math.abs(side.x) * MAX_ACROSS + Math.abs(up.x) * MAX_HEIGHT),
                widthScale*(Math.abs(side.y) * MAX_ACROSS + Math.abs(up.y) * MAX_HEIGHT),
                widthScale*(Math.abs(side.z) * MAX_ACROSS + Math.abs(up.z) * MAX_HEIGHT));
        var view = new LoadedBlockView(level);
        var opening = new LinkedHashMap<BlockPos, BlockState>();
        for (BlockPos pos : BlockPos.betweenClosed(Mth.floor(bounds.minX), Mth.floor(bounds.minY), Mth.floor(bounds.minZ),
                Mth.floor(bounds.maxX), Mth.floor(bounds.maxY), Mth.floor(bounds.maxZ))) {
            Vec3 offset = Vec3.atCenterOf(pos).subtract(origin);
            double distance = offset.dot(direction);
            if (distance <= from || distance > to || !insideScar(offset, distance)) continue;
            BlockState state = view.getBlockState(pos);
            if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty()
                    || state.getDestroySpeed(view, pos) < 0 || !canWrite(view, caster, pos)) continue;
            opening.put(pos.immutable(), state);
        }

        if (opening.isEmpty()) return;
        var lifts = new ArrayList<Lift>(MAX_LIFTS);
        BlockPos fragment = null;
        double bestEdge = Double.NEGATIVE_INFINITY;
        int bank = ((int) from / 4 & 1) == 0 ? -1 : 1;
        int particles = 0;
        if (!faultSpent && fault == null) {
            // Use the eligible face closest to the centre of the arriving slice. Block iteration
            // order otherwise consistently starts a steep strike on the outermost corner.
            BlockPos seed = null;
            double nearest = Double.POSITIVE_INFINITY;
            for (var entry : opening.entrySet()) {
                if (!faultMaterial(entry.getValue()) || !EaFaultTerrain.exposed(view, entry.getKey())) continue;
                double d = Vec3.atCenterOf(entry.getKey()).distanceToSqr(start);
                if (d < nearest) { nearest = d; seed = entry.getKey(); }
            }
            if (seed != null) fault = new EaFaultTerrain(seed, heading,power,origin,direction);
        }
        for (var entry : opening.entrySet()) {
            BlockPos source = entry.getKey();
            BlockState state = entry.getValue();
            if (!EaFaultTerrain.exposed(view, source)) continue;
            if (fault != null && faultMaterial(state)) fault.rememberFace(source, state);
            double edge = Vec3.atCenterOf(source).subtract(start).dot(side) * bank;
            if (edge > bestEdge && state.isCollisionShapeFullBlock(view, source)) {
                bestEdge = edge;
                fragment = source;
            }
            // The expanding plate will remove the support under a displaced block.
            // Keep the raised bank only on a normal, narrow stroke.
            if (power <= 1 && lifts.size() < MAX_LIFTS && direction.horizontalDistanceSqr() > 0.0625 && canLift(state)) {
                Lift lift = planLift(view, caster, source, state, opening, lifts);
                if (lift != null) lifts.add(lift);
            }
            if (particles < MAX_PARTICLE_SOURCES) {
                Vec3 center = Vec3.atCenterOf(source);
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), center.x, center.y + 0.4, center.z,
                        9, 0.4, 0.65, 0.4, 0.24);
                particles++;
            }
        }
        TerrainCut.apply(level, opening);
        if (fault != null) fault.confirmRay(view, opening);
        if (fragment != null && TerrainDestruction.allowed(level) && view.getBlockState(fragment).isAir()) {
            double flank = Vec3.atCenterOf(fragment).subtract(start).dot(side);
            Vec3 out = side.scale(Math.abs(flank) < .1 ? bank : Math.signum(flank)).add(direction.scale(.35));
            new EaImpact(fragment, opening.get(fragment), level.getGameTime(), (float) Math.atan2(out.z, out.x),
                    (float) Math.atan2(direction.z, direction.x), !surfaceReached,false,(float)power).broadcast(level);
            surfaceReached = true;
        }
        for (Lift lift : lifts) {
            if (!TerrainDestruction.allowed(level)) break;
            if (view.getBlockState(lift.source).isAir() && canPlace(view, caster, lift.destination)) {
                level.setBlock(lift.destination, lift.state, Block.UPDATE_ALL);
            }
        }
    }

    boolean propagating() { return fault != null && !fault.finished(); }

    void propagate(ServerLevel level, ServerPlayer caster) {
        if (!TerrainDestruction.allowed(level) || !caster.mayBuild() || caster.isSpectator()) {
            cancelFault();
        } else if (fault != null) {
            fault.advance(new LoadedBlockView(level), caster);
            if (fault.finished()) {
                fault = null;
                faultSpent = true;
            }
        }
    }

    void cancelFault() {
        if (fault != null) {
            faultSpent = true;
            fault = null;
        }
    }

    static boolean faultMaterial(BlockState state) {
        return canLift(state) || state.is(Blocks.DIRT_PATH) || state.is(BlockTags.SAND) || state.is(Blocks.GRAVEL) || state.is(Blocks.SANDSTONE)
                || state.is(Blocks.RED_SANDSTONE) || state.is(Blocks.END_STONE)
                || state.is(Blocks.CLAY) || state.is(Blocks.CALCITE) || state.is(Blocks.TUFF)
                || state.is(BlockTags.TERRACOTTA) || state.is(Blocks.SNOW_BLOCK)
                || state.is(BlockTags.COAL_ORES) || state.is(BlockTags.COPPER_ORES) || state.is(BlockTags.IRON_ORES)
                || state.is(BlockTags.GOLD_ORES) || state.is(BlockTags.DIAMOND_ORES) || state.is(BlockTags.REDSTONE_ORES)
                || state.is(BlockTags.LAPIS_ORES) || state.is(BlockTags.EMERALD_ORES);
    }

    private boolean insideScar(Vec3 offset, double distance) {
        double across = offset.dot(side)/widthScale;
        double height = offset.dot(up)/widthScale;
        double growth = EaRift.radius(distance);
        double seam = 0.9 + 0.13 * growth;
        boolean core = Math.abs(across) <= seam && height >= -1.8 && height <= 2.6;
        if (core) return true;
        // Lower only one side of the seam. The other keeps its original layers exposed in the wall.
        double bank = 2.05 + 0.32 * growth;
        return across > seam && across <= bank && height >= -2.65 + 0.26 * across && height <= 0.25;
    }

    /** A protected surface can split the air above it. A stroke through clear sky opens at its far end. */
    EaImpact unbrokenContact(ServerLevel level, double from, double to) {
        if (surfaceReached) return null;
        Vec3 start = origin.add(direction.scale(from));
        Vec3 end = origin.add(direction.scale(to));
        var hit = new LoadedBlockView(level).clip(new ClipContext(start, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, CollisionContext.empty()));
        boolean touched = hit.getType() == HitResult.Type.BLOCK;
        if (!touched && to < EaRift.range(power) - 1.e-6) return null;
        surfaceReached = true;
        BlockPos source = touched ? hit.getBlockPos() : BlockPos.containing(end);
        return new EaImpact(source, Blocks.AIR.defaultBlockState(), level.getGameTime(), 0,
                (float) Math.atan2(direction.z, direction.x), true, !touched,(float)power);
    }

    private Lift planLift(LoadedBlockView view, ServerPlayer caster, BlockPos source, BlockState state,
                          Map<BlockPos, BlockState> opening, List<Lift> lifts) {
        Vec3 center = Vec3.atCenterOf(source);
        if (center.subtract(origin).dot(side) >= -0.25) return null;
        for (int step = 1; step <= 3; step++) {
            BlockPos destination = BlockPos.containing(center.subtract(side.scale(step)).add(0, 1, 0));
            Vec3 offset = Vec3.atCenterOf(destination).subtract(origin);
            if (insideScar(offset, offset.dot(direction)) || opening.containsKey(destination.below())
                    || lifts.stream().anyMatch(lift -> lift.destination.equals(destination))) continue;
            if (canPlace(view, caster, destination)) return new Lift(source, destination, state);
        }
        return null;
    }

    private static boolean canLift(BlockState state) {
        return state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.BASE_STONE_NETHER) || state.is(BlockTags.DIRT);
    }

    private static boolean canPlace(LoadedBlockView view, ServerPlayer caster, BlockPos pos) {
        return canWrite(view, caster, pos) && view.getBlockState(pos).isAir()
                && view.getBlockState(pos.below()).isFaceSturdy(view, pos.below(), Direction.UP);
    }

    static boolean canWrite(LoadedBlockView view, ServerPlayer caster, BlockPos pos) {
        var level = view.level();
        // Neighbour notifications stay on the loaded side of a chunk boundary.
        return caster.isAlive() && caster.serverLevel() == level && caster.mayBuild() && !caster.isSpectator()
                && !level.isOutsideBuildHeight(pos) && level.getWorldBorder().isWithinBounds(pos)
                && level.mayInteract(caster, pos) && view.chunk(pos) != null
                && view.chunk(pos.north()) != null && view.chunk(pos.south()) != null
                && view.chunk(pos.east()) != null && view.chunk(pos.west()) != null;
    }

    private record Lift(BlockPos source, BlockPos destination, BlockState state) {}
}
