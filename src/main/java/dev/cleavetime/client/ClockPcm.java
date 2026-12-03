package dev.cleavetime.client;

import com.mojang.blaze3d.audio.SoundBuffer;
import dev.cleavetime.mixin.ClockBufferAccessor;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.LinkedHashMap;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.sounds.AudioStream;

/** A bounded preview of the exact decoded buffer supplied to OpenAL, preserving both stereo channels. */
public record ClockPcm(short[] samples, int channels, double seconds) {
    static final ClockPcm EMPTY = new ClockPcm(new short[0], 1, 0);
    static final int RATE = 22050;
    private static final int MAX_SAMPLES = RATE * 12;
    private static final int CACHE_SAMPLES = 6 * 1024 * 1024;
    private static final LinkedHashMap<SoundBuffer, ClockPcm> CACHE = new LinkedHashMap<>(64, .75f, true);
    private static int cachedSamples;

    public static synchronized ClockPcm staticBuffer(SoundBuffer key) {
        ClockPcm wave = CACHE.get(key);
        if (wave != null) return wave;
        ClockBufferAccessor buffer = (ClockBufferAccessor)(Object)key;
        if (buffer.cleavetime$data() == null) return null;
        wave = decode(buffer.cleavetime$data(), buffer.cleavetime$format());
        if (wave != null) remember(key, wave);
        return wave;
    }

    static synchronized void remember(SoundBuffer key, ClockPcm wave) {
        ClockPcm prior = CACHE.put(key, wave);
        if (prior != null) cachedSamples -= prior.samples.length;
        cachedSamples += wave.samples.length;
        while (cachedSamples > CACHE_SAMPLES)
            cachedSamples -= CACHE.pollFirstEntry().getValue().samples.length;
    }

    public static synchronized void clearCache() {
        CACHE.clear();
        cachedSamples = 0;
    }

    public static ClockPcm decode(ByteBuffer pcm, AudioFormat format) {
        int bytes = format.getSampleSizeInBits() / 8, channels = format.getChannels();
        int stride = format.getFrameSize();
        if ((bytes != 1 && bytes != 2) || (channels != 1 && channels != 2) || stride < bytes * channels || format.getSampleRate() <= 0) return null;
        int frames = pcm.remaining() / stride;
        if (frames == 0) return EMPTY;
        double duration = frames / (double)format.getSampleRate();
        int count = Math.clamp(Math.round(duration * RATE), 1, Math.min(MAX_SAMPLES, frames));
        short[] samples = new short[count * channels];
        ByteBuffer input = pcm.duplicate().order(format.isBigEndian() ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN);
        boolean unsigned = AudioFormat.Encoding.PCM_UNSIGNED.equals(format.getEncoding());
        for (int i = 0; i < count; i++) {
            int pos = input.position() + (int)((long)i * frames / count) * stride;
            for (int ch = 0; ch < channels; ch++, pos += bytes) {
                int value = bytes == 2
                        ? (unsigned ? Short.toUnsignedInt(input.getShort(pos)) - 32768 : input.getShort(pos))
                        : (unsigned ? Byte.toUnsignedInt(input.get(pos)) - 128 : input.get(pos)) * 256;
                samples[i*channels+ch] = (short)value;
            }
        }
        return new ClockPcm(samples, channels, duration);
    }

    /** The AL buffer supplies the original frame count, so even long evicted clips can be recovered in bounded chunks. */
    static ClockPcm recover(AudioStream decoder, int frames) throws IOException {
        AudioFormat format = decoder.getFormat();
        int channels = format.getChannels();
        if (frames <= 0 || (channels != 1 && channels != 2)) return null;
        double duration = frames / (double)format.getSampleRate();
        int count = Math.clamp(Math.round(duration*RATE),1,Math.min(frames,MAX_SAMPLES));
        short[] result = new short[count*channels];
        int written = 0, consumed = 0;
        while (written < count) {
            ByteBuffer data = decoder.read(65536);
            if (data == null || !data.hasRemaining()) return null;
            ClockPcm chunk = decode(data,format);
            if (chunk == null) return null;
            int end = consumed + data.remaining()/format.getFrameSize();
            while (written < count) {
                int frame = (int)((long)written*frames/count);
                if (frame >= end) break;
                double time = (frame-consumed)/(double)format.getSampleRate();
                for (int c = 0; c < channels; c++)
                    result[written*channels+c] = (short)Math.round(chunk.at(time,c));
                written++;
            }
            consumed = end;
        }
        return new ClockPcm(result,channels,duration);
    }

    float at(double t, int channel) {
        if (t < 0 || !(t < seconds)) return 0;
        int frames = samples.length/channels;
        double index = t * frames / seconds;
        int lo = Math.min((int)index, frames-1);
        int a = samples[lo*channels+channel], b = samples[Math.min(lo+1, frames-1)*channels+channel];
        return (float)(a+(b-a)*(index-lo));
    }
}
