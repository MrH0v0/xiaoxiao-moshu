package dev.cleavetime.mixin;

import dev.cleavetime.time.LocalTime;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerLevel.class)
abstract class ServerLevelMixin {
    @Inject(method = "addFreshEntity", at = @At("HEAD"), cancellable = true)
    private void cleavetime$preventIncidentalDrops(Entity entity, CallbackInfoReturnable<Boolean> ci) {
        if (LocalTime.suppressSpawn((ServerLevel)(Object)this,entity)) ci.setReturnValue(false);
    }
}
