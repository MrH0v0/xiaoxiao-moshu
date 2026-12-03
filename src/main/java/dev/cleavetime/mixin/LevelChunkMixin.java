package dev.cleavetime.mixin;

import dev.cleavetime.time.LocalTime;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
abstract class LevelChunkMixin {
    @Inject(method = "setBlockState", at = @At("HEAD"))
    private void cleavetime$beforeBlock(BlockPos pos, BlockState next, boolean moving, CallbackInfoReturnable<BlockState> ci) {
        LevelChunk chunk = (LevelChunk)(Object)this;
        Level level = chunk.getLevel();
        if (!(level instanceof ServerLevel server)) return;
        BlockState old = chunk.getBlockState(pos);
        if (old != next) LocalTime.beforeBlock(server,pos,old,old.hasBlockEntity() ? chunk.getBlockEntity(pos) : null);
    }
}
