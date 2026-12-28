package dev.cleavetime.client;

import dev.cleavetime.moon.MoonPath;
import net.minecraft.world.phys.Vec3;

import static dev.cleavetime.client.MoonPose.ramp;
import static dev.cleavetime.client.MoonPose.sat;
import static dev.cleavetime.client.MoonWater.*;
import static java.lang.Math.*;

/** Water torn from one real pool. The hand, the lip of the arch and all curtains share world anchors. */
final class MoonTide {
    private MoonTide() {}

    // Lifting the gaze changes the pull without changing which bank the server accepts.
    static double tension(double y) { return ramp(-.60,.14,y); }

    static void gather(MoonWater w,Vec3 source,Vec3 feet,Vec3 cup,int phase,double age,double lift,double scale) {
        double part=ramp(2.1,6.74,age);
        double cut=ramp(1.25,4.72,age)*(1-ramp(5,8,age));
        MoonMirror.pool(w,source,phase,1-part,cut,1);
        Vec3 back=source.subtract(feet).multiply(1,0,1);
        back=back.lengthSqr()<.014?Z:back.normalize();
        Vec3 across=Y.cross(back);
        double size=w.self?w.handRadius():MoonPose.MOON_RADIUS*scale;
        Vec3 wrist=cup.add(back.scale(-.09*scale)).add(0,-.954*size,0);
        double pull=ramp(2.68,10,age);
        curl(w,source,back,pull,lift,0,cup);
        if (age<13) {
            for (int i=0;i<2;i++) {
                double k=sat((age-1.7-i*1.9)/7.3);
                if(k>0 && k<1) w.ripple(source,.23+sqrt(k)*(.81+i*.22),sin(PI*k)*.81,2.21*i,6);
            }
        }
        if (age<1.55) return;
        double t=ramp(2.45,8.5,age);
        Vec3 at=source.lerp(cup,ramp(3.55,8.5,age)).add(0,.124*sin(t*PI),0);
        // Peel the same phase off the lake. First the far edge rises, then the bottom
        // clears the water. End on the model's palm pivot, at its actual scale.
        if (t>0 && t<1) {
            Vec3 eye=w.eye.subtract(at).normalize();
            Vec3 side=Y.cross(eye);
            side=side.lengthSqr()<.003?X:side.normalize();
            Vec3 up=Y.cross(side).lerp(eye.cross(side),ramp(.04,.89,t)).normalize();
            double r=.497+(size-.497)*ramp(.13,.91,t);
            double opacity=ramp(.02,.29,t)*ramp(.26,.84,at.distanceTo(w.eye));
            double dy=max(0,source.y+r*abs(up.y)-at.y)*(1-ramp(.37,.82,t));
            at=at.add(0,dy,0);
            w.moon(at,side,up,r,phase,opacity,1-ramp(.19,.94,t),1);
            w.halo(at,r,opacity*t);
        }
        // One thin falling veil survives as long as the player holds the moon.
        drawWater(w,source,at.add(0,-.89*t*size,0),across,back,pull,lift,1);
        if(age>20) return;
        // Keep a foot on the original patch of water while the tip is drawn into
        // the moving wrist. Even at arm's length only a narrow glint crosses the hand.
        for (int i=0;i<(w.low?4:11);i++) {
            double a=seed(i+31), b=seed(i+67), sign=i%2==0?1:-1;
            double progress=sat((age-1.62-2.32*b)/4.96);
            if(progress<=0 || progress>=1) continue;
            Vec3 start=source.add(across.scale(sign*(.34+.19*a))).add(back.scale((b-.5)*.73));
            Vec3 end=wrist.lerp(cup,.27+.22*a).add(across.scale(sign*size*.91));
            Vec3 l=null,r=null;
            int glint=0,base=0;
            int steps=w.low?4:8;
            for(int j=0;j<=steps;j++) {
                double u=(double)j/steps,k=progress*(.48+.52*progress+.52*(1-progress)*u);
                double arc=sin(k*PI);
                Vec3 p=start.lerp(end,k).add(across.scale(sign*arc*(.086+.21*a)))
                        .add(back.scale(-.054*arc)).add(0,arc*(.055+.19*b),0);
                double h=sin(u*PI),d=w.eye.distanceTo(p);
                double shine=sin(progress*PI)*(.24+.76*h)*ramp(.37,.97,d);
                Vec3 width=across.add(back.scale(.57*sin(4*a+u))).add(0,.24,0)
                        .scale(sign*min(.016+.015*b,d*.008)*h);
                Vec3 edge=p.add(width);
                int c=translucent(i%3==1?IVORY:SILVER,shine*.91);
                int tinge=translucent(0x68bfe6,shine*.14);
                if(l!=null) w.film(l,p,edge,r,base,tinge,c,glint);
                l=p;r=edge;glint=c;base=tinge;
                if (!w.low && j==steps-1) w.bead(p,.014+.012*b,1.26,SILVER,shine);
            }
        }
        // Thin sheets break into drops below the wrists, never above them.
        for(int i=0;i<(w.low?5:19);i++) {
            double k=(age-5.56-8.4*seed(i+81))/5.6;
            if(k<0 || k>=1) continue;
            Vec3 start=wrist.add(across.scale((i%2==0?-1:1)*(.09+.118*seed(i+2))));
            if(start.y<source.y) continue;
            var p=start.add(0,(source.y-start.y)*k*k,0).add(back.scale(.058*sin(i*3.1)));
            w.bead(p,.012+.02*seed(43+i),1.48+1.2*k,i%3==0?IVORY:SILVER,.94*(1-k*k));
            if (k<.6) w.ribbon(start,p,across,.015,.006,SILVER,AQUA,.48*(1-k/.6));
        }
    }

