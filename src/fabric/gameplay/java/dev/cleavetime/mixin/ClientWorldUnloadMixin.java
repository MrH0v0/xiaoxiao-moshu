package dev.cleavetime.mixin;

import dev.cleavetime.client.TemporalAudio;
import dev.cleavetime.fold.FoldSpell;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class ClientWorldUnloadMixin {
    @Shadow public ClientLevel level;

    @Inject(method = {"setLevel", "disconnect(Lnet/minecraft/client/gui/screens/Screen;Z)V", "clearClientLevel"},
            at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/Minecraft;level:Lnet/minecraft/client/multiplayer/ClientLevel;",
            opcode = Opcodes.PUTFIELD))
    private void cleavetime$unload(CallbackInfo ci) {
        if (level == null) return;
        FoldSpell.unload(level);
        TemporalAudio.unload(level);
    }
}
