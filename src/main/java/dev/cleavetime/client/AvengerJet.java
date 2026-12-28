package dev.cleavetime.client;

import dev.cleavetime.avenger.EmberCue;
import dev.cleavetime.avenger.EmberSignal.Beat;
import dev.cleavetime.avenger.EmberSignal.Line;
import net.minecraft.world.phys.Vec3;

import static dev.cleavetime.avenger.EmberRelease.*;
import static dev.cleavetime.client.AvengerFlame.*;
import static dev.cleavetime.client.AvengerMotion.*;
import static dev.cleavetime.client.AvengerWake.*;
import static java.lang.Math.*;

/** The eight silhouettes stay outside. Only the flame travels from a posed hand to its server aim.
 * The bright pressure front and damage are still supplied once per victim by PUNCH. */
final class AvengerJet {
    private AvengerJet() {}

    // The pressure is continuous after the one verified contact. The last surge leaves
    // the hand at HOLD, then runs down each jet before the remaining soot drifts away.
    static final double IGNITE=2.34,HOLD=16,DRAIN=5.46;

    static double crest(double t,int wing) {
        double dt=t-IMPACT;
        double beat=3.04+1.73*(wing/2);
        return bell(dt,beat-1.64,beat,beat+2.81)+bell(dt,11.39,14.62,17.25);
    }

    static void salvo(AvengerFire f,EmberCue cue,Vec3[] fists,double t) {
        if(t<LOCK_ON+IGNITE || t>=IMPACT+HOLD+DRAIN+1.5)return;
        var paths=cue.attacks();
        boolean many=paths.size()>COUNT+10;
        int fed=0;
        for(int j=COUNT;j<paths.size();j++) {
            Line shot=paths.get(j);
            // In a narrow room a clipped route can end exactly at the centre.
            // The server still has a clear direct shot there, but no projected hand.
            boolean direct=shot.from().equals(paths.getFirst().from());
            int wing=direct?COUNT:0;
            while(wing<COUNT && !paths.get(wing).to().equals(shot.from()))wing++;
            if(!direct && wing==COUNT)continue;
            Vec3 source=direct?shot.from():fists[wing];
            if(source==null)continue;
            Vec3 end=shot.to();
            double time=t-IMPACT;
            if(time>=0) {
                // The cue has positions, not victim IDs. Never carry a missed stream through cover.
                Vec3 hit=null;
                double best=2.25;
                if(cue.beat()==Beat.PUNCH)for(Vec3 p:cue.contacts()) {
                    double dist=p.distanceToSqr(end);
                    if(dist>=best)continue;
                    // Nearby victims may be on opposite sides of a shield. Do not
                    // redirect a missed ray onto another aim with a closer contact.
                    boolean closest=true;
                    if(dist>.0001)for(int i=COUNT;i<paths.size();i++) {
                        if(paths.get(i).to().distanceToSqr(p)+.0001<dist) {closest=false;break;}
                    }
                    if(closest) {best=dist;hit=p;}
                }
                if(hit==null)continue;
                end=end.lerp(hit,ramp(time,0,.84));
            }
            int bit=1<<wing;
            fire(f,source,end,t,wing,j-COUNT,many,(fed&bit)==0);
            fed|=bit;
        }
    }

