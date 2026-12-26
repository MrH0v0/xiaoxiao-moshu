package dev.cleavetime.mixin;

import dev.cleavetime.sword.SwordBeam;
import java.util.Stack;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(LivingEntity.class)
abstract class SwordCooldownMixin {
    @Shadow protected Stack<DamageContainer> damageContainers;

    // 21.0 passes the difference to actuallyHurt, but reads the unreduced amount
    // from the container. 21.1 already records the invulnerability reduction.
    @ModifyArg(method = "hurt", index = 1, at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/world/entity/LivingEntity;actuallyHurt(Lnet/minecraft/world/damagesource/DamageSource;F)V"))
    private float cleavetime$applySwordDifference(float difference) {
        var damage = damageContainers.peek();
        if (damage.getSource() instanceof SwordBeam.SwordMagic) damage.setNewDamage(difference);
        return difference;
    }
}
