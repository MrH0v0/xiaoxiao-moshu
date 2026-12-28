package dev.cleavetime.mixin;

import dev.cleavetime.time.HourField;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class AvengerPacketsMixin {
    @Shadow public ServerPlayer player;
    @Shadow private boolean clientIsFloating;

    // Leave keepalives, teleport confirmation, chat and the escape payload alone.
    // Let vanilla enqueue network-thread calls first. A cancelled move must never reach absMoveTo.
    @Inject(method={"handleMovePlayer","handleMoveVehicle","handlePlayerAction","handleUseItemOn",
            "handleUseItem","handleInteract","handleAnimate"},at=@At("HEAD"),cancellable=true)
    private void cleavetime$heldAction(CallbackInfo ci) {
        if (player.serverLevel().getServer().isSameThread() && HourField.stopped(player)) ci.cancel();
    }

    @Inject(method="tick", at=@At("HEAD"))
    private void cleavetime$holdGravity(CallbackInfo ci) {
        if (HourField.stopped(player)) clientIsFloating=false;
    }
}
