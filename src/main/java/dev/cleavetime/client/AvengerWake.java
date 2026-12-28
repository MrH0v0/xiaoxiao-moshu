package dev.cleavetime.client;

import dev.cleavetime.avenger.EmberSignal.Move;
import net.minecraft.world.phys.Vec3;
import static dev.cleavetime.avenger.EmberRelease.*;
import static dev.cleavetime.client.AvengerFlame.*;
import static dev.cleavetime.client.AvengerMotion.*;
import static dev.cleavetime.client.AvengerSculpt.*;

/** One flight path for the body, its trailing exposures, the fist and its wake. */
final class AvengerWake {
    private AvengerWake() {}
    static final double OUT=4.12;
    static double departure(int wing) { return 3.62+4.68*(wing/2); }
    static double gather(double t,int wing) {
        return bell(t,LOCK_ON-10.41+1.59*(wing/2),LOCK_ON-.74+.47*(wing/2),LOCK_ON+4.28);
    }
    static double advance(double t,boolean strike) {
        if(strike)return Math.pow(ramp(t,AvengerJet.IGNITE,IMPACT-LOCK_ON),.75);
        return 1-Math.pow(1-ramp(t,0,OUT),1.42);
    }

    // Both ends are server points. Shorten the arc when a wall has clipped a station.
    static Vec3 bend(Vec3 a,Vec3 b,int wing,boolean strike) {
        Vec3 side=along(a,b).cross(Y);
        double sign=wing%2==0?1:-1;
        double radius=Math.min(1,a.distanceTo(b)/5.);
        if(!strike)return side.scale(sign*.63).add(0,.74,0).scale(radius);
        // The jet bows only slightly. Its two ends are the wrist and the server aim.
        return side.scale(sign*(.08+.14*seed(wing))).add(0,.17*Math.cos(1.7*wing),0).scale(radius);
    }
    static Vec3 at(Vec3 a,Vec3 b,Vec3 bend,double u) {
        return a.lerp(b,u).add(bend.scale(Math.sin(u*Math.PI)));
    }

    // Hips leave the floor in the departure pose. Fold the forward boot and let
    // the other stream behind. The knees spread to absorb the jet recoil.
    private static Bone boot(Pose p,int sign,double surge,double hold) {
        Bone old=p.foot(sign);
        boolean front=sign==p.lead();
        Vec3 direction=new Vec3(-sign*(.29+.08*hold),front?.66-.31*hold:.69-.38*surge,
                front?-.67+.95*surge:.81+.29*surge).normalize();
        Vec3 axis=old.y().lerp(direction,.68*hold+.91*surge);
        return AvengerMotion.axis(old.at(),axis.normalize().scale(front?9.6:11.46),Z,.19*sign);
    }
    static Pose flying(double age,double t,int hand,int wing,Vec3 aim) {
        return flying(age,t,hand,wing,aim,true);
    }
    static Pose flying(double age,double t,int hand,int wing,Vec3 aim,boolean armed) {
        double speed=bell(age,-.38,1.24,OUT+.31);
        double thrust=armed?ramp(t,LOCK_ON+.38,LOCK_ON+2.84):0;
        double turn=ramp(age,1.81,5.21);
        Pose launch=sample(Move.STEP,Math.min(2.18,age),Z.reverse(),hand,wing,24,1,0);
        double charge=gather(t,wing);
        Pose brace=coil(launch,Z.reverse(),(.73-.35*charge)*Math.sin(t*.23+wing*.63)-.52*charge,charge);
        Pose wait=blend(launch,brace,turn);
        // Roll the shoulder forward before ignition, then keep the elbow extended.
        // A small bend at the first pressure peak absorbs the kick without retracting the fist.
        double cast=Math.clamp((t-LOCK_ON)*1.19,0,3)+.46*kick(t);
        Pose hit=sample(Move.GATHER,cast,Z.reverse(),hand,wing,24,1,Math.clamp(-aim.y*.14,-.13,.13));
        Pose p=armed?blend(wait,hit,ramp(t,LOCK_ON-.03,LOCK_ON+2.39)):wait;
        double fly=armed?Math.max(speed,.39*thrust+.28*kick(t)):speed;
        double held=turn*(1-thrust);
        return new Pose(p.body(),p.head(),boot(p,1,fly,held),boot(p,-1,fly,held),
                p.main(),p.guard(),p.hand(),p.lead(),1,p.load(),p.thrust(),p.recoil(),1);
    }
    static double kick(double t) {
        return ramp(t,LOCK_ON+AvengerJet.IGNITE,LOCK_ON+AvengerJet.IGNITE+1.37);
    }
    static Space placeAt(Vec3 mid,double yaw,double pitch,double bank) {
        Vec3 center=new Vec3(0,10,0);
        double c=Math.cos(pitch),s=Math.sin(pitch),co=Math.cos(bank),si=Math.sin(bank);
        return pixel->{
            Vec3 v=pixel.subtract(center);
            double x=v.x*co-v.y*si,y=v.x*si+v.y*co;
            Vec3 tilted=new Vec3(x,y*c-v.z*s,y*s+v.z*c);
            return mid.add(world(tilted.add(0,24,0),yaw));
        };
    }

