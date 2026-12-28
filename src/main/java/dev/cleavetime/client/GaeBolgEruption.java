package dev.cleavetime.client;

import dev.cleavetime.gaebolg.GaeBolgCharge;
import dev.cleavetime.gaebolg.GaeBolgSignal;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import static dev.cleavetime.client.GaeBolgAir.*;
import static dev.cleavetime.client.GaeBolgStance.ramp;
import static dev.cleavetime.client.SwordLight.alpha;
import static dev.cleavetime.client.SwordLight.seed;

/** A point of arrested steel, a pressure front striking the ground, then the hot gas
 * rolling up behind it. No new gameplay event, terrain edit, target query or camera cut. */
final class GaeBolgEruption {
    private final Vec3 origin,axis,side,forward,floor;
    private final double drive,radius,headroom;
    private final int lifetime,offset,n;
    private final Vec3[] radial;
    private final double[] bed,air;
    private final Vec3[] base,top;
    private final double[] weight,prior;

    GaeBolgEruption(ClientLevel level,Player viewer,GaeBolgSignal event,boolean low) {
        drive=GaeBolgCharge.drive(event.power());
        radius=GaeBolgCharge.radius(event.power());
        lifetime=GaeBolgCharge.aftermath(event.power());
        Vec3 delta=event.point().subtract(event.grip());
        axis=delta.lengthSqr()<.001?new Vec3(0,0,-1):delta.normalize();
        side=transverse(axis);
        forward=UP.cross(side);
        origin=event.point().subtract(axis.scale(.075));
        offset=(int)(event.id()&4095)*97;
        // Probe only once at the server's point. There is no stone ring in mid-air.
        var below=origin.add(0,-3.6,0);
        var hit=stop(level,viewer,origin,below);
        floor=hit.distanceToSqr(below)<.0001?null:hit.add(0,.042,0);
        headroom=stop(level,viewer,origin,origin.add(0,.85*radius,0)).distanceTo(origin);
        n=low?16:drive>.5?32:24;
        radial=new Vec3[n];air=new double[n];bed=new double[n];
        base=new Vec3[n];top=new Vec3[n];weight=new double[n];prior=new double[n];
        for(int i=0;i<n;i++) {
            double angle=(i+.154*noise(280+i))*Math.PI*2/n;
            Vec3 dir=side.scale(Math.cos(angle)).add(forward.scale(Math.sin(angle)));
            radial[i]=dir;
            Vec3 edge=stop(level,viewer,origin,origin.add(dir.scale(radius)).add(0,radius*.27,0));
            air[i]=edge.subtract(origin).horizontalDistance();
            if(floor==null)continue;
            double reach=radius*(.91+.086*noise(818+i));
            Vec3 rim=stop(level,viewer,floor,floor.add(dir.scale(reach)));
            if(stop(level,viewer,rim,rim.add(0,-.49,0)).distanceToSqr(rim)<.16)
                bed[i]=rim.distanceTo(floor);
        }
    }

    private double noise(int i) { return seed(offset+i); }

    private static Vec3 stop(ClientLevel level,Player player,Vec3 a,Vec3 b) {
        var hit=level.clip(new ClipContext(a,b,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,player));
        return hit.getType()==HitResult.Type.MISS?b:hit.getLocation().lerp(a,.002);
    }

    private static double travel(double t) {
        double left=1-Math.clamp(t,0,1);
        return 1-left*left*left;
    }

