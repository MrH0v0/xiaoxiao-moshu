package dev.cleavetime.mixin;

import dev.cleavetime.time.TimeInteractions;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PistonBaseBlock.class)
abstract class PistonTransactionMixin {
    @Inject(method = "triggerEvent", at = @At("HEAD"))
    private void cleavetime$piston(BlockState state, Level level, BlockPos pos, int type, int data,
                                   CallbackInfoReturnable<Boolean> ci) {
        if (level instanceof ServerLevel server)
            TimeInteractions.piston(server, pos, state.getValue(PistonBaseBlock.FACING), type == 0);
    }
}
