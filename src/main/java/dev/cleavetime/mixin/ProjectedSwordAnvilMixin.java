package dev.cleavetime.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.cleavetime.sword.ProjectedSword;
import net.minecraft.core.Holder;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.enchantment.Enchantment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(AnvilMenu.class)
abstract class ProjectedSwordAnvilMixin {
    // These are alternate checks at the same point in the per-enchantment loop in 21.0 and 21.1.
    @ModifyExpressionValue(method = "createResult", require = 1, allow = 1, at = {
            @At(value = "INVOKE", target = "Lnet/minecraft/world/item/enchantment/Enchantment;canEnchant(Lnet/minecraft/world/item/ItemStack;)Z"),
            @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;supportsEnchantment(Lnet/minecraft/core/Holder;)Z")
    })
    private boolean cleavetime$filterBook(boolean allowed, @Local(ordinal = 0) Holder<Enchantment> enchantment) {
        return allowed && (!(((AnvilMenu)(Object)this).getSlot(0).getItem().getItem() instanceof ProjectedSword)
                || ProjectedSword.allows(enchantment));
    }

    // Only the first creative check bypasses supportsEnchantment for each entry in the book.
    // Keep the separate level-cost exemption intact.
    @ModifyExpressionValue(method = "createResult", at = @At(value = "FIELD",
            target = "Lnet/minecraft/world/entity/player/Abilities;instabuild:Z", ordinal = 0))
    private boolean cleavetime$allowCreativeEnchantmentOverride(boolean creative) {
        return creative && !(((AnvilMenu)(Object)this).getSlot(0).getItem().getItem() instanceof ProjectedSword);
    }
}
