package dev.cleavetime.mixin;

import dev.cleavetime.fabric.BlockHooks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Level.class)
abstract class PlacementBlocksMixin {
    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
            at = @At("RETURN"))
    private void cleavetime$record(BlockPos pos, BlockState state, int flags, int depth,
                                   CallbackInfoReturnable<Boolean> ci) {
        if (!ci.getReturnValue()) return;
        var placement = BlockHooks.CURRENT.get();
        if (placement != null && placement.player().level() == (Object)this)
            placement.positions().add(pos.immutable());
    }
}
