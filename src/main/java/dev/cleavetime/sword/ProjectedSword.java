package dev.cleavetime.sword;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.component.Unbreakable;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;

public final class ProjectedSword extends SwordItem {
    public ProjectedSword(int attackBonus) {
        super(Tiers.NETHERITE, new Properties()
                .attributes(createAttributes(Tiers.NETHERITE, attackBonus - Tiers.NETHERITE.getAttackDamageBonus(), -2.4F))
                .component(DataComponents.UNBREAKABLE, new Unbreakable(true)));
    }

    @Override
    public boolean supportsEnchantment(ItemStack stack, Holder<Enchantment> enchantment) {
        return !enchantment.is(Enchantments.UNBREAKING) && !enchantment.is(Enchantments.MENDING)
                && super.supportsEnchantment(stack, enchantment);
    }
}
