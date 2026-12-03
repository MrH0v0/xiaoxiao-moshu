package dev.cleavetime.mixin;

import dev.cleavetime.client.ClockPcm;
import dev.cleavetime.client.TemporalAudio;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SoundEngine.class)
abstract class ClockSoundEngineMixin {
    @Shadow @Final private ChannelAccess channelAccess;
    @Inject(method="tick",at=@At("HEAD"))
    private void cleavetime$bind(boolean paused, CallbackInfo ci) { TemporalAudio.bind(channelAccess); }
    @Inject(method="pause",at=@At("HEAD"))
    private void cleavetime$pause(CallbackInfo ci) { channelAccess.executeOnChannels(s -> TemporalAudio.setPaused(true)); }
    @Inject(method="resume",at=@At("HEAD"))
    private void cleavetime$resume(CallbackInfo ci) { channelAccess.executeOnChannels(s -> TemporalAudio.setPaused(false)); }
    @Inject(method="stopAll",at=@At("RETURN"))
    private void cleavetime$stop(CallbackInfo ci) { TemporalAudio.reset(channelAccess); }
    @Inject(method="destroy",at=@At("RETURN"))
    private void cleavetime$clear(CallbackInfo ci) { ClockPcm.clearCache(); }
}