    // Water still runs off the lower rim as a surface. Parts of the veil stretch and
    // detach at different heights. The gap in the middle leaves the hands legible.
    static void drawWater(MoonWater w,Vec3 source,Vec3 to,Vec3 side,Vec3 back,double pull,double lift,double opacity) {
        double weight=opacity*pull*ramp(.035,.42,to.y-source.y)*ramp(.41,1.35,to.distanceTo(w.eye));
        if (weight<.01) return;
        int count=w.low?3:7, steps=w.low?6:13;
        for (int i=0;i<count;i++) {
            double lane=(i%2==0?1:-1)*(.19+.78*seed(i+11));
            double wave=w.time*(.28+seed(i)*.05)+6*i;
            double reach=.46+.11*sin(wave)+.18*lift;
            Vec3 root=source.add(side.scale(lane*reach)).add(back.scale(.24*sin(wave*.61)));
            Vec3 end=to.add(side.scale(lane*.164));
            Vec3 inner=null,outer=null,lip=null;
            int lit=0,shade=0,edge=0;
            for(int j=0;j<=steps;j++) {
                double k=(double)j/steps;
                double q=sin(k*PI);
                double spark=.5+.5*sin(wave+11.1*k);
                Vec3 p=root.lerp(end,k).add(side.scale(lane*q*(.084+.065*sin(k*6.3+wave))))
                        .add(back.scale(-q*.18)).add(0,-q*(.074+.055*cos(wave*.42)),0);
                double width=(.016+.13*sq(1-k))*(.51+.49*spark);
                Vec3 across=side.add(back.scale(.45*sin(i*11.1)+.21*q)).scale(width);
                Vec3 a=p.subtract(across),b=p.add(across),c=b.lerp(a,.074+.125*spark);
                double air=weight*(.38+.62*ramp(0,.29,k))*(1-.46*k);
                int dark=translucent(0x1969a2,air*(.098+.15*spark));
                int light=translucent(blend(0x40a6ca,0xb3fbf4,spark),air*(.211+.41*spark));
                int silver=translucent(k>.73?IVORY:SILVER,air*(.11+.81*spark*spark));
                if (inner!=null) {
                    w.film(inner,a,b,outer,shade,dark,light,lit);
                    if (!w.low || i==0) w.film(lip,c,b,outer,0,0,silver,edge);
                }
                if (spark>.91 && j%3==1) w.bead(b,.017,1.86,SILVER,weight*.85);
                inner=a;outer=b;lip=c;shade=dark;lit=light;edge=silver;
            }
        }
    }

