package dev.cleavetime.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.client.VaultFacet;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.util.ARGB;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(VertexConsumer.class)
interface VaultVertexMixin {
    @WrapOperation(method = "putBulkData(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lnet/minecraft/client/renderer/block/model/BakedQuad;[FFFFF[II)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/VertexConsumer;addVertex(FFFIFFIIFFF)V"))
    private void cleavetime$shade(VertexConsumer out, float x, float y, float z, int tint,
                                 float u, float v, int overlay, int light, float nx, float ny, float nz,
                                 Operation<Void> original, @Local(argsOnly = true) BakedQuad quad,
                                 @Local(argsOnly = true) PoseStack.Pose pose, @Local(index = 14) int vertex) {
        VaultFacet face = (VaultFacet)(Object)quad;
        if (face.cleavetime$colors() != null) {
            tint = ARGB.multiply(tint, face.cleavetime$colors()[vertex]);
            var normal = pose.transformNormal(face.cleavetime$normal(), new Vector3f());
            nx = normal.x;
            ny = normal.y;
            nz = normal.z;
        }
        original.call(out, x, y, z, tint, u, v, overlay, light, nx, ny, nz);
    }
}
