package dev.cleavetime.mixin;

import dev.cleavetime.time.LocalTime;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemEntity.class)
abstract class ItemMergeMixin {
    @Inject(method="tryToMerge",at=@At("HEAD"),cancellable=true)
    private void cleavetime$separate(ItemEntity other,CallbackInfo ci) {
        if(dev.cleavetime.time.HourDrops.separate((ItemEntity)(Object)this,other)) ci.cancel();
    }
    @Inject(method="merge(Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/world/item/ItemStack;)V",at=@At("HEAD"))
    private static void cleavetime$recordMerge(ItemEntity target,ItemStack into,ItemEntity source,ItemStack from,CallbackInfo ci) {
        LocalTime.transfer(target,source);
    }
    @Inject(method="merge(Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/world/item/ItemStack;)V",at=@At("RETURN"))
    private static void cleavetime$bellDrops(ItemEntity target,ItemStack into,ItemEntity source,ItemStack from,CallbackInfo ci) {
        dev.cleavetime.time.RecallBell.merged(source,target);
    }
}
