package dev.cleavetime.mixin;

import dev.cleavetime.time.HourField;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.ticks.ScheduledTick;
import net.minecraft.world.ticks.TickPriority;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelAccessor.class)
interface HourDelayMixin {
    @Inject(method="createTick(Lnet/minecraft/core/BlockPos;Ljava/lang/Object;I)Lnet/minecraft/world/ticks/ScheduledTick;",at=@At("HEAD"),cancellable=true)
    private <T> void cleavetime$delay(BlockPos pos,T type,int delay,CallbackInfoReturnable<ScheduledTick<T>> ci) {
        if((Object)this instanceof ServerLevel l) {
            int scaled=HourField.scheduledDelay(l,pos,delay);
            if(scaled!=delay) ci.setReturnValue(new ScheduledTick<>(type,pos,l.getGameTime()+scaled,l.nextSubTickCount()));
        }
    }
    @Inject(method="createTick(Lnet/minecraft/core/BlockPos;Ljava/lang/Object;ILnet/minecraft/world/ticks/TickPriority;)Lnet/minecraft/world/ticks/ScheduledTick;",at=@At("HEAD"),cancellable=true)
    private <T> void cleavetime$priorityDelay(BlockPos pos,T type,int delay,TickPriority priority,CallbackInfoReturnable<ScheduledTick<T>> ci) {
        if((Object)this instanceof ServerLevel l) {
            int scaled=HourField.scheduledDelay(l,pos,delay);
            if(scaled!=delay) ci.setReturnValue(new ScheduledTick<>(type,pos,l.getGameTime()+scaled,priority,l.nextSubTickCount()));
        }
    }
}
