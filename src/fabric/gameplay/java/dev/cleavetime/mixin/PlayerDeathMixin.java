package dev.cleavetime.mixin;

import dev.cleavetime.time.HourDrops;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
abstract class PlayerDeathMixin {
    @Inject(method = "die", at = @At("HEAD"))
    private void cleavetime$death(CallbackInfo ci) {
        HourDrops.death((ServerPlayer)(Object)this);
    }
}
