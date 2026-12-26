package dev.cleavetime.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.cleavetime.client.SpellGL;
import net.minecraft.client.renderer.LevelRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The projection now lives in a GPU uniform buffer. Capture it before the world passes run. */
@Mixin(LevelRenderer.class)
abstract class ProjectionMixin {
    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void cleavetime$projection(CallbackInfo ci, @Local(argsOnly = true, ordinal = 1) Matrix4f projection) {
        SpellGL.projection(projection);
    }
}
