package dev.cleavetime.client;

import dev.cleavetime.avenger.EmberCue;
import dev.cleavetime.avenger.EmberSignal;
import dev.cleavetime.avenger.EmberSignal.Move;
import net.minecraft.world.phys.Vec3;
import static dev.cleavetime.client.AvengerMotion.*;
import static dev.cleavetime.client.AvengerSculpt.*;

/** All motion is read from the accepted print and strike packets. No entity or camera movement. */
final class AvengerFlame {
    private AvengerFlame() {}
    static final int INK=0x060916,DEEP=0x0b2851,SEA=0x13869d,JADE=0x59efce,ICE=0xc0fff2;
    static int a(double value) { return (int)Math.clamp(value,0,255); }
    static double seed(int n) {
        double p=Math.sin(18.216*n+2.88)*17481.914;
        return p-Math.floor(p);
    }
    static Vec3 point(Vec3 a,double r,double y,double angle) { return a.add(Math.cos(angle)*r,y,Math.sin(angle)*r); }
    static Vec3 facing(double yaw) { return new Vec3(-Math.sin(yaw),0,Math.cos(yaw)); }
    static Vec3 along(Vec3 a,Vec3 b) {
        Vec3 v=b.subtract(a);
        return v.lengthSqr()<1e-5?Z:v.normalize();
    }
    static void shard(Ink out,Vec3 p,Vec3 along,Vec3 across,int rgb,int alpha) {
        Vec3 left=p.subtract(across),right=p.add(across),tail=p.subtract(along.scale(.47)),head=p.add(along);
        Vec3 ridge=p.add(along.cross(across).normalize().scale(across.length()*.74));
        out.face(left,tail,ridge,head,rgb,alpha,alpha);
        out.face(tail,right,head,ridge,tint(rgb,.49),alpha,alpha);
    }

    private static void wake(AvengerFire f,EmberCue.Print s,double t,int hand,int index) {
        if(t<0 || t>30)return;
        Vec3 d=along(s.from(),s.to()),side=d.cross(Y);
        double distance=s.from().distanceTo(s.to());
        f.stone(s.from(),d,t,1,index);
        if(distance<.1)return;
        double arrival=s.shortStep()?1.47:1.96;
        f.stone(s.to(),d.reverse(),t-arrival*.64,1.16,7+index);
        if(t>9)return;
        // The compressed head is already catching the landed player while the rear
        // heel is still shedding soot. The server has actually moved the player.
        double progress=1-Math.pow(1-Math.clamp(t/arrival,0,1),2);
        double heat=bell(t,-.28,.49,arrival+.95);
        Vec3 lead=s.from().lerp(s.to(),progress).add(0,.85-.19*Math.sin(progress*Math.PI),0);
        double span=Math.min(distance*progress,2.74);
        if(span>.06 && heat>.04) {
            f.heat(lead,1.27,heat*1.63);
            for(int i=0;i<(f.low?2:5);i++) {
                double m=i==0?0:(i%2==0?-1:1)*(i+2)*.11;
                Vec3 root=lead.add(side.scale(m*.29)).add(0,m*.29,0);
                Vec3 lift=side.scale(m*.74).add(0,m*.58+.24,0);
                Vec3 run=d.scale(-span*(.73+.3*seed(i)));
                f.lick(root,run,lift,i==0?.34:.164,t*1.48+2.7*i,heat,i==0);
                if(i<2)f.fire.peel(AvengerCinders.JET,root,run,lift,i==0?.69:.43,t*1.48+2.7*i,heat);
            }
        }
        AvengerRush.road(f,s.from().add(0,.76,0),s.to().add(0,.91,0),t,index,false,false);
        AvengerRush.imprints(f,s,t,hand,index);
        int count=(int)Math.clamp(distance*(f.low?.38:.65),3,9);
        for(int j=0;j<count;j++) {
            double k=seed(j+index*14);
            double u=(j+.2+.59*k)/count;
            double age=t-arrival*(1-Math.sqrt(1-u));
            if(age<0 || age>6.75)continue;
            double fade=bell(age,-.26,.5,3.67+2.02*k);
            Vec3 p=s.from().lerp(s.to(),u).add(side.scale((k-.5)*.77));
            double h=.16+.94*seed(j+61);
            Vec3 a=p.add(0,h+.028*age*age,0);
            Vec3 b=d.scale(.57+seed(j+9)*1.15).add(0,.29,.0);
            Vec3 lift=side.scale((k-.5)*1.02).add(0,age*.16,0);
            f.lick(a,b.scale(.42+.51*fade),lift,.116+.104*k,age+j*2.4,fade,j%4==0&&!f.low);
            if(!f.low) {
                f.light(p.add(0,.032,0),d.scale(.78),side.scale(.69),0x0be3de,76*fade);
                for(int m=0;m<3;m++) {
                    Vec3 e=a.add(b.scale(.42+.22*m)).add(side.scale((seed(m+j)-.5)*.23*age)).add(0,.16*m,0);
                    shard(f.out,e,d.scale((.16+.14*k)*fade).add(0,.024*age,0),side.scale(.021),m==0?ICE:JADE,a(fade*247));
                }
            }
        }
    }

