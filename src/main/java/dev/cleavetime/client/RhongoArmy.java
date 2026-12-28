package dev.cleavetime.client;

import dev.cleavetime.rhongo.RhongoSignal;
import dev.cleavetime.rhongo.RhongoSignal.Phase;
import dev.cleavetime.rhongo.Rhongomyniad;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import static dev.cleavetime.client.RhongoStance.ease;

/** A single, world-space army release. The view model only draws the wrists and the carried steel. */
final class RhongoArmy {
    private static final Vec3 UP=new Vec3(0,1,0);
    private static final double TAU=2*Math.PI;
    private static final int GOLD=0xffb310, IVORY=0xfff7b9, FIRE=0xff6809;
    private RhongoArmy() {}

    private static double noise(int n) {
        double x=Math.sin(n*51.718+6.923)*4732.21;
        return x-Math.floor(x);
    }
    private static Vec3 polar(Vec3 p,Vec3 x,Vec3 y,double theta,double radius) {
        return p.add(x.scale(Math.cos(theta)*radius)).add(y.scale(Math.sin(theta)*radius));
    }
    private static Vec3 at(Vec3 p,double a,double rad,double y) {
        return p.add(rad*Math.cos(a),y,rad*Math.sin(a));
    }

    static void windup(RitualMesh m,LivingEntity caster,RhongoSignal s,Vec3 camera,double now,float partial) {
        Vec3 hand=caster.getEyePosition(partial).add(0,caster.getVehicle()==null?-.18:-.85,0).subtract(camera);
        double t=s.phase()==Phase.LOCK?Rhongomyniad.AIM:s.effectAge(now-s.started());
        if(hand.lengthSqr()<176*176) braid(m,hand,t,0,now,s.rings(),null);
    }

