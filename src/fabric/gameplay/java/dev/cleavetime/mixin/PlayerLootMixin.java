package dev.cleavetime.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.cleavetime.fabric.DeathDrops;
import dev.cleavetime.time.TimeInteractions;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerPlayer.class)
abstract class PlayerLootMixin {
    @WrapOperation(method = "drop(Lnet/minecraft/world/item/ItemStack;ZZ)Lnet/minecraft/world/entity/item/ItemEntity;",
            at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
    private boolean cleavetime$toss(Level level, Entity entity, Operation<Boolean> original) {
        if (entity instanceof ItemEntity item) {
            if (((DeathDrops)this).cleavetime$capture(item)) return true;
            TimeInteractions.toss((ServerPlayer)(Object)this, item);
        }
        return original.call(level, entity);
    }
}