    // The nearer lip can cross the palm from either bank. Soften only the part
    // of the sheet in front of that hand, not the wave seen behind it.
    static double palmGap(Vec3 eye,Vec3 ray,double inv,Vec3 point) {
        Vec3 offset=point.subtract(eye);
        double k=offset.dot(ray)*inv;
        if(k<=0 || k>=1.15) return 1;
        double miss=offset.subtract(ray.scale(k)).length();
        return max(ramp(.97,1.15,k),ramp(.32*k+.105,.52*k+.23,miss));
    }

    // A horseshoe of real shallows climbing towards the hand. The open end faces
    // the caster. At release the lip rolls over and collapses into the outgoing flood.
    static void curl(MoonWater w,Vec3 source,Vec3 forward,double pull,double lift,double release,Vec3 cup) {
        if (pull<.01 || release>=1 || w.light==null) return;
        Vec3 ray=cup.subtract(w.eye);
        double inv=1/max(.01,ray.lengthSqr());
        Vec3 side=Y.cross(forward);
        int arcs=w.low?19:54, rows=w.low?5:10;
        Sheet basin=new Sheet(arcs,rows);
        for (int i=0;i<=arcs;i++) {
            double u=2.*i/arcs-1;
            double a=u*(1.76+.26*pull);
            Vec3 dir=axis(forward,side,a);
            double eddy=.5+.5*sin(5*a+w.time*.22+sin(7*a-w.time*.12));
            double h=.32+.68*sq(sin(a*1.32+.13+.15*sin(a*3.1+w.time*.21)));
            double shoulder=1-ramp(.69,1,abs(u));
            double foot=(w.low?1.54:2.39)+.14*sin(4*a+w.time*.18);
            double x=foot*(.48+.52*pull)*(1-.5*release);
            Vec3 root=source.add(dir.scale(x));
            if(!MoonMirror.wet(w,source,root)) continue;
            double height=pull*shoulder*h*(.52+1.18*lift)*(.79+.31*eddy)*(1-release);
            double spec=.51+.41*sin(14*a-w.time*.28+2.1*eddy);
            double foam=shoulder*pull*(1-release)*(.48+.52*eddy)*ramp(.78,2.35,root.distanceTo(w.eye));
            Vec3[] column=basin.p[i];
            for(int j=0;j<=rows;j++) {
                double v=(double)j/rows;
                double travel=v*v;
                double reach=x*(1-.66*v+.21*pow(v,6));
                Vec3 p=source.add(dir.scale(reach)).add(side.scale(.11*travel*sin(7*a+w.time*.31)))
                        .add(forward.scale(-(.19+.088*eddy)*travel*height))
                        .add(0,.008+height*(1.41*travel-.49*pow(v,9)),0);
                column[j]=p;
                double opening=palmGap(w.eye,ray,inv,p);
                basin.density[i][j]=foam*opening*ramp(0,.31,v)*1.24;
            }
            if(foam>.13 && !w.low && spec>.4) {
                double k=fract(w.time*.079+seed(i));
                Vec3 spray=column[rows-1].add(dir.scale(-.41*k)).add(0,height*(.94*k-1.47*k*k),0);
                w.bead(spray,.013+.032*spec,1.51,SILVER,foam*sin(PI*k)*palmGap(w.eye,ray,inv,spray));
            }
        }
        basin.draw(w,cup,w.time);
        basin.shimmer(w,w.time,w.low?1:3);
        // A continuous crest rides the fold, thinning where it turns away.
        Vec3 last=null,under=null;
        int edge=0;
        for(int i=0;i<=arcs;i++) {
            if (basin.p[i][0]==null) {last=null;continue;}
            double phase=16.5*i/arcs-w.time*.22;
            double spark=sq(.5+.5*sin(phase+.81*cos(phase*2.31+w.time*.17)));
            double v=.887+.018*sin(4.3*phase);
            Vec3 p=basin.sample(i,v),q=basin.sample(i,v-.026-.043*spark);
            int tint=translucent(blend(SILVER,IVORY,spark),
                    basin.density[i][rows-1]*(.36+.55*spark)*palmGap(w.eye,ray,inv,p)*w.through(p));
            if(last!=null) w.film(last,p,q,under,edge,tint,0,0);
            last=p;under=q;edge=tint;
        }
    }

