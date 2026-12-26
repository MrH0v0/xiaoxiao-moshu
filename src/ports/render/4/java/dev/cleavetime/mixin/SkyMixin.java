package dev.cleavetime.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.client.SplitSky;
import net.minecraft.client.renderer.SkyRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SkyRenderer.class)
abstract class SkyMixin {
    private static final String BUFFER = "Lnet/minecraft/client/renderer/MultiBufferSource;getBuffer(Lnet/minecraft/client/renderer/RenderType;)Lcom/mojang/blaze3d/vertex/VertexConsumer;";

    @ModifyExpressionValue(method = "renderSun", at = @At(value = "INVOKE", target = BUFFER))
    private VertexConsumer cleavetime$sun(VertexConsumer vertices) {
        return SplitSky.split(vertices, 0);
    }

    @ModifyExpressionValue(method = "renderMoon", at = @At(value = "INVOKE", target = BUFFER))
    private VertexConsumer cleavetime$moon(VertexConsumer vertices) {
        return SplitSky.split(vertices, 1);
    }
}
