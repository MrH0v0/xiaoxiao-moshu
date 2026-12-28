package dev.cleavetime.client;

import dev.cleavetime.avenger.EmberCue;
import dev.cleavetime.avenger.EmberSignal.Line;
import net.minecraft.world.phys.Vec3;
import static dev.cleavetime.avenger.EmberRelease.*;
import static dev.cleavetime.client.AvengerFlame.*;
import static dev.cleavetime.client.AvengerMotion.*;
import static dev.cleavetime.client.AvengerSculpt.*;
import static dev.cleavetime.client.AvengerWake.*;

/** A pair at a time leaves the caster. Each stays at its station to fire from the wrist. */
final class AvengerInferno {
    private AvengerInferno() {}

    static void draw(AvengerFire f,EmberCue cue,double t,int hand) {
        if(cue.attacks().size()<COUNT || t<0 || t>=IMPACT+AvengerJet.HOLD+8)return;
        boolean missed=t>=IMPACT && cue.contacts().isEmpty();
        if(missed && t>=IMPACT+6)return;
        Vec3 feet=cue.prints().getFirst().from(),core=cue.attacks().getFirst().from();
        Vec3 face=facing(Math.toRadians(cue.yaw()));
        if(t<IMPACT+1) {
            if(f.soil>=0)f.stone(feet,face,t,1.52,4);
            kindle(f,core,face,t,hand,cue.broken()!=0);
        }
        Vec3[] fists=new Vec3[COUNT];
        for(int i=0;i<COUNT;i++) {
            Line route=cue.attacks().get(i);
            if(route.from().distanceToSqr(route.to())<.4)continue;
            Line target=null;
            for(int j=COUNT;j<cue.attacks().size();j++) {
                Line ray=cue.attacks().get(j);
                if(ray.from().distanceToSqr(route.to())<.002) { target=ray; break; }
            }
            fists[i]=fan(f,route,target,t,i,hand,missed);
        }
        if(t>=LOCK_ON)AvengerJet.salvo(f,cue,fists,t);
    }

    private static void kindle(AvengerFire f,Vec3 core,Vec3 d,double t,int hand,boolean broken) {
        double cast=bell(t,-.26,2.67,7.41),pull=bell(t,LOCK_ON-7.41,LOCK_ON+1.62,IMPACT+.47);
        for(int i=2;i<COUNT;i+=2) {
            double launch=departure(i);
            cast+=.48*bell(t,launch-1.68,launch+.32,launch+2.91);
        }
        double power=cast*(broken?.39+.61*ramp(t,.81,3.12):1)+pull;
        double far=ramp(f.eye.distanceTo(core),.76,1.92);
        if(power*far<.015)return;
        Vec3 side=d.cross(Y);
        double opening=ramp(t,1.26,3.16);
        for(int i=0;i<(f.low?2:5);i++) {
            int s=i%2==0?hand:-hand;
            double phase=1.47*i+t*.57,k=seed(17*i+3);
            Vec3 root=core.add(side.scale(s*(.21+i*.094+.32*opening))).add(0,-.76+.12*i,0)
                    .add(d.scale((k-.37)*.54));
            Vec3 rise=side.scale(s*(.03+.29*Math.cos(phase))).add(0,.94+power*(.46+k*.84),0);
            Vec3 lift=d.scale(.57*Math.sin(phase)).add(side.scale(s*(.39-.94*pull)));
            f.fire.peel(AvengerCinders.JET,root,rise,lift,.49+.15*k,phase,power*far);
            f.lick(root,rise.scale(.78),lift,power*.14,phase,power*far*.78,false);
            f.heat(root,1.01,power*far);
            if(i<2) {
                Vec3 burst=root.add(0,.81,0);
                Vec3 slit=side.scale(s*(.71+opening*1.19)).add(0,.31*k,0);
                f.glint(burst,slit,.061,far*bell(t,.67,2.11,3.82));
                f.heat(burst,1.47,far*power*1.51);
            }
        }
    }

