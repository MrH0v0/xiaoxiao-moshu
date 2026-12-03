package dev.cleavetime.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.cleavetime.client.MobPieces;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderDispatcher.class)
abstract class PhaseMobRenderMixin {
    @Inject(method="render", at=@At("HEAD"), cancellable=true)
    private void cleavetime$replaceDeathModel(Entity entity, double x, double y, double z, float yaw,
            float partialTick, PoseStack poses, MultiBufferSource buffers, int light, CallbackInfo ci) {
        if (MobPieces.replaces(entity)) ci.cancel();
    }
}