    /** Keep flowing through LOCK. Release freezes the origin, not the movement of the light. */
    private static void braid(RitualMesh m,Vec3 hand,double age,double pivot,double tick,int seals,Vec3 target) {
        if(age<6) return;
        double feed=ease((age-6)/15),rise=ease((age-14)/22);
        double uncoil=feed*(1-ease((pivot-.65)/6.4));
        double load=.78+.22*seals/12.;
        double radius=load*(3.7+5.9*rise);
        double height=load*(3.1+37.7*rise);
        boolean near=hand.lengthSqr()<87*87;
        Vec3 root=hand.add(0,-1.36,0);
        if(uncoil>.001) {
            double whirl=(tick%720)*TAU/30;
            // Low spokes fold into the same two rising banks. No view-dependent radius.
            double cross=feed*(1-ease((age-20)/10));
            if(cross>.001) for(int i=0;i<5;i++) {
                double a=whirl+i*TAU/5;
                Vec3 x=at(root,a,radius,1.43+2.59*Math.sin(whirl*2+i));
                Vec3 y=at(root,a+3.39,radius*.87,1.12+1.62*Math.cos(i-whirl));
                m.shaft(x,y,.48*cross,.035,GOLD,(int)(225*cross),0);
                m.shaft(x,y,.21*cross,.018,IVORY,(int)(220*cross),0);
            }
            // A pair of bright, slightly uneven double-cone spirals. Each has a hot edge,
            // a broad, transparent trailing sheet and a long run of wind-torn parallel hair.
            int steps=near?94:52;
            for(int k=0;k<(near?8:5);k++) {
                double primary=k<2?1:.086;
                double a0=whirl+(k%2)*Math.PI+(k<2?0:(noise(k)-.5)*1.15);
                double travel=k<2?0:.07*Math.sin(3.14*noise(k+6)+whirl);
                Vec3 last=null,lastEdge=null;
                for(int j=0;j<=steps;j++) {
                    double u=j/(double)steps;
                    double head=.76+.24*Math.sin(TAU*(u*2.-tick/48.)+k);
                    double a=a0-u*TAU*(1.79+.08*rise)+.077*Math.sin(u*9+whirl);
                    double flare=(1-.71*u+.075*Math.sin(9*u+.68*whirl))*(1+travel);
                    double r=radius*flare*uncoil;
                    double y=.13+height*u+.29*Math.sin(8*u-whirl+k)*feed;
                    double h=uncoil*ease(u/.075)*(1-ease((u-.83)/.17));
                    var v=at(root,a,r,y);
                    var edge=at(root,a+.28*primary,r*.91,y-(1.07+1.72*rise)*h*primary);
                    if(last!=null) {
                        double w=(.243+.762*rise)*primary*h*(.7+.52*head);
                        if(k<2) {
                            m.gleam(last,v,edge,lastEdge,GOLD,(int)(104*h),0);
                            m.shaft(last,v,w*2.78,w*2.81,FIRE,(int)(98*h),(int)(100*h));
                        }
                        m.shaft(last,v,w,w,GOLD,(int)(226*h),(int)(227*h));
                        m.shaft(last,v,w*.54,w*.49,IVORY,(int)(239*h*head),(int)(248*h*head));
                    }
                    last=v;lastEdge=edge;
                }
            }
            // The vertical spine coalesces out of the smaller motes.
            Vec3 tip=root.add(0,height*.985,0);
            double core=rise*uncoil;
            m.shaft(hand,tip,radius*.47,.082,FIRE,(int)(116*core),(int)(123*core));
            m.shaft(hand,tip,radius*.099,.041,GOLD,(int)(219*core),(int)(202*core));
            m.shaft(hand,tip,radius*.044,.021,IVORY,(int)(236*core),(int)(241*core));
            // Flecks of the inward current thread the two larger arcs.
            for(int i=0;i<(near?154:67);i++) {
                double a=TAU*noise(i)+whirl*(.52+.93*noise(i+92));
                double f=(noise(i+211)+tick*(.012+.017*noise(i+48)))%1;
                double r=radius*(.48+.68*noise(4*i))*(1-.57*f)*uncoil;
                double h=.16+height*f, k=Math.sin(Math.PI*f)*uncoil;
                Vec3 p=at(root,a,r,h);
                Vec3 q=at(root,a-.14-.46*noise(7*i),r+.057,h-.062-.31*noise(i+7));
                m.shaft(q,p,.001,(.027+.082*noise(i*11))*k,i%4==0?GOLD:IVORY,0,(int)(233*k));
                if(i%6==0) m.spark(p,.17*k,IVORY,(int)(203*k));
            }
        }
        double stage=ease((age-23)/15)*(1-ease((pivot-18.31)/2.2));
        if (stage<.001) return;
        double sink=ease((pivot-1.5)/(Rhongomyniad.PIVOT-1.5));
        Vec3 forward=target==null?UP:target.subtract(hand).normalize();
        Vec3 bearing=new Vec3(forward.x,0,forward.z);
        bearing=bearing.lengthSqr()<.0001?new Vec3(0,0,1):bearing.normalize();
        Vec3 x=bearing.cross(UP);
        double turn=sink*Math.acos(Math.clamp(forward.y,-1,1));
        Vec3 dir=UP.scale(Math.cos(turn)).add(bearing.scale(Math.sin(turn)));
        Vec3 y=x.cross(dir);
        double shorten=target==null?0:Math.max(0,1-target.distanceTo(hand)/(31*load));
        double length=(28.45+4*ease((pivot-13)/6))*load*stage*(1-shorten*sink);
        double width=stage*(1.33+.49*ease((pivot-14)/5));
        Vec3 shoulder=hand.add(dir.scale(Math.min(length*.35,2.43)));
        Vec3 end=hand.add(dir.scale(length));
        // Looking almost straight down the cone, the front and back faces overlap.
        // Reduce their optical thickness, never the projected diameter, in this direction.
        double grazing=ease((dir.dot(shoulder.normalize())-.60)/.38);
        for(int i=0;i<32;i++){
            double a=TAU*i/32,b=a+TAU/32;
            var l=polar(shoulder,x,y,a,width);
            var r=polar(shoulder,x,y,b,width);
            int gold=(i&3)==0?0xffbf22:0xffdc53;
            double streak=.5+.5*Math.sin(4*a+tick*.35+Math.cos(7*a+tick*.26));
            m.haze(l,r,end,end,gold,(int)(114*stage*(1-.974*grazing)),(int)(189*stage*(1-.42*grazing)));
            m.haze(l,r,hand,hand,0xff970a,(int)(97*stage*(1-grazing)),0);
            Vec3 fringe=polar(shoulder,x,y,a,width*(1.18+.48*streak));
            m.gleam(l,end,end,fringe,GOLD,(int)(64*stage*streak),0);
            if(i%4==0) m.shaft(l,end,.45*width,.004,IVORY,(int)(136*stage*(1-.77*grazing)),0);
        }
        m.shaft(shoulder,end,width*1.81,.005,GOLD,(int)(206*stage),66);
        m.shaft(shoulder,end,width*.61,.014,IVORY,(int)(215*stage),105);
        m.spark(shoulder,width*1.87,GOLD,(int)(124*stage));
    }

