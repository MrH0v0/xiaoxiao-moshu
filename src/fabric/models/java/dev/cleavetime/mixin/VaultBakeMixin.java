package dev.cleavetime.mixin;

import dev.cleavetime.client.VaultItemModel;
import dev.cleavetime.client.VaultBake;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.resources.model.BakedModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockModel.class)
abstract class VaultBakeMixin implements VaultBake {
    @Unique private VaultItemModel cleavetime$geometry;

    @Override
    public void cleavetime$setGeometry(VaultItemModel geometry) {
        cleavetime$geometry = geometry;
    }

    @Inject(method = "bake", at = @At("RETURN"), cancellable = true)
    private void cleavetime$bake(CallbackInfoReturnable<BakedModel> ci) {
        if (cleavetime$geometry != null) ci.setReturnValue(cleavetime$geometry.bake(ci.getReturnValue()));
    }
}
