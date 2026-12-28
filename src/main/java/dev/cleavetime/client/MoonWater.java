package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.moon.MoonPath;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static java.lang.Math.*;
import static dev.cleavetime.client.MoonPose.ramp;
import static dev.cleavetime.client.MoonPose.sat;

/** Translucent facets in a moving frame along the actual playable arch. All positions are in blocks. */
final class MoonWater {
    static final Vec3 X=new Vec3(1,0,0), Y=new Vec3(0,1,0), Z=new Vec3(0,0,1);
    static final int IVORY=0xffefbe, SILVER=0xd4fcfe, AQUA=0x54e2dd, DEEP=0x0d385e;
    static final double TAU=2*PI;
    private final VertexConsumer out;
    private final Matrix4f matrix;
    final Vec3 eye;
    final double time;
    final boolean low;
    MoonMirror.Light light;
    final Vec3[] head=new Vec3[6];
    private final Vec3[] hip=new Vec3[6],right=new Vec3[6],left=new Vec3[6];
    int heads,quads;
    // The local hand uses the hand projection (70 degrees) while the world can be
    // zoomed. Match the two at the wrist without drawing a second moon in the hand pass.
    int viewer=-1;
    boolean self, aboard;
    private final org.joml.Quaternionf view=new org.joml.Quaternionf();
    private Vec3 sight=Z;
    private double lens=1;
    private Vec3 beacon;
    private double beamWidth;

    void camera(int actor,org.joml.Quaternionf rotation,double vertical) {
        viewer=actor;
        view.set(rotation);
        sight=new Vec3(view.transform(new org.joml.Vector3f(0,0,-1)));
        lens=clamp(1/(abs(vertical)*tan(toRadians(35))),.53,2.1);
    }
    Vec3 handPoint(Vec3 local) {
        var v=new org.joml.Vector3f((float)(local.x*lens),(float)(local.y*lens),(float)local.z);
        return eye.add(new Vec3(view.transform(v)));
    }
    double handRadius() { return MoonPose.VIEW_RADIUS*lens; }

    // At the entrance a steep river can intersect the sightline twice. Only its
    // foreground layers part for this swimmer. Keep the flanks and the downstream lip.
    double through(Vec3 p) {
        if (!aboard) return 1;
        double x=p.x-eye.x,y=p.y-eye.y,z=p.z-eye.z;
        double depth=x*sight.x+y*sight.y+z*sight.z;
        if (depth<=.08) return 0;
        double radial=sqrt(max(0,x*x+y*y+z*z-depth*depth));
        double aperture=ramp(.11,.57,radial/(depth*lens));
        double clear=ramp(.23,.99,depth)*(.055+.945*max(aperture,.46*ramp(4.25,12,depth)));
        if (beacon!=null) {
            double forward=x*beacon.x+y*beacon.y+z*beacon.z;
            if (forward>0) {
                double miss=sqrt(max(0,x*x+y*y+z*z-forward*forward))/forward;
                clear*=.065+.935*ramp(beamWidth,beamWidth+.23*lens,miss);
            }
        }
        return clear;
    }