    void draw(RitualMesh mesh,Vec3 eye,long ms,boolean low) {
        if(ms<0 || ms>=lifetime)return;
        var c=origin.subtract(eye);
        double distance=c.length();
        if(distance>112)return;
        var floorAtEye=floor==null?null:floor.subtract(eye);
        double t=(double)ms/lifetime;
        // The flare is brief in real milliseconds even when the full throw sustains the fire.
        double strike=1-ramp(ms,68,275);
        double outside=ramp(distance,radius*.39,radius*.89);
        double safe=ramp(distance,.37,2.4);
        if(safe>.01 && ms<lifetime*.59) {
            ignition(mesh,c,floorAtEye,ms,t,strike,safe*(.16+.84*outside),low);
        }
        if(ms>=25) {
            Vec3 depthAxis=c.scale(1/Math.max(.01,c.lengthSqr()));
            mantle(mesh,c,floorAtEye,ms,t,safe,outside,depthAxis,low);
            if(floorAtEye!=null)ground(mesh,floorAtEye,ms,t,outside,depthAxis,low);
        }
        if(t<.89)embers(mesh,c,ms,t,low);
    }

    private void ignition(RitualMesh m,Vec3 p,Vec3 floorAtEye,double ms,double t,double strike,double light,boolean low) {
        // Catch on the actual point. The hot light then travels DOWN the target instead
        // of remaining a bright stripe floating in the centre of a growing fireball.
        double fall=ramp(ms,22,132);
        Vec3 near=p.subtract(axis.scale(.17));
        if(floorAtEye!=null)near=near.lerp(floorAtEye.add(0,.025*radius,0),fall);
        Vec3 across=transverse(near);
        Vec3 up=across.cross(near).normalize();
        double birth=travel(ms/(159+128*drive));
        double heat=1-ramp(t,.18,.59);
        double w=radius*(.094+.61*birth);
        double intensity=light*heat;
        double flash=light*(.44*strike+.56*heat);
        var sky=near.add(0,.12*w,0);
        wash(m,sky,w*2.25,w*1.55,0xb5081a,(119+35*strike)*intensity);
        wash(m,sky,w*1.29,w*.92,0xff4011,169*flash);
        wash(m,sky,w*1.12,w*.71,0xff8314,206*flash);
        wash(m,sky,w*.82,w*.38,0xffdc60,193*intensity);
        wash(m,near,w*.66,w*.22,0xfff8b4,221*intensity);
        for(int sign=-1;sign<=1;sign+=2) {
            var horizon=near.add(across.scale(sign*w*(.93+.44*strike)));
            var heatPath=sky.add(across.scale(sign*w*.82));
            m.shaft(sky,heatPath,w*.85,.01,0xff9012,alpha(144*intensity),0);
            m.shaft(near,horizon,w*.43,.008,0xff440a,alpha(192*flash),0);
            m.shaft(near,horizon,w*.17,.007,0xffcb58,alpha(209*flash),0);
            m.shaft(near,horizon,w*.076,.003,0xfff2b2,alpha(205*flash),0);
            if(strike<=.005)continue;
            var blade=near.add(up.scale(sign*(.16+.80*birth)*radius));
            m.shaft(near,blade,.8*strike,.006,0xff3517,alpha(221*strike*light),0);
            m.shaft(near,blade,.124*strike,.003,0xffebb4,alpha(245*strike*light),0);
            var beam=near.add(across.scale(sign*(.15+.79*birth)*radius));
            m.shaft(near,beam,.101*strike,.004,0xfff6dc,alpha(239*strike*light),0);
        }
        if(!low && intensity>.06)
            GaeBolgVapor.roll(m,sky,across.scale(w*.83),up.scale(w*.73),true,0xfffbd7,0xff8a71,239*intensity);
    }

    // A viewer inside the blast looks through several rolls of smoke and gas
    // at once. Thin just the near bank and keep the far wall backlit.
    private static double transmission(Vec3 at,Vec3 depthAxis,double outside) {
        double foreground=1-ramp(at.dot(depthAxis),.82,1.12);
        return 1-.92*(1-outside)*foreground;
    }

