package dev.cleavetime.client;

import dev.cleavetime.avenger.EmberCue;
import dev.cleavetime.avenger.EmberSignal;
import dev.cleavetime.avenger.EmberSignal.Beat;
import dev.cleavetime.avenger.EmberSignal.Move;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import static dev.cleavetime.avenger.EmberRelease.*;

/** Short, spatial one-shots driven by the same server confirmations as the arms.
 * The jets share one pressure bed. Neither the victim count nor frame rate multiplies it. */
final class AvengerAudio {
    private AvengerAudio() {}
    private static final Map<Integer,Track> playing=new HashMap<>();

    enum Clip {
        OPEN("open"),CHAIN("chain"),GLASS("glass"),RUSH("rush"),TRAIL("trail"),
        DRAW("draw"),IGNITE("ignite"),HIT("hit"),JET("jet"),CUT("cut");

        final SoundEvent sound;
        Clip(String id) {
            sound=SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("cleavetime_avenger",id));
        }
    }
    @FunctionalInterface
    interface Output {
        void play(Clip sound,Vec3 origin,float gain,float pitch);
    }

    static final class Track {
        final long start;
        private int heard;
        Track(long start) { this.start=start; }

        // A packet can be repeated or arrive a few ticks late. Skip stale transients
        // rather than playing the whole opening on a late join or after a pause.
        private boolean due(int age,int tick,int grace,int bit) {
            int mask=1<<bit;
            if(age<tick || (heard&mask)!=0)return false;
            heard|=mask;
            return age<=tick+grace;
        }

        void advance(EmberCue cue,long now,Vec3 listener,Output out) {
            var lines=cue.attacks();
            if(cue.start()!=start || cue.move()!=Move.RELEASE || now<start || now>=cue.until()
                    || lines.size()<COUNT)return;
            int t=(int)(now-start);
            Vec3 core=lines.getFirst().from();
            if(due(t,0,3,0)) {
                out.play(Clip.OPEN,core,cue.broken()==0?.76f:.49f,1);
                if((cue.broken()&EmberSignal.LOCK)!=0)out.play(Clip.CHAIN,core,.74f,1);
                if((cue.broken()&EmberSignal.STOP)!=0)out.play(Clip.GLASS,core,.69f,1);
            }
            for(int i=0;i<COUNT;i+=2) {
                if(!due(t,(int)Math.round(AvengerWake.departure(i)),1,1+i/2))continue;
                for(int j=0;j<2;j++) {
                    var path=lines.get(i+j);
                    if(path.from().distanceToSqr(path.to())<.4)continue;
                    var origin=path.from().lerp(path.to(),j==0?.54:.72);
                    float pitch=1+((i*5+j*3)%7-3)*.027f;
                    out.play(j==0?Clip.RUSH:Clip.TRAIL,origin,j==0?.64f:.56f,pitch);
                }
            }
            if(due(t,LOCK_ON-10,2,5))out.play(Clip.DRAW,core,.69f,1);
            int fire=LOCK_ON+(int)Math.round(AvengerJet.IGNITE);
            if(lines.size()>COUNT && t<IMPACT && due(t,fire,2,6))out.play(Clip.IGNITE,core,.73f,1);
            if(cue.beat()!=Beat.PUNCH || cue.contacts().isEmpty() || t<IMPACT)return;
            Vec3 at=cue.contacts().getFirst();
            for(Vec3 point:cue.contacts())
                if(listener.distanceToSqr(point)<listener.distanceToSqr(at))at=point;
            if(due(t,IMPACT,3,7))out.play(Clip.HIT,at,.94f,1);
            int cut=IMPACT+(int)AvengerJet.HOLD;
            if(t<cut-2 && due(t,IMPACT,cut-IMPACT,8))out.play(Clip.JET,at.lerp(core,.52),.69f,1);
            if(due(t,cut,3,9))out.play(Clip.CUT,at,.76f,1);
        }
    }

    // No loops. Fade promptly if another step replaces the cast, the owner disappears,
    // or the confirmed shot is cut while an audio clip is still decaying.
    private static final class Voice extends AbstractTickableSoundInstance {
        private final AbstractClientPlayer actor;
        private final long start,limit;
        private boolean fading;
        Voice(AbstractClientPlayer actor,long start,Clip clip,Vec3 origin,float gain,float speed) {
            super(clip.sound,SoundSource.PLAYERS,actor.getRandom());
            this.actor=actor;
            this.start=start;
            limit=start+switch(clip) {
                case DRAW -> LOCK_ON+3;
                case IGNITE -> IMPACT;
                case JET -> IMPACT+(int)AvengerJet.HOLD;
                default -> END;
            };
            x=origin.x; y=origin.y; z=origin.z;
            volume=gain;
            pitch=speed;
        }
        @Override public void tick() {
            var level=Minecraft.getInstance().level;
            if(level==null || actor.level()!=level || actor.isRemoved()) { stop();return; }
            var v=EmberCue.get(actor.getId());
            if(v==null || v.move()!=Move.RELEASE || v.start()!=start || level.getGameTime()>=limit ||
                    !actor.isAlive() || actor.isInvisible())fading=true;
            if(fading) {
                volume*=.25f;
                if(volume<.05f)stop();
            }
        }
    }

    static void tick(Minecraft game) {
        playing.keySet().removeIf(id->{
            var v=EmberCue.get(id);
            return v==null || v.move()!=Move.RELEASE;
        });
        if(game.level==null || game.player==null || game.isPaused())return;
        long now=game.level.getGameTime();
        for(EmberCue v:EmberCue.all()) {
            if(v.move()!=Move.RELEASE || !(game.level.getEntity(v.actor()) instanceof AbstractClientPlayer actor)
                    || !actor.isAlive() || actor.isInvisible())continue;
            var track=playing.get(v.actor());
            if(track==null || track.start!=v.start()) {
                track=new Track(v.start());
                playing.put(v.actor(),track);
            }
            Vec3 listener=game.player.getEyePosition();
            track.advance(v,now,listener,(sample,point,gain,pitch)->{
                if(listener.distanceToSqr(point)<48*48)
                    game.getSoundManager().play(new Voice(actor,v.start(),sample,point,gain,pitch));
            });
        }
    }
}