    private static void echo(AvengerFire f,EmberCue.Print step,int hand,int i,double now,double fade,
                             Move move,double age,Vec3 target) {
        double dt=now-step.tick();
        if(dt<0)return;
        boolean attack=target!=null,sweep=move==Move.SWEEP;
        Vec3 pos=step.from();
        double yaw=Math.toRadians(step.yaw());
        Vec3 drive=along(step.from(),step.to());
        if(attack) {
            Vec3 approach=along(pos,target);
            double reach=pos.distanceTo(target);
            double stop=sweep?Math.min(reach*.43,1.76):Math.min(reach*.56,2.52+.32*i);
            double lunge=ramp(age,1.08,3.01);
            pos=pos.lerp(target.subtract(approach.scale(stop)),lunge);
            if(!sweep) {
                double u=lunge*(1-stop/Math.max(.01,reach));
                pos=pos.add(AvengerRush.arc(step.from(),target,u,i).scale(.82));
            }
            if(approach.horizontalDistanceSqr()>.001)
                yaw+=Math.IEEEremainder(Math.atan2(-approach.x,approach.z)-yaw,Math.PI*2)*ramp(age,.02,1.61);
            drive=approach;
        }
        double distance=pos.add(0,1.21,0).distanceTo(f.eye);
        fade*=ramp(distance,.93,1.85);
        if(fade<.025 || distance>64)return;
        // Lower the body into the launch. A small, slow draw of the shoulder remains
        // while both soles are waiting, then all retained images leave on the same packet.
        double holdAge=attack?dt-age:dt;
        double held=Math.min(.83+.41*i,holdAge);
        Pose runner=sample(step.shortStep()?Move.SHORT:Move.STEP,held,travel(step),hand,i,24,1,0);
        double breath=Math.sin(.302*holdAge+2.43*i);
        Pose brace=coil(runner,travel(step),breath);
        Pose start=blend(runner,brace,ramp(holdAge,1.17,4.63));
        Pose pose=attack?blend(start,sample(move,age,travel(step),hand,i,24,1,0),ramp(age,0,1.19)):start;
        Vec3 origin=pos;
        double heading=yaw;
        Space at=p->origin.add(world(p,heading));
        double blue=smooth((distance-3.1)/17.);
        Ink figures=place((a,b,c,d,col,alpha,outer)->{
            int base=tint(col,.74+.49*blue);
            int fog=(int)(blue*9);
            int shade=Math.min(255,(base>>16&255)+fog)<<16 | Math.min(255,(base>>8&255)+fog*2)<<8
                    | Math.min(255,(base&255)+fog*2);
            f.out.face(a,b,c,d,shade,alpha,outer);
        },at);
        shade(figures,pose,fade,f.low);
        Vec3 back=drive.reverse();
        Vec3 cross=drive.cross(Y);
        double phase=.42*dt+i*2.4;
        double speed=attack?bell(age,.57,2.32,3.32):1-ramp(dt,.67,3.11);
        // A burner follows each shoulder and heel, never the centre of the face.
        for(int j=0;j<(f.low?2:6);j++) {
            int side=j%2==0?1:-1;
            Vec3 joint=j<2?pose.arm(side).upper().at():j<4?pose.foot(side).end():pose.arm(side).elbow();
            Vec3 from=at.at(joint).add(cross.scale(side*.076));
            double sw=phase+1.7*j;
            double flicker=.79+.21*Math.sin(sw);
            Vec3 roll=back.scale(.17+speed*.94+.27*seed(j)).add(0,.34+.16*Math.cos(sw),0);
            Vec3 up=cross.scale(side*(.14+.25*Math.sin(sw))).add(0,(.48+.61*seed(j+3))*flicker,0);
            if(j<2) {
                f.fire.peel(AvengerCinders.JET,from,roll,up.scale(.71),.27+speed*.19,sw,.92*fade);
                f.lick(from,roll,up.scale(.81),.112+speed*.051,sw,.87*fade,false);
            } else if(j<4)f.fire.peel(AvengerCinders.JET,from,roll,up,.24,sw,.79*fade);
            else f.lick(from,roll,up,.094+speed*.051,sw,.77*fade,false);
            Vec3 spark=from.add(roll).add(up);
            f.glint(spark,Y.scale(.085+.073*seed(j+5)).add(back.scale(.14*speed)),.016,.77*fade);
            if(!f.low) for(int k=1;k<5;k++) {
                double u=(.069*dt+seed(k+13*j))%1.;
                Vec3 ash=from.add(roll.scale(.92*u)).add(up.scale(u)).add(cross.scale(Math.cos(k+sw)*.35))
                        .add(0,u*.89,0);
                f.glint(ash,back.scale(.055).add(0,.074,0),.012,fade*(1-u));
            }
        }
        Vec3 handAt=at.at(pose.main().hand());
        Vec3 foot=at.at(pose.foot(pose.lead()).end());
        f.heat(handAt,.67,fade*(.93+.33*Math.cos(phase)));
        f.heat(foot,.63,.84*fade);
        if(!attack || age<1.1) {
            f.light(origin.add(0,.031,0),back.scale(.74),cross.scale(.56),0x06384a,182*fade);
        }
        if(attack) {
            f.heat(handAt,.74,fade*1.61);
            f.lick(handAt,back.scale(.69+speed*.82),cross.scale(.29),.23,phase,fade,true);
        }
    }

