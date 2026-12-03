package dev.cleavetime.mixin;

import net.minecraft.world.TickRateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TickRateManager.class)
abstract class FractionalTickRateMixin {
    @Shadow protected float tickrate;
    @Shadow protected long nanosecondsPerTick;
    // Vanilla's /tick command accepts 1 TPS as its minimum. A 1/20 menu opened
    // in such a world sends 0.05 TPS to both tick managers using vanilla's packet.
    @Inject(method="setTickRate", at=@At("TAIL"))
    private void cleavetime$fractionalClock(float requested, CallbackInfo ci) {
        if (requested >= .05F && requested < 1F && (!((Object)this instanceof net.minecraft.server.ServerTickRateManager)
                || dev.cleavetime.net.MindMenu.isSettingRate())) {
            tickrate=requested;
            nanosecondsPerTick=(long)(1_000_000_000D/requested);
        }
    }
}