    // A single sheet of water with shared positions AND shared optical normals.
    // Each face meets the next at exactly the same colour and opacity. A horizontal
    // cut through the rising tide should never read as lit and unlit vertical boards.
    private static final class Sheet {
        final int steps,rows;
        final Vec3[][] p;
        final double[][] density;
        final int[][] colors;
        Sheet(int steps,int rows) {
            this.steps=steps;this.rows=rows;
            p=new Vec3[steps+1][rows+1];
            colors=new int[steps+1][rows+1];
            density=new double[steps+1][rows+1];
        }
        Vec3 sample(int i,double k) {
            double v=sat(k)*rows;
            int j=min((int)v,rows-1);
            return p[i][j].lerp(p[i][j+1],v-j);
        }
        void draw(MoonWater w,Vec3 light,double clock) {
            for (int i=0;i<=steps;i++) {
                if (p[i][0]==null) continue;
                int before=i>0 && p[i-1][0]!=null?i-1:i;
                int after=i<steps && p[i+1][0]!=null?i+1:i;
                if(before==after) continue;
                for(int j=0;j<=rows;j++) {
                    var a=p[i][j];
                    Vec3 u=p[after][j].subtract(p[before][j]);
                    Vec3 v=p[i][min(rows,j+1)].subtract(p[i][max(j-1,0)]);
                    Vec3 normal=u.cross(v).normalize();
                    Vec3 view=w.eye.subtract(a).normalize();
                    Vec3 incoming=light.subtract(a).normalize();
                    double edge=sq(1-abs(view.dot(normal)));
                    double spec=sq(sq(sq(normal.dot(incoming.add(view).normalize()))));
                    double k=(double)j/rows, s=(double)i/steps;
                    // Caustics are carried up and along the curved skin. Their phase
                    // moves independently of the mesh and of the swell itself.
                    double current=6.6*k-4.1*s-.275*clock;
                    double gleam=.5+.5*sin(current+1.29*sin(10*s+1.3*k-.17*clock)+.7*cos(8*k+6*s));
                    double lens=sq(sq(gleam));
                    double top=ramp(.64,.996,k);
                    int depth=blend(0x082951,0x166695,.28+.45*gleam+.16*k);
                    int hue=blend(depth,0x41c4ca,.15+top*.54+.24*edge+.31*lens);
                    int tint=blend(hue,SILVER,sat(.67*spec+.25*edge+.17*lens+.19*top));
                    double opacity=(.16+.12*gleam+.17*spec+.23*edge+.16*top)*density[i][j];
                    colors[i][j]=translucent(tint,opacity*w.through(a));
                }
                if(before==i) continue;
                for (int j=1;j<=rows;j++)
                    w.film(p[before][j-1],p[i][j-1],p[i][j],p[before][j],
                            colors[before][j-1],colors[i][j-1],colors[i][j],colors[before][j]);
            }
        }
        // Long, irregular moving reflections cross the seams of the grid. They
        // thicken near the crest and run down with the wave as it loses support.
        void shimmer(MoonWater w,double clock,int count) {
            for(int lane=0;lane<count;lane++) {
                Vec3 left=null,right=null;
                int bright=0,dim=0;
                for(int i=0;i<=steps;i++) {
                    if(p[i][0]==null) {left=null;continue;}
                    double u=(double)i/steps;
                    double q=clock*.044-.36*u+seed(lane+19)*.48+lane*.317;
                    double k=fract(q+.093*sin(6.41*u-1.7*q+2.3*lane)+.038*sin(14.7*u-clock*.13));
                    if (k<.035 || k>.978) {left=null;continue;}
                    double lustre=sq(.5+.5*cos(u*17.3-clock*.27+lane+sin(u*11+clock*.29)));
                    double a=density[i][(int)(k*rows)]*sin(k*PI)*(.08+.56*lustre);
                    Vec3 base=sample(i,k);
                    Vec3 line=sample(i,k+(.006+.023*lustre)*(1-.4*k));
                    a*=w.through(line);
                    int b=translucent(lane==1?0xddfff6:0x87dbf9,a);
                    int d=translucent(0x429dcc,a*.09);
                    if (left!=null && left.distanceToSqr(base)<3.24)
                        w.film(left,base,line,right,dim,d,b,bright);
                    left=base; right=line; bright=b; dim=d;
                }
            }
        }
    }

