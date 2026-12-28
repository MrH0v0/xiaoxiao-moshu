package dev.cleavetime.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.cleavetime.sword.ProjectedSword;
import dev.cleavetime.time.HourSpells;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Player.class)
abstract class PlayerAttackMixin {
    @Inject(method = "attack", at = @At("HEAD"))
    private void cleavetime$attack(CallbackInfo ci) {
        if ((Object)this instanceof ServerPlayer player) HourSpells.attack(player);
    }

    // Only the vanilla sweep eligibility check reads this stack. Swordplay already
    // resolves its own directional splash. Leave damage and enchantment reads intact.
    @ModifyExpressionValue(method = "attack", require = 1, allow = 1, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;getItemInHand(Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack cleavetime$sweepStack(ItemStack weapon) {
        return weapon.getItem() instanceof ProjectedSword ? ItemStack.EMPTY : weapon;
    }
}
