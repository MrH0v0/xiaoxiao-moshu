package dev.cleavetime.mixin;

import dev.cleavetime.client.MoonControls;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
abstract class MoonSwimMixin {
    @Inject(method="jumpFromGround",at=@At("HEAD"),cancellable=true)
    private void cleavetime$moonJoin(CallbackInfo ci) {
        if (MoonControls.jump((LivingEntity)(Object)this)) ci.cancel();
    }

    @Inject(method="travel",at=@At("HEAD"),cancellable=true)
    private void cleavetime$moonStroke(Vec3 input,CallbackInfo ci) {
        if (MoonControls.travel((LivingEntity)(Object)this)) ci.cancel();
    }
}
