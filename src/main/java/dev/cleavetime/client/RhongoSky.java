package dev.cleavetime.client;

import dev.cleavetime.rhongo.RhongoSignal;
import net.minecraft.world.phys.Vec3;

import static dev.cleavetime.client.RhongoStance.ease;

/** Cloud deck and lance share one sloping axis in world space.
 * Top to bottom, the atlas holds the shelf, vault, rim, ribs, flutes, distant light, core and night. */
final class RhongoSky {
    private static final double TAU=2*Math.PI;
    private static final int GOLD=0xffb62d, CREAM=0xfff8bb;
    private final RitualMesh m;
    private final Vec3 base,lean;
    private final double sky,deck,spread,drift,wind,spin;
    private final boolean near;

    RhongoSky(RitualMesh mesh,Vec3 base,int clearance,double clock) {
        m=mesh;
        // A positive world angle carries the front wall towards screen left. The cloud
        // samples its atlas at angle + wind, so a fixed feature travels the other way.
        // Four turns per cloud revolution. At 20 fps each step is just 0.344 of one
        // of the 62 illuminated windows; crossing half a window aliases into reverse.
        wind=TAU*(clock%720)/720.;
        spin=4*wind;
        drift=1.06*Math.sin(spin);
        this.base=base;
        sky=clearance-.20;
        deck=RhongoSignal.cloudBase(clearance);
        near=base.lengthSqr()<158*158;
        spread=Math.min(890,deck*2.17);
        lean=new Vec3(0,0,RhongoSignal.LEAN);
    }

    private static double seed(int n) {
        double u=Math.sin(n*29.691+2.611)*91877;
        return u-Math.floor(u);
    }
    private Vec3 axis(double h) {
        h=Math.clamp(h,.028,sky);
        return base.add(0,h,lean.z*h);
    }
    private Vec3 polar(double r,double a,double h) {
        return axis(h).add(r*Math.cos(a),0,r*Math.sin(a));
    }

