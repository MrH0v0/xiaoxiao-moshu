package dev.cleavetime.client;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.net.SpellNet;
import dev.cleavetime.sword.SwordForm;
import dev.cleavetime.sword.SwordSignal;
import java.util.HashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid = "cleavetime", value = Dist.CLIENT)
public final class SwordChargeAudio {
    private static final HashMap<Integer,Voice> voices = new HashMap<>();
    private static ClientLevel level;

    private static final class Tone extends AbstractTickableSoundInstance {
        final Player source;
        float target;
        int fade;
        Tone(Player p,SwordForm form,boolean sustain) {
            super((sustain ? (form==SwordForm.MORGAN ? CleaveTime.MORGAN_HOLD : CleaveTime.EXCALIBUR_HOLD)
                    : (form==SwordForm.MORGAN ? CleaveTime.MORGAN_CHARGE : CleaveTime.EXCALIBUR_CHARGE)).get(),
                    SoundSource.PLAYERS,p.getRandom());
            source=p;
            looping=sustain;
            pitch=1f;
            target=volume=sustain?.06f:.86f;
            tick();
        }
        @Override public void tick() {
            if (source.isRemoved() || source.level()!=Minecraft.getInstance().level) { stop();return; }
            x=source.getX();y=source.getEyeY();z=source.getZ();
            if(fade>0) {
                volume*=.46f;
                if(--fade==0)stop();
            } else volume+=.35f*(target-volume);
        }
    }

    private static final class Voice {
        final Player actor;
        final SwordForm form;
        final long start;
        Tone intro,loop;
        int ticks;
        boolean seen;
        Voice(Player actor,SwordForm form,long start) {this.actor=actor;this.form=form;this.start=start;}
        void end() {
            if(intro!=null)intro.fade=4;
            if(loop!=null)loop.fade=4;
        }
    }

    private static void hear(Player p,SwordForm form,int ticks,long start) {
        var manager=Minecraft.getInstance().getSoundManager();
        var v=voices.get(p.getId());
        if(v==null || v.actor!=p || v.form!=form || v.start!=start || (start<0 && ticks<v.ticks)){
            if(v!=null)v.end();
            v=new Voice(p,form,start);
            voices.put(p.getId(),v);
            if(ticks<form.chargeTicks)manager.play(v.intro=new Tone(p,form,false));
        }
        v.seen=true;
        v.ticks=ticks;
        if(ticks>=form.chargeTicks){
            if(v.loop==null)manager.play(v.loop=new Tone(p,form,true));
            v.loop.target=(float)(.40+.53*form.overdrive(ticks));
        }
    }

    private SwordChargeAudio() {}
    @SubscribeEvent public static void update(ClientTickEvent.Post event) {
        var game=Minecraft.getInstance();
        if(level!=game.level) {
            voices.clear();
            level=game.level;
        }
        if(level==null || game.player==null || game.isPaused())return;
        voices.values().forEach(v->v.seen=false);
        var state=SpellNet.clientState();
        var p=game.player;
        if (SpellNet.canChannel(p) && SpellNet.relic(p.getMainHandItem()) == state.mode()
                && state.swordTicks()>=0 && state.mode().sword!=null)
            hear(p,state.mode().sword,state.swordTicks(),-1);
        SwordSignal.bind(level);
        long now=level.getGameTime();
        for(var signal:SwordSignal.observers(now)) {
            if(signal.started()<0 || signal.form()==null || !(level.getEntity(signal.actor()) instanceof Player actor)
                    || actor==p || !actor.isAlive() || actor.distanceToSqr(p)>=80*80) continue;
            long elapsed=now-signal.started();
            // A clock correction can cross the projected start after we already heard the attack.
            var current=voices.get(signal.actor());
            if(current!=null && current.actor==actor && current.form==signal.form() && current.start==signal.started())
                elapsed=Math.max(elapsed,current.ticks);
            if(elapsed>=0) hear(actor,signal.form(),(int)Math.min(elapsed,250L),signal.started());
        }
        voices.values().removeIf(v -> {
            if(v.seen)return false;
            v.end();
            return true;
        });
    }
}
