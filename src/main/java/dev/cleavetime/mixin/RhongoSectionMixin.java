package dev.cleavetime.mixin;

import dev.cleavetime.client.RhongoRemesh;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Coalesce distant light/section invalidations only. Player edits use a different overload. */
@Mixin(LevelRenderer.class)
abstract class RhongoSectionMixin {
    @Inject(method="setBlockDirty(Lnet/minecraft/core/BlockPos;Z)V",at=@At("HEAD"),require=0)
    private void cleavetime$edited(BlockPos pos,boolean player,CallbackInfo ci) {
        RhongoRemesh.invalidate(pos);
    }

    @Inject(method="setSectionDirty(III)V", at=@At("HEAD"), cancellable=true, require=0)
    private void cleavetime$rhongoLight(int x,int y,int z,CallbackInfo ci) {
        if (RhongoRemesh.defer((LevelRenderer)(Object)this,x,y,z)) ci.cancel();
    }
}
