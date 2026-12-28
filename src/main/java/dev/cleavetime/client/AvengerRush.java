package dev.cleavetime.client;

import dev.cleavetime.avenger.EmberCue;
import dev.cleavetime.avenger.EmberSignal.Move;
import dev.cleavetime.avenger.EmberSignal.Line;
import net.minecraft.world.phys.Vec3;
import static dev.cleavetime.client.AvengerFlame.*;
import static dev.cleavetime.client.AvengerMotion.*;
import static dev.cleavetime.client.AvengerSculpt.*;

/** Travel remains legible after a one-tick teleport. All sections use the server's clipped endpoints. */
final class AvengerRush {
    private AvengerRush() {}

    // Split the carriers vertically before they close on the unmodified combat line.
    // At u=0 and u=1 the displacement is zero, including after a wall clips the strike.
    static Vec3 arc(Vec3 from,Vec3 to,double u,int lane) {
        Vec3 side=along(from,to).cross(Y);
        double arc=Math.sin(Math.PI*u);
        double h=lane==0?-.38:lane==1?2.45:1.05;
        double w=lane==0?-.51:lane==1?.67:-1.59;
        double reach=Math.min(1,from.distanceTo(to)/6.);
        return side.scale(w*arc*reach).add(0,h*reach*arc*(1.19-.37*u),0);
    }

    static void road(AvengerFire f,Vec3 from,Vec3 to,double t,int key,boolean attack,boolean sweep) {
        if(t<0 || t>(attack?8.7:9.12))return;
        double distance=from.distanceTo(to);
        if(distance<.21)return;
        Vec3 d=along(from,to),side=d.cross(Y).normalize();
        double born=attack?.35:-.21;
        double transit=attack?2.53:1.56;
        double head=ramp(t,born,born+transit);
        int n=(int)Math.clamp(Math.ceil(distance/(f.low?1.94:1.22)),3,f.low?6:10);
        double length=distance/n;
        double phase=key*2.77+.78*t;
        // Each tooth has a different ignition and extinction time. The gaps move in the same
        // direction as the runner. Neighbouring volumes overlap only during compression.
        for(int j=0;j<n;j++) {
            double u=(j+.11)/n;
            int index=j+key*37;
            double k=seed(index+1);
            double progress=.5-Math.sin(Math.asin(1-2*u)/3);
            double age=t-born-progress*transit;
            double end=(attack?4.31:2.46)+(attack?3.33:4.55)*u+.96*k;
            double heat=bell(age,-.27,.28,end-born-progress*transit);
            if(age<-.19 || heat<.038 || head+.09<u)continue;
            double collapse=ramp(t,end-1.88,end);
            double offset=(j%2==0?1:-1);
            double angle=phase+index*2.64;
            double y=attack?.20:.13;
            double spread=(sweep?.69:attack?.46:.53);
            Vec3 root=from.lerp(to,u).add(side.scale(spread*(k-.51)+Math.sin(u*4.38+key)*.18))
                    .add(0,y*Math.sin(angle)+.27*(seed(j+88)-.5)+collapse*collapse*.56,0);
            boolean gather=attack && !sweep;
            if(gather) root=root.add(arc(from,to,u,key));
            double strength=heat*ramp(f.eye.distanceTo(root),.67,1.88);
            if(strength<.021)continue;
            double reach=Math.min(length*(1.43+.34*k),Math.max(.08,(head-u+.085)*distance))*(1-.65*collapse);
            Vec3 tang=d.scale(reach).add(side.scale(.23*offset));
            if(gather) tang=tang.add(arc(from,to,Math.min(1,u+reach/distance),key).subtract(arc(from,to,u,key)));
            double width=(attack?.36:.35)*(.92+.42*k)*(1-collapse*.57);
            Vec3 curl=side.scale(offset*(.29+.29*seed(j+54))).add(0,.12+.39*collapse,0);
            double turn=collapse*.76;
            Vec3 blade=side.scale(offset*(sweep?.76:.36)*turn).add(curl);
            Vec3 plume=tang.scale(1.13).add(0,turn*.62,0);
            f.fire.peel(AvengerCinders.JET,root,plume,blade,width*(sweep?1.82:1.69),angle,strength);
            f.lick(root,tang,curl,width*.58,angle,strength*.76,false);
            // Flame bends outwards at the fold before its tip turns upwards.
            Vec3 crest=root.add(tang.scale(.31)).add(side.scale(offset*width*.52));
            Vec3 fork=side.scale(offset*(sweep?1.18:.38)*(.51+.61*k)).add(0,.37+.59*k,0);
            if(j%2==0 || sweep) {
                Vec3 surge=d.scale(.44*reach).add(fork.scale(.53));
                f.fire.peel(AvengerCinders.JET,crest,surge,fork.add(d.scale(-.41)),.97*width,
                        angle+.92,strength*(.76+.24*k));
            }
            f.heat(crest,width*2.63,strength*(attack?.45:.71));
            if(f.low)continue;
            if(k>.45) {
                Vec3 edge=root.subtract(side.scale(.21*offset)).add(0,.36*offset,0);
                f.fire.peel(AvengerCinders.LIP,edge,tang.scale(.86),curl.scale(-.59),width*.87,
                        phase+.73*j,strength*.77);
            }
            for(int z=0;z<3;z++) {
                double place=(z-.91)*.33;
                Vec3 ember=root.add(tang.scale(.18+.19*z)).add(side.scale(place*(.72+age*.19)))
                        .add(0,.21+.56*Math.cos(phase+4.63*z)+age*.11,0);
                f.glint(ember,d.scale((.073+.28*seed(j+z))*strength).add(0,.04,0),
                        .009+.017*seed(z+j*7),strength);
            }
        }
    }

