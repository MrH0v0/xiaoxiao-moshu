package dev.cleavetime.compat.twilightforest.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.cleavetime.combat.SpellDamage;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** The Lich tests its counter before the damage bus. Ignore only that check for this attack. */
@Pseudo
@Mixin(targets="twilightforest.entity.boss.Lich",remap=false)
abstract class LichShieldMixin {
    @ModifyExpressionValue(method="hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z",require=0,
            at=@At(value="INVOKE",target="Ltwilightforest/entity/boss/Lich;getShieldStrength()I",ordinal=0))
    private int cleavetime$passShields(int strength, DamageSource source, float amount) {
        // The counter runs even before vanilla checks hard invulnerability. Let that
        // check reject the blow without charging the Lich a shield in the meantime.
        return source instanceof SpellDamage ? 0 : strength;
    }
}