    private static Vec3 fan(AvengerFire f,Line path,Line ray,double t,int i,int hand,boolean missed) {
        double age=t-departure(i);
        if(age<0)return null;
        double end=IMPACT+(missed?0:AvengerJet.HOLD);
        double cool=ramp(t,end+.14,end+4.34+1.64*seed(i+7));
        Vec3 a=path.from(),b=path.to(),goal=ray==null?a:ray.to();
        double outward=advance(age,false);
        Vec3 exit=bend(a,b,i,false);
        Vec3 out=along(a,b),aim=along(b,goal);
        double ready=ramp(t,LOCK_ON-.03,LOCK_ON+2.46);
        double power=ray==null?0:ready;
        double recoil=ray==null?0:kick(t);
        double breathe=.153*Math.sin(.269*age+1.87*i)*(1-ready);
        // Hold the actual nozzle position after cutoff. A departing tail must not
        // follow a fading body back through the remaining column of flame.
        Vec3 mid=at(a,b,exit,outward).add(0,breathe,0).add(aim.scale(.09*power-.24*recoil));
        double near=ramp(mid.distanceTo(f.eye),1.11,2.42);
        double life=ramp(age,.09,1.08)*(1-cool)*near;
        dash(f,a,b,age,i);
        double turn=ramp(age,1.96,5.18);
        Vec3 focus=along(b,a);
        double yaw=Math.atan2(-out.x,out.z);
        yaw+=Math.IEEEremainder(Math.atan2(-focus.x,focus.z)-yaw,Math.PI*2)*turn;
        yaw+=Math.IEEEremainder(Math.atan2(-aim.x,aim.z)-yaw,Math.PI*2)*ready;
        double rush=bell(age,-.34,1.79,OUT+.32);
        double drive=rush+.43*power+.21*recoil;
        double pitch=rush*(.74-out.y)-power*(.14+Math.asin(Math.clamp(aim.y,-1,1))*.92)-recoil*.14;
        double bank=(i%2==0?1:-1)*(.11+.32*bell(age,1.86,3.31,5.68)+.18*rush+.11*recoil);
        Space space=placeAt(mid,yaw,pitch,bank);
        Pose pose=flying(age,t,hand,i,aim,ray!=null);
        Vec3 fist=space.at(pose.main().hand());
        if(life<.03)return fist;
        if(!f.low && rush>.24) {
            double dt=.69;
            Vec3 earlier=at(a,b,exit,advance(age-dt,false));
            if(earlier.distanceToSqr(mid)>.76) {
                Pose past=flying(Math.max(0,age-dt),t-dt,hand,i,aim);
                exposure(f,earlier,yaw,pitch,bank,past,life*drive);
            }
        }

        shade(place(f.out,space),pose,.99*life,f.low||f.eye.distanceToSqr(mid)>400);
        Vec3 tail=facing(yaw).reverse(),side=tail.cross(Y);
        double phase=t*.38+i*1.89;
        // A pair at a time gathers a dense knot of flame. All eight tips ignite together.
        double charge=gather(t,i);
        double glow=.61+.18*Math.sin(phase)+.98*charge+.32*power+.23*recoil;
        f.heat(fist,.48+.39*glow,life*(1.18+.68*glow));
        for(int s:new int[]{-1,1}) {
            Vec3 root=space.at(pose.arm(s).upper().at()).add(side.scale(s*.12)).add(tail.scale(.17)).add(0,-.07,0);
            Vec3 roll=side.scale(s*(.16+.13*Math.sin(phase+s))).add(0,.16+.14*glow,0);
            Vec3 stream=tail.scale(.61+drive*1.09).add(0,.17+.18*Math.sin(phase),0);
            f.fire.peel(AvengerCinders.JET,root,stream,roll,.292+.15*drive,phase+s,.94*life);
            if(!f.low) {
                Vec3 heel=space.at(pose.foot(s).end());
                Vec3 burn=tail.scale(.44+drive*.89).add(0,.24,0);
                f.fire.peel(AvengerCinders.JET,heel,burn,roll.scale(.59),.21+.13*drive,phase+s*3,.88*life);
                f.glint(heel.add(burn.scale(.49)),burn.scale(.19),.023,life);
                Vec3 back=root.add(stream.scale(.47));
                for(int j=0;j<4;j++) {
                    double q=seed(19*i+7*j);
                    double v=(q+age*.103)%1;
                    Vec3 coal=back.add(side.scale(s*(.16+.48*q))).add(tail.scale(.89*v))
                            .add(0,(.29+.68*q)*v,0);
                    f.glint(coal,stream.scale(.09+.13*drive),.013+.014*q,life*(1-v));
                }
            }
        }
        // Small broken rims on the heel and brow keep the body legible when the flare
        // is seen from the back, where the wrist would otherwise disappear in the wake.
        Vec3 brow=space.at(pose.head().point(0,-7.85,4.04));
        Vec3 line=space.at(pose.head().point(3.9,-7.85,4.04)).subtract(brow);
        f.glint(brow,line,.015,life*.82);
        Vec3 heel=space.at(pose.foot(pose.lead()).point(0,pose.foot(pose.lead()).length()-2.81,-2.13));
        f.glint(heel,side.scale(.136),.015,life*.77);
        if(charge>.03) {
            Vec3 fire=tail.scale(.42+charge*.73).add(0,.28,0);
            f.fire.peel(AvengerCinders.KNOT,fist.subtract(fire.scale(.28)),fire,
                    side.scale(hand*.27),.39+.16*charge,phase,life*charge);
            f.glint(fist,side.scale(.39+.37*charge),.043,life*charge);
        }
        if(cool>.022 && cool<.99) {
            Vec3 peel=tail.scale(-.61*cool).add(0,.41+cool,0);
            f.fire.peel(AvengerCinders.SMOKE,mid,peel,side.scale(.46*hand),.64,phase,life*cool*1.76);
        }
        return fist;
    }
}
