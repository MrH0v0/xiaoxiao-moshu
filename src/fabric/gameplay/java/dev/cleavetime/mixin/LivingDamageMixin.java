package dev.cleavetime.mixin;

import dev.cleavetime.time.TimeInteractions;
import dev.cleavetime.ward.RhoAias;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(LivingEntity.class)
abstract class LivingDamageMixin {
    @ModifyVariable(method = "hurt", argsOnly = true, ordinal = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;isDeadOrDying()Z", ordinal = 0))
    private float cleavetime$incoming(float amount, DamageSource source) {
        var target = (LivingEntity)(Object)this;
        if (target.isDeadOrDying()) return amount;
        TimeInteractions.damage(target, source);
        return RhoAias.tridentDamage(source, amount);
    }
}
