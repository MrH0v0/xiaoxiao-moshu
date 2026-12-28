package dev.cleavetime.mixin;

import dev.cleavetime.time.HourField;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
abstract class AvengerMovementMixin {
    @Inject(method="move", at=@At("HEAD"), cancellable=true)
    private void cleavetime$still(MoverType type, Vec3 step, CallbackInfo ci) {
        if ((Object)this instanceof Player p && HourField.stopped(p)) {
            p.setDeltaMovement(Vec3.ZERO);
            ci.cancel();
        }
    }
}