    // A swell runs through the shallows. Its top is drawn toward the arch,
    // its belly lags and rolls over, then the root tears away and falls in scallops.
    static void flood(MoonWater w,MoonPath path,Vec3 source,double age,Vec3 moon,double radius) {
        if(age<2 || age>=40 || w.light==null || w.eye.distanceToSqr(source)>32*32) return;
        double length=path.length(), limit=length*spread(age);
        Vec3 side=path.side(), forward=new Vec3(side.z,0,-side.x);
        int sections=w.low?16:46,rows=w.low?5:9;
        for (int bank=-1;bank<=1;bank+=2) {
            Sheet wave=new Sheet(sections,rows);
            double clock=age+1.17*bank;
            int priorFoam=0;
            Vec3 lastWash=null;
            for (int i=0;i<=sections;i++) {
                double s=(double)i/sections, d=1.06+s*(length-1.37);
                if(d>limit+.48) break;
                double eddy=sin(7*s-.157*clock+.37*sin(10.9*s+.12*clock));
                double breaking=.5+.5*cos(13.81*s-.22*clock+1.13*eddy);
                double pull=ramp(3.91+8.72*s,9.93+9.28*s,clock);
                double drop=ramp(13.1+11.5*s+1.56*eddy,24+11.84*s+1.48*breaking,clock);
                if(pull<=0 || drop>=1) continue;
                Vec3 spine=path.point(d,0);
                Vec3 rim=spine.add(side.scale(bank*(.99+.21*eddy))).add(0,-.11+.12*eddy,0);
                Vec3 foot=source.lerp(new Vec3(spine.x,source.y,spine.z),.735)
                        .add(side.scale(bank*(1.85+.47*eddy+.28*breaking))).add(forward.scale(.52*eddy));
                int x=(int)floor(foot.x),y=(int)floor(source.y),z=(int)floor(foot.z);
                var field=w.light.field();
                double height=rim.y-source.y;
                if (field.read(x,y,z)!=MoonMirror.POOL || field.read(x,y+1,z)!=MoonMirror.SKY || height<.32) continue;
                double opacity=ramp(0,.16,s)*(1-ramp(.75,.98,s))*ramp(.65,2.6,w.eye.distanceTo(rim))
                        *ramp(.015,.39,pull)*(1-ramp(.48,1,drop))*ramp(d-.48,d+.33,limit);
                double lift=pull*(1-drop*drop*(.95-.13*eddy));
                double notch=ramp(.025,.86,drop)*(.27+.55*breaking);
                double crest=sin(PI*pull)*(.42+.58*breaking);
                for(int j=0;j<=rows;j++) {
                    double v=(double)j/rows;
                    double k=notch+(1-notch)*sin(v*PI*.5);
                    double h=k*lift;
                    double curl=sin(PI*h);
                    double bow=min(1.47,.39*height)*curl;
                    double twist=.34*sin(7.39*s-2.21*k+.23*clock)+.16*cos(10.7*s+5.41*k-.32*clock);
                    Vec3 b=foot.lerp(rim,h)
                            .add(forward.scale(bow*(.64+.84*eddy+.44*k)-crest*pow(v,5)*.65))
                            .add(side.scale(bank*(bow*(twist-.43)-crest*sq(v)*.41)))
                            .add(0,.055*twist*curl-.24*crest*pow(v,9),0);
                    wave.p[i][j]=b;
                    wave.density[i][j]=opacity*(.62+.38*ramp(0,.5,v))*(1-sq(1-v)*notch);
                }
                Vec3 lip=wave.p[i][rows];
                Vec3 wash=foot.add(side.scale(bank*(.19+.47*breaking))).add(forward.scale(.46*eddy));
                int foam=translucent(SILVER,opacity*(.07+.58*breaking)*w.through(foot)*(1-ramp(0,.31,drop)));
                if (i>0 && wave.p[i-1][0]!=null) {
                    Vec3 prev=wave.p[i-1][rows];
                    double white=opacity*(.14+.53*crest+.23*breaking)*w.through(lip);
                    w.quad(prev,lip,wave.sample(i,.91),wave.sample(i-1,.91),SILVER,AQUA,white,.025*white);
                    var a=wave.p[i-1][0];
                    if(lastWash!=null) w.film(a,wave.p[i][0],wash,lastWash,priorFoam,foam,0x0071c1fa,0x0071c1fa);
                }
                priorFoam=foam; lastWash=wash;
                if(!w.low && opacity>.08 && i%2==0) {
                    double t=fract(clock*.119+seed(i+bank+44));
                    double r=.032+.023*breaking;
                    Vec3 a=drop>.11?wave.p[i][0]:lip;
                    double dy=drop>.11?-1.91*t*t:crest*(1.31*t-1.85*t*t);
                    Vec3 bead=a.add(forward.scale(.56*t)).add(side.scale(bank*.18*t)).add(0,dy,0);
                    if(bead.y>source.y+.035) w.bead(bead,r,1+2.2*t,SILVER,opacity*sin(PI*t));
                }
            }
            wave.draw(w,moon,clock);
            wave.shimmer(w,clock,w.low?1:3);
        }
        if (age>=MoonPose.DETACH && age<24) {
            // A pair of torn, broad breakers follow the moving lower rim of the moon.
            // The receding lip hands their weight to the actual navigable river.
            double power=ramp(MoonPose.DETACH,7,age)*(1-ramp(13.5,24,age));
            for(int j=0;j<(w.low?2:5);j++) {
                double lane=2.*j/(w.low?1:4)-1;
                Vec3 head=moon.add(0,-radius*(.87-.28*abs(lane)),0).add(side.scale(lane*radius*.76));
                double distance=max(0,limit-min(length*.47,4.4)-.83*lane);
                Vec3 tail=path.point(distance,.78*lane).add(0,.27,0);
                if(limit<4.2) tail=source.lerp(tail,ramp(1.7,4.2,limit));
                Vec3 axis=side.add(0,.5*lane+.29,0).add(forward.scale(.48));
                Vec3 last=tail;
                double width=.53;
                int steps=w.low?7:15;
                for(int i=1;i<=steps;i++) {
                    double k=(double)i/steps, arc=sin(k*PI);
                    double foam=.5+.5*sin(w.time*.42-k*7+lane*6);
                    Vec3 at=tail.lerp(head,k).add(0,arc*(-1.06+.62*lane+.19*foam),0)
                            .add(side.scale(arc*(lane*.64+.33*sin(5*k+w.time*.32))));
                    double r=(.24+.26*foam)*(1-.66*k);
                    double vis=power*w.through(at);
                    w.ribbon(last,at,axis,width,r,blend(0x2783ac,SILVER,k),k>.78?IVORY:AQUA,vis*(.42+.31*foam));
                    w.ribbon(last,at,Y,width*.21,r*.11,0x96d9fc,SILVER,vis*.79);
                    last=at; width=r;
                }
            }
        }
    }

