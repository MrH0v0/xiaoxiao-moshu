package dev.cleavetime.mixin;

import dev.cleavetime.client.EaCloudWeather;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(LevelRenderer.class)
abstract class EaCloudMaterialMixin {
    @ModifyArg(method = "renderClouds", index = 2, at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/VertexBuffer;drawWithShader(Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lnet/minecraft/client/renderer/ShaderInstance;)V"))
    private ShaderInstance cleavetime$localCloudMaterial(ShaderInstance original) {
        return EaCloudWeather.nativeMaterial(original);
    }
}
