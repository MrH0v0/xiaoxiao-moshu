package dev.cleavetime.mixin;

import dev.cleavetime.fold.FoldGait;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(LivingEntity.class)
abstract class FoldWalkMixin {
    @ModifyArg(method="calculateEntityAnimation", at=@At(value="INVOKE",
            target="Lnet/minecraft/world/entity/LivingEntity;updateWalkAnimation(F)V"), index=0)
    private float cleavetime$walkInPlace(float travelled) {
        return FoldGait.animationDistance((LivingEntity)(Object)this, travelled);
    }
}