    static void spring(MoonWater w,MoonPath path,Vec3 source,double push,double age,double alpha) {
        double width=1.11+.46*sin(PI*push);
        if(alpha<.02 || push<.01) return;
        int steps=w.low?5:13, n=w.low?4:9;
        double to=min(2.33,path.length()*.29);
        var top=frame(path,to,w.time,w.eye);
        Vec3 fwd=new Vec3(path.side().z,0,-path.side().x);
        Vec3[] previous=null;
        for(int j=0;j<=steps;j++) {
            double t=push*j/steps;
            Vec3[] row=new Vec3[n+1];
            for(int i=0;i<=n;i++) {
                double a=2.*i/n-1;
                double wave=sin(a*9.2+5*t-w.time*.38);
                Vec3 root=source.add(path.side().scale(width*a+.084*sin(6*a-w.time*.17)))
                        .add(fwd.scale(.41+.18*wave+.19*a*a));
                var destination=top.surface(a*.91);
                Vec3 p=root.lerp(destination,t).add(fwd.scale(.28*sin(t*PI)))
                        .add(0,(wave*.068-.16+.3*a*a)*sin(t*PI),0);
                row[i]=p;
                if(previous==null || i==0) continue;
                double opacity=alpha*(.21+.1*wave+.06*abs(a));
                w.quad(previous[i-1],previous[i],p,row[i-1],blend(0x227190,0x5ecfc8,t),blend(0x227190,0x5ecfc8,t),opacity,opacity);
                if (wave>.36) w.ribbon(previous[i],p,path.side(),.01+.015*abs(a),.011,
                        SILVER,0x4bd6dc,alpha*(.08+.42*wave));
            }
            previous=row;
        }
        if(age<16) w.ripple(source,.61+.91*push,sin(PI*age/16),.4,7);
        if (!w.low) {
            double loop=fract(w.time*.079);
            w.ripple(source,.33+.65*loop,alpha*.45*sin(PI*loop),.37,4);
        }
    }

