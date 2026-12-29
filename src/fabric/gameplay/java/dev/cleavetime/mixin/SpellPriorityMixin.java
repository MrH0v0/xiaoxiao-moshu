package dev.cleavetime.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.cleavetime.combat.SpellDamage;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Fabric's ALLOW_DAMAGE veto runs before the ordinary armor and absorption logic. */
@Mixin(ServerLivingEntityEvents.class)
abstract class SpellPriorityMixin {
    @WrapOperation(method="lambda$static$0",at=@At(value="INVOKE",
            target="Lnet/fabricmc/fabric/api/entity/event/v1/ServerLivingEntityEvents$AllowDamage;allowDamage(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
    private static boolean cleavetime$allow(ServerLivingEntityEvents.AllowDamage listener, LivingEntity target,
            DamageSource source, float amount, Operation<Boolean> post) {
        if (amount <= 0 || !SpellDamage.pierces(target, source)) return post.call(listener, target, source, amount);
        float hp = target.getHealth(), absorption = target.getAbsorptionAmount();
        return post.call(listener, target, source, amount) || (target.isAlive() && target.getHealth() >= hp
                && target.getAbsorptionAmount() >= absorption);
    }
}
