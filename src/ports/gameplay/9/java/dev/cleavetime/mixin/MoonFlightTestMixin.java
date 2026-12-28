package dev.cleavetime.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.cleavetime.net.MoonRiverTests;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class MoonFlightTestMixin {
    @Shadow public ServerPlayer player;

    // Since 1.21.9 GameTestServer inherits allowFlight() == true, with no setter.
    // Supply the dedicated server's no-flight setting only during the two probe packets.
    // The vanilla collision checks, floating flag, counter and disconnect stay untouched.
    @ModifyExpressionValue(method="handleMovePlayer", require=1, allow=1, at=@At(value="INVOKE",
            target="Lnet/minecraft/server/MinecraftServer;allowFlight()Z"))
    private boolean cleavetime$moonTestFlightSetting(boolean allowed) {
        return allowed && !(player.level().getServer() instanceof GameTestServer && MoonRiverTests.checkingFlight(player));
    }
}