    private void mantle(RitualMesh m,Vec3 c,Vec3 floorAtEye,double ms,double t,double safe,double outside,Vec3 depthAxis,boolean low) {
        double wave=travel((ms-21)/(348+193*drive));
        double column=travel((ms-31)/(393+306*drive));
        double lift=ramp(t,.31,.92);
        double width=radius*(.042+.528*wave+.092*lift);
        double height=radius*(.06+.593*column);
        double hot=ramp(ms,24,84)*(1-ramp(t,.31,.74));
        double after=ramp(t,.27,.61)*(1-ramp(t,.63,.99));
        if(hot<.001 && after<.001)return;
        Vec3 heart=floorAtEye==null?c.add(0,-.32*height,0):c.lerp(floorAtEye,ramp(ms,25,136));
        double ceiling=headroom+c.y-heart.y;
        double sweep=t*5+noise(53)*4;
        int bands=low?4:7;
        double light=safe*(.17+.83*outside);
        // Two unequal moving folds lift from the low core. The contact is the origin of
        // both. One rolls over the other; their upper margins shear into separate tongues.
        for(int shell=0;shell<2;shell++) {
            if(hot<.01 || low && shell==1)break;
            double phase=sweep+shell*2.32;
            int span=shell==0?n/2:n/4;
            for(int j=0;j<=bands;j++) {
                double v=(double)j/bands;
                double foot=height*(lift*.28+v*(1-.08*lift));
                double r=width*(.97+.05*Math.sin(v*2.35)-.18*v-.71*v*v*v*v)*(shell==0?1:.72);
                double slope=.14+2.98*v*v*v;
                double rayNormal=1/Math.sqrt(1+slope*slope);
                double push=radius*(.074+.113*v)*wave;
                for(int i=0;i<n;i++) {
                    var dir=radial[i];
                    double theta=i*Math.PI*2/n;
                    double curl=.079*Math.sin(3*theta+phase+v*3.6)+.068*Math.cos(theta*7.0+v*4.1-t*12);
                    double ray=r*(1+curl+.116*noise(137+i)+dir.dot(forward)*.11);
                    double y=foot*(.93+.13*noise(411+i)+curl+.11*shell);
                    double sheared=.12*r*v*Math.sin(sweep+theta*2);
                    double room=air[i]/radius;
                    Vec3 body=dir.scale(ray).add(forward.scale(push)).add(side.scale(sheared));
                    top[i]=heart.add(body.scale(room)).add(0,Math.min(ceiling,y),0);
                    // Tangential facets thin out instead of drawing a hard polygon at the silhouette.
                    double depth=top[i].length();
                    double face=Math.abs(dir.dot(top[i])+slope*top[i].y)*rayNormal/Math.max(.01,depth);
                    weight[i]=hot*light*ramp(room,.1,.5)*ramp(depth,1.48,4.37)*(.07+.93*ramp(face,.035,.55));
                }
                if(j!=0)for(int i=0;i<n;i++) {
                    int k=(i+1)%n;
                    if(Math.abs(air[i]-air[k])>radius*.37)continue;
                    int index=(i+shell*3)%span;
                    double u0=(double)index/span,u1=(double)(index+1)/span;
                    int lower=j<=1?0xfffce9:j<=bands/2?0xffe9bc:0xffb486;
                    int upper=j<bands/2?0xffe9bc:j<bands?0xffb486:0xab2440;
                    double amount=shell==0?243:219;
                    GaeBolgVapor.wall(m,base[i],base[k],top[k],top[i],u0,u1,(j-1.)/bands,v,
                            lower,upper,amount*prior[i],amount*prior[k],amount*weight[k],amount*weight[i]);
                }
                System.arraycopy(top,0,base,0,n);
                System.arraycopy(weight,0,prior,0,n);
            }
        }
        // The inner flare climbs through its own broken skyline. At close range the
        // central mass attenuates, leaving the displaced banks visible around the viewer.
        int step=low?2:1;
        for(int i=0;i<n;i+=step) {
            if(air[i]<radius*.23)continue;
            Vec3 dir=radial[i];
            Vec3 tangent=dir.cross(UP);
            double f=noise(13+i),g=noise(116+i);
            double bearing=dir.dot(forward);
            double roll=Math.sin(4.14*i+t*(8.61+6*g));
            double radiusAt=Math.min(air[i]*.79,width*(.38+.47*g+.07*roll));
            double y=height*(.17+.41*f+.07*roll+.69*lift);
            var at=heart.add(dir.scale(radiusAt)).add(forward.scale(.16*width))
                    .add(0,Math.min(y,ceiling),0);
            double guard=ramp(at.length(),1.82,4.6)*transmission(at,depthAxis,outside);
            double r=width*(.33+.37*noise(i+178));
            double h=height*(.26+g*.44);
            var lean=dir.scale(r*(.18+.45*roll)).add(forward.scale(.13*r)).add(0,h,0);
            double lit=hot*(.77+.21*g)*guard*(.35+.65*outside);
            if(lit>.01)GaeBolgVapor.roll(m,at,tangent.scale(r),lean,true,0xfffacb,0xffad7f,252*lit);
            if(after>.01 && (!low || i%4==0)) {
                var ash=at.add(dir.scale(.14*width)).add(0,Math.min(.16*height,Math.max(0,ceiling-y)),0);
                double keep=after*(1-ramp(t,.68+.14*g,.89+.10*f));
                GaeBolgVapor.roll(m,ash,tangent.scale(r*1.18),lean.scale(.84),false,0xb76045,0x5d3945,
                        170*keep*guard*(.71+.17*bearing));
            }
        }
    }