    MoonWater(VertexConsumer out,Matrix4f matrix,Vec3 eye,double time,boolean low) {
        this.out=out; this.matrix=matrix; this.eye=eye; this.time=time; this.low=low;
    }
    static int blend(int a,int b,double fraction) {
        int u=(int)(sat(fraction)*256),v=256-u;
        return ((((a&0xff00ff)*v+(b&0xff00ff)*u)>>>8)&0xff00ff)
                | ((((a&0x00ff00)*v+(b&0x00ff00)*u)>>>8)&0x00ff00);
    }
    static double fract(double x) { return x-floor(x); }
    static double seed(int i) { return fract(sin(i*79.159+17.35)*35628.739); }
    static double sq(double x) { return x*x; }
    static Vec3 axis(Vec3 a,Vec3 b,double angle) { return a.scale(cos(angle)).add(b.scale(sin(angle))); }
    private void vertex(Vec3 p,int tint,double alpha) {
        out.addVertex(matrix,(float)(p.x-eye.x),(float)(p.y-eye.y),(float)(p.z-eye.z))
                .setColor((tint&0xffffff)|((int)(255*sat(alpha))<<24));
    }
    void quad(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int ab,int cd,double aa,double ac) {
        if (max(aa,ac)<.008) return;
        vertex(a,ab,aa); vertex(b,ab,aa); vertex(c,cd,ac); vertex(d,cd,ac);
        quads++;
    }
    static int translucent(int color,double alpha) {
        return (color&0xffffff)|((int)(255*sat(alpha))<<24);
    }
    private void point(Vec3 p,int rgba) {
        out.addVertex(matrix,(float)(p.x-eye.x),(float)(p.y-eye.y),(float)(p.z-eye.z)).setColor(rgba);
    }
    void film(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int ca,int cb,int cc,int cd) {
        if (((ca|cb|cc|cd)>>>24)<2) return;
        point(a,ca); point(b,cb); point(c,cc); point(d,cd);
        quads++;
    }
    void glass(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int ca,int cb,int cc,int cd,double alpha) {
        if(alpha<.008) return;
        vertex(a,ca,alpha); vertex(b,cb,alpha); vertex(c,cc,alpha); vertex(d,cd,alpha);
        quads++;
    }
    void facet(Vec3 a,Vec3 b,Vec3 c,int color,int end,double alpha) {
        quad(a,b,c,c,color,end,alpha,alpha*.76);
    }
    void ribbon(Vec3 a,Vec3 b,Vec3 axis,double w0,double w1,int color,int tip,double alpha) {
        var u=axis.scale(w0);
        var v=axis.scale(w1);
        quad(a.subtract(u),a.add(u),b.add(v),b.subtract(v),color,tip,alpha,alpha*.58);
    }
    // A drop is a tipped lens with a pale meniscus, not a constant-size flare.
    // Near the eye its angular size is bounded so spray cannot mask the far bank.
    void bead(Vec3 c,double r,double stretch,int tint,double alpha) {
        double distance=eye.distanceTo(c);
        alpha*=ramp(.44,1.46,distance)*(.26+.74*through(c));
        r=min(r,distance*.0105);
        if (alpha<.025 || r<.001) return;
        Vec3 front=eye.subtract(c).scale(1/distance);
        Vec3 x=front.cross(Y);
        x=x.lengthSqr()<.002?X:x.normalize();
        Vec3 y=x.cross(front).normalize();
        Vec3 top=c.add(y.scale(r*stretch)), foot=c.subtract(y.scale(.70*r*stretch));
        Vec3 l=c.subtract(x.scale(.86*r)), right=c.add(x.scale(.86*r));
        Vec3 lip=top.lerp(c,.20);
        quad(top,lip.add(x.scale(.39*r)),right,l,0xe6ffff,0x348dbc,alpha*.78,alpha*.53);
        if (low) return;
        Vec3 a=foot.subtract(x.scale(r*.44)),b=foot.add(x.scale(.39*r));
        quad(l,right,b,a,0x175582,tint,.56*alpha,.91*alpha);
        Vec3 surface=lip.lerp(l,.28).add(front.scale(.19*r));
        ribbon(surface,l.lerp(a,.24),x,.27*r,.068*r,0xfffff8,0x9beaff,alpha);
        facet(a,b,foot.subtract(y.scale(r*.21)),0xe1fff6,SILVER,.71*alpha);
    }
    // Hand-authored highlands and two dark seas. Evaluate at the same selenographic
    // positions on the lifted reflection, the held moon and its enlarged face.
    static int highlands(double x,double y,double term,int warm) {
        double edge=sq(x)+sq(y);
        double arc=hypot((x+.24)*.81,y-.15)+.047*sin(11*x-7*y)+.036*sin(19*y+5*x);
        double sea=(1-ramp(.41,.52,arc))*ramp(.21,.31,hypot(x+.03,y+.01));
        sea=max(sea,1-ramp(.15,.24,hypot(x-.42,(y-.34)*.84)+.04*sin(22*x+8*y)));
        sea=max(sea,1-ramp(.12,.19,hypot(x+.45,y+.44)));
        double basin=hypot(x-.18,y+.38);
        double rim=1-ramp(.01,.09,abs(basin-.146));
        double rimLight=.5+.5*sin(26*x-18*y+4*cos(7*x+3*y));
        double depth=(.51+.26*rimLight)*sea+.52*(1-ramp(.08,.15,basin));
        double dusk=.40*sq(edge)+.13*(x-y)-.16*rim+.14*(1-term);
        double rock=.041*sin(42*x+31*y)*cos(17*y-9*x);
        int color=blend(0xfffeef,warm,.46+.46*x-.32*y);
        color=blend(color,0xe09d5c,sat(dusk+.18*depth+rock));
        color=blend(color,0x607495,sat(.59*depth*(.91+.13*sin(12*x+6*y))));
        // The cool edge picks up the water below. Keep the centre warm and leave
        // the outermost silver to the rim, including the unlit crescent.
        double blue=ramp(.57,.94,edge)*ramp(.16,.91,-y-.28*x);
        return blend(color,0x8bdde7,blue*.65);
    }
    private double refraction(double y) {
        return .069*sin(time*.32-y*17)+.043*sin(time*.45+y*7.8);
    }
    // A silvered sphere. The oblique phase terminator and small ridges remain visible on a new moon.
    void moon(Vec3 center,Vec3 side,Vec3 up,double r,int phase,double alpha,double ripple,double fill) {
        if (alpha<.01 || r<.001 || fill<.01) return;
        double term=phase==8?-.69:cos(phase*PI/4);
        boolean wax=phase>4 && phase!=8;
        int warm=phase==8?0x90eeff:IVORY;
        Vec3 front=side.cross(up).normalize();
        if (front.dot(eye.subtract(center))<0) front=front.reverse();
        int rows=low?13:26;
        for (int i=0;i<rows;i++) {
            // Share the refracted edge with the next row even during the peel.
            // Latitude sampling keeps the north and south poles round at hand size.
            double a=-cos(i*PI/rows),b=-cos((i+1)*PI/rows);
            double h0=sqrt(max(0,1-a*a)),h1=sqrt(max(0,1-b*b));
            Vec3 v0=center.add(up.scale(a*r)).add(side.scale(r*ripple*refraction(a)));
            Vec3 v1=center.add(up.scale(b*r)).add(side.scale(r*ripple*refraction(b)));
            double f=sat(fill*(rows+1)-i);
            if (f==0) continue;
            double light=.52+.31*a+.14*sin(i*.74+time*.04);
            Vec3 l0=v0.subtract(side.scale(r*h0)),l1=v1.subtract(side.scale(r*h1));
            Vec3 r0=v0.add(side.scale(r*h0)),r1=v1.add(side.scale(r*h1));
            // Split illuminated and dark faces at one shared terminator. The lit face must never
            // disappear behind a full dark disk when the player is viewed from the other bank.
            Vec3 d=front.scale(r*.046*(1-ripple)*(1-abs(term)));
            Vec3 t0=v0.add(side.scale((wax?-term:term)*h0*r)).add(d);
            Vec3 t1=v1.add(side.scale((wax?-term:term)*h1*r)).add(d);
            if (term<.999) quad(wax?l0:r0,wax?l1:r1,t1,t0,blend(0x344e76,0x71b6c9,light),0x31547a,f*alpha*.69,f*alpha*.62);
            if (term>-.995) {
                Vec3 start=wax?r0:l0,end=wax?r1:l1;
                int columns=low?7:17;
                int ca=0,cb=0;
                Vec3 p=start,q=end;
                for(int j=0;j<=columns;j++) {
                    double k=(double)j/columns;
                    double longitude=(wax?1:-1)*(1-k*(1+term));
                    int cc=highlands(h1*longitude,b,term,warm);
                    int cd=highlands(h0*longitude,a,term,warm);
                    Vec3 v=start.lerp(t0,k),u=end.lerp(t1,k);
                    if(j>0) glass(p,q,u,v,ca,cb,cc,cd,f*alpha*(1-.23*ripple));
                    ca=cd; cb=cc; p=v; q=u;
                }
            }
            for(int sign:new int[]{1,-1}) {
                Vec3 p=sign>0?r0:l0,q=sign>0?r1:l1;
                quad(p,q,q.lerp(v1,.062),p.lerp(v0,.062),0xfcfff6,warm,alpha,.56*alpha);
            }
        }
    }

