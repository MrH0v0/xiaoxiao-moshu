package dev.cleavetime.mixin;

import dev.cleavetime.fold.FoldField;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Entity.class)
abstract class FoldMovementMixin {
    // Change the intended step before vanilla sweeps the entity's full collision box.
    // PLAYER packet reconciliation already contains the local player's scaled SELF step.
    @ModifyVariable(method="move", at=@At("HEAD"), argsOnly=true, ordinal=0)
    private Vec3 cleavetime$foldStep(Vec3 step, MoverType type, Vec3 original) {
        return type == MoverType.SELF ? FoldField.travel((Entity)(Object)this, step) : step;
    }
}
