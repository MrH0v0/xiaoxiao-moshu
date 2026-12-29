package dev.cleavetime.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.combat.SpellDamage;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Mark only the direct attack from a Cleavetime item, including a vanilla sweep. */
@Mixin(Player.class)
abstract class SpellMeleeMixin {
    // Tag the main-hand attack at its origin. Retaliation and unrelated spells from
    // the same player must not inherit priority just because a blade is equipped.
    @ModifyExpressionValue(method="attack",at=@At(value="INVOKE",
            target="Lnet/minecraft/world/damagesource/DamageSources;playerAttack(Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/damagesource/DamageSource;"))
    private DamageSource cleavetime$weapon(DamageSource source) {
        if ((Object)this instanceof ServerPlayer p && BuiltInRegistries.ITEM.getKey(
                p.getMainHandItem().getItem()).getNamespace().equals(CleaveTime.ID)) return new SpellDamage(source);
        return source;
    }

    @WrapOperation(method="attack",at=@At(value="INVOKE",
            target="Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
    private boolean cleavetime$melee(Entity target, DamageSource source, float amount, Operation<Boolean> hurt) {
        if (source instanceof SpellDamage spell && target instanceof LivingEntity living)
            return spell.deliver(living,amount,() -> hurt.call(target,source,amount));
        return hurt.call(target,source,amount);
    }
}
