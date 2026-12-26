package dev.cleavetime.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.client.VaultItemModel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(VertexConsumer.class)
interface VaultColorMixin {
    @ModifyVariable(method = "putBulkData(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lnet/minecraft/client/renderer/block/model/BakedQuad;[FFFFF[IIZ)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private boolean cleavetime$useVertexColors(boolean useColors, @Local(argsOnly = true) BakedQuad quad) {
        return useColors || quad.sprite().contents().name().equals(VaultItemModel.METAL);
    }

    // Each metal facet has one normal shared by all four vertices. Vanilla
    // ordinarily lights the entire quad as its nearest axis-aligned direction.
    @ModifyExpressionValue(method = "putBulkData(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lnet/minecraft/client/renderer/block/model/BakedQuad;[FFFFF[IIZ)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack$Pose;transformNormal(Lorg/joml/Vector3fc;Lorg/joml/Vector3f;)Lorg/joml/Vector3f;"))
    private Vector3f cleavetime$faceNormal(Vector3f normal, @Local(argsOnly = true) BakedQuad quad,
                                          @Local(argsOnly = true) PoseStack.Pose pose) {
        if (!quad.sprite().contents().name().equals(VaultItemModel.METAL)) return normal;
        int packed = quad.vertices()[7];
        return pose.transformNormal((byte)packed / 127f, (byte)(packed >> 8) / 127f,
                (byte)(packed >> 16) / 127f, normal);
    }
}
