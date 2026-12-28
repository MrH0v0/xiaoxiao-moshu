package dev.cleavetime.mixin;

import dev.cleavetime.client.RhongoRemesh;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Compare only loaded client columns when a full terrain packet is applied.
 * Receiving no packet (wards, disabled terrain or cancellation) leaves no trace. */
@Mixin(LevelChunk.class)
abstract class RhongoBedMixin {
    @Inject(method="replaceWithPacketData",at=@At("HEAD"),require=0)
    private void cleavetime$beforeCut(CallbackInfo ci) {
        RhongoRemesh.before((LevelChunk)(Object)this);
    }
    @Inject(method="replaceWithPacketData",at=@At("RETURN"),require=0)
    private void cleavetime$afterCut(CallbackInfo ci) {
        RhongoRemesh.after((LevelChunk)(Object)this);
    }
}
