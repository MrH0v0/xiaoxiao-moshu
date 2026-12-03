package dev.cleavetime.mixin;

import dev.cleavetime.fold.FoldField;
import dev.cleavetime.fold.FoldProjectiles;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(AbstractArrow.class)
abstract class FoldArrowMixin implements FoldProjectiles.ArrowState {
    @Shadow protected boolean inGround;

    @Override public boolean cleavetime$embedded() { return inGround; }

    @Redirect(method={"tick","findHitEntity"}, at=@At(value="INVOKE",
            target="Lnet/minecraft/world/entity/projectile/AbstractArrow;getDeltaMovement()Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 cleavetime$flightStep(AbstractArrow arrow) {
        Vec3 speed = arrow.getDeltaMovement();
        // On block impact vanilla has already set speed to the exact swept contact.
        return inGround ? speed : FoldField.travel(arrow, speed);
    }

    @Redirect(method="tick", at=@At(value="INVOKE",target="Lnet/minecraft/world/phys/Vec3;scale(D)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 cleavetime$ordinaryDrag(Vec3 travelled, double drag) {
        return ((AbstractArrow)(Object)this).getDeltaMovement().scale(drag);
    }
}
