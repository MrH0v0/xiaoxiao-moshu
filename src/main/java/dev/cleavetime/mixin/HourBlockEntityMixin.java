package dev.cleavetime.mixin;

import dev.cleavetime.time.HourField;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets="net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity")
abstract class HourBlockEntityMixin {
    @Shadow @Final private BlockEntity blockEntity;
    @Inject(method="tick",at=@At("HEAD"),cancellable=true)
    private void cleavetime$blockEntityBeat(CallbackInfo ci) {
        if(blockEntity.getLevel() instanceof ServerLevel l && HourField.waitAt(l,blockEntity.getBlockPos())>0) ci.cancel();
    }
}