    private static void fire(AvengerFire f,Vec3 origin,Vec3 target,double t,int wing,int index,boolean many,boolean first) {
        Vec3 axis=target.subtract(origin);
        double len=axis.length();
        if(len<.12)return;
        Vec3 d=axis.scale(1/len);
        Vec3 side=AvengerFurnace.lateral(d),up=side.cross(d);
        Vec3 arc=wing==COUNT?Vec3.ZERO:bend(origin,target,wing,true);
        double phase=index*2.41;
        double dt=t-IMPACT;
        double pulse=bell(dt,-.82,.66,2.14);
        double front=advance(t-LOCK_ON,true);
        double off=HOLD+1.06*seed(index+5);
        double tail=ramp(dt,off,off+DRAIN);
        double power=ramp(front,0,.16)*(1-ramp(dt,off+1.85,off+DRAIN));
        if(power<.014 || tail>=front)return;
        boolean sparse=f.low||many;
        double base=(many?.077:f.low?.106:.136)*min(1,.47+len*.16)*(1+.32*pulse);
        double ignition=bell(t,LOCK_ON+IGNITE,LOCK_ON+3.62,LOCK_ON+5.83)+.54*crest(t,wing);
        double feed=power*(1-ramp(dt,off-.28,off+.71));
        if(first && feed>.015) {
            Vec3 lip=origin.add(d.scale(.112));
            f.heat(lip,.57+ignition*.68+.21*pulse,feed*(2.26+ignition));
            f.glint(lip,side.scale(.24+.64*ignition),.044+.031*ignition,feed);
            if(!sparse) {
                f.glint(lip,up.scale(.22+.38*ignition),.031,feed);
                f.fire.peel(AvengerCinders.KNOT,origin.subtract(d.scale(.12)),d.scale(.49),
                        up.scale(.23),.35+.26*ignition,t*1.62+phase,feed);
            }
        }

        // A twisting, closed section carries a running wave from the wrist. Hot gas escapes
        // from different sides of its skin. Follow the actual front, not the camera's plane.
        int steps=(int)clamp(ceil(len*1.22),sparse?4:7,sparse?8:16);
        int sides=sparse?3:5;
        Vec3[] old=new Vec3[sides],now=new Vec3[sides];
        Vec3 last=null,lastL=null,lastR=null;

        for(int i=0;i<=steps;i++) {
            double u=tail+(front-tail)*i/steps;
            Vec3 p=at(origin,target,arc,u);
            // The impulse travels the same direction as the flame. Opposed hands
            // peak together and then yield to the next pair around the target.
            double wave=phase+u*len*2.34-t*1.82;
            double surge=crest(t-u*(3.1+.092*len),wing);
            double spin=wave*.39+phase;
            Vec3 roll=side.scale(cos(spin)).add(up.scale(sin(spin)));
            double belly=sin(PI*u);
            double flow=.79+.16*cos(wave)+.12*sin(1.78*wave)+.49*surge;
            // A transverse shot can sweep across the caster's sight. Thin only the nearby
            // part of the tube, retaining the hand, distant trajectory and impact beyond it.
            double far=ramp(p.distanceTo(f.eye),1.39,6.41);
            double radius=base*(.26+.74*far)*(.65+.54*belly)*flow*(1-.71*ramp(u,.8,1));
            if(wing!=COUNT)p=p.add(roll.scale(.044*belly));
            for(int k=0;k<sides;k++) {
                double theta=spin+2*PI*k/sides;
                now[k]=p.add(side.scale(radius*cos(theta))).add(up.scale(radius*sin(theta)));
            }
            // Local radiance is wider than the core and fades to zero at both edges.
            Vec3 across=d.cross(f.eye.subtract(p)).normalize();
            if(across.lengthSqr()<.1)across=side;
            Vec3 rim=across.scale(radius*(2.72+.71*cos(wave*.57)));
            Vec3 left=p.subtract(rim),right=p.add(rim);
            if(i>0) {
                double near=min(p.distanceTo(f.eye),last.distanceTo(f.eye));
                double heat=power*ramp(near,1.14,5.26)*(many?.67:1)*(.89+.13*surge);
                if(heat>.02) {
                    int alpha=a(245*heat);
                    for(int k=0;k<sides;k++) {
                        int next=(k+1)%sides;
                        int tint=k==0?0x84ffef:k==1?0xe4fffb:k==2?0x0bbbc0:k==3?0x1feeca:0x77f1ff;
                        f.out.face(old[k],now[k],now[next],old[next],tint,alpha,alpha);
                    }
                    int strength=a((94+44*pulse+43*surge)*heat*(.22+.78*far));
                    f.glow.face(last,p,left,lastL,0x09ffdf,strength,0);
                    f.glow.face(p,last,lastR,right,0x0ae9ff,strength,0);
                    if(!sparse)f.glow.face(last,p,now[0],old[0],0xb0fff6,a(219*heat),0);
                }
            }
            Vec3[] swap=old;old=now;now=swap;
            last=p;lastL=left;lastR=right;
        }

        // Thin streaks of black fire roll off the central stream in the direction of travel.
        int count=(int)clamp(ceil(len/1.31),2,sparse?3:9);
        for(int j=0;j<count;j++) {
            double k=seed(index*41+13*j);
            double u=((j+.57*k+t*(.39+.092*k))%count)/count;
            if(u<tail||u>front)continue;
            double burn=power*ramp(u,tail,tail+.087)*(1-ramp(u,front-.13,front));
            if(burn<.025)continue;
            double twist=phase+2.39*j+.36*t;
            Vec3 normal=side.scale(cos(twist)).add(up.scale(sin(twist)));
            Vec3 p=at(origin,target,arc,u).add(normal.scale(base*(.74+.52*k)));
            double far=ramp(p.distanceTo(f.eye),1.72,6.38);
            burn*=.14+.86*far;
            Vec3 trail=d.scale(-min((u-tail)*len,1.32+2.17*k));
            Vec3 curl=normal.scale(.13+.26*k).add(0,.08,0);
            double width=base*(1.86+1.04*k+1.16*crest(t-3.6*u,wing))*(.44+.56*far);
            f.fire.peel(AvengerCinders.JET,p,trail,curl,width,twist+.73*t,burn);
            if(sparse)continue;
            Vec3 splinter=p.add(normal.scale(.08+.14*k));
            f.glint(splinter,trail.scale(.26),.017+.016*k,burn);
            if((j&1)==0)f.fire.peel(AvengerCinders.LIP,splinter,trail.scale(.76),curl.scale(.7),
                    width*.57,twist-t,burn);
        }
        if(front<.99 && last!=null) {
            double head=power*ramp(last.distanceTo(f.eye),1.17,4.34);
            f.heat(last,base*4.02,1.62*head);
            f.glint(last,d.scale(min(.47,len*(1-front))),base*.78,head);
        }
    }
}
