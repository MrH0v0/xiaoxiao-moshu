package dev.cleavetime.mixin;

import dev.cleavetime.net.MoonRiver;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class MoonSupportMixin {
    @Shadow public ServerPlayer player;
    @Shadow private boolean clientIsFloating;

    // Vanilla measures air below the player. Moon water intentionally has no fluid blocks.
    @Inject(method="tick",at=@At("HEAD"))
    private void cleavetime$moonBuoyancy(CallbackInfo ci) {
        if (clientIsFloating && MoonRiver.supported(player)) clientIsFloating=false;
    }
}