    // A ripple is one continuous surface per arc. Taper its radial thickness
    // and its reflected light independently, with a fine inner edge.
    void ripple(Vec3 at,double r,double alpha,double seed,int count) {
        if (alpha<.02 || r<=0) return;
        int parts=low?3:6;
        for (int i=0;i<count;i++) {
            double sector=TAU/count, phase=seed+2.71*i;
            double start=seed+sector*i+.09*sector*sin(phase)+time*.009;
            double span=sector*(.78+.14*sin(phase*1.6));
            Vec3 inner=null,outer=null;
            int lit=0,shadow=0;
            for(int j=0;j<=parts;j++) {
                double k=(double)j/parts,a=start+span*k;
                double swell=sin(PI*k);
                double light=.5+.5*cos(phase+4*k+time*.19);
                double radial=r*(1+.022*sin(a*5+seed+time*.15)+.014*cos(8*a-time*.173));
                double width=min(.041,r*(count<4?.062:.033))*(.42+.58*light)*swell;
                Vec3 dir=axis(X,Z,a);
                Vec3 in=at.add(dir.scale(radial-width)),out=at.add(dir.scale(radial+width*.53));
                double strength=alpha*swell*(.58+.42*light)*through(out);
                int top=translucent(i%3==1?IVORY:SILVER,strength);
                int base=translucent(0x6ebedc,strength*.19);
                if(inner!=null) film(inner,in,out,outer,shadow,base,top,lit);
                inner=in;outer=out;lit=top;shadow=base;
            }
        }
    }
    // The model's hand pass can write depth even for nearly transparent pixels.
    // Keep the face inside the limb. Draw the outer haze only in the color-only world pass.
    void disk(Vec3 p,Vec3 view,Vec3 vertical,double radius,int phase,double alpha) {
        if(alpha<.01) return;
        Vec3 front=view.subtract(p).normalize();
        Vec3 side=vertical.cross(front);
        side=side.lengthSqr()<.002?X:side.normalize();
        moon(p.add(front.scale(.014*radius)),side,front.cross(side).normalize(),radius,phase,alpha,0,1);
    }
    private record Halo(Vec3 center,double radius,double alpha) {}
    private final java.util.List<Halo> glow=new java.util.ArrayList<>();
    void halo(Vec3 p,double radius,double alpha) {
        if(alpha>=.01) glow.add(new Halo(p,radius,alpha));
    }
    boolean hasGlow() { return !glow.isEmpty(); }
    void emitGlow(VertexConsumer target) {
        if(glow.isEmpty()) return;
        var pass=new MoonWater(target,matrix,eye,time,low);
        for(var h:glow) pass.silverEdge(h.center,h.radius,h.alpha);
        quads+=pass.quads;
        glow.clear();
    }
    private void silverEdge(Vec3 p,double radius,double alpha) {
        Vec3 front=eye.subtract(p).normalize();
        Vec3 side=Y.cross(front);
        side=side.lengthSqr()<.002?X:side.normalize();
        Vec3 up=front.cross(side).normalize();
        int count=low?16:32;
        Vec3 prior=side.scale(radius);
        for(int i=1;i<=count;i++) {
            Vec3 dir=axis(side,up,i*TAU/count).scale(radius);
            Vec3 a=p.add(prior.scale(.97)),b=p.add(dir.scale(.97));
            quad(a,b,p.add(dir.scale(1.13)),p.add(prior.scale(1.13)),0xd3ecff,0xc1e6f5,.148*alpha,0);
            if(!low) quad(a,b,p.add(dir.scale(1.5)),p.add(prior.scale(1.5)),0xc2dfff,0xb0dfff,.078*alpha,0);
            prior=dir;
        }
    }
    void lantern(Vec3 p,Vec3 view,Vec3 vertical,double radius,int phase,double alpha) {
        halo(p,radius,alpha);
        disk(p,view,vertical,radius,phase,alpha);
    }
    record Frame(Vec3 core,Vec3 side,Vec3 up,Vec3 tangent,double w,double roll,double crest,double glint,double visibility) {
        Vec3 at(double u,double y) { return core.add(side.scale(u*w)).add(up.scale(y+roll*u)); }
        double height(double u) {
            double u2=u*u;
            return .399-.082*u2*u2+crest*(.31+.63*u2)+.028*sin(6*u+glint*4);
        }
        Vec3 surface(double u) { return at(u,height(u)); }
    }
    static Frame frame(MoonPath path,double d,double time,Vec3 eye) {
        // Fair the lip and turn the last half-block into an apron instead of a vertical pipe.
        double a=min(path.rise()+1.49,d);
        Vec3 c=path.point(a,0).scale(.50).add(path.point(a-.48,0).scale(.25))
                .add(path.point(min(a+.48,path.rise()+1.5),0).scale(.25));
        c=c.add(0,-.51*ramp(path.rise()+.46,path.length(),d),0);
        Vec3 f=path.point(min(a+.49,path.rise()+1.5),0).subtract(path.point(a-.49,0)).normalize();
        Vec3 side=path.side(), up=side.cross(f).normalize();
        double flow=d-time*.26;
        double swell=sin(flow*1.32+.68*sin(d*.84-time*.11));
        double w=(1.49+.078*swell+.16*sin(flow*1.17))*(.59+.41*ramp(0,1.82,min(d,path.length()-d)));
        double crest=.024+.067*swell+.039*sin(flow*1.64-.36*d)+.056*cos(d*.81-time*.207);
        double glint=sq(.5+.5*cos(flow*1.17+sin(flow*.74)));
        double view=abs(eye.subtract(c).normalize().dot(up));
        double roll=.063*sin(1.78*flow+.3*d);
        return new Frame(c.add(up.scale(-.15*abs(f.y))),side,up,f,w,roll,crest,sat(glint*.63+.37*(1-view)),
                .22+.78*ramp(.86,2.18,eye.distanceTo(c)));
    }
    private record Slice(Frame f,Vec3[] upper,Vec3[] lower,int[] top,int[] base) {}
    private Slice slice(MoonPath path,double d,int count,double length) {
        var f=frame(path,d,time,eye);
        double rim=ramp(0,1.42,min(d,length-d));
        Vec3[] top=new Vec3[count+1],bottom=new Vec3[count+1];
        int[] a=new int[count+1],b=new int[count+1];
        for (int i=0;i<=count;i++) {
            double x=i*2./count-1, x2=x*x;
            double flow=d-time*.25;
            double w=.5+.5*sin(1.37*flow+4.7*x+1.3*cos(6*x-flow*.77));
            double focus=sq(sq(w))*.78+f.glint*.42;
            top[i]=f.surface(x);
            bottom[i]=top[i].lerp(f.at(x*(1.014+.012*w),-.583+.68*x2*x2+.053*sin(1.67*flow+4*x)),rim);
            a[i]=blend(blend(0x1b527b,0x4db7c6,.5*x2+.42*w),0xaff6e3,focus*(.5+.47*x2));
            b[i]=blend(0x07153a,0x1d769a,focus*.68+.22*x2);
        }
        return new Slice(f,top,bottom,a,b);
    }
    private double wave(double d,int sign) {
        return sq(.5+.5*sin((d-time*.255)*1.58+sign*1.36+.69*sin(d*1.27-time*.24)));
    }
    private static Vec3 lip(Frame f,Vec3 u,int sign,double curl) {
        return u.add(f.up.scale(.018+.123*curl)).add(f.side.scale(sign*.134*curl));
    }
    private void skin(Vec3[] near,Vec3[] far,int[] a,int[] b,int j,double opacity) {
        if (!aboard) {
            glass(near[j],near[j+1],far[j+1],far[j],a[j],a[j+1],b[j+1],b[j],opacity);
            return;
        }
        film(near[j],near[j+1],far[j+1],far[j],
                translucent(a[j],opacity*through(near[j])),translucent(a[j+1],opacity*through(near[j+1])),
                translucent(b[j+1],opacity*through(far[j+1])),translucent(b[j],opacity*through(far[j])));
    }
    void water(MoonPath path,double length,double alpha) {
        if (length<.014 || alpha<.01) return;
        int steps=(int)ceil(length/(low?.64:.284)),count=low?4:8;
        Slice a=slice(path,0,count,length);
        double prior=0;
        for (int i=1;i<=steps;i++) {
            double d=min(length,i*(low?.64:.284));
            Slice b=slice(path,d,count,length);
            double fade=alpha*min(a.f.visibility,b.f.visibility)*(.14+.86*ramp(0,.91,min(d,length-prior)));
            // Cull highlights before the swimmer's silhouette is lost at grazing incidence.
            var look=eye.subtract(b.f.core).normalize();
            double eyeSide=look.dot(b.f.side);
            double grazing=1-ramp(.17,.67,look.dot(b.f.up));
            // Look through the near wall to the actual stroke. At water level a hand can
            // otherwise be hidden by both sides, the upper skin and a highlight at once.
            double near=0;
            for(int k=0;k<heads;k++) {
                Vec3 offset=head[k].subtract(b.f.core);
                double arc=offset.dot(b.f.tangent);
                near=max(near,1-ramp(.55,1.93,abs(arc-.23)));
            }
            double sight=near*(1-ramp(-.19,.34,look.dot(b.f.up)));
            fade*=1-.44*sight;
            for(int j=0;j<count;j++) {
                double tilt=abs(j+.5-count/2.)*2/count;
                double window=max(sight,grazing*ramp(-.4,.31,eyeSide*(2.*(j+.5)/count-1)));
                double opacity=fade*(.36+.09*tilt)*(1-.62*window);
                double underside=fade*(.48-.21*window);
                // Let the foreground part smoothly around a swimmer looking up the
                // climb. Each corner has its own sightline, including the riverbed.
                skin(a.upper,b.upper,a.top,b.top,j,opacity);
                skin(a.lower,b.lower,a.base,b.base,j,underside);
                if (low || j==0 || j==count-1) continue;
                // One glint follows each crest. Adjacent spans share the same edge.
                double v=j*.81;
                double ca=prior*1.59-j*.75-time*.24,cb=d*1.59-j*.75-time*.24;
                double sa=ramp(.14,1,cos((prior-time*.27)*2.47+v+sin(ca)));
                double sb=ramp(.14,1,cos((d-time*.27)*2.47+v+sin(cb)));
                if (sa+sb>.04) {
                    Vec3 u=a.upper[j].lerp(a.upper[j+1],.43+.26*sin(ca));
                    Vec3 z=b.upper[j].lerp(b.upper[j+1],.43+.26*sin(cb));
                    double vis=.54*fade*(1-.78*window);
                    int fa=translucent(0xbafff3,vis*sa*through(u));
                    int fb=translucent(0xbafff3,vis*sb*through(z));
                    film(u,z,z.add(b.f.side.scale(.009+.043*sb)),u.add(a.f.side.scale(.009+.043*sa)),fa,fb,0,0);
                }
            }
            for (int sign:new int[]{-1,1}) {
                int j=sign<0?0:count;
                Vec3 u=a.upper[j],v=b.upper[j];
                double face=fade*(1-.79*ramp(.1,.8,eyeSide*sign)*grazing)*through(v);
                quad(a.lower[j],u,v,b.lower[j],blend(0x146c96,AQUA,.56*a.f.glint),
                        blend(0x146899,AQUA,.63*b.f.glint),.215*face,.215*face);
                if (!low) {
                    Vec3 bottomA=a.lower[j].lerp(a.lower[j-sign],.41+.16*sin(prior*2-time*.32));
                    Vec3 bottomB=b.lower[j].lerp(b.lower[j-sign],.41+.16*sin(d*2-time*.32));
                    quad(a.lower[j],b.lower[j],bottomB,bottomA,0x69e9e8,0x135fa1,.31*face,.024*face);
                    var insideA=a.lower[j].lerp(u,.28+.18*sin(prior*2-time*.38));
                    var insideB=b.lower[j].lerp(v,.28+.18*sin(d*2-time*.38));
                    quad(insideA,insideB,v,u,0x84d7dc,0x143673,.23*face,.039*face);
                }
                var x=a.f.surface(sign*.86);
                var y=b.f.surface(sign*.86);
                quad(x,u,v,y,blend(0x329fb4,SILVER,a.f.glint),blend(0x329fb4,SILVER,b.f.glint),
                        (.11+.29*a.f.glint)*face,(.11+.29*b.f.glint)*face);
                double foamA=wave(prior,sign),foamB=wave(d,sign);
                if (foamA+foamB>.045) {
                    Vec3 tipA=lip(a.f,u,sign,foamA);
                    Vec3 tipB=lip(b.f,v,sign,foamB);
                    quad(u,tipA,tipB,v,blend(AQUA,SILVER,foamA),blend(AQUA,SILVER,foamB),.57*face*foamA,.57*face*foamB);
                    Vec3 foldA=tipA.add(a.f.tangent.scale(.26*foamA)).add(a.f.side.scale(-sign*.13*foamA));
                    Vec3 foldB=tipB.add(b.f.tangent.scale(.26*foamB)).add(b.f.side.scale(-sign*.13*foamB));
                    quad(tipA,foldA,foldB,tipB,blend(0xb2f9ea,IVORY,foamA),blend(0xb2f9ea,IVORY,foamB),face*foamA,face*foamB);
                    if (!low && foamB>.58) {
                        double flight=fract(seed(i*41+sign)+time*.096);
                        bead(tipB.add(b.f.tangent.scale(.33*flight)).add(b.f.up.scale(.39*flight*(1-flight))),
                                .018+.023*foamB,1.27,SILVER,fade*(1-flight));
                    }
                }
                if (!low) {
                    var inside=sign<0?1:count-1;
                    double strand=.41+.22*sin(prior*1.3-time*.217+sign);
                    double next=.41+.22*sin(d*1.3-time*.217+sign);
                    Vec3 lo=a.lower[inside].lerp(u,strand);
                    Vec3 hi=b.lower[inside].lerp(v,next);
                    double l=.024+.04*a.f.glint,r=.024+.04*b.f.glint;
                    quad(lo,hi,hi.add(b.f.up.scale(r)),lo.add(a.f.up.scale(l)),0xa1e5ff,0x1da7bc,.42*face,.075*face);
                }
            }
            MoonTide.silver(this,a.f,b.f,prior,d,fade*(1-.75*sight)*through(b.f.core));
            a=b;
            prior=d;
        }
        MoonTide.spill(this,path,length,alpha);
        // The trapped air travels the other way under the current.
        int n=low?6:(int)min(40,4+path.length()*1.5);
        for(int i=1;i<=n;i++) {
            double d=fract(seed(i)-time*(.071+.046*seed(i+91))/path.length())*path.length();
            if (d>=length) continue;
            Frame f=frame(path,d,time,eye);
            Vec3 p=f.at((i%2==0?1:-1)*(.44+.54*seed(i*3)),-.27+.35*sin(i+time*.14));
            double h=.013+.045*seed(41+i);
            double opacity=.77*alpha*f.visibility*through(p);
            if(low) bead(p,h,1.13,SILVER,opacity);
            else {
                Vec3 half=f.side.scale(h*.8).add(f.tangent.scale(.48*h));
                Vec3 top=p.add(Y.scale(.81*h)), tip=p.subtract(Y.scale(h));
                quad(top,p.add(half),tip,p.subtract(half),0x4dd2e2,0x1072a6,opacity*.65,opacity*.19);
                ribbon(top,p.add(half),Y,h*.36,.002,0xf8ffed,0x82f6ef,opacity);
                ribbon(tip,p.subtract(half),Y,h*.28,.002,0x70bdea,SILVER,.72*opacity);
            }
        }
    }