    // A short exposure only where there was enough travel to separate two silhouettes.
    static void exposure(AvengerFire f,Vec3 before,double yaw,double pitch,double bank,Pose p,double alpha) {
        alpha*=ramp(before.distanceTo(f.eye),1.18,2.52);
        if(alpha<.034)return;
        Ink out=place(f.out,placeAt(before,yaw,pitch,bank));
        int a=a(115*alpha);
        box(out,p.head(),0,-8,0,8,8,8,0x124254,a);
        box(out,p.body(),0,0,0,8,12,4,0x071934,a);
        for(int s:new int[]{-1,1}) {
            var b=p.foot(s);
            box(out,b,0,0,0,4,b.length(),4,0x0b1635,a);
            var arm=p.arm(s);
            box(out,arm.upper(),0,-1,0,4,arm.upper().length()+1,4,0x052636,a);
            box(out,arm.fore(),0,0,0,4.2,arm.fore().length(),4.2,0x126472,a);
        }
    }

    // Each section follows the advancing head, buckles and becomes a hot fragment.
    // Burn the root before the front arrives; never leave an unbroken glowing rail.
    static void dash(AvengerFire f,Vec3 a,Vec3 b,double t,int key) {
        double span=OUT;
        if(t<0 || t>span+3.5)return;
        double distance=a.distanceTo(b);
        if(distance<.39)return;
        double head=advance(t,false);
        Vec3 bend=bend(a,b,key,false);
        Vec3 d=along(a,b),side=AvengerFurnace.lateral(d);
        int n=(int)Math.clamp(Math.ceil(distance/2.54),2,f.low?3:6);
        double force=1-ramp(t,span,span+3.25);
        if(force<.02)return;
        for(int j=0;j<n;j++) {
            double q=seed(key*31+17*j),s=(key+j)%2==0?1:-1;
            double u=(j+.031)/n;
            if(head<=u)break;
            double tip=Math.min(head,u+1.52/n);
            double age=t-span*u;
            double fracture=ramp(age,1.03,3.52);
            Vec3 start=at(a,b,bend,u),end=at(a,b,bend,tip);
            Vec3 roll=side.scale(s*(.29+.36*q)).add(0,.28+.65*q,0);
            start=start.lerp(end,fracture*.64).add(roll.scale(fracture*.73));
            Vec3 run=end.subtract(start);
            double energy=(1-fracture)*force*ramp(start.distanceTo(f.eye),.81,2.01);
            if(energy<.024 || run.lengthSqr()<.006)continue;
            double width=.32*(.73+.62*q);
            double tick=t+key*1.87-j*.57;
            Vec3 rear=run.reverse();
            // Roll away from the leading edge and leave small gaps between dark pockets.
            f.fire.peel(AvengerCinders.JET,end.add(run.scale(.09)),rear.scale(1.18),roll.scale(.63),
                    width*1.94,tick,energy);
            f.lick(end,rear.scale(.88),roll.scale(.51),width*.39,tick,energy*.71,false);
            if(!f.low) {
                Vec3 tooth=end.add(rear.scale(.33));
                Vec3 rip=roll.scale(-.59).add(0,.38*fracture,0);
                f.fire.peel(AvengerCinders.LIP,tooth,rear.scale(.64),rip,width*.89,tick+.92,.91*energy);
                f.heat(tooth,.94*width+.45,energy*.8);
                for(int i=0;i<3;i++) {
                    double k=seed(61*j+key*7+i);
                    Vec3 offset=side.scale(s*(.12+.69*k)).add(0,(i-1)*(.14+.35*k),0);
                    Vec3 spark=tooth.add(offset.scale(.68+fracture)).add(d.scale((k-.57)*1.37));
                    f.glint(spark,d.scale(.26+.63*q).add(offset.scale(.19)),.014+.015*k,energy);
                }
            }
        }
    }
}
