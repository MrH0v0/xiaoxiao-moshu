package dev.cleavetime.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.cleavetime.combat.DamageCaps;
import dev.cleavetime.combat.SpellDamage;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Resolve passive barriers after the bus has run, including HIGHEST/LOWEST listeners. */
@Mixin(LivingEntity.class)
abstract class SpellPriorityMixin {
    @WrapOperation(method="hurt",at=@At(value="INVOKE",
            target="Lnet/neoforged/neoforge/common/CommonHooks;onEntityIncomingDamage(Lnet/minecraft/world/entity/LivingEntity;Lnet/neoforged/neoforge/common/damagesource/DamageContainer;)Z"))
    private boolean cleavetime$incoming(LivingEntity target, DamageContainer hit, Operation<Boolean> post) {
        float amount = hit.getNewDamage();
        if (amount <= 0 || !SpellDamage.pierces(target, hit.getSource())) return post.call(target, hit);
        float hp = target.getHealth(), absorption = target.getAbsorptionAmount();
        boolean canceled = post.call(target, hit);
        if (target.getHealth() < hp || target.getAbsorptionAmount() < absorption || !target.isAlive()) return canceled;
        float result = hit.getNewDamage();
        if (result <= 0 || (result < amount && DamageCaps.declared(target, result, false))) hit.setNewDamage(amount);
        return false;
    }

    @ModifyExpressionValue(method="hurt",at=@At(value="INVOKE",
            target="Lnet/neoforged/neoforge/common/CommonHooks;onDamageBlock(Lnet/minecraft/world/entity/LivingEntity;Lnet/neoforged/neoforge/common/damagesource/DamageContainer;Z)Lnet/neoforged/neoforge/event/entity/living/LivingShieldBlockEvent;"))
    private LivingShieldBlockEvent cleavetime$passiveBlock(LivingShieldBlockEvent block) {
        if (!block.getOriginalBlock() && block.getBlocked()
                && SpellDamage.pierces((LivingEntity)(Object)this, block.getDamageSource())) block.setBlocked(false);
        return block;
    }

    @WrapOperation(method="actuallyHurt",at=@At(value="INVOKE",
            target="Lnet/neoforged/neoforge/common/CommonHooks;onLivingDamagePre(Lnet/minecraft/world/entity/LivingEntity;Lnet/neoforged/neoforge/common/damagesource/DamageContainer;)F"))
    private float cleavetime$afterArmor(LivingEntity target, DamageContainer hit, Operation<Float> post) {
        // A declared late cap may only restore the amount left after armor and resistance.
        float amount = hit.getNewDamage();
        if (amount <= 0 || !SpellDamage.pierces(target, hit.getSource())) return post.call(target, hit);
        float hp = target.getHealth(), absorption = target.getAbsorptionAmount();
        float result = post.call(target, hit);
        if (target.getHealth() < hp || target.getAbsorptionAmount() < absorption || !target.isAlive()
                || result >= amount || (result > 0 && !DamageCaps.declared(target, result, true)))
            return result;
        hit.setNewDamage(amount);
        return amount;
    }
}