    // Broken highlights are stretched along the current on the upper skin. The inner dark
    // caustics shear underneath them, so the river has parallax even viewed from near level.
    static void silver(MoonWater w,Frame a,Frame b,double prior,double d,double fade) {
        // Adjacent segments take exactly the same edge at their common arc length.
        for(int lane=0;lane<(w.low?1:3);lane++) {
            double x=prior-.223*w.time+lane*.64, y=d-.223*w.time+lane*.64;
            double u=.23*sin(x*.84)+.093*cos(.53*prior+lane)+.116*(lane-1);
            double v=.23*sin(y*.84)+.093*cos(.53*d+lane)+.116*(lane-1);
            double s=sq(.5+.5*sin(x*1.67+.62*sin(x*.89+lane)));
            double t=sq(.5+.5*sin(y*1.67+.62*sin(y*.89+lane)));
            double r=(lane==0?.085:.011)+.056*s;
            double q=(lane==0?.085:.011)+.056*t;
            int tint=lane==1?IVORY:SILVER;
            w.quad(a.surface(u-r),a.surface(u+r),b.surface(v+q),b.surface(v-q),
                    blend(0x5ec8ef,tint,s),blend(0x5ec8ef,tint,t),fade*(.12+.71*s),fade*(.12+.71*t));
            if(lane==0 && !w.low) {
                w.quad(a.surface(u+r),a.surface(u+.316),b.surface(v+.316),b.surface(v+q),
                        0xbaf7ff,0xbaf7ff,fade*(.065+.16*s),fade*(.065+.16*t));
            }
        }
    }

