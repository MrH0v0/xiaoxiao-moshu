package dev.cleavetime.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.cleavetime.client.EaRelicHands;
import dev.cleavetime.client.SwordEffects;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandLayer.class)
abstract class HolySwordItemLayerMixin {
    @Inject(method="renderArmWithItem",at=@At("HEAD"),cancellable=true)
    private void cleavetime$heldSword(LivingEntity actor,ItemStack stack,ItemDisplayContext display,HumanoidArm arm,
            PoseStack poses,MultiBufferSource buffers,int light,CallbackInfo ci) {
        // The shared projection renderer hides the vanilla model for every relic in the main hand.
        if (((ItemInHandLayer<?,?>)(Object)this).getParentModel() instanceof PlayerModel<?> model
                && EaRelicHands.replaceHeldItem(actor,model,stack,arm,poses,buffers,light)) {
            ci.cancel();
            return;
        }
        if (SwordEffects.replacesHandItem(actor,arm)) ci.cancel();
    }

    // Vanilla skips renderArmWithItem entirely when both stacks are empty.
    @Inject(method="render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",at=@At("TAIL"))
    private void cleavetime$project(PoseStack poses,MultiBufferSource buffers,int light,LivingEntity actor,
            float walk,float speed,float partial,float age,float yaw,float pitch,CallbackInfo ci) {
        if (((ItemInHandLayer<?,?>)(Object)this).getParentModel() instanceof PlayerModel<?> model
                && !EaRelicHands.projectionLayer(actor,model,poses,buffers,light,partial))
            SwordEffects.projectionLayer(actor,model,poses,buffers,light,partial);
    }
}