    private void ground(RitualMesh m,Vec3 p,double ms,double t,double outside,Vec3 depthAxis,boolean low) {
        double front=travel((ms-26)/(277+152*drive));
        double light=ramp(ms,28,75)*(1-ramp(t,.22,.54));
        double room=ramp(p.length(),.24*radius,.87*radius);
        double cast=light*room;
        double dust=ramp(ms,35,148)*(1-ramp(t,.42,1))*(.52+.48*room);
        double roll=ramp(t,.024,.52);
        double impulse=1-ramp(t,.30,.76);
        if(front<=0)return;
        double depth=radius*(.046+.106*roll)*front;
        for(int i=0;i<n;i++) {
            if(bed[i]<.1)continue;
            Vec3 dir=radial[i],tangent=dir.cross(UP);
            int j=(i+1)%n;
            double f=noise(23+i),g=noise(313+i),k=noise(514+i);
            double s=front*(.94+.05*g);
            Vec3 at=p.add(dir.scale(bed[i]*s));
            double safe=ramp(at.length(),.93,2.48);
            if(light>.008 && bed[j]>.1 && Math.abs(bed[i]-bed[j])<radius*.21) {
                var next=p.add(radial[j].scale(bed[j]*front*(.94+.05*noise(313+j))));
                double strength=light*Math.min(safe,ramp(next.length(),.96,2.34));
                // Light creeps over the ground, fading to zero before the dust front.
                // Never draw a closed, bright line around the radius.
                var a=p.lerp(at,.61);
                var b=p.lerp(next,.61);
                m.haze(p,p,next,at,0xf05318,alpha(168*cast),0);
                m.haze(p,p,b,a,0xffce64,alpha(200*cast),0);
                if(k>.31 && !low) {
                    double size=radius*(.11+.12*g)*impulse;
                    var hot=p.lerp(at,.17+.33*k).add(0,.27*size,0);
                    GaeBolgVapor.roll(m,hot,tangent.scale(size*1.67),dir.scale(.45*size).add(0,size,0),
                            true,0xfffff5,0xffd16a,229*strength*(.22+.78*room)*transmission(hot,depthAxis,outside));
                }
            }
            if(dust>.003) {
                double gust=Math.sin(9.8*t+3.4*i);
                double h=depth*(.38+1.67*g)*(.93+.11*gust-.29*ramp(t,.42,.79));
                var bank=p.lerp(at,.65+.20*f+.035*Math.sin(5.0*t+4.8*i));
                var across=tangent.scale(radius*(.17+.19*k)*front);
                double shade=ramp(bank.length(),1.35,3.18)*dust*transmission(bank,depthAxis,outside);
                GaeBolgVapor.bank(m,bank,dir,across,h,.08+.41*k+.13*gust,shade*(201+48*f));
                if(!low || i%2==0) {
                    var tongue=bank.subtract(dir.scale(h*.87)).add(0,h*(.78+.49*g+.16*k),0);
                    var rollOut=dir.scale(h*(.21+.64*f)).add(0,h*(.73+.53*g),0);
                    GaeBolgVapor.roll(m,tongue,across.scale(1.14),rollOut,false,0x702029,0xe59a7e,shade*173);
                }
            }
            eject(m,p,dir,tangent,i,t,front,low);
        }
    }

