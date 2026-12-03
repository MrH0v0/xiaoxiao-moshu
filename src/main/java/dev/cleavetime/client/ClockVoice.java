package dev.cleavetime.client;

import com.mojang.blaze3d.audio.SoundBuffer;
import com.mojang.blaze3d.audio.ListenerTransform;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import javax.sound.sampled.AudioFormat;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;

/** One vanilla channel, updated on Minecraft's sound executor. */
public final class ClockVoice {
    public interface Owner { ClockVoice cleavetime$voice(); }
    private final int source;
    private SoundInstance instance;
    private Vec3 position = Vec3.ZERO;
    private SoundBuffer staticBuffer;
    private ClockPcm clip;
    private CompletableFuture<ClockPcm> recovery;
    private ArrayList<ClockPcm> queue;
    private float basePitch = 1, factor = 1;
    private long lastFrame;
    private double offset;
    private boolean recording, looping, eligible, stereo;
    private TemporalAudio.CastSound castSound;
    private float left, right;
    private int tracedScene = -1;

    public ClockVoice(int source) { this.source = source; }

    public void attach(SoundBuffer buffer) {
        staticBuffer = buffer;
        clip = ClockPcm.staticBuffer(buffer);
    }

    public AudioStream attach(AudioStream delegate) {
        queue = new ArrayList<>(4);
        stereo = delegate.getFormat().getChannels() == 2;
        return new AudioStream() {
            @Override public AudioFormat getFormat() { return delegate.getFormat(); }
            @Override public ByteBuffer read(int size) throws IOException {
                ByteBuffer data = delegate.read(size);
                if (data != null) queue.add(ClockPcm.decode(data, getFormat()));
                return data;
            }
            @Override public void close() throws IOException { delegate.close(); }
        };
    }

    public void retire(int count) {
        if (queue == null) return;
        for (int i = 0; i < count && !queue.isEmpty(); i++) {
            ClockPcm removed = queue.removeFirst();
            if (removed != null) offset -= removed.seconds();
        }
        offset = Math.max(0,offset);
    }

