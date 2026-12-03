package dev.cleavetime.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.cleavetime.sword.ProjectedSword;
import net.minecraft.world.inventory.AnvilMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(AnvilMenu.class)
abstract class ProjectedSwordAnvilMixin {
    // Only the first creative check bypasses supportsEnchantment for each entry in the book.
    // Keep the separate level-cost exemption intact.
    @ModifyExpressionValue(method = "createResult", at = @At(value = "FIELD",
            target = "Lnet/minecraft/world/entity/player/Abilities;instabuild:Z", ordinal = 0))
    private boolean cleavetime$allowCreativeEnchantmentOverride(boolean creative) {
        return creative && !(((AnvilMenu)(Object)this).getSlot(0).getItem().getItem() instanceof ProjectedSword);
    }
}
