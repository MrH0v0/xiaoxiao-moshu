package dev.cleavetime.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.cleavetime.gaebolg.GaeBolg;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
abstract class GaeBolgTotemMixin {
    // At this point vanilla accepted this stack, spent ONE item, notified the player
    // and restored one health. Replace only its effect bundle and entity event 35.
    @Inject(method = "checkTotemDeathProtection", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;setHealth(F)V", shift = At.Shift.AFTER),
            cancellable = true, require = 1, allow = 1)
    private void cleavetime$shatter(DamageSource source, CallbackInfoReturnable<Boolean> result,
                                    @Local(ordinal = 0) ItemStack consumed) {
        if (GaeBolg.shatter((LivingEntity)(Object)this,source,consumed)) result.setReturnValue(true);
    }
}
