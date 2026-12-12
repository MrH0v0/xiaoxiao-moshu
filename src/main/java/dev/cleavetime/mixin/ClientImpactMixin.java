package dev.cleavetime.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.cleavetime.client.CasterImpact;
import dev.cleavetime.client.EaImpactBurst;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class ClientImpactMixin {
    // GameRenderer is about to rebind the main target after the world, hand, outline and vanilla post effects.
    @Inject(method="render", at=@At(value="INVOKE",target="Lcom/mojang/blaze3d/pipeline/RenderTarget;bindWrite(Z)V",ordinal=0))
    private void cleavetime$worldImpact(DeltaTracker timer, boolean renderLevel, CallbackInfo ci) {
        if (renderLevel) {
            CasterImpact.afterWorld(timer);
            EaImpactBurst.afterHand(timer);
        }
    }
}
