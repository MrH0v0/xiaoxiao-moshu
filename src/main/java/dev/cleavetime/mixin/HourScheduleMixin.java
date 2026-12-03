package dev.cleavetime.mixin;

import dev.cleavetime.time.HourField;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
abstract class HourScheduleMixin {
    @Inject(method="tickBlock",at=@At("HEAD"),cancellable=true)
    private void cleavetime$blockBeat(BlockPos p,Block b,CallbackInfo ci) {
        var l=(ServerLevel)(Object)this; int d=HourField.waitAt(l,p);
        if(d>0) { l.getBlockTicks().schedule(new net.minecraft.world.ticks.ScheduledTick<>(b,p,l.getGameTime()+d,l.nextSubTickCount())); ci.cancel(); }
    }
    @Inject(method="tickFluid",at=@At("HEAD"),cancellable=true)
    private void cleavetime$fluidBeat(BlockPos p,Fluid f,CallbackInfo ci) {
        var l=(ServerLevel)(Object)this; int d=HourField.waitAt(l,p);
        if(d>0) { l.getFluidTicks().schedule(new net.minecraft.world.ticks.ScheduledTick<>(f,p,l.getGameTime()+d,l.nextSubTickCount())); ci.cancel(); }
    }
}