    /** The outside of the storm and the illuminated underside share a vaulted mesh.
     * A second, torn layer passes in front of the upper ribs. Neither follows the camera. */
    void sky(double fall,double power,double peel,Runnable lance) {
        double open=ease(fall/.32);
        double breach=.10+.90*ease((fall-.213)/.363);
        double aperture=open*breach;
        double turn=drift+.46*peel;
        // View-dependent scattering is strongest from below. Only its contribution
        // varies with elevation. The roiling shelf remains registered to the world.
        double distance=Math.hypot(base.x,base.z);
        double vault=1-ease((distance/deck-.39)/.74);
        // The shadow moves from the vault to the distant rim as the point unravels.
        double light=.053+.947*open;
        double sideLight=ease((distance/deck-.061)/.166);
        int n=near?36:24;
        if (deck>48) horizon(n,turn,power*(.95-.11*vault)*(.78+.22*aperture));
        if (vault<.999) clouds(n,0,aperture,power,turn,peel,vault);
        if (vault>.001) clouds(n,1,aperture,power*vault,turn,peel,vault);
        if (aperture<.83 && deck>8) {
            double weight=(.49+.51*power)*(1-ease(aperture/.83));
            umbra(n,turn+.56*open,weight);
        }
        lance.run();
        clouds(n,2,aperture,power,turn,peel,vault);
        if (aperture<1 && open>0) {
            // Backlight is occluded except at the torn mouth. The upper rings
            // should appear embedded in the cloud even in the first half of the fall.
            double pulse=power*open*(1-aperture);
            Vec3 throat=axis(deck*1.014);
            sun(throat,deck*.245,pulse*1.22,0xe77f19);
            sun(throat,deck*.109,pulse*2.16,0xffbe48);
            sun(throat,deck*.057,pulse*2.73,0xfff2ac);
        }
        if (open<.86) {
            Vec3 seed=axis(deck*.973);
            double size=deck*(.009+.181*open+.079*vault*power*power);
            sun(seed,size,(1-open)*power*2.94,0xffb954);
            m.spark(seed,size*.46,CREAM,(int)(176*(1-open)*power));
            for(int j=0;j<7;j++) {
                double a=j*2.4+.13*turn;
                double r=size*(.18+.61*seed(j+9));
                double h=deck*(.953-(.022+.27*open)*seed(j+3));
                ray(polar(r,a,deck*.993),polar(.8*r,a,h),.038*size,.009*size,CREAM,(int)(234*power*(1-open)),0);
            }
        }
        if (light<=.001) return;
        light*=.22+.78*breach;
        double vent=.058+.078*open+.061*peel;
        for(int j=0;j<(near?23:14);j++) {
            double a=j*2.4+.076*turn, w=seed(j+44);
            double radius=deck*(vent+(.68-.48*vault)*w);
            Vec3 top=polar(radius,a,deck*(.972-.11*w));
            Vec3 tail=polar(radius*(1.133+.24*w),a+.07,deck*(.058+.44*seed(j+91)));
            double span=deck*(.156+.22*seed(j+43))*(1-.48*vault);
            Vec3 gap=top.lerp(tail,.18);
            double side=.5+.5*Math.cos(a-Math.atan2(lean.z,lean.x));
            int intensity=(int)(power*light*sideLight*(24+61*side-7*vault)*(.42+.58*seed(j+81)));
            ray(top,gap,.27*span,.55*span,0xffcd64,0,intensity);
            ray(gap,tail,.55*span,.923*span,0xffa442,intensity,0);
        }
        double bearing=Math.atan2(lean.z,lean.x);
        for(int j=0;j<4;j++) {
            double r=deck*(.323+.179*j);
            double a=bearing+.091*seed(j+33)+.029*turn;
            Vec3 crown=polar(r,a,deck*(.969-.016*j));
            Vec3 end=polar(r*1.18,a+.031,deck*(.105+.081*seed(j+21)));
            Vec3 mid=crown.lerp(end,.234);
            double w=deck*(.368+.198*seed(j+27));
            int intensity=(int)(power*light*(1-vault)*(j==2?68:91));
            ray(crown,mid,.47*w,.82*w,0xff8d41,0,intensity);
            ray(mid,end,.82*w,1.08*w,0xfc803a,intensity,0);
        }
        // The mouth starts in shadow. Strong backlight only follows the long, exposed shaft.
        double shine=power*light*sideLight*(.36+.64*ease((fall-.27)/.48));
        // Broad, broken crepuscular light below the rotating mouth. As the
        // shell emerges, keep the core dim enough to resolve the bright ribs.
        double amber=power*aperture*vault*sideLight;
        // The shoulders breach a ragged rotating cloud, not a perfect
        // circular rim. Let sunlight spill through the gaps asymmetrically.
        if(amber>.02) for(int j=0;j<9;j++) {
            double a=2.4*j-wind;
            double depth=.895+.126*seed(j+138);
            double radius=deck*(.114+.216*seed(j+89));
            double powerAtLip=amber*(.28+.67*seed(j+142));
            var lip=polar(radius,a,depth*deck);
            sun(lip,deck*(.106+.169*seed(j+158)),powerAtLip,0xffa428);
            if (j%3==1) sun(lip,deck*.119,powerAtLip*.74,0xfff5a8);
        }
        sun(axis(deck*.941),deck*.782,.49*amber,0xffb848);
        sun(axis(deck*.972),deck*.496,.23*amber,0xffed94);
        shine*=.71;
        sun(axis(deck*.939),deck*(.395+.333*open+.15*peel),shine*(.53-.39*vault),0xffbc55);
        sun(axis(deck*.973),deck*(.121+.131*open),shine*(.72-.35*vault),0xfffaf1);
        if (vault>.001) {
            Vec3 source=axis(deck*1.052).add(lean.normalize().scale(-.015*deck));
            sun(source,.202*deck,shine*1.76*vault,0xffffda);
            sun(source,.139*deck,shine*1.33*vault,0xfffffa);
        }
    }

