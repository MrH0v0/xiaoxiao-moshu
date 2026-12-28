package dev.cleavetime.mixin;

import dev.cleavetime.vault.VaultTraits;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** A witch adds a one-tick effect. Splash potions use the instantaneous path. */
@Mixin(targets="net.minecraft.world.effect.HealOrHarmMobEffect")
abstract class VaultHealingMixin {
    @Redirect(method={"applyEffectTick","applyInstantenousEffect"},
            at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/LivingEntity;heal(F)V"))
    private void cleavetime$sever(LivingEntity target,float amount) {
        if ((Object)this!=MobEffects.HEAL.value() || amount<=0 || !VaultTraits.sever(target)) target.heal(amount);
    }
}