    private static void strike(AvengerFire f,Vec3 p,Vec3 q,boolean sweep,double t,int i) {
        AvengerRush.road(f,p,q,t,i,true,sweep);
        if(t>.01 && t<6.3) {
            Vec3 d=along(p,q),side=d.cross(Y).normalize();
            // Leave the beat between the braking step and three identical starts empty.
            double advance=ramp(t,.94,3.01);
            Vec3 front=p.lerp(q,advance);
            if(!sweep)front=front.add(AvengerRush.arc(p,q,advance,i));
            double burn=bell(t,.83,2.40,3.56);
            if(burn>.02) {
                Vec3 blade=sweep?side.scale(1.46):Y.scale(.74);
                f.heat(front,.8,burn);
                for(int j=0;j<(f.low?1:3);j++) {
                    double sign=j==0?0:j==1?1:-1;
                    Vec3 run=d.scale(-Math.min(p.distanceTo(q)*advance,1.13+.92*seed(j+6))).add(blade.scale(sign*.57));
                    f.lick(front.add(0,.13*sign,0),run,blade.scale(sign*.43).add(0,.19,0),
                            j==0?.37:.159,t*1.53+i*3+j,burn,j==0);
                }
            }
        }
    }

    // A sweep can cross several targets on different legs. The packet carries a
    // contact list, not a target-to-leg map. Use the nearest visible segment for
    // the exit flare. For a gather, only equal endpoints share the flare.
    static java.util.List<EmberSignal.Line> contactLines(EmberCue cue,Vec3 p) {
        var paths=cue.attacks();
        if(paths.size()<2)return paths;
        boolean sweep=cue.move()==Move.SWEEP;
        var best=paths.getFirst();
        double distance=Double.POSITIVE_INFINITY;
        for(var line:paths) {
            Vec3 start=line.from().add(0,.85,0),span=line.to().subtract(line.from());
            double u=sweep?Math.clamp(p.subtract(start).dot(span)/Math.max(.0001,span.lengthSqr()),0,1):1;
            double d=start.add(span.scale(u)).distanceToSqr(p);
            if(d<distance){distance=d;best=line;}
        }
        if(sweep)return java.util.List.of(best);
        Vec3 end=best.to();
        return paths.stream().filter(line->line.to().distanceToSqr(end)<.0001).toList();
    }

