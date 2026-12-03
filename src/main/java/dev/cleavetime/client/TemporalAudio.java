package dev.cleavetime.client;

import com.mojang.blaze3d.audio.Channel;
import com.mojang.blaze3d.audio.ListenerTransform;
import com.mojang.logging.LogUtils;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.net.SpellNet;
import dev.cleavetime.time.LocalTime;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.sound.PlaySoundSourceEvent;
import net.neoforged.neoforge.client.event.sound.PlayStreamingSourceEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.slf4j.Logger;

@EventBusSubscriber(modid = CleaveTime.ID, value = Dist.CLIENT)
public final class TemporalAudio {
    static final float SLOW = .30f;
    static final boolean TRACE = Boolean.getBoolean("cleavetime.clockTrace");
    private static final Logger LOG = LogUtils.getLogger();
    private static final long EPOCH = System.nanoTime();

    // Main-thread presentation state. Changes are queued in order on the same executor as vanilla's channels.
    private static ChannelAccess access;
    private static ClientLevel level;
    private static int serial, generation;
    private static ClockCadence cadence = new ClockCadence();
    private static boolean rebuild;
    private static CastSound preparation;
    private static int endedLocally = -1;
    private static volatile ListenerTransform listener = ListenerTransform.INITIAL;

    // Sound executor only.
    private static Scene scene;
    private record Closed(Scene scene, long end) {}
    private static Closed previous;
    private record HeldEcho(int cast, ClockTape.Echo audio) {}
    private static HeldEcho heldEcho;
    private static long pauseStart, pausedDuration;
    record Scene(BlockPos target, int cast, boolean ready, int serial, ClockTape tape) {
        boolean inside(Vec3 pos) {
            int h = LocalTime.HALF_SIZE;
            return pos.x >= target.getX()-h && pos.x < target.getX()+h
                && pos.y >= target.getY()-h && pos.y < target.getY()+h
                && pos.z >= target.getZ()-h && pos.z < target.getZ()+h;
        }
    }

