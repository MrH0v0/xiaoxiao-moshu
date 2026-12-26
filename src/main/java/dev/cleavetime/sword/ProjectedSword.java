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

    public static boolean allows(Holder<Enchantment> enchantment) {
        return !enchantment.is(Enchantments.UNBREAKING) && !enchantment.is(Enchantments.MENDING);
    }

    @Override
    public boolean isPrimaryItemFor(ItemStack stack, Holder<Enchantment> enchantment) {
        return allows(enchantment) && super.isPrimaryItemFor(stack, enchantment);
    }

    // NeoForge 21.1 adds this hook. 21.0 checks the enchantment directly at the anvil.
    @SuppressWarnings("deprecation")
    public boolean supportsEnchantment(ItemStack stack, Holder<Enchantment> enchantment) {
        return allows(enchantment) && enchantment.value().isSupportedItem(stack);
    }
}
