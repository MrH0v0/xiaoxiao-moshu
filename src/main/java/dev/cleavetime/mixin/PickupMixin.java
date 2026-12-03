package dev.cleavetime.mixin;

import dev.cleavetime.time.LocalTime;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
abstract class PickupMixin {
    @Inject(method="take",at=@At("HEAD"))
    private void cleavetime$recordPickup(Entity item,int amount,CallbackInfo ci) {
        if (amount>0) LocalTime.transfer((LivingEntity)(Object)this,item);
    }
}
