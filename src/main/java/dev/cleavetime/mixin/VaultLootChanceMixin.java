package dev.cleavetime.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.cleavetime.vault.VaultCast;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceWithEnchantedBonusCondition;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** This loot rule reads ATTACKING_ENTITY's live equipment, even for a weaponless damage source. */
@Mixin(LootItemRandomChanceWithEnchantedBonusCondition.class)
abstract class VaultLootChanceMixin {
    @ModifyExpressionValue(method="test",at=@At(value="INVOKE",
            target="Lnet/minecraft/world/item/enchantment/EnchantmentHelper;getEnchantmentLevel(Lnet/minecraft/core/Holder;Lnet/minecraft/world/entity/LivingEntity;)I"))
    private int cleavetime$ignoreHeldLooting(int level,@Local(argsOnly=true) LootContext context) {
        return context.getParamOrNull(LootContextParams.DAMAGE_SOURCE) instanceof VaultCast.ProjectedHit ? 0 : level;
    }
}
