package dev.cleavetime.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.opengl.GlCommandEncoder;
import com.mojang.blaze3d.opengl.GlRenderPipeline;
import dev.cleavetime.client.EaCloudWeather;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GlCommandEncoder.class)
abstract class CloudDrawMixin {
    @Inject(method = "drawFromBuffers", at = @At("HEAD"))
    private void cleavetime$draw(CallbackInfo ci, @Local(argsOnly = true) GlRenderPipeline pipeline) {
        if (pipeline.info().getFragmentShader().getPath().equals("core/rendertype_clouds"))
            EaCloudWeather.bindClouds(pipeline.program().getProgramId());
    }
}