    // The actual transformed wrist displaces a small fan of water as it passes
    // through the surface. A held item changes this trajectory in MoonPose.
    void stroke(MoonPath path,MoonPose.Body b,double speed) {
        if (heads==0 || low || b.drive()<.08 || b.swim()<.16) return;
        int index=heads-1;
        for(int arm:new int[]{1,-1}) {
            Vec3 grip=arm==1?right[index]:left[index];
            double d=path.progress(grip);
            if(d<.24 || d>path.length()-.65) continue;
            Frame f=frame(path,d,time,eye);
            double u=grip.subtract(f.core).dot(f.side)/f.w;
            if(abs(u)>1.14) continue;
            Vec3 at=f.surface(clamp(u,-1,1));
            double gap=grip.subtract(at).dot(f.up);
            double contact=(1-ramp(.081,.322,abs(gap)))*b.drive()*b.swim();
            if(contact<.024) continue;
            double hand=grip.subtract(hip[index]).dot(f.side)<0?-1:1;
            double flow=speed<0?-1:1;
            double power=contact*through(at)*ramp(.54,1.52,eye.distanceTo(at));
            if(power<.014) continue;
            // The root is under the wrist, the crest escapes outwards and back.
            Vec3 root=null,lip=null;
            int rim=0,belly=0;
            for(int j=0;j<=6;j++) {
                double t=j/6.,arch=sin(PI*t);
                Vec3 p=at.add(f.side.scale(hand*(.045+.24*t))).add(f.tangent.scale(flow*(.083-.55*t*t)));
                Vec3 q=p.add(f.up.scale(arch*(.043+.142*contact))).add(f.side.scale(hand*.056*arch));
                int top=translucent(j<3?IVORY:SILVER,power*arch*.93);
                int base=translucent(0x49bfed,power*arch*.29);
                if (root!=null) film(root,p,q,lip,belly,base,top,rim);
                if (j==3 && power>.16) bead(q.add(f.up.scale(.079*contact)),.025,1.31,SILVER,power);
                root=p;lip=q;rim=top;belly=base;
            }
        }
    }

