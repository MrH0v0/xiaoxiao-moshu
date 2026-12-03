package dev.cleavetime.mixin;

import dev.cleavetime.time.HourField;
import net.minecraft.world.TickRateManager;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(TickRateManager.class)
abstract class HourTickMixin {
    @Inject(method="isEntityFrozen",at=@At("HEAD"),cancellable=true)
    private void cleavetime$localClock(Entity e,CallbackInfoReturnable<Boolean> ci) {
        if(HourField.skip(e)) ci.setReturnValue(true);
    }
}
