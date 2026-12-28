package dev.cleavetime.client;

import dev.cleavetime.rhongo.RhongoSignal;
import net.minecraft.world.phys.Vec3;
import static dev.cleavetime.client.RhongoStance.ease;

/**
 * The returning front tears open the same thirteen seams as the falling point.
 * Render the mass here, not as thousands of live entities. Terrain chips with
 * short paths and real collision are handled by RhongoGrit near the viewer.
 */
final class RhongoRuin {
    private static final double TAU=Math.PI*2, SLICE=TAU/13;
    private static final int HOT=0xfff8c5, SUN=0xffb11a, COAL=0xfb4a0c;
    private final RitualMesh m;
    private final Vec3 origin;
    private final double age,rim,top;
    private final int detail;

    RhongoRuin(RitualMesh mesh,Vec3 centre,double time,double radius,double clearance) {
        m=mesh;
        origin=centre;
        age=time;
        rim=radius;
        top=clearance;
        detail=top<22 ? 1 : centre.lengthSqr()<356*356 ? 3:2;
    }
    private static double rand(int j) {
        int z=j*0x9e3779b9;
        z=(z^(z>>>16))*0x21f0aaad;
        z=(z^(z>>>15))*0x735a2d97;
        return ((z^(z>>>15)) & 0x7fffffff)/2147483648.;
    }
    private Vec3 at(double ratio,double a,double y) {
        return origin.add(ratio*rim*Math.cos(a),Math.clamp(y,.046,top),ratio*rim*Math.sin(a));
    }
    void draw() {
        if (age<0 || age>=100) return;
        front();
        split();
        if (top>9) stone();
        coals();
    }

    // An almost flat shock lens. Unlike the fallback of a stationary warning
    // circle, every line sweeps past each observer only once, even without post.
    private void front() {
        double wave=RhongoSignal.shockRadius(age,rim)/rim;
        double light=1-ease((age-5.1)/18.);
        if(light<.002) return;
        int n=36*detail;
        Vec3 last=null,heel=null,back=null,crown=null;
        double loft=Math.min(top*.46,rim*.334);
        double kick=1-Math.exp(-age*.12);
        for(int i=0;i<=n;i++) {
            double a=i*TAU/n;
            double ridge=.53+.23*Math.sin(9*a+.219*age)+.168*Math.cos(14*a-.113*age)+.069*Math.sin(33*a);
            double r=(.006+wave)*(.982+.027*ridge);
            double y=loft*kick*(.19+.83*ridge);
            Vec3 v=at(r,a,y*.087);
            Vec3 inner=at(.41*r,a,y*.047);
            Vec3 tail=at(.77*r,a,y);
            Vec3 lip=at(r*1.029,a,y*.37);
            if(i>0) {
                double w=(.005+.008*ridge)*rim;
                m.gleam(last,v,inner,heel,COAL,(int)(186*light),0);
                m.gleam(last,v,lip,crown,HOT,(int)(111*light),0);
                m.haze(last,v,tail,back,0x823927,(int)(118*light),0);
                m.shaft(last,v,w*9,w*8,SUN,(int)(149*light),(int)(142*light));
                m.shaft(last,v,w,w,HOT,(int)(228*light),(int)(249*light));
            }
            last=v;heel=inner;back=tail;crown=lip;
        }
        double flash=1-ease((age-.2)/5.8);
        if (flash>.001) {
            var p=at(0,0,.024*rim);
            m.spark(p,.19*rim*flash,HOT,(int)(227*flash));
            for(int i=0;i<27;i++) {
                double a=i*2.4,reach=(.01+wave*1.63)*(.33+.62*rand(i+61));
                Vec3 u=at(reach,a,rim*wave*(.019+.17*rand(i+18)));
                m.shaft(p,u,(.019+.121*rand(i+3))*rim,.02,i%2==0?SUN:HOT,(int)(215*flash),0);
            }
        }
    }

    // A skewed fan is carried back up the generator of the descending cone.
    // Shatter a different course at a time instead of substituting a vertical beam.
    private void split() {
        if(age>=35) return;
        double size=Math.min(top*.83,rim*2.36);
        for(int i=0;i<13*detail;i++) {
            double s=rand(i+213),k=rand(i+80),h=rand(i+537);
            double t=(age-.41-5.8*s*s)/(12+15*h);
            if(t<=0 || t>=1) continue;
            double strength=ease(t/.17)*(1-ease((t-.28)/.72));
            double spread=1-Math.pow(1-t,3);
            double a=i*SLICE+.19*k+.34*spread;
            double y=size*(.124+.742*h)*spread;
            double r=(.098+.687*k)*spread;
            Vec3 base=at(.041+.053*k,a,.03);
            Vec3 knee=at(r*.37,a-.104,y*.48).add(0,0,-.193*y*.48);
            Vec3 tip=at(r,a,y).add(0,0,-.193*y);
            double w=(.024+.13*s*s)*rim*strength;
            m.shaft(base,knee,1.52*w,w,COAL,(int)(149*strength),(int)(155*strength));
            m.shaft(knee,tip,w,.012,SUN,(int)(155*strength),0);
            m.shaft(base,knee,.4*w,.31*w,HOT,(int)(220*strength),(int)(195*strength));
            m.shaft(knee,tip,.31*w,.003,HOT,(int)(196*strength),0);
            if (i>=13) continue;
            // The bright rim of a peeled sheet follows the ascent of the inner plume.
            double lift=size*(.34+.25*k)*ease(t/.61);
            Vec3 last=null,edge=null;
            for(int j=0;j<=10;j++) {
                double u=j/10.,dy=.012+lift*u;
                double radial=.026+dy*.314/rim+.162*t*Math.sin(Math.PI*u);
                double angle=a-1.14*u;
                Vec3 p=at(radial,angle,dy).add(0,0,-.193*dy);
                Vec3 q=at(radial+.073,angle+.32,dy*.92).add(0,0,-.193*dy*.92);
                double fade=strength*(1-u*u);
                if(last!=null) {
                    m.gleam(last,p,q,edge,SUN,(int)(201*fade),0);
                    m.shaft(last,p,w*.24,w*.16,HOT,(int)(211*fade),(int)(199*fade));
                }
                last=p;edge=q;
            }
        }
    }

