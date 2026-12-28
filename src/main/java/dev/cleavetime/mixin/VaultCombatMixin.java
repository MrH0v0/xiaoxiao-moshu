package dev.cleavetime.mixin;

import dev.cleavetime.vault.VaultTraits;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
abstract class VaultCombatMixin {
    @ModifyVariable(method="hurt",at=@At("HEAD"),argsOnly=true,ordinal=0)
    private float cleavetime$sunder(float amount,DamageSource source,float original) {
        return VaultTraits.swordDamage(source,amount);
    }

    @Inject(method="hurt",at=@At("RETURN"))
    private void cleavetime$wound(DamageSource source,float amount,CallbackInfoReturnable<Boolean> ci) {
        if (ci.getReturnValueZ() && (Object)this instanceof ServerPlayer p)
            VaultTraits.wound(p,source);
    }

    @Redirect(method="hurt",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/LivingEntity;knockback(DDD)V"))
    private void cleavetime$brace(LivingEntity victim,double force,double x,double z,DamageSource source,float amount) {
        victim.knockback(VaultTraits.knockback(victim,source,force),x,z);
    }

    @Inject(method="onEquipItem",at=@At("HEAD"))
    private void cleavetime$changed(EquipmentSlot slot,ItemStack before,ItemStack after,CallbackInfo ci) {
        var e=(LivingEntity)(Object)this;
        if (slot==EquipmentSlot.MAINHAND && before!=after && e.level() instanceof ServerLevel)
            VaultTraits.unequip(e);
    }
}