    static void beam(RitualMesh m,Vec3 ground,Vec3 origin,RhongoSignal s,double age,boolean near,Vec3 rear,double squeeze) {
        boolean hit=s.phase()==Phase.FLASH;
        Vec3 end=ground.add(0,.16,0);
        double length=origin.distanceTo(end);
        if (length<.01) return;
        Vec3 dir=end.subtract(origin).scale(1/length);
        Vec3 side=dir.cross(UP).normalize();
        if (side.lengthSqr()<.001) side=new Vec3(1,0,0);
        Vec3 high=side.cross(dir);
        double rim=Rhongomyniad.radius(s.spent(),s.height());
        double t=hit?1:Math.clamp((age-Rhongomyniad.FIRE)/(Rhongomyniad.BEAM-Rhongomyniad.FIRE),0,1);
        if(!hit) {
            braid(m,origin,Rhongomyniad.AIM,age,s.started()+age,s.spent(),end);
            RhongoEffects.circle(m,ground,Math.max(.10,(rim-.26)*(1-t)),near?44:24,IVORY,181,false,0,rear,squeeze);
        }
        double time=hit?age+Rhongomyniad.BEAM-Rhongomyniad.FIRE:age-Rhongomyniad.FIRE;
        double fade=hit?1-ease(age/9):ease(time/.88);
        double radius=Math.min(s.height()*.64,Rhongomyniad.beamWidth(s.spent()));
        double front=length*Rhongomyniad.beamReach(t,length);
        double back=Math.min(length*.29,.81)+(hit?ease(age/9)*length:0);
        if (fade>.001 && front-back>.01) {
            jet(m,origin,dir,side,high,back,front,radius,time,fade,near);
            double shock=ease(time/5.8)*(1-ease((time-6)/8));
            if(shock>.001) {
                for(int i=0;i<42;i++) {
                    double a=i*2.4,f=noise(i+41);
                    Vec3 start=polar(origin.add(dir.scale(1.25)),side,high,a,.54);
                    Vec3 tip=polar(origin.add(dir.scale(2.1+3.5*f)),side,high,a+.16,
                            radius*(.69+1.41*f)*ease(time/6.8));
                    m.shaft(start,tip,.17,.01,GOLD,(int)(119*shock),0);
                    m.shaft(start,tip,.048,.006,IVORY,(int)(196*shock),20);
                }
            }
        }
        if (time>0 && time<31) eruption(m,origin,dir,side,high,length,radius,time,near);
        if(hit) RhongoWind.scatter(m,ground,side,age,s.height(),rim,near,rear,squeeze);
    }

    // Along the actual ray, two banks of debris break the ground beneath the advancing light.
    // Flight time is non-linear: invert the same front as the server when placing each burst.
    private static void eruption(RitualMesh m,Vec3 origin,Vec3 dir,Vec3 side,Vec3 high,
                                 double length,double radius,double age,boolean near) {
        int count=near?146:67;
        for (int i=0;i<count;i++) {
            double delay=noise(i+930);
            double u=Rhongomyniad.beamReach(delay,length);
            double w=Rhongomyniad.aperture(length*u)*radius;
            double f=noise(i+777), k=noise(i+414);
            double t=(age-delay*14)/(6.2+11.8*f);
            if(t<0 || t>=1 || w<.61) continue;
            double v=t*(2-t);
            double sign=i%2==0?1:-1;
            double size=(.023+.103*f*f)*w*(1-ease((t-.63)/.37));
            double lift=w*(.51+1.54*f);
            Vec3 p=origin.add(dir.scale(u*length))
                    .add(side.scale(w*(.47+v*(.71+1.11*k))*sign)).add(high.scale(-.26*w));
            Vec3 h=p.add(dir.scale(w*v*(.47+1.96*k))).add(high.scale(4*t*(1-t)*lift));
            Vec3 l=h.subtract(dir.scale(.13*w)).subtract(side.scale(.16*w*sign))
                    .subtract(high.scale((1-2*t)*.23*lift));
            double hot=1-ease((t-.19)/.71);
            m.shaft(l,h,.001,1.9*size,GOLD,0,(int)(189*hot));
            m.shaft(h,h.add(high.scale(size*1.51)).add(side.scale(.74*size*sign)),size*1.61,size*.24,
                    ProjectedRelic.blend(0x492937,0xffc32d,hot),240,202);
            if (i%5==0) m.spark(h,size*2.67,IVORY,(int)(228*hot));
        }
    }