    /** Paired bow waves and a widening broken wake, anchored to this swimmer's measured travel. */
    void wake(MoonPath path,double distance,double lateral,double speed,double phase) {
        if (distance<.19) return;
        double drive=sat(abs(speed)),len=.47+drive*2.24;
        double direction=speed<0?-1:1;
        int n=low?4:11;
        for (int side:new int[]{-1,1}) {
            Vec3 last=null,lip=null,wash=null;
            int rim=0,foam=0,shadow=0;
            for (int i=0;i<=n;i++) {
                double k=(double)i/n,d=distance+direction*(.42+.23*drive-k*len);
                if (d<0 || d>path.length()) continue;
                var f=frame(path,d,time,eye);
                double u=side*(.126+.526*sqrt(k))+.093*sin(phase-side*2.1-k*5)+lateral*.66;
                Vec3 p=f.surface(clamp(u,-1,1)).add(f.up.scale(.016+.104*drive*sin(k*PI)));
                double splash=drive*sq(.5+.5*sin(phase*2+side*2.3-k*6.1));
                Vec3 tip=p.add(f.up.scale(.16*splash*(1-k))).add(f.side.scale(.054*side));
                Vec3 inner=p.add(f.side.scale(-side*(.044+.113*(1-k))));
                double a=f.visibility*(1-k)*through(p)*(.54+.32*drive)*ramp(.39,1.22,eye.distanceTo(p));
                int c=translucent(SILVER,a*(.58+.42*splash));
                int b=translucent(AQUA,a*.09);
                int h=translucent(IVORY,a*(.42+.57*splash));
                if (last!=null) {
                    film(wash,inner,p,last,shadow,b,c,foam);
                    if (!low) {
                        film(last,p,tip,lip,foam,c,h,rim);
                        if (i%3==0) bead(tip,.02+.017*drive,1.3,IVORY,a);
                    }
                }
                last=p;lip=tip;wash=inner;rim=h;foam=c;shadow=b;
            }
        }
    }
    // Body sections taper into a forked tail. The thin belly and gill plate catch a different light.
    void fish(Vec3 pos,Vec3 direction,double size,double beat,boolean leader,double opacity) {
        if (opacity<.01) return;
        Vec3 f=direction.normalize();
        if (f.lengthSqr()<.4) f=Z;
        Vec3 x=f.cross(Y);
        x=x.lengthSqr()<.02?X:x.normalize();
        Vec3 y=x.cross(f).normalize();
        f=f.scale(size); x=x.scale(size); y=y.scale(size);
        int back=leader?0x40869c:0x187390, sheen=leader?0xffdf91:0x89edea;
        int n=low?4:8;
        Vec3[] previous=null;
        Vec3 tail=pos;
        double[] radii={.01,.135,.184,.147,.056};
        for(int i=0;i<5;i++) {
            var row=new Vec3[n];
            double a=.59-i*.275;
            double sway=i*i*.0088*sin(beat-.52*i);
            tail=pos.add(f.scale(a)).add(x.scale(sway));
            for(int j=0;j<n;j++) row[j]=tail.add(x.scale(radii[i]*cos(TAU*j/n))).add(y.scale(radii[i]*1.35*sin(TAU*j/n)));
            if (previous!=null) for(int j=0;j<n;j++) {
                int k=(j+1)%n;
                double h=sin(TAU*(j+.5)/n);
                int color=h>.5?back:h<-.5?0x95cad9:sheen;
                quad(previous[j],previous[k],row[k],row[j],blend(color,0xfffbdb,i==2?.62:.08),color,opacity,opacity*.96);
            }
            previous=row;
        }
        var fork=tail.subtract(f.scale(.29)).add(x.scale(.24*sin(beat-2.42)));
        facet(pos.add(y.scale(.148)).add(f.scale(.19)),pos.add(y.scale(.39)).subtract(f.scale(.21)),tail,back,sheen,.92*opacity);
        for(int sign:new int[]{-1,1}) {
            Vec3 lobe=fork.add(y.scale(.28*sign)).subtract(f.scale(.13));
            Vec3 root=tail.add(y.scale(.052*sign));
            quad(tail,root,lobe,fork,sheen,0x46b6c5,opacity,.71*opacity);
            var gill=pos.add(x.scale(.172*sign)).add(f.scale(.185));
            var fin=gill.subtract(f.scale(.42)).add(x.scale(.19*sign)).subtract(y.scale(.14+.065*sin(beat)));
            facet(gill,fin,gill.subtract(f.scale(.19)),IVORY,back,opacity);
            ribbon(root,lobe,f,.023,.013,IVORY,SILVER,.92*opacity);
            if (low && !leader) continue;
            Vec3 iris=pos.add(f.scale(.389)).add(x.scale(.137*sign)).add(y.scale(.047));
            ribbon(iris.subtract(f.scale(.047)),iris.add(f.scale(.048)),y,.049,.043,0x132738,0x082846,opacity);
            ribbon(iris,iris.add(y.scale(.034)),f,.018,.012,IVORY,IVORY,opacity);
            for(int i=0;i<(low?1:4);i++) {
                double u=.18-i*.12;
                Vec3 scale=pos.add(f.scale(u)).add(x.scale((.196-.049*i*i/9.)*sign));
                facet(scale.add(y.scale(.064)),scale.add(y.scale(-.065)),scale.subtract(f.scale(.1)),SILVER,sheen,.9*opacity);
            }
        }
    }
    // A late arrival can move the rear of the group back many blocks in one tick.
    // Turn the school around and swim back instead of placing all fish at the new tail.
    static final class Escort {
        private double last=Double.NaN, distance, speed;
        double follow(double age,double target) {
            double dt=age-last;
            last=age;
            if(!Double.isFinite(dt) || dt<0 || dt>5) {
                speed=0;
                distance=target;
            } else if(dt>0) {
                double wanted=clamp((target-distance)*.68,-.53,.42);
                speed+=(wanted-speed)*(1-exp(-dt*.68));
                distance=max(0,distance+speed*dt);
            }
            return distance;
        }
    }
    record Fish(Vec3 position,Vec3 heading) {}
    static Fish guideFish(MoonPath path,double rear,double time,int i) {
        double p=time*(i==0?.14:.12)+i*1.08;
        // Bank the outer shoal before the landing. The last rider may still be
        // swimming while the others are already standing on that block.
        double limit=max(1.12,path.rise()+(i==0?.44:-.34-.23*(i/2)));
        double ahead=min(2.12+i*.44,max(.52,(limit-rear)*.49));
        double middle=min(rear+ahead,limit-.57);
        double stroke=min(1.4,min(middle-.18,limit-middle));
        double turn=ramp(0,1,(rear-limit+1.76)/2.31);
        double d=middle+stroke*sin(p)-turn*(i==0?.19:min(1.27,.58+.17*i));
        d=max(.19,d);
        Vec3 along=path.point(d+.12,0).subtract(path.point(d-.12,0)).normalize();
        // Two counter-turning lanes beyond the shoulders. Keep a high shoal and a low one
        // so even the side view separates the guide from the hands cutting the surface.
        double sign=i%2==0?-1:1;
        double side=sign*(2.04+.115*(i/2)+.30*cos(p));
        double lift=(sign<0?1.26:.42)+.245*sin(p*2+.54);
        var at=path.point(d,0).add(path.side().scale(side)).add(0,lift,0);
        var heading=along.scale(stroke*cos(p)).add(path.side().scale(-sign*.30*sin(p)))
                .add(0,.49*cos(p*2+.54),0).normalize();
        return new Fish(at,heading);
    }
    void swimmer(MoonPose.Body pose,Vec3 feet,float yaw,float scale) {
        head[heads]=feet.add(EaStance.feetOffset(pose.neck().add(0,-4,0).scale(1./16),yaw,scale));
        hip[heads]=feet.add(EaStance.feetOffset(pose.belt().scale(1./16),yaw,scale));
        right[heads]=feet.add(EaStance.feetOffset(pose.right().scale(1./16),yaw,scale));
        left[heads]=feet.add(EaStance.feetOffset(pose.left().scale(1./16),yaw,scale));
        heads++;
    }
    // Only soften fish passing in front of the model. The lane, turn and tail beat
    // stay in world space when a spectator crosses the river or changes camera.
    private double clearance(Vec3 ray,double inverseLength,Vec3 point,double radius,double fishSize) {
        var offset=point.subtract(eye);
        double depth=offset.dot(ray)*inverseLength;
        if (depth<.91) return 1;
        double gap=offset.subtract(ray.scale(depth)).length()-radius-.64*fishSize*depth;
        return ramp(-.09,.26,gap);
    }
    double visibility(Fish fish,double size) {
        Vec3 ray=fish.position.subtract(eye);
        double inv=1/max(.01,ray.lengthSqr());
        double visible=1;
        for(int i=0;i<heads && visible>0;i++) {
            visible=min(visible,clearance(ray,inv,head[i],.36,size));
            visible=min(visible,clearance(ray,inv,hip[i],.41,size));
            visible=min(visible,clearance(ray,inv,right[i],.37,size));
            visible=min(visible,clearance(ray,inv,left[i],.37,size));
        }
        return visible;
    }
    void school(MoonPath path,double rear,double age,double reveal) {
        school(path,rear,age,reveal,null);
    }
    void school(MoonPath path,double rear,double age,double reveal,Escort escort) {
        for(int i=0;i<(low?2:6);i++) {
            Fish f=guideFish(path,rear,age,i);
            double vis=ramp(.86,i==0?2.66:2.25,f.position.distanceTo(eye))*ramp(0,.75,reveal-path.progress(f.position))
                    *ramp(.0,i==0?.9:2.34,path.length()-rear);
            double size=i==0?.665:.338+.116*seed(i);
            vis*=visibility(f,size);
            if (rear>path.rise()-4) {
                Vec3 ray=f.position.subtract(eye);
                double bank=clearance(ray,1/max(.01,ray.lengthSqr()),path.end().add(0,.89,0),1.02,size);
                vis*=1-ramp(path.rise()-4,path.rise()-2,rear)*(1-bank);
            }
            if (aboard) vis*=.12+.88*through(f.position);
            var direction=f.heading;
            if (escort!=null) {
                double d=path.progress(f.position);
                Vec3 tangent=path.point(d+.12,0).subtract(path.point(d-.12,0)).normalize();
                double coast=1-ramp(path.rise()-3.8,path.rise()-.51,rear);
                direction=direction.add(tangent.scale(coast*clamp(escort.speed*3.82,-1.78,1.18))).normalize();
            }
            fish(f.position,direction,size,age*.61+i,i==0,vis);
        }
    }
    void scout(MoonPath.Aim aim) {
        MoonPath path=aim.path();
        double limit=aim.open()?path.length():path.progress(aim.obstruction());
        double cycle=fract(time/36);
        boolean back=!aim.open() && cycle>.65;
        double d=limit*(aim.open()?cycle:back?(1-cycle)/.35:cycle/.65);
        var p=path.point(d,0).add(0,.28,0);
        fish(p,path.point(d+.17,0).subtract(path.point(d-.17,0)).scale(back?-1:1),.44,time*.57,true,1);
        for (int i=1;i<=(low?6:15);i++) {
            double a=fract(i*.133+time*.011);
            Vec3 m=path.point(limit*a,0).add(0,.21,0);
            double w=sin(a*PI);
            bead(m,.024+.022*w,1.6,aim.open()?SILVER:0xff8558,w*.78);
        }
        if (aim.open()) ripple(path.end().add(0,.027,0),.49,.85,0,5);
        else for(int side:new int[]{-1,1}) {
            var at=aim.obstruction().add(0,.63,0);
            Vec3 n=path.side().add(0,.94*side,0);
            ribbon(at.subtract(n.scale(.21)),at.add(n.scale(.21)),Y,.053,.036,0xea713a,IVORY,.9);
        }
    }
    static double spread(double age) { return max(.067*ramp(1.5,5.8,age),ramp(3.75,15.4,age)); }
    static double dissolve(double age) { return sat((age-7)/19); }
    static Vec3 orb(MoonPath path) {
        Vec3 forward=new Vec3(path.side().z,0,-path.side().x);
        // Keep the full tide clear of the far bank. Only the small guide moon settles
        // behind the landing, so the swimmer need not pass through a luminous disk.
        return path.end().add(forward.scale(-1.18)).add(0,4.12,0);
    }
    static Vec3 settled(MoonPath path) {
        return path.end().add(new Vec3(path.side().z,0,-path.side().x).scale(.99)).add(0,2.39,0);
    }
    static Vec3 throwPoint(MoonPath path,Vec3 palm,double age) {
        double u=sat((age-MoonPose.DETACH)/(15-MoonPose.DETACH));
        u=u*(.51+u*(1.98-1.49*u));
        // The moon travels clear of the fingers before the water heaves it up.
        // A late crest keeps it in view from the low bank, then it settles at zero speed.
        Vec3 to=orb(path);
        double height=1.62+.20*clamp(to.y-palm.y,0,10);
        return palm.lerp(to,u).add(0,height*ramp(.18,.855,u)*(1-ramp(.80,1,u)),0);
    }
    // After the initial surge the tide waits for the same rearmost swimmer as the fish.
    // A newly boarding friend can pull it back up. The fallback is for untracked actors.
    static double arrival(MoonPath path,double age,double rear) {
        double ease=ramp(22,55,age);
        if (rear<0) return ease;
        double shore=ramp(.055,.86,rear/path.length())*ramp(13,19,age);
        return shore+(1-shore)*.57*ease;
    }
    static double moonSize(MoonPath path,double age,double arrival) {
        double full=min(2.62,1.14+.075*path.length());
        double held=MoonPose.MOON_RADIUS/EaStance.BODY_SCALE;
        return held+(full-held)*ramp(MoonPose.DETACH,15,age)-(full-.767)*arrival;
    }
    void launch(MoonPath path,Vec3 source,int phase,double age,Vec3 palm,boolean open) {
        launch(path,source,phase,age,palm,open,-1);
    }
    void launch(MoonPath path,Vec3 source,int phase,double age,Vec3 palm,boolean open,double rear) {
        double growth=spread(age);
        double arrival=arrival(path,age,rear);
        Vec3 pos=throwPoint(path,palm,age).lerp(settled(path),arrival);
        double radius=moonSize(path,age,arrival);
        if (self) radius+=(handRadius()-MoonPose.MOON_RADIUS/EaStance.BODY_SCALE)
                *(1-ramp(MoonPose.DETACH,10,age));
        beacon=null;
        if (aboard && age>=MoonPose.DETACH) {
            double distance=max(.1,eye.distanceTo(pos));
            beacon=pos.subtract(eye).scale(1/distance);
            beamWidth=min(.36,radius/distance)+.043;
        }
        water(path,path.length()*growth,1);
        MoonMirror.pool(this,source,phase,0,0,1);
        MoonMirror.below(this,source,path,growth*path.length(),1);
        MoonTide.spring(this,path,source,ramp(0,8,age),age,aboard?.19:1);
        if (age<9) {
            Vec3 back=source.subtract(path.start()).multiply(1,0,1).normalize();
            if (back.lengthSqr()<.01) back=Z;
            MoonTide.curl(this,source,back,1,1,ramp(0,9,age),palm);
            MoonTide.drawWater(this,source,palm.add(0,self?-.89*handRadius():-.25,0),Y.cross(back),back,1,1,
                    1-ramp(.6,MoonPose.DETACH,age));
        }
        if (age>=MoonPose.DETACH) {
            MoonTide.flood(this,path,source,age,pos,radius);
            MoonMirror.moonlight(this,source,pos,radius,phase,ramp(3.6,10,age)*(1-ramp(27,55,age)));
            lantern(pos,eye,Y,radius,phase,ramp(radius+.09,radius+.72,pos.distanceTo(eye)));
            if (age<17) for(int i=1;i<=(low?4:12);i++) {
                double t=age-i*.23;
                if (t<MoonPose.DETACH || t>14) continue;
                var p=throwPoint(path,palm,t);
                bead(p.add(path.side().scale(.16*sin(i*2.3))).add(0,-.08*i,0),.073*(1-i*.052),1.47,
                        i%2==0?SILVER:IVORY,.83*(1-i*.05));
            }
        }
        if (open) {
            var start=path.start().add(0,.082,0);
            ripple(start,.68+.06*sin(age*.26),.59,1.08,5);
        }
        if (age<13) for (int i=0;i<(low?6:22);i++) {
            double t=sat((age-1-2*seed(i))/9);
            if (t<=0 || t>=1) continue;
            var a=path.point(min(t*2.6,path.length()),0);
            var p=a.add(path.side().scale((i%2==0?1:-1)*(.43+t*(.56+.56*seed(i*51)))))
                    .add(0,4*t*(1-t)*(.35+seed(23+i)),0);
            bead(p,.027+.044*seed(72+i),1.55,SILVER,1-t*.64);
        }
    }

