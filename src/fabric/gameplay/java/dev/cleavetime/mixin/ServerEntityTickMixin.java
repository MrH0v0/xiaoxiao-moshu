package dev.cleavetime.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.cleavetime.fold.FoldProjectiles;
import dev.cleavetime.time.HourField;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerLevel.class)
abstract class ServerEntityTickMixin {
    @WrapOperation(method = "tickNonPassenger", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;tick()V"))
    private void cleavetime$tick(Entity entity, Operation<Void> original) {
        if (FoldProjectiles.beforeFlight(entity)) return;
        original.call(entity);
        HourField.secondBeat(entity);
    }

    @WrapOperation(method = "tickPassenger", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;rideTick()V"))
    private void cleavetime$ride(Entity entity, Operation<Void> original) {
        if (FoldProjectiles.beforeFlight(entity)) return;
        original.call(entity);
        HourField.secondBeat(entity);
    }
}
