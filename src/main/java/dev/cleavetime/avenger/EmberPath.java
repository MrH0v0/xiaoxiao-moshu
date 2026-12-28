package dev.cleavetime.avenger;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The reticle and the server sweep the same standing body. Never search beyond the first gap. */
public final class EmberPath {
    public static final int LONG = 12, SHORT = 4;
    private EmberPath() {}

    public static Vec3 heading(float yaw, int forward, int right) {
        double angle = Math.toRadians(yaw);
        Vec3 facing = new Vec3(-Math.sin(angle), 0, Math.cos(angle));
        return forward == 0 && right == 0 ? facing :
                facing.scale(forward).add(-facing.z * right, 0, facing.x * right).normalize();
    }

    private static boolean danger(BlockState state) {
        return state.is(BlockTags.FIRE) || state.is(BlockTags.PORTALS) || state.is(Blocks.MAGMA_BLOCK)
                || state.is(Blocks.CACTUS) || state.is(Blocks.POWDER_SNOW) || state.is(Blocks.WITHER_ROSE)
                || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.POINTED_DRIPSTONE)
                || CampfireBlock.isLitCampfire(state);
    }

    public static boolean grounded(Player p) {
        return !p.isPassenger() && !p.isSleeping() && !p.isFallFlying() && !p.getAbilities().flying
                && !p.isSwimming() && p.onGround();
    }

    public static Vec3 landing(Player p, Vec3 direction, int range) {
        var level = p.level();
        Vec3 origin = p.position(), best = origin;
        if (!grounded(p)) return origin;
        var shape = p.getDimensions(Pose.STANDING);
        AABB last = shape.makeBoundingBox(origin);
        for (int n = 1; n <= range * 4; n++) {
            Vec3 next = origin.add(direction.scale(n * .25));
            AABB body = shape.makeBoundingBox(next);
            AABB sweep = last.minmax(body).deflate(1.0E-6);
            BlockPos floor = BlockPos.containing(next.add(0, -.04, 0));
            // Include the neighbour cells read by connected collision shapes.
            if (!level.isInWorldBounds(floor) || body.maxY > level.getMaxBuildHeight()
                    || !level.getWorldBorder().isWithinBounds(sweep)
                    || !level.hasChunksAt(BlockPos.containing(sweep.minX-1,sweep.minY-1,sweep.minZ-1),
                                          BlockPos.containing(sweep.maxX+1,sweep.maxY+1,sweep.maxZ+1))) break;
            BlockState support = level.getBlockState(floor);
            if (danger(support) || !support.getFluidState().isEmpty()
                    || !level.getBlockCollisions(p, new AABB(next.x-.04,next.y-.05,next.z-.04,
                                                           next.x+.04,next.y,next.z+.04)).iterator().hasNext()
                    || level.getBlockCollisions(p, sweep).iterator().hasNext()
                    || level.containsAnyLiquid(sweep) || level.getBlockStates(sweep).anyMatch(EmberPath::danger)) break;
            if (n >= 8 && level.noCollision(p,body) && level.getEntities(p,body,
                    e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator()).isEmpty()) best = next;
            last = body;
        }
        return best;
    }
}