    private static void jet(RitualMesh m,Vec3 origin,Vec3 axis,Vec3 x,Vec3 y,double back,double front,
                            double radius,double time,double fade,boolean near) {
        int sides=near?36:24;
        double grazing=ease((axis.dot(origin.add(axis.scale(6.5)).normalize())-.62)/.37);
        // Always include the throat in the tessellation. Its exact diameter is also used in LanceGround.
        double[] sections={back,back+1.9,1.89,3.85,6.3,9,front*.52,front*.81,front-1.97,front};
        java.util.Arrays.sort(sections);
        double d=back;
        for(double next:sections) {
            if(next<=d || next>front) continue;
            Vec3 a=origin.add(axis.scale(d)),b=origin.add(axis.scale(next));
            double w=radius*Rhongomyniad.aperture(d),z=radius*Rhongomyniad.aperture(next);
            double tail=ease((d-back)/2.8)*ease((front-d)/2.2),head=ease((next-back)/2.8)*ease((front-next)/2.2);
            for(int i=0;i<sides;i++) {
                double u=TAU*i/sides,v=u+TAU/sides;
                double wave=.5+.5*Math.sin(4*u-time*.61);
                var l=polar(a,x,y,u,w);
                var r=polar(a,x,y,v,w);
                var p=polar(b,x,y,v,z);
                var q=polar(b,x,y,u,z);
                int sun=ProjectedRelic.blend(0xff9809,0xffe647,wave);
                double optical=fade*(1-.66*grazing);
                m.haze(l,r,p,q,sun,(int)(141*optical*tail),(int)(159*optical*head));
                var shell=polar(a,x,y,u,w*(1.13+.39*wave));
                var peak=polar(b,x,y,u,z*(1.21+.32*wave));
                m.gleam(l,q,peak,shell,GOLD,(int)(66*fade*wave),0);
                if(i%3==0) m.shaft(l,q,w*.32,z*.32,IVORY,(int)(98*optical*tail),(int)(115*optical*head));
            }
            m.shaft(a,b,1.4*w*tail,1.41*z*head,0xffdc47,(int)(171*fade*tail),(int)(174*fade*head));
            m.shaft(a,b,.67*w*tail,.68*z*head,0xffffd8,(int)(203*fade*tail),(int)(211*fade*head));
            d=next;
        }
        // Broken, thin strands run along the shaft behind one large opening shock.
        // A coil lives in the same muzzle coordinates in first and third person.
        for(int i=0;i<5;i++) {
            Vec3 prev=null;
            double swirl=TAU*noise(i+606)+time*(.313+.051*i);
            int n=near?84:52;
            for(int j=0;j<=n;j++) {
                double v=j/(double)n, dist=back+(front-back)*v;
                double r=radius*Rhongomyniad.aperture(dist);
                double twist=swirl+dist*(.51+.061*i)+.11*Math.sin(dist*.64-time*.196+i);
                double braid=.5+.5*Math.cos(v*16.1-time*.37+i*4.62);
                double amount=Math.sin(Math.PI*v)*fade*(1-.57*grazing)*(.38+.69*braid);
                double h=r*(1.12+.148*i+.214*Math.sin(twist*.71+i));
                double w=amount*r*((i<2?.089:.052)+.033*Math.cos(twist+time*.71));
                var p=polar(origin.add(axis.scale(dist)),x,y,twist,h);
                if(prev!=null) {
                    m.shaft(prev,p,w*2.7,w*2.7,GOLD,(int)(123*amount),(int)(137*amount));
                    m.shaft(prev,p,w,w,IVORY,(int)(207*amount),(int)(204*amount));
                }
                prev=p;
            }
        }
        // Two pale turns expand out of the moving pressure front. Let the
        // upper lip outrun the buried one. Only their brightest edges close.
        for(int j=0;j<2;j++) {
            double rise=ease((time-.42-1.53*j)/3.96);
            double gain=rise*fade*(1-ease((time-11.4-1.32*j)/5.5))*(1-.55*grazing);
            if(gain<.001)continue;
            int n=near?78:48;
            var turn=origin.add(axis.scale(front*(.764-.21*j)));
            Vec3 last=null,outside=null;
            for(int i=0;i<=n;i++){
                double u=i/(double)n;
                double a=TAU*u+time*.27+2.94*j;
                double h=.31+.69*ease(Math.sin(a-.42*time+3.2*j)+.38);
                double v=gain*ease((Math.sin(u*Math.PI)-.053)*2.74)*h;
                double swell=(1.07+rise*(1.14-.25*j))*(1+.06*Math.sin(3*a+.41*time));
                double lean=radius*(1.14*Math.cos(a-.37)+.68*(u-.5)-.16);
                Vec3 center=turn.add(axis.scale(lean));
                Vec3 next=polar(center,x,y,a,radius*swell);
                Vec3 edge=polar(center.subtract(axis.scale(radius*(.1+.4*v))),x,y,a,radius*(swell-.29*v));
                if(last!=null && v>.01) {
                    double w=radius*v*(.165-.046*j);
                    m.gleam(last,next,edge,outside,0xffcb19,(int)(188*v),0);
                    m.shaft(last,next,3.82*w,3.73*w,GOLD,(int)(142*v),(int)(137*v));
                    m.shaft(last,next,1.54*w,1.53*w,IVORY,(int)(227*v),(int)(229*v));
                    m.shaft(last,next,.55*w,.57*w,0xffffff,(int)(246*v),(int)(243*v));
                }
                last=next;outside=edge;
            }
        }
        // One great opening wave and a sheared, trailing lip. Their split is
        // spatial: observers see the same inclined ellipse as the wielder.
        double d0=Math.min(13.4,.39*front);
        double pop=ease(time/4.3)*(1-ease((time-8.8)/7.5))*fade;
        for(int i=0;i<2 && pop>.005;i++) {
            double distance=Math.min(front,Math.max(back,d0*(.63+.047*time)-i*1.79));
            double r=radius*Rhongomyniad.aperture(distance);
            Vec3 last=null,wing=null;
            int n=near?74:49;
            for(int j=0;j<=n;j++) {
                double v=j/(double)n;
                double a=TAU*v+time*.13-1.29*i;
                double head=.72+.21*Math.sin(2*a-.46*time)+.064*Math.sin(7*a+time);
                double k=pop*(i==0?1:.51*ease(Math.sin(a+.21*time)*1.23+.17));
                double w=r*(i==0?.267:.134)*head*k;
                double along=Math.clamp(distance+r*(1.11*Math.cos(a-.53)-.69*Math.sin(a-.53)),back,front);
                Vec3 root=origin.add(axis.scale(along));
                double swell=(1.04+1.38*ease(time/6.6))*(1.+.033*Math.cos(a*3+time*.36)-i*.18);
                Vec3 point=polar(root,x,y,a,r*swell);
                Vec3 edge=polar(root.subtract(axis.scale(r*(.18+.63*k))),x,y,a,r*(swell-.37*k));
                if (last!=null) {
                    m.gleam(last,point,edge,wing,0xffb00d,(int)(209*k),0);
                    m.shaft(last,point,w*3.4,w*3.5,FIRE,(int)(113*k),(int)(107*k));
                    m.shaft(last,point,w*1.56,w*1.56,GOLD,(int)(234*k),(int)(235*k));
                    m.shaft(last,point,.77*w,.78*w,IVORY,(int)(249*k),(int)(248*k));
                }
                last=point;wing=edge;
            }
        }
        for(int i=0;i<(near?147:74);i++) {
            double u=(noise(i+1)+time*(.065+.051*noise(i+69)))%1;
            double a=i*2.4+time*.11;
            double travel=back+(front-back)*u;
            double r=radius*Rhongomyniad.aperture(travel);
            double h=r*(1.01+.66*noise(i+3));
            Vec3 p=polar(origin.add(axis.scale(travel)),x,y,a,h);
            double span=Math.min(travel-back,.16+4.6*noise(i));
            m.shaft(p.subtract(axis.scale(span)),p,.003,r*(.005+.041*noise(i+31)),
                    i%4==0?FIRE:IVORY,0,(int)(236*fade*Math.sin(Math.PI*u)));
        }
        Vec3 nose=origin.add(axis.scale(front));
        m.spark(nose,2.2*radius,IVORY,(int)(190*fade));
    }
}
