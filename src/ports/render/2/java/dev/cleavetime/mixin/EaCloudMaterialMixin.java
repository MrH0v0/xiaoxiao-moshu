package dev.cleavetime.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.cleavetime.client.EaCloudWeather;
import net.minecraft.client.renderer.CloudRenderer;
import net.minecraft.client.renderer.CompiledShaderProgram;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(CloudRenderer.class)
abstract class EaCloudMaterialMixin {
    // Substitute before the renderer assigns ModelOffset, including the depth prepass.
    @ModifyExpressionValue(method = "drawWithRenderType", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/systems/RenderSystem;getShader()Lnet/minecraft/client/renderer/CompiledShaderProgram;"))
    private CompiledShaderProgram cleavetime$clouds(CompiledShaderProgram original) {
        return EaCloudWeather.nativeMaterial(original);
    }
}