    private void eject(RitualMesh m,Vec3 p,Vec3 dir,Vec3 tangent,int i,double t,double front,boolean low) {
        int count=low?2:drive>.4?5:3;
        for(int j=0;j<count;j++) {
            int key=619+i*7+j;
            double f=noise(key),g=noise(1111+key),h=noise(271+key);
            double u=(t-.016-(j==0?0:j==1?.009*h:.15*h))/(.37+.46*g);
            if(u<=0 || u>=1)continue;
            double out=j==0?front*(.95+.042*h):(.07+.31*f)*front+(.17+.34*h)*travel(u);
            double flight=4*u*(1-u);
            double rise=radius*(j==0?.029+.023*g:.039+.41*g*g);
            double height=rise*flight;
            var foot=p.add(dir.scale(out*bed[i])).add(tangent.scale((f-.5)*u*1.56));
            var at=foot.add(0,Math.min(headroom+origin.y-floor.y,height),0);
            double life=ramp(u,0,.07)*(1-ramp(u,.85,.999))*ramp(at.length(),.79,1.61);
            if(life<.01)continue;
            double size=radius*(.004+.019*f*f)*life*(j==0?.41:j==1?1.24:1);
            size=Math.min(size,.069*at.length());
            var kick=dir.add(0,.32+.58*g,0).normalize();
            clinker(m,at,kick,size,5.78*h+u*(5+7*f),life,u<.29);
            if(!low && j>0 && g>.32) {
                var trail=dir.scale(-.91*(1-u)).add(0,-.58*(1-2*u),0).scale(.56+2.17*f);
                if(u<.43 && f>.32) {
                    var behind=at.add(trail);
                    m.shaft(behind,at,.001,.09,0xff7426,0,alpha(152*life));
                    m.shaft(at,at.add(trail.scale(.42)),.029,.001,0xffe695,alpha(188*life),0);
                }
                if(g>.62 && u<.75) {
                    GaeBolgVapor.roll(m,at.add(trail.scale(.53)),tangent.scale(size*1.8),
                            trail.scale(.91),false,0xd2652f,0x453539,alpha(130*life));
                }
            }
        }
    }

    private void embers(RitualMesh m,Vec3 c,double ms,double t,boolean low) {
        int count=low?15:38+(int)(29*drive);
        for(int i=0;i<count;i++) {
            double g=noise(344+i),f=noise(657+i),h=noise(i+913);
            double u=(t-.072*f)/(.24+.55*g);
            if(u<0 || u>1)continue;
            int lane=i%n;
            double reach=air[lane]*(.18+.74*f);
            double advance=travel(u);
            var dir=radial[lane];
            double high=(floor==null?.68*(h-.38):.03+.54*h)*radius;
            double altitude=Math.min(headroom,high*4*u*(1-u)-1.07*u*u);
            Vec3 at=c.add(dir.scale(reach*advance)).add(0,altitude,0);
            double value=(1-ramp(u,.37,1))*ramp(at.length(),.48,1.61);
            if(value<.02)continue;
            var from=at.subtract(dir.scale((1-u)*(.34+2.15*g))).add(0,(u-.53)*1.21,0);
            m.shaft(from,at,.002,.071,0xff671e,0,alpha(212*value));
            if(!low && i%2==0)m.shaft(at,at.lerp(from,.51),.029,.001,0xffe9a4,alpha(199*value),0);
        }
    }
}
