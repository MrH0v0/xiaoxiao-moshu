package dev.cleavetime.mixin;

import dev.cleavetime.client.StaffControls;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
    // Vanilla schedules onMove on the client thread, then coalesces these coordinates per frame.
    @Inject(method="onMove(JDD)V",at=@At("TAIL"))
    private void cleavetime$sampleCursor(long window,double x,double y,CallbackInfo ci) {
        StaffControls.sampleCursor(window,x,y);
    }
}
