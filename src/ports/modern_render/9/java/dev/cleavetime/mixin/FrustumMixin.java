package dev.cleavetime.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.cleavetime.client.SpellGL;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LevelRenderer.class)
abstract class FrustumMixin {
    @ModifyReturnValue(method = "prepareCullFrustum", at = @At("RETURN"))
    private Frustum cleavetime$culling(Frustum frustum) {
        SpellGL.frustum = frustum;
        return frustum;
    }
}
