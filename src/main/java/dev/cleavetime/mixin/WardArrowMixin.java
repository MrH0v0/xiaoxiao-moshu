package dev.cleavetime.mixin;

import dev.cleavetime.fold.FoldField;
import dev.cleavetime.ward.RhoAias;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractArrow.class)
abstract class WardArrowMixin {
    @Shadow protected abstract EntityHitResult findHitEntity(Vec3 start, Vec3 end);

    @Inject(method="tick", at=@At(value="INVOKE",
            target="Lnet/minecraft/world/entity/projectile/AbstractArrow;findHitEntity(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/EntityHitResult;"), cancellable=true)
    private void cleavetime$meetWard(CallbackInfo ci) {
        AbstractArrow arrow = (AbstractArrow)(Object)this;
        if (!(arrow.level() instanceof ServerLevel level) || !RhoAias.present(level) || arrow.isNoPhysics()
                || arrow instanceof ThrownTrident t && ((WardTridentAccessor)t).cleavetime$spent()) return;
        Vec3 start = arrow.position(), step = FoldField.travel(arrow, arrow.getDeltaMovement());
        Vec3 end = level.clip(new ClipContext(start, start.add(step), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, arrow)).getLocation();
        var entity = findHitEntity(start, end);
        if (entity != null) {
            var box = entity.getEntity().getBoundingBox().inflate(.3);
            end = box.contains(start) ? start : box.clip(start, end).orElse(end);
        }
        if (RhoAias.intercept(arrow, level, start, end)) ci.cancel();
    }
}
