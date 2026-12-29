package dev.cleavetime.mixin;

import dev.cleavetime.combat.SpellDamage;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Restore an identified direct ceiling before weapon modifiers (including sunder). */
@Mixin(value=LivingEntity.class, priority=900)
abstract class SpellHitMixin {
    @ModifyVariable(method="hurt",at=@At("HEAD"),argsOnly=true,ordinal=0)
    private float cleavetime$uncap(float amount,DamageSource source,float original) {
        return SpellDamage.entering((LivingEntity)(Object)this,source,amount);
    }
}
