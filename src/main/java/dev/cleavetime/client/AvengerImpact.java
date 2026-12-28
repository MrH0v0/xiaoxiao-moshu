package dev.cleavetime.client;

import dev.cleavetime.avenger.EmberCue;
import dev.cleavetime.avenger.EmberRelease;
import dev.cleavetime.avenger.EmberSignal.*;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

import static dev.cleavetime.client.AvengerFlame.*;
import static dev.cleavetime.client.AvengerMotion.*;
import static dev.cleavetime.client.AvengerFurnace.*;

/** Only confirmed PUNCH contacts feed this effect. Aim rays can miss or be intercepted.
 * Each victim has a single pressure front regardless of how many rays crossed it. */
final class AvengerImpact {
    final EmberCue cue;
    private final double strike,delay;
    private final List<Contact> contacts=new ArrayList<>();
    private record Contact(Vec3 point,Vec3 heading,Vec3 counter,AvengerSurface patch) {}

    AvengerImpact(EmberCue cue,double firstFrame,AvengerSurface.Probe probe,boolean low) {
        this.cue=cue;
        boolean release=cue.move()==Move.RELEASE;
        strike=cue.start()+(release?EmberRelease.IMPACT:3);
        // A packet can arrive after the entire white beat. Only the hit response
        // catches up; never delay the caster, start a hit early or extend its lifetime.
        delay=Math.clamp(firstFrame-strike,0,release?3:1.5);
        if(cue.beat()!=Beat.PUNCH)return;
        for(Vec3 p:cue.contacts()) {
            var lines=release?cue.attacks().subList(Math.min(EmberRelease.COUNT,cue.attacks().size()),
                    cue.attacks().size()):contactLines(cue,p);
            Vec3 heading=facing(Math.toRadians(cue.yaw())),counter=null;
            if(!lines.isEmpty()) {
                if(release) {
                    // Contacts are positions, not target IDs. Use the closest aim for direction only.
                    Line best=lines.getFirst();
                    for(var l:lines)if(l.to().distanceToSqr(p)<best.to().distanceToSqr(p))best=l;
                    heading=along(best.from(),p);
                    for(var l:lines)if(l!=best && l.to().distanceToSqr(best.to())<.001) {
                        Vec3 v=along(l.from(),p);
                        if(counter==null || heading.dot(v)<heading.dot(counter))counter=v;
                    }
                } else heading=along(lines.getFirst().from(),lines.getFirst().to());
            }
            contacts.add(new Contact(p,heading,counter,new AvengerSurface(probe,p,low||cue.contacts().size()>5)));
        }
    }

    double age(double now) {
        return now-strike-delay*(1-ramp(now,strike+delay,cue.until()));
    }

    void draw(AvengerFire f,double now) {
        double t=age(now);
        if(t<0 || now>=cue.until())return;
        boolean release=cue.move()==Move.RELEASE;
        int key=0;
        for(var c:contacts) {
            Vec3 p=c.point,d=c.heading;
            int id=key++;
            double dist=p.distanceTo(f.eye);
            double power=ramp(dist,.82,2.74);
            if(power<.02 || dist>78)continue;
            boolean sparse=f.low || contacts.size()>5 || dist>30;
            if(!release) {
                impact(f,p,cue,t);
                double scale=cue.move()==Move.SWEEP?.41:.68;
                c.patch.draw(f,p,d,t,power*scale*(1-ramp(t,3.7,6.96)),sparse);
                continue;
            }
            double amplitude=power*(contacts.size()>5?.79:1);
            c.patch.draw(f,p,d,t,amplitude,sparse);
            knuckle(f,p,d,t,id,amplitude,sparse);
            pressure(f,p,d,t,id,amplitude,sparse);
            // Two opposed exits, with different lift, open a window onto the victim.
            erupt(f,p,d,t,id,amplitude,sparse);
            if(c.counter!=null)erupt(f,p,c.counter,t,id+7,.84*amplitude,true);
            if(t>.62 && t<10.41) {
                Vec3 lift=lateral(d);
                for(int i=0;i<(sparse?1:2);i++) {
                    double h=seed(id*13+i),out=ramp(t,.5,6.13);
                    Vec3 source=p.add(d.scale(out*(.43+.77*h)))
                            .add(lift.scale((i%2==0?1:-1)*(.32+1.41*h)*out)).add(0,.26*t-.21,0);
                    Vec3 wind=lift.scale(Math.sin(t*.47+i)*.37).add(0,1.16+.74*h,0);
                    f.fire.peel(AvengerCinders.SMOKE,source,wind,d.scale(.74),.93+.57*h,t*.74+id+i,
                            .68*amplitude*bell(t,.63,3.16,10.4));
                }
            }
            if(t<12)ash(f,p,d,t,id,amplitude,sparse);
            // Only the initial flash compensates for packet delay. The feed and its
            // wake must stay on the same clock as the hands, even on a late client.
            AvengerBurn.draw(f,c.patch,p,d,now-strike,id,amplitude,sparse);
        }
    }

    private static void erupt(AvengerFire f,Vec3 p,Vec3 d,double age,int key,double power,boolean sparse) {
        if(age>7.88)return;
        Vec3 side=lateral(d);
        double heat=power*bell(age,-.07,1.42,7.46);
        for(int j=0;j<(sparse?2:4);j++) {
            double k=seed(31*key+17*j),sign=(j+key)%2==0?1:-1;
            double t=age-.43*k;
            double facing=d.dot(along(p,f.eye));
            double force=heat*(1-ramp(t,2.62,5.12+2.81*k))*(1-.61*ramp(facing,.09,.96));
            if(force<.03)continue;
            Vec3 axis=d.scale(.86+1.24*k).add(side.scale(sign*(.84+.91*seed(j+23*key))))
                    .add(0,j==0?1.81:j==1?.24:.46+1.93*seed(13*j+key),0);
            axis=new Vec3(axis.x,Math.max(-.34,axis.y),axis.z);
            double head=1-Math.pow(1-Math.clamp((t+.51)/(3.25+k),0,1),2);
            double peel=ramp(t,1.25,6.74);
            Vec3 root=p.add(side.scale((.38+.29*head)*sign)).add(axis.scale(.16+.55*peel))
                    .add(d.scale(.41*head));
            Vec3 run=axis.scale(head*(1-.83*peel));
            Vec3 turn=side.scale(-sign*(.45+.53*k)*head).add(0,(.33+.89*peel)*head,0);
            double radius=(j==0?.57:.33+.14*k)*(1-.73*peel);
            roll(f,root,run,turn,radius,key+j*2.3+t*.96,force,j==0);
            Vec3 tip=root.add(run.scale(.62)).add(turn.scale(.43));
            f.glint(tip,run.scale(.42),.054*(1-peel),force*(1-ramp(age,1.41,4.61)));
            if(!sparse && j<3) {
                Vec3 drift=side.scale(sign*.53).add(0,.39+.53*k,0);
                f.lick(tip,run.scale(.43),drift.scale(head),radius*.39,t*1.67+j,force,false);
            }
        }
    }
}