    // The original pool accepts the moon back. Only the wet parts of the
    // shallows take a crest. Leave a still patch where its reflection reforms.
    static void land(MoonWater w,Vec3 source,double age) {
        if (age<=25 || age>=38 || !MoonMirror.wet(w,source,source)) return;
        int parts=w.low?23:64;
        for (int layer=0;layer<(w.low?1:2);layer++) {
            double t=(age-25-2.32*layer)/(13-2.32*layer);
            if (t<=0 || t>=1) continue;
            double fade=ramp(0,.17,t)*(1-ramp(.31,1,t))*(layer==0?1:.62);
            double radius=.39+sqrt(t)*(w.low?1.74:3.77-layer*1.44);
            Vec3 prev=null,lip=null,back=null;
            int dim=0,edge=0;
            for(int i=0;i<=parts;i++) {
                double phi=MoonWater.TAU*i/parts;
                double wave=.5+.5*sin(7*phi-.27*age+.94*sin(4*phi+age*.19));
                double crest=sin(PI*sqrt(t))*(.036+.16*wave)*(1-.37*layer);
                Vec3 axis=axis(X,Z,phi);
                Vec3 p=source.add(axis.scale(radius*(1+.059*sin(3*phi+.45*layer)+.032*wave)));
                Vec3 under=p.subtract(axis.scale(.073+.25*wave));
                Vec3 wash=p.add(axis.scale(.079+.109*wave));
                if (!MoonMirror.wet(w,source,p) || !MoonMirror.wet(w,source,under) ||
                        !MoonMirror.wet(w,source,wash)) {prev=null;continue;}
                Vec3 q=p.add(0,crest,0);
                int glint=translucent(blend(SILVER,IVORY,wave),fade*(.29+.68*wave));
                int beach=translucent(0x1774ab,fade*.084);
                if (prev!=null) {
                    w.film(prev,under,q,lip,dim,beach,glint,edge);
                    if(!w.low) w.film(lip,q,wash,back,edge,glint,0,0);
                }
                if (!w.low && layer==0 && i%5==0 && wave>.42) {
                    double k=sat(t*2.51);
                    w.bead(q.add(0,1.46*k*(1-k)*wave,0),.023,1.44,SILVER,fade*(1-k));
                }
                prev=under;lip=q;back=wash;dim=beach;edge=glint;
            }
        }
    }

    static void spill(MoonWater w,MoonPath path,double length,double alpha) {
        int n=w.low?5:min(35,(int)(path.length()*1.75));
        for(int i=0;i<n;i++) {
            int sign=i%2==0?-1:1;
            double k=fract(w.time*(.051+.021*seed(i+139))+seed(7*i));
            double d=(.06+.84*seed(3*i+39))*path.length()+k*.49;
            if (d>length) continue;
            var a=frame(path,d,w.time,w.eye);
            var b=frame(path,d-.14,w.time,w.eye);
            Vec3 rim=a.surface(sign*.99);
            double height=(.36+2.29*seed(23+i))*(.063+.937*k*k);
            var end=rim.add(0,-height,0).add(a.side().scale(sign*(.115+.178*k)));
            var tail=rim.lerp(end,.79-.55*k).add(a.tangent().scale(-.043));
            double fade=alpha*a.visibility()*sqrt(sin(PI*k));
            if (!w.low) {
                Vec3 root=b.surface(sign*.96);
                var middle=rim.lerp(root,.58).lerp(tail,.58);
                w.quad(rim,root,middle,tail,0x299abe,0x73edef,.38*fade,.084*fade);
                w.ribbon(root,tail,a.tangent(),.015,.003,SILVER,AQUA,.52*fade*(1-k));
            }
            w.bead(end,.018+.017*seed(9+i),1.11+k*1.88,SILVER,fade);
            if(!w.low && k>.55) w.bead(end.lerp(tail,.4),.013,1.52,IVORY,.53*fade);
        }
    }
}
