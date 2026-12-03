package dev.cleavetime.mixin;

import com.mojang.blaze3d.audio.Channel;
import com.mojang.blaze3d.audio.SoundBuffer;
import dev.cleavetime.client.ClockVoice;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Channel.class)
abstract class ClockChannelMixin implements ClockVoice.Owner {
    @Shadow @Final private int source;
    @Unique private ClockVoice cleavetime$clock;
    @Override public ClockVoice cleavetime$voice() {
        if (cleavetime$clock == null) cleavetime$clock = new ClockVoice(source);
        return cleavetime$clock;
    }
    @ModifyVariable(method="setPitch", at=@At("HEAD"), argsOnly=true)
    private float cleavetime$pitch(float value) { return cleavetime$voice().pitch(value); }
    @Inject(method="setSelfPosition",at=@At("HEAD"))
    private void cleavetime$position(Vec3 position, CallbackInfo ci) { cleavetime$voice().position(position); }
    @Inject(method="attachStaticBuffer",at=@At("HEAD"))
    private void cleavetime$buffer(SoundBuffer buffer, CallbackInfo ci) { cleavetime$voice().attach(buffer); }
    @ModifyVariable(method="attachBufferStream",at=@At("HEAD"),argsOnly=true)
    private AudioStream cleavetime$stream(AudioStream stream) { return cleavetime$voice().attach(stream); }
    @Inject(method="removeProcessedBuffers",at=@At("RETURN"))
    private void cleavetime$retire(CallbackInfoReturnable<Integer> ci) { cleavetime$voice().retire(ci.getReturnValueI()); }
    @Inject(method="updateStream",at=@At("HEAD"))
    private void cleavetime$tick(CallbackInfo ci) { cleavetime$voice().refresh(); }
    @Inject(method={"stop","pause"},at=@At("HEAD"))
    private void cleavetime$stop(CallbackInfo ci) { cleavetime$voice().stopped(); }
    @Inject(method="unpause",at=@At("RETURN"))
    private void cleavetime$resume(CallbackInfo ci) { cleavetime$voice().refresh(); }
}
