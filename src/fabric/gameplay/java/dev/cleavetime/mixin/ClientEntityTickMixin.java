package dev.cleavetime.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.cleavetime.fold.FoldProjectiles;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ClientLevel.class)
abstract class ClientEntityTickMixin {
    @WrapWithCondition(method = "tickNonPassenger", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;tick()V"))
    private boolean cleavetime$tick(Entity entity) {
        return !FoldProjectiles.beforeFlight(entity);
    }

    @WrapWithCondition(method = "tickPassenger", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;rideTick()V"))
    private boolean cleavetime$ride(Entity entity) {
        return !FoldProjectiles.beforeFlight(entity);
    }
}
