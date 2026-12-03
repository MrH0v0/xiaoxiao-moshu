package dev.cleavetime.net;

import dev.cleavetime.world.LoadedBlockView;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

record RewindTarget(BlockPos block, Vec3 surface) {
    static final int RANGE = 100;

    static Optional<RewindTarget> pick(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        LoadedBlockView view = new LoadedBlockView(level);
        Vec3 eye = player.getEyePosition();
        // Vanilla clips open-ended segments. Include the face exactly at maximum reach.
        Vec3 end = eye.add(player.getLookAngle().normalize().scale(RANGE + 1e-6));
        return BlockGetter.traverseBlocks(eye, end, CollisionContext.of(player), (context, pos) -> {
            LevelChunk chunk = view.chunk(pos);
            if (chunk == null || !level.getWorldBorder().isWithinBounds(pos)) return Optional.empty();
            BlockState state = chunk.getBlockState(pos);
            if (state.isAir()) return null; // Continue walking the ray.
            var outline = state.getShape(view, pos, context);
            var hit = outline.clip(eye, end, pos);
            if (hit == null || eye.distanceToSqr(hit.getLocation()) > RANGE * RANGE + 1e-9) return null;
            Vec3 surface = Vec3.atBottomCenterOf(pos).add(0, outline.max(Direction.Axis.Y), 0);
            return Optional.of(new RewindTarget(pos.immutable(), surface));
        }, context -> Optional.empty());
    }

}