    private void clouds(int n,int layer,double open,double power,double turn,double peel,double vault) {
        int bands=layer==2 ? LIP.length-1 : BOWL.length-1;
        for(int k=0;k<bands;k++) for(int j=0;j<n;j++) {
            double x=(double)j/n, y=(double)(j+1)/n;
            cloud(k,x,layer,open,power,turn,peel,vault);
            cloud(k+1,x,layer,open,power,turn,peel,vault);
            cloud(k+1,y,layer,open,power,turn,peel,vault);
            cloud(k,y,layer,open,power,turn,peel,vault);
        }
    }

    private void sun(Vec3 center,double width,double power,int color) {
        if (power<.002) return;
        Vec3 normal=center.normalize();
        Vec3 right=new Vec3(normal.z,0,-normal.x);
        if(right.lengthSqr()<.0001) right=new Vec3(1,0,0);
        else right=right.normalize();
        Vec3 up=right.cross(normal);
        Vec3 last=bounded(center.add(right.scale(width)));
        // The stacked inner glows fade to zero at their rim. A coarser fan there
        // preserves the outer silhouette, the spiral and the ground warning at range.
        int sides=near || width>=.2*deck ? 18 : 12;
        for(int j=1;j<=sides;j++) {
            double a=j*TAU/sides;
            Vec3 span=right.scale(width*Math.cos(a)).add(up.scale(.81*width*Math.sin(a)));
            Vec3 edge=bounded(center.add(span));
            m.haze(center,center,last,edge,color,(int)(78*power),0);
            last=edge;
        }
    }
    private void ray(Vec3 a,Vec3 b,double from,double to,int color,int first,int last) {
        // Camera-facing rails are as tall as half their width at an oblique angle.
        double gap=sky+base.y;
        m.shaft(a,b,Math.min(from,2*(gap-a.y)),Math.min(to,2*(gap-b.y)),color,first,last);
    }
    private Vec3 bounded(Vec3 p) {
        return new Vec3(p.x,Math.clamp(p.y,base.y+.1,base.y+sky),p.z);
    }

    private static final double[] BOWL={0,.036,.086,.151,.288,.466,.711,1};
    private static final double[] LIP={0,.19,.38,.67,1};
    private static final double ATLAS=4096;
    private void cloud(int ring,double angle,int layer,double open,double power,double turn,double peel,double vault) {
        boolean lip=layer==2;
        double a=TAU*angle;
        double r=(lip?LIP:BOWL)[ring];
        double weather=a+wind;
        double wave=Math.sin(weather*5+turn*.19)*.53+Math.sin(weather*9)*.31+Math.cos(3*weather)*.28;
        double k=1+.091*peel+.019*wave*(1-r);
        double radius=spread*r*k;
        // The angular variation at the central vertex must be exactly zero.
        double undulation=wave*Math.min(1,r*4.34);
        if(lip) {
            // The overhanging bank is wider across the path than along it. Its
            // billows use Cartesian coordinates, never a polar seam at the eye.
            double bank=a+.018*open;
            double side=r*Math.cos(bank), depth=r*Math.sin(bank);
            Vec3 across=lean.normalize();
            Vec3 along=new Vec3(-across.z,0,across.x);
            double h=deck*(1.025-.117*side*side-.001*depth+.012*undulation+.004*peel);
            Vec3 p=axis(h).add(across.scale(spread*.719*side)).add(along.scale(deck*.426*depth));
            double u=.5+.341*r*Math.cos(bank+wind);
            double v=.5+.49*(r*Math.sin(bank+wind)+.011*(1-r)*turn-.031*side);
            double density=(.49-.36*vault)*(1-ease((r-.846)/.154));
            m.skyVertex(p,u,(2048.5+255*Math.clamp(v,0,1))/ATLAS,0xffffff,density*power);
        } else {
            double h=deck*(1.059-.353*r-.62*r*r+.034*undulation);
            double v=weather-Math.atan2(lean.z,lean.x)-Math.PI*.5;
            double tex=r;
            if(layer==1) {
                double mouth=.338+.239*ease((Math.hypot(base.x,base.z)/deck-.19)/.45);
                tex=r/(mouth+(1-mouth)*r);
                v-=.62*tex;
            } else v-=.033*r;
            double u=.5+.499*tex*Math.cos(v);
            double w=.5+.499*tex*Math.sin(v);
            // Light penetrates from a pinhole. The shelf itself is present before the break.
            double glow=open+(1-open)*(.065+.143*ease(r/.76));
            glow*=.79+.21*ease((r-.01)/.28);
            int shade=((int)(255*glow)<<16)|((int)(255*glow)<<8)|(int)(255*(.038+.962*glow));
            m.skyVertex(polar(radius,a,h),u,(1024*layer+1024*w)/ATLAS,shade,power);
        }
    }