    public void started(SoundInstance sound) {
        instance = sound;
        if (TemporalAudio.TRACE && sound instanceof TemporalAudio.EchoSound)
            TemporalAudio.log("reverse playback source={} AL_SOURCE_STATE={} gain={}", source,
                    AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE), AL10.alGetSourcef(source, AL10.AL_GAIN));
        castSound = sound instanceof TemporalAudio.CastSound cue ? cue : null;
        if (castSound != null && castSound.withdrawn) {
            // An asynchronous buffer completion may arrive after the caster already cancelled.
            AL10.alSourceStop(source);
            return;
        }
        if (castSound != null && castSound.offset > 0)
            AL10.alSourcef(source,AL11.AL_SEC_OFFSET,castSound.offset);
        eligible = !(sound instanceof TemporalAudio.EchoSound) && (castSound == null || castSound.beat) && (!sound.isRelative() ||
                sound.getSource() != SoundSource.MASTER && sound.getSource() != SoundSource.MUSIC &&
                sound.getSource() != SoundSource.VOICE);
        looping = queue == null && AL10.alGetSourcei(source, AL10.AL_LOOPING) != 0;
        refresh();
        if (TemporalAudio.TRACE && castSound != null)
            TemporalAudio.log("cue={} cast={} pos={} gain={} base={} AL_PITCH={} beat={}",sound.getLocation(),
                    castSound.cast,position,AL10.alGetSourcef(source,AL10.AL_GAIN),basePitch,
                    AL10.alGetSourcef(source,AL10.AL_PITCH),castSound.beat);
    }

    public float pitch(float vanilla) {
        basePitch = vanilla;
        return vanilla * factor;
    }

    public void position(Vec3 value) { position = value; }

    /** Flush the preceding interval before sampling a new position, gain or automation state. */
    public void refresh() {
        if (instance == null || !eligible) return;
        var scene = TemporalAudio.scene();
        if (scene == null && factor == 1 && !recording) return;
        long frame = TemporalAudio.frame();
        if (recording && scene != null) {
            if (clip == null && recovery != null) clip = recovery.getNow(null);
            if ((clip != null || queue != null) && (left != 0 || right != 0))
                scene.tape().mix(lastFrame, frame, offset, basePitch*factor, left, right, stereo, this::sample);
        }
        recording = false;
        ListenerTransform listener = TemporalAudio.listener();
        Vec3 location = instance.isRelative() ? listener.position() : position;
        boolean inside = scene != null && scene.inside(location) && (castSound == null || castSound.cast == scene.cast());
        float next = inside && scene.ready() ? TemporalAudio.SLOW : 1;
        boolean changed = factor != next;
        if (changed) {
            factor = next;
            AL10.alSourcef(source, AL10.AL_PITCH, basePitch*factor);
        }
        if (TemporalAudio.TRACE && (changed || scene != null && tracedScene != scene.serial())) {
            tracedScene = scene == null ? -1 : scene.serial();
            TemporalAudio.log("id={} source={} kind={} inside={} AL_PITCH={} base={}", instance.getLocation(),source,
                    queue == null ? "static" : "stream",inside,AL10.alGetSourcef(source,AL10.AL_PITCH),basePitch);
        }
        if (!inside || TemporalAudio.paused() || AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE) != AL10.AL_PLAYING) return;
        if (clip == null && staticBuffer != null && recovery == null) recoverEvictedBuffer();
        if (clip != null) stereo = clip.channels() == 2;
        offset = AL10.alGetSourcef(source, AL11.AL_SEC_OFFSET);
        float gain = AL10.alGetSourcef(source, AL10.AL_GAIN);
        double distance = location.distanceTo(listener.position());
        // OpenAL's default automatic spatialization applies distance and panning only to mono buffers.
        if (!stereo && instance.getAttenuation() == SoundInstance.Attenuation.LINEAR && !instance.isRelative()) {
            float maximum = AL10.alGetSourcef(source, AL10.AL_MAX_DISTANCE);
            gain *= (float)Math.clamp(1-distance/Math.max(.001,maximum),0,1);
        }
        double pan = distance < .001 ? 0 :
                Math.clamp(location.subtract(listener.position()).dot(listener.right())/distance,-1,1);
        left = stereo ? gain : gain*(float)Math.sqrt((1-pan)*.5);
        right = stereo ? gain : gain*(float)Math.sqrt((1+pan)*.5);
        lastFrame = frame;
        recording = true;
    }

    public void stopped() { refresh(); recording = false; }

    private float sample(double time, int channel) {
        if (clip != null) return clip.at(looping ? time % clip.seconds() : time, channel);
        if (queue != null) for (int i = 0; i < queue.size(); i++) {
            ClockPcm part = queue.get(i);
            if (part == null) return 0;
            if (time < part.seconds()) return part.at(time,channel);
            time -= part.seconds();
        }
        return 0;
    }

    /** Vanilla still owns the AL buffer after the bounded decoded cache evicts a rarely used asset. */
    private void recoverEvictedBuffer() {
        var file = instance.getSound().getPath();
        var resources = Minecraft.getInstance().getResourceManager();
        SoundBuffer key = staticBuffer;
        int buffer = AL10.alGetSourcei(source,AL10.AL_BUFFER);
        if (buffer == 0) return;
        int frameBytes = AL10.alGetBufferi(buffer,AL10.AL_CHANNELS) * AL10.alGetBufferi(buffer,AL10.AL_BITS) / 8;
        int frames = AL10.alGetBufferi(buffer,AL10.AL_SIZE) / Math.max(1,frameBytes);
        recovery = CompletableFuture.supplyAsync(() -> {
            try (var input = resources.open(file); var decoder = new JOrbisAudioStream(input)) {
                ClockPcm wave = ClockPcm.recover(decoder, frames);
                if (wave != null) ClockPcm.remember(key,wave);
                return wave;
            } catch (IOException ex) {
                TemporalAudio.log("Cannot read evicted sound {}: {}", file, ex.getMessage());
                return null;
            }
        }, Util.nonCriticalIoPool());
    }
}