    static void impact(AvengerFire f,Vec3 p,EmberCue cue,double t) {
        if(t<0 || t>=6.99)return;
        boolean sweep=cue.move()==Move.SWEEP;
        var lines=contactLines(cue,p);
        AvengerRush.pierce(f,lines,sweep,p,t);
        double speed=ramp(t,-.18,1.68);
        double pulse=1-ramp(t,.31,1.81);
        double spread=sweep?1.13:1.48;
        f.heat(p,spread*1.41,pulse*1.47);
        if(pulse>.02) {
            Vec3 first=lines.isEmpty()?facing(Math.toRadians(cue.yaw())):along(lines.getFirst().from(),lines.getFirst().to());
            Vec3 side=AvengerFurnace.lateral(first);
            double crush=sweep?.67:Math.min(.91,.47+.15*lines.size());
            for(int sign:new int[]{-1,1}) {
                Vec3 slip=side.scale(sign*(.73+speed*.61)).add(first.scale(.48)).add(0,sign*(sweep?.17:.81),0);
                Vec3 at=p.add(slip.scale(.76));
                f.heat(at,spread*.94,pulse*crush*1.63);
                f.glint(at,slip,.068*pulse,pulse*crush);
                f.fire.peel(AvengerCinders.LIP,p,slip.scale(1.56),side.scale(.27*sign),
                        .34,t*1.39+sign,pulse*crush);
            }
        }
        for(var attack:lines) {
            Vec3 d=along(attack.from().add(0,.85,0),sweep?attack.to().add(0,.85,0):p);
            Vec3 n=d.cross(Y);
            Vec3 face=p.subtract(d.scale(.73));
            f.heat(face,.71,pulse*1.05);
            for(int sign:new int[]{-1,1}) {
                Vec3 slice=n.scale(sign*(.38+.94*speed)).add(0,.24*sign,0);
                shard(f.out,face.add(slice.scale(.49)),slice,slice.cross(d).scale(.14*pulse),ICE,a(252*pulse));
            }
        }
        for(int j=0;j<(f.low?5:10);j++) {
            double k=seed(38+j);
            double power=1-ramp(t,.51,2.35+2.71*k);
            if(power<.02)continue;
            double az=j*2.399;
            Vec3 u=point(Vec3.ZERO,1,(seed(j+7)-.48)*(sweep?.73:3.64),az).normalize();
            double end=(.64+.35*k+spread*speed)*(.78+.43*k);
            Vec3 origin=p.add(u.scale(.44+end*ramp(t,.13,4.31)));
            Vec3 tail=p.add(u.scale(end)).subtract(origin);
            Vec3 lift=u.cross(Y).scale(.47).add(0,.14,0);
            f.lick(origin,tail,lift,power*(.093+.081*k),az+t*1.49,power,false);
            if(j%2==0)f.fire.peel(AvengerCinders.JET,origin,tail,lift,power*(.35+.22*k),az+t*1.49,power);
            for(int i=0;i<(f.low?1:4);i++) {
                Vec3 coal=p.add(u.scale(end*(1.02+i*.17))).add(0,.16*i*t-.08*t*t,0);
                shard(f.out,coal,u.scale(power*(.14+.086*i)),u.cross(Y).scale(.023+.031*k),
                        i==0?ICE:i==1?0x091724:JADE,a(power*237));
            }
        }
    }
    /** Fracture follows the wrists only until the metal gives. Each free end
     * curls independently and throws off hot flakes from the broken bevel. */
    private static void links(AvengerFire f,Vec3 p,Vec3 side,Vec3 front,double age,double fade) {
        for(int sign:new int[]{-1,1}) {
            Vec3 pull=side.scale(sign).add(0,.31*sign+.03,0).normalize();
            for(int j=0;j<(f.low?4:7);j++) {
                double k=seed(27*j+sign),t=Math.max(0,age-.27-.15*j);
                double open=1-Math.exp(-.57*t);
                Vec3 center=p.add(pull.scale(.16+.29*j+open*(.81+.18*j)))
                        .add(front.scale(.67*open*(k-.39))).add(0,open*(.46+.78*k)-.049*t*t,0);
                double visible=fade*ramp(center.distanceTo(f.eye),.51,1.21);
                if(visible<.02)continue;
                double spin=sign*(.23+open*(.42+.87*k)+t*t*.033);
                Vec3 transverse=front.cross(pull).normalize();
                Vec3 u=pull.scale(Math.cos(spin)).add(transverse.scale(Math.sin(spin)));
                Vec3 v=transverse.scale(Math.cos(spin)).subtract(pull.scale(Math.sin(spin)));
                double roll=j%2==0?.16+.79*open:1.21-open*.32;
                v=v.scale(Math.cos(roll)).add(front.scale(Math.sin(roll)));
                Vec3 depth=u.cross(v).scale(.046);
                int n=f.low?8:12;
                Vec3 start=null;
                for(int i=0;i<=n;i++) {
                    double a=i*Math.PI*2/n;
                    Vec3 b=center.add(u.scale(.217*Math.cos(a))).add(v.scale(.139*Math.sin(a)));
                    if(i>0 && !(j==0 && Math.abs(i-n*.5)<1.5)) {
                        Vec3 inside=start.lerp(center,.39),end=b.lerp(center,.39);
                        int hot=i%4==2?0xfff2b6:i%3==0?0xffc549:0xd37b24;
                        f.out.face(start,b,end,inside,hot,a(253*visible),a(238*visible));
                        f.out.face(start,b,b.add(depth),start.add(depth),0x914318,a(226*visible),a(253*visible));
                        if(!f.low)f.out.face(start.add(depth),b.add(depth),end.add(depth),inside.add(depth),
                                i%4<2?0xffed99:0xe29326,a(245*visible),a(239*visible));
                    }
                    start=b;
                }
                if(j%2==0) {
                    double spark=bell(t,-.23,.63,4.35)*visible;
                    f.light(center,u.scale(.69),v.scale(.49),0xffa530,195*spark);
                    Vec3 chip=center.add(u.scale(-.21)).add(0,.25*t,0);
                    shard(f.out,chip,pull.scale(.14),v.scale(.046),0xffd059,a(237*spark));
                    f.glint(chip,pull.scale(.19),.026,spark);
                }
            }
        }
    }

