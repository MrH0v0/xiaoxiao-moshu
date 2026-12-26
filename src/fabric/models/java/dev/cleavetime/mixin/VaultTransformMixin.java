package dev.cleavetime.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.cleavetime.client.VaultTransform;
import net.minecraft.client.renderer.block.model.ItemTransform;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemTransform.class)
abstract class VaultTransformMixin implements VaultTransform {
    @Unique private Vector3f cleavetime$rightRotation;

    @Override
    public void cleavetime$setRightRotation(Vector3f rotation) {
        cleavetime$rightRotation = rotation;
    }

    @Inject(method = "apply", at = @At("TAIL"))
    private void cleavetime$rotate(boolean left, PoseStack.Pose pose, CallbackInfo ci) {
        var r = cleavetime$rightRotation;
        if (r == null) return;
        float sign = left ? -1 : 1;
        pose.rotate(new Quaternionf().rotationXYZ((float)Math.toRadians(r.x),
                (float)Math.toRadians(sign * r.y), (float)Math.toRadians(sign * r.z)));
    }
}
