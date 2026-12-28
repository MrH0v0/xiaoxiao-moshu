package dev.cleavetime.client;

import dev.cleavetime.gaebolg.GaeBolgSignal;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Client-only audio from the same validated signals as the steel. No broadcast sound packets. */
final class GaeBolgAudio extends GaeBolgVoice {
    private static final Map<Long,GaeBolgAudio> voices=new HashMap<>();
    private static final EnumMap<Cue,SoundEvent> sounds=new EnumMap<>(Cue.class);
    private static ClientLevel world;
    static {
        for (var cue:Cue.values()) {
            var id=ResourceLocation.fromNamespaceAndPath("cleavetime_gae_bolg",cue.name().toLowerCase(Locale.ROOT));
            sounds.put(cue,SoundEvent.createVariableRangeEvent(id));
        }
    }

    private final EnumMap<Cue,Tone> active=new EnumMap<>(Cue.class);
    private boolean heard;
    private int clock;

    private static final class Tone extends AbstractTickableSoundInstance {
        final ClientLevel level;
        final boolean held;
        int touched, fade;
        Tone(Cue cue,ClientLevel level) {
            super(sounds.get(cue),SoundSource.PLAYERS,SoundInstance.createUnseededRandom());
            this.level=level;
            held=cue.held();
            looping=cue.loop();
        }
        void follow(Vec3 point) { x=point.x; y=point.y; z=point.z; }
        void set(Vec3 point,double gain,double rate,int now) {
            follow(point);
            volume=(float)gain;
            pitch=(float)rate;
            touched=now;
        }
        void cut() { stop(); }
        @Override public void tick() {
            if (level!=Minecraft.getInstance().level) { stop(); return; }
            if (fade>0) {
                volume*=.23f;
                if (--fade==0) stop();
            }
        }
    }

    @Override void sound(Cue cue,Vec3 at,double gain,double rate) {
        var manager=Minecraft.getInstance().getSoundManager();
        if (!cue.loop() && !cue.held() && !cue.moving()) {
            manager.play(new SimpleSoundInstance(sounds.get(cue),SoundSource.PLAYERS,
                    (float)gain,(float)rate,SoundInstance.createUnseededRandom(),at.x,at.y,at.z));
            return;
        }
        var tone=active.get(cue);
        if (tone==null || cue.loop() && (tone.isStopped() || clock%20==0 && !manager.isActive(tone))) {
            // Retry sustained pressure after a sound reload. Never restart the finite reverse sweep.
            if (tone!=null) tone.cut();
            tone=new Tone(cue,world);
            tone.set(at,gain,rate,clock);
            active.put(cue,tone);
            manager.play(tone);
        } else tone.set(at,gain,rate,clock);
    }

    static void clear() {
        for (var voice:voices.values()) voice.active.values().forEach(Tone::cut);
        voices.clear();
        world=null;
    }

    private void play(GaeBolgSignal s,long now,Vec3 ear) {
        heard=true;
        ++clock;
        Vec3 hand=null,body=null;
        int sign=1;
        if (s.result()==GaeBolgSignal.Result.DRAW && world.getEntity(s.actor()) instanceof Player p
                && p.isAlive() && !p.isRemoved() && p.getMainHandItem().isEmpty()) {
            var forward=p.getLookAngle();
            var right=forward.cross(new Vec3(0,1,0)).normalize();
            body=p.getEyePosition().add(0,-.44,0).add(forward.scale(.51));
            hand=p.getEyePosition().add(right.scale(p.getMainArm()==HumanoidArm.RIGHT?.38:-.38))
                    .add(0,-.64,0).add(forward.scale(.61));
        }
        if (s.thrown() && GaeBolgRecall.terminal(s.result()) && world.getEntity(s.actor()) instanceof Player p
                && GaeBolgRecall.available(p,s)) {
            hand=GaeBolgRecall.palm(p,1);
            sign=p.getMainArm()==HumanoidArm.LEFT?-1:1;
        }
        advance(s,now,hand,body,ear,sign);
        Vec3 palm=hand;
        if (!active.isEmpty()) active.values().removeIf(tone -> {
            // Held one-shots last at most 1.53 s and must also stop on cancellation.
            if (tone.touched==clock) return false;
            if (tone.held && palm!=null && s.result()==GaeBolgSignal.Result.DRAW) {
                tone.follow(palm);
                if (clock-tone.touched<32) return false;
            }
            tone.fade=2;
            return true;
        });
    }

    static void tick(Minecraft game) {
        if (world!=game.level) { clear(); world=game.level; }
        if (game.player==null || world==null) { clear(); return; }
        if (game.isPaused()) return;
        var signals=GaeBolgSignal.in(world);
        if (signals.isEmpty() && voices.isEmpty()) return;
        long now=world.getGameTime();
        var ear=game.gameRenderer.getMainCamera().getPosition();
        for (var s:signals) {
            var voice=voices.computeIfAbsent(s.id(),id -> new GaeBolgAudio());
            voice.play(s,now,ear);
        }
        voices.values().removeIf(v -> {
            if (v.heard) { v.heard=false; return false; }
            v.active.values().forEach(Tone::cut);
            return true;
        });
    }
}