    public static void bind(ChannelAccess value) { access = value; }
    static ListenerTransform listener() { return listener; }
    static Scene scene() { return scene; }
    static boolean paused() { return pauseStart != 0; }
    static long frame() {
        long nanos = (paused() ? pauseStart : System.nanoTime()) - EPOCH - pausedDuration;
        return (long)(nanos*(ClockPcm.RATE/1.0e9));
    }
    static void log(String message,Object... args) { LOG.info("[CleaveClock] "+message,args); }
    public static void setPaused(boolean paused) {
        if (paused && !paused()) pauseStart = System.nanoTime();
        else if (!paused && paused()) {
            pausedDuration += System.nanoTime()-pauseStart;
            pauseStart = 0;
        }
    }
    public static void reset(ChannelAccess channels) {
        stopPreparation();
        rebuild = true;
        generation++;
        channels.executeOnChannels(voices -> {
            scene = null;
            previous = null;
            heldEcho = null;
            setPaused(false);
            voices.map(TemporalAudio::voice).forEach(ClockVoice::refresh);
        });
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() == level && access != null) {
            level = null;
            reset(access);
        }
    }
    @SubscribeEvent public static void staticSound(PlaySoundSourceEvent event) {
        voice(event.getChannel()).started(event.getSound());
    }
    @SubscribeEvent public static void streamingSound(PlayStreamingSourceEvent event) {
        voice(event.getChannel()).started(event.getSound());
    }
    private static ClockVoice voice(Channel channel) { return ((ClockVoice.Owner)(Object)channel).cleavetime$voice(); }

    public static void update(Minecraft game, SpellNet.State incoming, SpellNet.State released) {
        if (game.level == null) return;
        if (level != game.level) {
            level = game.level;
            cadence = new ClockCadence();
            endedLocally = -1;
            if (access != null) reset(access);
            else rebuild = true;
        }
        if (game.isPaused()) return;
        listener = game.getSoundManager().getListenerTransform();
        long tick = level.getGameTime();
        boolean changed = cadence.update(incoming,tick);
        var state = cadence.current;
        var cancelled = SpellNet.consumeCancellation();
        if (cancelled == null && changed && state.phase() == SpellNet.Phase.CANCELLED) cancelled = state;
        boolean release = cadence.result(released), cancel = cadence.result(cancelled);
        boolean holding = state.castId() != endedLocally;
        boolean charging = holding && state.phase() == SpellNet.Phase.CHARGING;
        boolean ready = holding && state.phase() == SpellNet.Phase.READY;
        if (preparation != null && (preparation.phase != state.phase() || preparation.cast != state.castId() ||
                cancel && preparation.cast == cancelled.castId() || release && preparation.cast == released.castId()))
            stopPreparation();
        if (access != null && (changed || rebuild || release || cancelled != null)) {
            var target = state.targetBlock();
            int id = state.castId(), sequence = ++serial;
            int releaseId = release ? released.castId() : -1;
            int cancelledId = cancelled != null ? cancelled.castId() : -1;
            access.executeOnChannels(channels -> {
                List<ClockVoice> voices = channels.map(TemporalAudio::voice).toList();
                voices.forEach(ClockVoice::stopped);
                long end = frame();
                if (previous != null && previous.scene.cast == cancelledId) previous = null;
                if (release || heldEcho != null && heldEcho.cast == cancelledId) heldEcho = null;
                Closed source = scene != null && scene.cast == releaseId ? new Closed(scene,end)
                        : previous != null && previous.scene.cast == releaseId ? previous : null;
                if (source != null) {
                    // Freeze the last three seconds at mouse-up. Only a restoration receipt can play them.
                    var echo = source.scene.tape.reverse(source.end);
                    if (echo != null) {
                        heldEcho = new HeldEcho(releaseId,echo);
                        if (TRACE) log("reverse captured cast={} frames={} peak={} speed={}", releaseId,
                                echo.pcm().remaining()/4, echo.peak(), ClockTape.SPEED);
                    } else if (TRACE) log("reverse cast={} silent window",releaseId);
                    if (source == previous) previous = null;
                }
                ClockTape tape = scene != null && scene.cast == id ? scene.tape : null;
                if (scene != null && scene.ready && (scene.cast != id || !ready) &&
                        scene.cast != cancelledId && scene.cast != releaseId) previous = new Closed(scene,end);
                scene = (charging || ready) && target != null
                        ? new Scene(target,id,ready,sequence,tape == null ? new ClockTape() : tape) : null;
                voices.forEach(ClockVoice::refresh);
            });
            rebuild = false;
        }
        if (release) {
            long age = released.releasedAt() < 0 ? 0 : Math.max(0,tick-released.releasedAt());
            if (age < RewindFinale.RUSH_TICK)
                cue(game,released,CleaveTime.REWIND_RELEASE.get(),24,.82f,false,age/20f);
        }
        if (cancel) cue(game,cancelled,CleaveTime.REWIND_CANCEL.get(),1,.60f,false);
        if (state.anchor() == null || !holding) return;
        if (changed && charging && state.ticks() < 128)
            preparation = cue(game,state,CleaveTime.REWIND_WIND.get(),1,release || cancel ? .48f : .73f,false,
                    state.ticks() <= 2 ? 0 : state.ticks()/20f);
        if (changed && ready) preparation = cue(game,state,CleaveTime.REWIND_READY.get(),76,.89f,false);
        if (cadence.tension()) {
            stopPreparation();
            preparation = cue(game,state,CleaveTime.REWIND_TENSION.get(),36,.72f,false);
        }
        long beat = cadence.nextBeat(tick);
        if (beat >= 0) {
            boolean ground = (beat & 1) == 1;
            float progress = ready ? 1 : Math.clamp(state.ticks()/(float)SpellNet.CAST_TICKS,0,1);
            float gain = (ground ? .50f : .61f)*(float)Math.pow(10,3.6*progress/20);
            // During winding, every other upper-clock reply is a softer offbeat.
            if (charging && beat % 4 == 2) gain *= .62f;
            cue(game,state,ground ? CleaveTime.CLOCK_TICK.get() : CleaveTime.CLOCK_TOCK.get(),
                    ground ? 1 : 76,gain,true);
        }
    }

    static void snap(Minecraft game, SpellNet.State release, double ageTicks) {
        float offset = (float)Math.max(0,ageTicks-RewindFinale.RUSH_TICK)/20;
        // If this is the first drawable impact frame, keep the attack even at low FPS.
        if (ageTicks <= RewindFinale.IMPACT_TICK+1) offset = Math.min(offset,.232f);
        cue(game,release,CleaveTime.REWIND_SNAP.get(),RewindFinale.FOCUS_Y,1,false,offset);
    }

    static void recover(Minecraft game, SpellNet.State restored, double ageTicks) {
        float offset = (float)Math.max(0,ageTicks)/20;
        // The active field admits the receipt. Its final pendulum may ring on after colour returns.
        cue(game,restored,CleaveTime.REWIND_RECOVERY.get(),3,.84f,false,offset);
        if (access == null) return;
        var world = level;
        int deviceGeneration = generation;
        access.executeOnChannels(channels -> {
            if (heldEcho == null || heldEcho.cast != restored.castId()) return;
            ByteBuffer pcm = heldEcho.audio.pcm();
            heldEcho = null;
            int skip = (int)(offset*ClockPcm.RATE)*4;
            if (skip >= pcm.remaining()) return;
            pcm.position(pcm.position()+skip);
            game.execute(() -> {
                if (game.level == world && generation == deviceGeneration)
                    game.getSoundManager().play(new EchoSound(pcm));
            });
        });
    }

    private static CastSound cue(Minecraft game, SpellNet.State state, SoundEvent event, double height, float gain, boolean beat) {
        return cue(game,state,event,height,gain,beat,0);
    }
    private static CastSound cue(Minecraft game, SpellNet.State state, SoundEvent event, double height,
                                 float gain, boolean beat, float offset) {
        var sound = new CastSound(event,state.castId(),state.phase(),state.anchor().add(0,height,0),gain,beat,offset);
        game.getSoundManager().play(sound);
        return sound;
    }
    static void endHold() {
        var state = SpellNet.clientState();
        stopPreparation();
        if (state.phase() != SpellNet.Phase.CHARGING && state.phase() != SpellNet.Phase.READY) return;
        int id = state.castId();
        endedLocally = id;
        if (access == null) return;
        // End the pitch change on mouse-up, even if the server or next render frame is late.
        // Keep this cast's tape until the server confirms release or cancellation.
        access.executeOnChannels(channels -> {
            if (scene == null || scene.cast != id) return;
            var voices = channels.map(TemporalAudio::voice).toList();
            voices.forEach(ClockVoice::stopped);
            previous = new Closed(scene, frame());
            scene = null;
            voices.forEach(ClockVoice::refresh);
        });
    }
    private static void stopPreparation() {
        if (preparation == null) return;
        if (TRACE) log("stop-request cue={} cast={}",preparation.getLocation(),preparation.cast);
        preparation.withdrawn = true;
        Minecraft.getInstance().getSoundManager().stop(preparation);
        preparation = null;
    }

    static final class CastSound extends SimpleSoundInstance {
        final int cast;
        final SpellNet.Phase phase;
        final boolean beat;
        final float offset;
        volatile boolean withdrawn;
        CastSound(SoundEvent event,int cast,SpellNet.Phase phase,Vec3 position,float gain,boolean beat,float offset) {
            super(event,SoundSource.PLAYERS,gain,1,SoundInstance.createUnseededRandom(),position.x,position.y,position.z);
            this.cast = cast;
            this.phase = phase;
            this.beat = beat;
            this.offset = offset;
        }
    }

    /** Vanilla manages this single short stereo stream, including pause, master gain and device teardown. */
    static final class EchoSound extends SimpleSoundInstance {
        private final ByteBuffer pcm;
        EchoSound(ByteBuffer pcm) {
            super(CleaveTime.REWIND_ECHO.get().getLocation(), SoundSource.MASTER,1,1,SoundInstance.createUnseededRandom(),
                    false,0,SoundInstance.Attenuation.NONE,0,0,0,true);
            this.pcm = pcm;
        }
        @Override public CompletableFuture<AudioStream> getStream(SoundBufferLibrary buffers, Sound sound, boolean looping) {
            return CompletableFuture.completedFuture(new AudioStream() {
                private final AudioFormat format = new AudioFormat(ClockPcm.RATE,16,2,true,ByteOrder.nativeOrder()==ByteOrder.BIG_ENDIAN);
                @Override public AudioFormat getFormat() { return format; }
                @Override public ByteBuffer read(int bytes) {
                    if (!pcm.hasRemaining()) return null;
                    int size = Math.min(bytes,pcm.remaining());
                    ByteBuffer next = pcm.slice(pcm.position(),size).order(ByteOrder.nativeOrder());
                    pcm.position(pcm.position()+size);
                    return next;
                }
                @Override public void close() {}
            });
        }
    }
    private TemporalAudio() {}
}