    @FunctionalInterface interface Surface { double below(Vec3 from); }
    static double ground(Level level,Vec3 from) {
        BlockPos block=BlockPos.containing(from);
        for(int j=0;j<=16;j++) {
            var p=block.below(j);
            if (!level.hasChunkAt(p)) return Double.NaN;
            var state=level.getBlockState(p);
            if (state.isAir()) continue;
            var liquid=state.getFluidState();
            if (!liquid.isEmpty()) return p.getY()+liquid.getHeight(level,p)+.021;
            var box=state.getCollisionShape(level,p);
            if (!box.isEmpty()) return p.getY()+box.max(net.minecraft.core.Direction.Axis.Y)+.019;
        }
        return Double.NaN;
    }
    static final class Showers {
        private static final int N=194;
        private final double[] floor=new double[N];
        private final boolean[] sampled=new boolean[N];
        double at(int i,Vec3 source,Surface surface) {
            if (!sampled[i]) {
                sampled[i]=true;
                floor[i]=surface.below(source);
            }
            return floor[i];
        }
    }
    // As the final swimmer lands, the guide touches the moon. Ride the retreating
    // lip to its source and lay it flat again before restoring the reflected rows.
    static Vec3 homeward(MoonPath path,Vec3 source,double age) {
        double d=path.length()*(1-dissolve(age));
        Vec3 p=path.point(d,0).add(0,.81+.31*sin(PI*d/path.length()),0);
        p=settled(path).lerp(p,ramp(5.5,11,age));
        return p.lerp(source,ramp(20,29,age));
    }
    private void returnMoon(MoonPath path,Vec3 source,int phase,double age) {
        if (age>=31) return;
        double roll=ramp(23,29,age), fade=1-ramp(26,31,age);
        double r=.767+.14*ramp(0,7,age)-.41*ramp(9,28,age);
        Vec3 at=homeward(path,source,age);
        Vec3 view=eye.subtract(at).normalize();
        Vec3 side=Y.cross(view);
        side=side.lengthSqr()<.003?X:side.normalize();
        Vec3 up=view.cross(side).lerp(Y.cross(side),roll).normalize();
        fade*=ramp(.29,1.22,eye.distanceTo(at));
        moon(at,side,up,r,phase,fade,roll,1);
        halo(at,r,fade*(1-roll));
        if (age<6) return;
        // The lower limb draws a smooth veil along its actual return arc.
        // Gravity and the receding light separate the silk-thin edges into rain.
        double power=ramp(7,10,age)*(1-ramp(22,27,age));
        if(power<.01) return;
        int lanes=low?2:4,n=low?7:16;
        for (int i=0;i<lanes;i++) {
            double l=2.*i/(lanes-1)-1;
            Vec3 edge=null,under=null;
            int rim=0,belly=0;
            for(int j=0;j<=n;j++) {
                double k=(double)j/n;
                double drift=sin(7*k+2.7*l-time*.33);
                Vec3 p=homeward(path,source,age-k*(3.89+.61*l))
                        .add(path.side().scale(l*r*(.46+.31*k)+.072*k*drift))
                        .add(0,-r*(.59-.12*l*l)-k*k*(.28+.36*abs(l))+.08*drift*k,0);
                double flash=sq(.5+.5*cos(12*k-time*.46+l*4));
                // Stop the trail exactly where it meets the bright limb, also
                // when looking down the return path instead of across it.
                Vec3 delta=p.subtract(at);
                double radial=hypot(delta.dot(side),delta.dot(up));
                double a=power*(1-k)*(.47+.51*flash)*ramp(.88*r,1.11*r,radial);
                Vec3 b=p.add(0,-(.041+.125*flash)*(1-k),0).add(path.side().scale(-.117*l*(1-k)));
                int hi=translucent(i==1?IVORY:SILVER,a);
                int lo=translucent(0x45a8c8,.084*a);
                if (edge!=null) film(edge,p,b,under,rim,hi,lo,belly);
                edge=p;under=b;rim=hi;belly=lo;
                if (!low && j%5==3) bead(b,.017+.016*flash,1.53,IVORY,a);
            }
        }
    }
    void rain(MoonPath path,Vec3 source,int phase,double age,Showers drops,Surface surface) {
        Vec3 point=settled(path);
        double leap=ramp(0,7,age),drain=dissolve(age);
        water(path,path.length()*(1-drain),1-.57*drain);
        MoonTide.spring(this,path,source,1-ramp(22,28,age),age,1-ramp(22,27,age));
        MoonMirror.pool(this,source,phase,ramp(26,31,age),0,1-ramp(34,38,age));
        MoonTide.land(this,source,age);
        returnMoon(path,source,phase,age);
        MoonMirror.below(this,source,path,(1-drain)*path.length(),1-drain);
        if (age<11) {
            Vec3 launch=path.point(path.length()-1.62,0).add(0,.42,0);
            var p=launch.lerp(point,leap).add(0,.69*sin(PI*leap),0);
            fish(p,point.subtract(launch).add(0,1.96*cos(PI*leap),0),.52,time*.7,true,1-ramp(6,9,age));
        }
        if (age>5) {
            for(int i=0;i<(low?42:Showers.N);i++) {
                double f=fract(i*.61803398875);
                double t=age-5.59-17.9*f-2.18*seed(i);
                if (t<0 || t>15) continue;
                double d=path.length()*(1-f);
                Vec3 from=path.point(d,0).add(path.side().scale((seed(1+3*i)-.5)*2.23)).add(0,.32+seed(71+i)*.57,0);
                double bottom=drops.at(i,from,surface);
                if (Double.isFinite(bottom) && bottom>from.y) continue;
                double impact=sqrt((Double.isFinite(bottom)?from.y-bottom:16)/.19);
                double size=.018+.033*seed(i+104);
                int tint=i%5==0?IVORY:SILVER;
                if (t<impact) {
                    var p=from.add(0,-.19*t*t,0);
                    bead(p,size,1.1+.23*t,tint,.86);
                    if (!low) {
                        var trail=p.add(0,.15+.157*t,0);
                        ribbon(p,trail,path.side().add(0,0,.51),size*.67,.003,0x9afff1,SILVER,.86);
                        bead(trail,.017,1.65,AQUA,.46);
                    }
                } else if (Double.isFinite(bottom) && t-impact<5.2) {
                    double k=(t-impact)/5.2;
                    Vec3 hit=from.add(0,bottom-from.y,0);
                    ripple(hit,.063+.41*sqrt(k),.95*(1-k),i,low?2:3);
                    if(!low && k<.57) {
                        double s=.035+.14*sqrt(k);
                        quad(hit.add(-s,0,0),hit.add(0,0,-s),hit.add(s,0,0),hit.add(0,0,s),
                                0x8fe7ff,0x106da0,.21*(1-k),.05);
                    }
                    if(!low) for(int j=0;j<2;j++) {
                        var x=axis(X,Z,i*3.72+j*PI);
                        bead(hit.add(x.scale(.32*k)).add(0,.82*k*(1-k),0),size*.55,1.52,tint,1-k);
                    }
                }
            }
        }
    }
}
