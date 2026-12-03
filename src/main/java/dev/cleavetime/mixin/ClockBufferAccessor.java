package dev.cleavetime.mixin;

import com.mojang.blaze3d.audio.SoundBuffer;
import java.nio.ByteBuffer;
import javax.sound.sampled.AudioFormat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(SoundBuffer.class)
public interface ClockBufferAccessor {
    @Accessor("data") ByteBuffer cleavetime$data();
    @Accessor("format") AudioFormat cleavetime$format();
}
