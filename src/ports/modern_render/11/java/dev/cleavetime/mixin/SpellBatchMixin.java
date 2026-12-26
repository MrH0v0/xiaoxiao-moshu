package dev.cleavetime.mixin;

import com.mojang.blaze3d.vertex.MeshData;
import dev.cleavetime.client.SpellBatch;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RenderType.class)
abstract class SpellBatchMixin {
    @Inject(method = "draw", at = @At("HEAD"), cancellable = true)
    private void cleavetime$drawSpell(MeshData mesh, CallbackInfo ci) {
        if (SpellBatch.drawSpell((RenderType)(Object)this, mesh)) ci.cancel();
    }
}