    // Irregular broken stone. Three orthogonal spinning half-axes keep the shaded
    // side and incandescent split edge attached when a fragment tumbles end over end.
    private void stone() {
        Vec3 up=new Vec3(0,1,0);
        for(int i=0;i<detail*68;i++) {
            double s=rand(i+1271), f=rand(i+927), run=rand(i+1013);
            double foot=.054+.779*s;
            double delay=.72+foot*15.5+3.15*run;
            double t=(age-delay)/(19.6+41.8*f);
            if(t<=.001 || t>=1) continue;
            double pull=t*(2-t);
            double theta=i*SLICE+.46*foot+.29*pull+.172*(run-.5);
            double r=foot+(.16+.77*run)*pull;
            double max=Math.min(top*.79,rim*(.029+.971*f*f)*(1-.61*s));
            double y=max*4*t*(1-t);
            double mass=rand(i+301);
            double remnant=1-ease((t-.74)/.26);
            double w=rim*(.0032+.022*mass*mass)*remnant*ease(t/.066);
            if(w<.021 || y<1.71*w) continue;
            Vec3 p=at(r,theta,y);
            if (p.lengthSqr()<Math.pow(1.4+w*3.05,2)) continue;
            double spin=2.1*i+t*(6+17*rand(2031+i));
            double tumble=.92*i+t*(4+8*s)*(i%2==0?1:-1);
            var a=new Vec3(Math.cos(spin)*Math.cos(tumble),Math.sin(tumble),Math.sin(spin)*Math.cos(tumble));
            var b=new Vec3(-Math.sin(spin),0,Math.cos(spin));
            var c=a.cross(b);
            var u=a.scale(w*1.18);
            var v=b.scale(w*(.29+.62*f));
            var z=c.scale(w*(.37+.44*run));
            Vec3 l=p.subtract(u),h=p.add(u);
            Vec3 l0=l.add(v).add(z),l1=l.add(v).subtract(z),l2=l.subtract(v).subtract(z),l3=l.subtract(v).add(z);
            var tip=h.add(v.scale(.17));
            var shoulder=v.scale(.59);
            Vec3 r0=tip.add(shoulder).add(z),r1=tip.add(shoulder).subtract(z),r2=h.subtract(v).subtract(z),r3=h.subtract(v).add(z);
            Vec3 source=origin.subtract(p).add(up.scale(.31*max)).normalize();
            double hot=(1-ease((t-.096)/.599))*(.46+.54*run);
            face(l0,l1,r1,r0, b,source,hot);
            face(l1,l2,r2,r1, c.scale(-1),source,hot);
            face(l2,l3,r3,r2, b.scale(-1),source,hot);
            face(l3,l0,r0,r3, c,source,hot);
            face(l0,l3,l2,l1, a.scale(-1),source,hot);
            face(r0,r1,r2,r3, a,source,hot);
            if(hot<.01) continue;
            m.shaft(l1,r1,w*.28,w*.21,HOT,(int)(186*hot),(int)(223*hot));
            double v0=Math.max(0,t-.052);
            var from=at(foot+(.16+.77*run)*v0*(2-v0),theta-.29*(pull-v0*(2-v0)),max*4*v0*(1-v0));
            m.shaft(from,p,.001,w*2.21,COAL,0,(int)(141*hot));
        }
    }
    private void face(Vec3 a,Vec3 b,Vec3 c,Vec3 d,Vec3 normal,Vec3 source,double heat) {
        double nd=Math.max(0,normal.dot(source));
        int rock=ProjectedRelic.blend(0x160f19,0x716065,.21+.21*normal.y+.41*nd);
        int edge=ProjectedRelic.blend(0xb5370d,0xffdc64,nd*nd);
        m.quad(a,b,c,d,ProjectedRelic.blend(rock,edge,nd*heat),255);
    }

    // The fine burning spray outlives the pressure front. Each tracer is a short
    // portion of the same trajectory on adjacent frames, including the turn at the apex.
    private void coals() {
        double cap=Math.min(top*.86,rim*1.46);
        for(int i=0;i<detail*204;i++) {
            double u=rand(i+817), s=rand(i+147), v=rand(i+320);
            double start=i%3==0 ? 9+47*u*u : 1+14*s*s;
            double t=(age-start)/(12+39*v);
            if (t<=0 || t>=1) continue;
            double p=Math.max(0,t-.016-.037*u);
            double a=i*2.4, r=(.28+1.19*rand(i+282)), lift=cap*(.039+.81*v*v)*(1-.61*s);
            double seed=.05+s*.43;
            double w=rim*(.00055+.00246*rand(2*i+21));
            double f=ease(t/.072)*(1-ease((t-.56)/.44))*(1-ease((age-69)/29.));
            Vec3 edge=at(seed+r*t*(1.48-.73*t),a+.11*t,lift*4*t*(1-t));
            Vec3 tail=at(seed+r*p*(1.48-.73*p),a+.11*p,lift*4*p*(1-p));
            m.shaft(tail,edge,.001,w*3.6,i%5==0?COAL:SUN,0,(int)(174*f));
            m.shaft(tail,edge,.001,w,HOT,0,(int)(245*f));
            if(i%6==0) m.spark(edge,w*2.51,SUN,(int)(194*f));
        }
    }
}
