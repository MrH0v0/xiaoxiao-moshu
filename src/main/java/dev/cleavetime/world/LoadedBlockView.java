package dev.cleavetime.world;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;

/** Collision shapes can query their neighbours. Keep all of those reads inside loaded chunks. */
public record LoadedBlockView(ServerLevel level) implements BlockGetter {
    public LevelChunk chunk(BlockPos pos) {
        return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
    }

    @Override public BlockState getBlockState(BlockPos pos) {
        LevelChunk chunk = chunk(pos);
        return chunk == null ? Blocks.AIR.defaultBlockState() : chunk.getBlockState(pos);
    }
    @Override public BlockEntity getBlockEntity(BlockPos pos) {
        LevelChunk chunk = chunk(pos);
        return chunk == null ? null : chunk.getBlockEntity(pos);
    }
    @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
    @Override public int getHeight() { return level.getHeight(); }
    @Override public int getMinBuildHeight() { return level.getMinBuildHeight(); }
}