    // Broken clock glass, not a second field. Only a few slivers carry gilt time marks.
    private static void clockGlass(AvengerFire f,Vec3 p,Vec3 side,Vec3 front,double age,double fade) {
        for(int j=0;j<(f.low?5:11);j++) {
            double q=seed(31+j),angle=j*2.39996+.39;
            Vec3 ray=side.scale(Math.cos(angle)).add(Y.scale(Math.sin(angle)));
            Vec3 tangent=ray.cross(front);
            double t=Math.max(0,age-.31*q);
            double travel=1-Math.exp(-.46*t);
            Vec3 center=p.add(ray.scale(.81+(.89+1.11*q)*travel))
                    .add(front.scale((seed(j+3)-.5)*2.74*(.43+travel)))
                    .add(0,.21+.39*travel-.033*t*t,0);
            double alpha=fade*ramp(center.distanceTo(f.eye),.72,1.83);
            if(alpha<.04)continue;
            double spin=(.42+q)*t*.78;
            Vec3 u=tangent.scale(.28+.29*q);
            Vec3 v=ray.scale(Math.cos(spin)).add(front.scale(Math.sin(spin))).scale(.37+.16*q);
            Vec3 a=center.subtract(u),b=center.add(u),cut=b.add(v.scale(.39)),tip=a.add(v);
            f.out.face(a,b,cut,tip,0x74cdd8,a(94*alpha),a(26*alpha));
            f.out.face(a,b,b.lerp(cut,.34),a.lerp(tip,.14),0xfbd489,a(237*alpha),a(186*alpha));
            f.out.face(a,tip,tip.lerp(cut,.14),a.lerp(b,.051),0xb6f9ff,a(210*alpha),a(38*alpha));
            if(j%2==0) {
                Vec3 notch=center.add(v.scale(.57));
                f.out.face(center,notch,notch.add(u.scale(.12)),center.add(u.scale(.12)),
                        0xffedb1,a(255*alpha),a(142*alpha));
                f.glint(center,u,.033,alpha);
            }
        }
    }