    // Indented storm eye before the lance breaks through. The night panel
    // fills the bowl once and its middle opens from the centre to the rim.
    private void umbra(int n,double drift,double weight) {
        for(int j=0;j<n;j++) for(int k=0;k<5;k++) for(int c=0;c<4;c++) {
            double a=(j+(c>=2?1:0))*TAU/n;
            double v=(k+(c==1||c==2?1:0))*.2;
            double turn=a+wind+2.41*v;
            double u=.5+.491*v*Math.cos(turn),w=.5+.491*v*Math.sin(turn);
            double h=deck*(.987-.39*v-.166*v*v+.031*v*Math.sin(3*a+drift));
            Vec3 at=polar(deck*v*1.34,a,h);
            double open=ease((v+.37-(1-weight)*1.26)/.36);
            m.skyVertex(at,u,(3840.5+255*w)/ATLAS,0xe4cbe9,weight*open*(1-ease((v-.7)/.3)));
        }
    }

    // The throat stays buried in the cloud. Every cross section narrows towards the same needle.
    void spire(double tip,double power,double torn) {
        if (power<.002) return;
        double top=Math.min(sky,deck*1.064), length=top-tip;
        double turn=spin;
        // The illuminated windows and their raised courses must turn as a single surface.
        double slope=.219+.112*ease((deck-10)/107), width=length*slope;
        Vec3 look=axis(tip);
        // The diamond flutes belong inside the bore. Keep the long, illuminated ribs
        // on the wall visible until the sightline actually approaches the cone axis.
        double aligned=look.normalize().dot(lean.add(0,1,0).normalize());
        double face=ease((aligned-.982)/.017);
        int n=near?40:28;
        // Resolve the raised ribs from outside the footprint too. Only blend
        // into the distant surface once a course is a few pixels high.
        double distant=ease((base.length()-324)/288)*(1-face);
        int bands=face>.7?(near?18:15):near?12:10;
        double d=Math.max(2,look.length());
        // For a straight cone the tangent test is constant along a generator.
        // Paint its far wall first, then its near wall, including the view from below.
        for(int pass=0;pass<2;pass++) for(int j=0;j<n;j++) {
            double x=(double)j/n, y=(double)(j+1)/n;
            double a=turn+x*TAU, b=turn+y*TAU, mid=.5*(a+b);
            double facing=(look.x-lean.x*look.y)*Math.cos(mid)
                    +(look.z-lean.z*look.y)*Math.sin(mid)-slope*Math.cos(Math.PI/n)*look.y;
            if ((facing<0)!=(pass==1)) continue;
            for(int k=0;k<bands;k++) {
                double u=torn+(1-torn)*Math.pow((double)k/bands,face>.7?2.22:1.52);
                double v=torn+(1-torn)*Math.pow((double)(k+1)/bands,face>.7?2.22:1.52);
                double a0=tip+length*u, a1=tip+length*v;
                double r0=width*u, r1=width*v;
                Vec3 lo=polar(r0,a,a0), hi=polar(r1,a,a1);
                Vec3 next=polar(r1,b,a1), end=polar(r0,b,a0);
                double f0=u*(d+length)/(d+u*length), f1=v*(d+length)/(d+v*length);
                double cover=.79-.088*ease(tip/deck);
                double p0=power*(1-ease((u-cover)/(.997-cover)));
                double p1=power*(1-ease((v-cover)/(.997-cover)));
                if (face<.999 && distant<.999) {
                    skin(lo,x,u,p0,0);skin(hi,x,v,p1,0);
                    skin(next,y,v,p1,0);skin(end,y,u,p0,0);
                }
                if (distant>.001) {
                    skin(lo,x,u,p0*distant,2);skin(hi,x,v,p1*distant,2);
                    skin(next,y,v,p1*distant,2);skin(end,y,u,p0*distant,2);
                }
                if (face>.001) {
                    skin(lo,x,f0,p0*face,1);skin(hi,x,f1,p1*face,1);
                    skin(next,y,f1,p1*face,1);skin(end,y,f0,p0*face,1);
                }
            }
        }
        StellaSpire.draw(m,look,lean,length,slope,spin,face,distant,torn,power);
        double side=(1-face)*power*(.234+.766*distant);
        if(side>.001) {
            // Feather the glow in a single camera-facing strip. The profile is still the 3D cone.
            double h=tip+length*torn;
            Vec3 start=axis(h), mid=axis(tip+length*(.393+.607*torn));
            Vec3 shoulder=axis(tip+length*(.792+.208*torn));
            double bottom=width*(.033+2.43*torn), middle=width*(1.033+1.42*torn);
            double flare=width*(2.32+.38*torn);
            // A soft halo past the actual silhouette prevents a clipped paper edge.
            Vec3 sight=look.subtract(lean.scale(look.y));
            double direction=Math.atan2(sight.z,sight.x);
            double reach=slope*look.y/Math.max(1e-6,Math.hypot(sight.x,sight.z));
            if (Math.abs(reach)<1) for(int sign=-1;sign<=1;sign+=2) {
                double a=direction+sign*Math.acos(reach);
                Vec3 tipEdge=polar(width*torn,a,h);
                Vec3 edge=polar(width*.883,a,tip+length*.883);
                Vec3 foot=tipEdge.lerp(edge,.24);
                ray(tipEdge,foot,.037*width,.46*width,0xffc356,(int)(64*side),(int)(79*side));
                ray(foot,edge,.46*width,.91*width,0xffc15f,(int)(79*side),(int)(51*side));
                ray(edge,polar(width,a,top),.91*width,width,0xffd57c,(int)(51*side),0);
            }
            ray(start,mid,bottom,middle,0xffb833,(int)(18*side),(int)(35*side));
            ray(mid,shoulder,middle,flare,0xffb833,(int)(35*side),(int)(48*side));
            ray(shoulder,axis(top),flare,width*2.18,0xffb833,(int)(48*side),0);
        }
    }
    private void skin(Vec3 p,double u,double v,double power,int layer) {
        m.skyVertex(p,(u*1023+.5)/1024,(2304.5+512*layer+v*(layer==2?255:511))/ATLAS,0xffffff,power);
    }

    // The lower cloud bank is anchored to the same world point as the cone.
    private void horizon(int n,double turn,double power) {
        for (int j=0;j<n;j++) for (int k=-1;k<4;k++) for(int c=0;c<4;c++) {
            double a=(j+(c>=2?1:0))*TAU/n;
            double v=(k+(c==1||c==2?1:0))*.25;
            double swell=Math.sin(3*a+.35*turn)+.5*Math.cos(7*a-.19*turn);
            double h=v<0?-2.1:-.098+(.79+.05*swell)*v*v;
            double phi=a+.18*v+wind;
            double tex=v<0?0:.77-.579*v+.087*Math.sin(a*4-2.4*v);
            double u=.5+.49*tex*Math.cos(phi),w=.5+.489*tex*Math.sin(phi);
            // Descend behind the horizon to hide the seam where the native
            // fog colour peeks through, including from elevated viewpoints.
            Vec3 p=v<0?base.add(0,h*deck,0):polar(spread*(.73+.129*v+.027*swell),a,deck*h).add(0,Math.min(0,h)*deck,0);
            m.skyVertex(p,u,(3840.5+255*w)/ATLAS,0xb99faf,power*(1-ease((v-.53)/.47)));
        }
    }

}