    static void imprints(AvengerFire f,EmberCue.Print s,double age,int hand,int i) {
        if(age<0 || age>5.71 || f.low || s.from().distanceToSqr(s.to())<10)return;
        int count=s.shortStep()?1:3;
        for(int j=0;j<count;j++) {
            double u=(j+1.)/(count+1.);
            double life=age-1.64*(1-Math.sqrt(1-u));
            double alpha=bell(life,-.13,.42,2.86+1.24*u);
            if(life<-.13 || alpha<.08)continue;
            Vec3 pos=s.from().lerp(s.to(),Math.min(.94,u+.049*life));
            double fade=alpha*ramp(f.eye.distanceTo(pos.add(0,1,0)),1.11,2.14);
            if(fade<.07)continue;
            double yaw=Math.toRadians(s.yaw());
            Pose runner=sample(s.shortStep()?Move.SHORT:Move.STEP,.51+1.17*u,travel(s),hand,i,24,1,0);
            shade(place(f.out,p->pos.add(world(p,yaw))),runner,.51*fade,true);
            Vec3 wrist=pos.add(world(runner.main().hand(),yaw));
            f.heat(wrist,.56,.89*fade);
        }
    }

    // The traversing flames continue beyond a confirmed contact. A miss gets no punch-through.
    static void pierce(AvengerFire f,java.util.List<Line> lines,boolean sweep,Vec3 contact,double t) {
        if(t<0 || t>6.99)return;
        int i=0;
        for(var line:lines) {
            Vec3 incoming=along(line.from().add(0,.85,0),sweep?line.to().add(0,.85,0):contact);
            Vec3 side=incoming.cross(Y).normalize();
            double scale=sweep?.71:1;
            double age=t-i*.074;
            double head=ramp(age,-.59,1.78),tail=ramp(age,1.01,4.59);
            double force=(1-ramp(age,1.53,4.91))*scale;
            Vec3 lift=Y.scale(sweep?.66:i==0?1.56:i==1?-.34:2.04);
            Vec3 body=incoming.scale(3.32+.39*i).add(lift).scale(scale);
            Vec3 start=contact.add(incoming.scale(.55)).add(body.scale(.83*tail));
            if(force>.04) {
                f.heat(start,.81,force*.93);
                for(int j=0;j<(f.low?2:4);j++) {
                    double radius=(j==0?.412:.193)*force;
                    double sign=(j%2==0?1:-1);
                    Vec3 offset=side.scale(sign*(j==0?.04:.33+.13*j)).add(0,.23*(j-1),0);
                    Vec3 a=start.add(offset.scale(.38));
                    Vec3 tangent=body.scale((head-.82*tail)*(.71+.26*seed(j+5)));
                    f.lick(a,tangent,offset,radius*.59,1.07*t+2.4*j+3.1*i,force*.79,false);
                    if(j<2)f.fire.peel(AvengerCinders.JET,a,tangent.scale(1.22),offset.add(0,.31,0),
                            radius*1.94,1.07*t+2.4*j+3.1*i,force);
                    if(j==0 || j==3)
                        f.glint(a.add(tangent.scale(.52)).add(offset.scale(.64)),
                                tangent.scale(j==0?.69:.37),.051*force,force);
                }
            }
            // Split, buckling ash. Individual pieces have different launch and fall phases.
            for(int j=0;j<(f.low?5:19);j++) {
                double k=seed(i*19+j),h=seed(23+j),u=age-.44*k;
                if(u<0)continue;
                double fade=1-ramp(age,4.08+k*.43,6.91);
                if(fade<.01)continue;
                double sign=j%2==0?1:-1;
                Vec3 flake=contact.add(incoming.scale((.75+2.28*k)*ramp(u,-.41,3.85)))
                        .add(side.scale(sign*(.36+h*1.76)*ramp(u,-.42,4.72)))
                        .add(0,u*(.12+.66*h)-.094*u*u,0);
                // A pale edge turns towards the eye as each flake tumbles. The bigger
                // fragments come out of the fire, not in front of the initial flash.
                double angle=t*(.78+.49*k)+j;
                double size=(.62+.66*k)*(.49+.74*ramp(u,.73,3.52));
                Vec3 v=side.scale(.142*Math.cos(angle)).add(0,.158*Math.sin(angle),0).scale(size);
                Vec3 fold=incoming.scale(.073*size).add(0,.048*size,0);
                shard(f.out,flake,v,fold,j%3==0?0x203147:0x070d1d,a(254*fade));
                if(j%2==1)f.glint(flake,v.scale(1.41),.025*size,fade*.98);
                else {
                    Vec3 tip=flake.add(v),edge=flake.subtract(fold);
                    f.out.face(edge,tip,tip.lerp(flake,.21),edge.lerp(flake,.58),
                            0x80d6c6,a(245*fade*(.62+.35*Math.cos(angle))),a(109*fade));
                }
            }
            i++;
        }
    }
}