    // Fracture starts on the actual prison: angular links on the forearms, or a local clock-glass shell.
    private static void fracture(AvengerFire f,EmberCue v,double age,int hand) {
        Ink o=f.out;
        boolean low=f.low;
        Vec3 eye=f.eye;
        if(age>=9.7) return;
        var s=v.prints().getFirst();
        double yaw=Math.toRadians(v.yaw());
        Vec3 side=facing(yaw).cross(Y),front=facing(yaw);
        double split=ramp(age,.35,2.42),spread=ramp(age,.57,6.45),fade=1-ramp(age,3.7,9.7);
        Pose trapped=sample(Move.ESCAPE,age,travel(s),hand,0,24,1,0);
        Pose anchor=user(v,v.start()+Math.min(age,1.48),hand,yaw,24,1);
        Vec3 l=s.from().add(world(anchor.main().fore().point(0,4,0),yaw));
        Vec3 r=s.from().add(world(anchor.guard().fore().point(0,4,0),yaw));
        Vec3 p=l.lerp(r,.5);
        double hold=(1-ramp(age,.87,3.47))*ramp(eye.distanceTo(p),1.06,1.84);
        if(hold>.02 && s.from().distanceToSqr(s.to())>1)
            shade(place(o,a->s.from().add(world(a,yaw))),trapped,hold,low);
        if((v.broken()&EmberSignal.LOCK)!=0)links(f,p,side,front,age,fade);
        if((v.broken()&EmberSignal.STOP)!=0) {
            clockGlass(f,p,side,front,age,fade);
            for(int i=0;i<(low?7:22);i++) {
                double k=i*2.4;
                Vec3 u=point(Vec3.ZERO,1,(seed(i)-.5)*2.61,k).normalize();
                Vec3 b=u.cross(Y).normalize();
                Vec3 center=p.add(u.scale(.28+seed(i+7)*.52+spread*1.31));
                double glass=fade*ramp(center.distanceTo(eye),.46,1.16);
                if(glass<.023)continue;
                var a=center.subtract(u.scale(.21+.13*spread));
                var tip=center.add(u.scale(.13+.35*seed(i)));
                Vec3 lsh=center.add(b.scale(.18*fade)),rsh=center.subtract(b.scale(.073*fade));
                o.face(a,lsh,tip,rsh,0x72cbd9,a(207*glass),a(88*glass));
                o.face(a,lsh,lsh.lerp(tip,.12),a.lerp(rsh,.19),0xeac87b,a(227*glass),a(113*glass));
            }
        }
        f.heat(p,1.43,bell(age,.14,1.42,3.1)*1.82);
        for(int i=0;i<(low?5:11);i++) {
            double sign=i%2==0?1:-1;
            double q=seed(i+19);
            Vec3 root=p.add(side.scale(sign*.53*split)).add(0,.21*(q-.5),0);
            Vec3 slash=side.scale(sign*(.28+.78*q)*split).add(front.scale(seed(i)*.66)).add(0,.49*seed(i+39),0);
            Vec3 up=side.scale(sign*.41).add(0,.77*(seed(i+3)-.28),0);
            f.lick(root,slash,up,.113+.11*q,age*1.43+i,.92*(1-ramp(age,1.94,5.43)),i%4==0);
            Vec3 splinter=root.add(slash.scale(1+spread));
            shard(o,splinter,slash.scale(.19),Y.scale(.045),i%2==0?0xffcf6a:JADE,
                    a(251*fade*ramp(splinter.distanceTo(eye),.57,1.29)));
            if(i<4) {
                double flare=bell(age,-.52,1.31,4.73);
                f.fire.peel(AvengerCinders.JET,root,slash.scale(1.37),up,.43,age+i,flare);
            }
        }
    }

    static void draw(Ink o,Ink glow,EmberCue v,double time,int hand,Vec3 eye,boolean low,int soil,AvengerImpact hit,AvengerCinders fire) {
        double t=time-v.start();
        if(t<0 || time>=v.until() || v.prints().isEmpty()) return;
        boolean sweep=v.move()==Move.SWEEP,attack=sweep || v.move()==Move.GATHER;
        AvengerFire f=new AvengerFire(o,glow,eye,low,soil,fire);
        if(v.move()==Move.RELEASE) {
            if(v.broken()!=0) fracture(f,v,t,hand);
            AvengerInferno.draw(f,v,t,hand);
            if(hit!=null)hit.draw(f,time);
            return;
        }
        if(v.move()==Move.ESCAPE) {
            fracture(f,v,t,hand);
            wake(f,v.prints().getFirst(),t-.36,hand,0);
            return;
        }
        double fade=attack?1-ramp(t,sweep?2.84:2.13,sweep?4.87:3.47):ramp(v.until()-time,0,4);
        int j=0;
        for(int index=0;index<v.prints().size();index++) {
            var s=v.prints().get(index);
            var detail=!low && eye.distanceToSqr(s.from())>26*26?new AvengerFire(o,glow,eye,true,soil,fire):f;
            if(!attack) {
                wake(detail,s,time-s.tick(),hand,index);
                echo(detail,s,hand,index,time,fade,v.move(),t,null);
            } else if(j<v.attacks().size() && s.from().equals(v.attacks().get(j).from())) {
                var line=v.attacks().get(j++);
                detail.stone(s.from(),along(s.from(),line.to()),t,1.02,index);
                echo(detail,s,hand,index,time,fade,v.move(),t,line.to());
                strike(detail,line.from().add(0,.85,0),line.to().add(0,.85,0),sweep,t,index);
            }
        }
        if(hit!=null)hit.draw(f,time);
    }
}
