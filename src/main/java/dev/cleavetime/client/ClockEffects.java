package dev.cleavetime.client;

import dev.cleavetime.time.HourField;
import dev.cleavetime.time.HourTrace;
import dev.cleavetime.time.PearlVision;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import static dev.cleavetime.client.HourBrass.*;

final class ClockEffects {
    private static final Map<HourField,Vec3> LOCKED=new WeakHashMap<>();

    static boolean custom(HourField field) {
        return switch(field.hour()) { case 1,2,5,10->true; default->false; };
    }
    static boolean item(HourTrace trace) {
        return trace.subject()<=-2 && switch(trace.hour()) { case 3,7,9,11->true; default->false; };
    }
    static boolean custom(HourTrace t) {
        return item(t) || t.hour()==3 || t.hour()==11 || t.hour()==9 && t.subject()>=0
                || t.subject()<0 && (t.hour()==7 || t.hour()==8 || t.hour()==10);
    }

    static void render(RenderLevelStageEvent event,List<HourField> fields,List<HourTrace> traces,double now) {
        var mc=Minecraft.getInstance();
        var p=mc.player;
        var level=mc.level;
        var batch=mc.renderBuffers().bufferSource();
        var pose=event.getPoseStack().last().pose();
        Vec3 eye=event.getCamera().getPosition();
        Vec3 f=Vec3.directionFromRotation(0,event.getCamera().getYRot()).normalize();
        Vec3 x=new Vec3(-f.z,0,f.x);
        float partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for(var field:fields) {
            double age=now-field.opened(), left=field.end()-now;
            Vec3 o=field.center().subtract(eye);
            if(!custom(field) || age<0 || left<=0 || field.entity()<0 && o.lengthSqr()>128*128) continue;
            double fade=ease((age+1)/4)*ease(left/5);
            if(field.hour()==1) {
                if(field.entity()!=p.getId() || !p.isHolding(Items.ENDER_PEARL)) continue;
                var prediction=PearlVision.project(p,p.getEyePosition(partial),p.getViewVector(partial));
                var path=prediction.arc().stream().map(a->a.subtract(eye)).toList();
                var m=new RitualMesh(batch,pose,o,f,fade);
                ClockScenes.forecast(m,path,x,prediction.safe(),age);
                m.finish();
                if(path.getLast().lengthSqr()>1.2)
                    HomecomingEffect.echo(mc,event,p,path.getLast(),f.reverse(),age,fade,1,
                            prediction.safe()?0x74fff0:0xff4242,false);
            } else if(field.hour()==5) {
                var body=level.getEntity(field.entity());
                if(body==null || body.distanceToSqr(eye)>64*64) continue;
                boolean caught=field.period()==0;
                var look=caught?f:body.getViewVector(partial);
                var right=caught?x:Vec3.directionFromRotation(0,body.getYRot()+90).normalize();
                var up=right.cross(look).normalize();
                Vec3 at=caught?body.getPosition(partial):body.getEyePosition(partial).add(look.scale(2.18)).add(0,-.15,0);
                var m=new RitualMesh(batch,pose,o,f,fade);
                ClockScenes.shield(m,at.subtract(eye),right,up,age,caught);
                m.finish();
            } else {
                Vec3 face=LOCKED.computeIfAbsent(field,key->f);
                Vec3 right=new Vec3(-face.z,0,face.x);
                var m=new RitualMesh(batch,pose,o,face,fade);
                if(field.hour()==2) {
                    var heart=o.add(0,1.78,0);
                    if(field.entity()==-2)
                        heart=heart.add(face.scale(3.67)).add(right.scale(-1.31));
                    ClockScenes.slow(m,o,right,face,age,left,heart);
                } else {
                    ClockScenes.court(m,o,right,face,age,left,false);
                    if(o.lengthSqr()<16*16) {
                        var view=Vec3.directionFromRotation(event.getCamera().getXRot(),event.getCamera().getYRot());
                        var pane=new HourBrass(m,view.scale(.21),x,x.cross(view).normalize());
                        m.veil(pane.at(-1,-1,0),pane.at(1,-1,0),pane.at(1,1,0),pane.at(-1,1,0),0x315b9d,36);
                    }
                }
                m.finish();
            }
        }

        for(var t:traces) {
            double age=now-t.start();
            if(age<0 || age>=t.duration() || item(t) || !custom(t)) continue;
            var pts=t.path();
            Vec3 a=pts.getFirst().subtract(eye), b=pts.getLast().subtract(eye);
            double fade=ease((age+1)/4)*ease((t.duration()-age)/6);
            boolean miner=t.hour()==8;
            var m=new RitualMesh(batch,pose,a,f,miner?.94:fade);
            switch(t.hour()) {
                case 3 -> ClockScenes.forge(m,pts.stream().map(v->v.subtract(eye)).toList(),x,age);
                case 7 -> ClockScenes.recall(m,a,x,UP,age);
                case 8 -> ClockScenes.miner(m,a.lerp(b,ease((age-5)/5)),b.subtract(a).normalize(),age);
                case 9 -> ClockScenes.scaffold(m,pts.stream().filter(pos->level.isEmptyBlock(net.minecraft.core.BlockPos.containing(pos)))
                        .map(pos->pos.subtract(eye)).toList(),age);
                case 10 -> ClockScenes.court(m,a,x,f,age,0,true);
                case 11 -> {
                    if(t.subject()==-1) ClockScenes.bell(m,a,x,f,age);
                    else ClockScenes.revive(m,b,age);
                }
            }
            m.finish();
            if(miner && level.getEntity(-2-t.subject()) instanceof AbstractClientPlayer minerOwner) {
                var at=a.lerp(b,ease((age-5)/5));
                if(at.lengthSqr()>1.8)
                    HomecomingEffect.echo(mc,event,minerOwner,at,b.subtract(a).normalize(),age,.89,1,0x75edff,true);
            }
        }

        // One shared pass for the entire inventory or wall, regardless of stack count.
        RitualMesh stream=null;
        for(var t:traces) {
            double u=(now-t.start())/t.duration();
            if(u<0 || u>=1 || !item(t)) continue;
            if(stream==null) stream=new RitualMesh(batch,pose,Vec3.ZERO,f,1);
            ClockScenes.carry(stream,t.hour(),t.path().getFirst().subtract(eye),t.path().getLast().subtract(eye),
                    u,t.subject()+t.duration());
        }
        if(stream!=null) stream.finish();
    }
}
