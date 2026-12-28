package dev.cleavetime.client;

import net.minecraft.world.phys.Vec3;

/** Stable sub-block layout, built once for each of the server's visible flower cells.
 * Density, pigmentation and onset are continuous across boundaries between cells. */
final class FlowerSpray {
    record Shoot(Vec3 root,Vec3 radial,double phase,double size,double lag,double sun) {}
    final Shoot[] shoots;
    final Vec3 wind,side;
    final double phase,drift,wing;
    final boolean source;

    private static double fraction(double a) { return a-Math.floor(a); }
    private static double bed(double x,double z) {
        double band=.50+.25*Math.sin(.83*x+.27*z+1.08*Math.cos(.82*z))
                +.155*Math.cos(1.16*z-.91*x)+.115*Math.cos(.26*x+1.87*z);
        return Math.clamp(band,0,1);
    }

    // A slower contour cuts grass clearings across neighbouring clusters. Sample
    // its edge again at each root, so the break never follows the block grid.
    private static double cover(double x,double z) {
        double mass=.51+.24*Math.cos(.68*x-.32*z+1.47*Math.sin(.45*z))
                +.185*Math.sin(.81*z+.47*x)+.132*Math.sin(.56*x+.78*z);
        return FlowerMotion.ease(.21,.54,mass);
    }

    FlowerSpray(int x,int z,double seed,Vec3 heading,boolean source,boolean brief,Vec3 lee,double wing) {
        wind=heading;
        this.wing=brief?0:wing;
        side=new Vec3(-wind.z,0,wind.x);
        phase=seed*2.399963229728653;
        drift=1.19*Math.sin(.88*x+.65*z)+.68*Math.sin(z*1.36-x*.41);
        this.source=source;
        double patch=bed(x,z);
        boolean heel=lee.lengthSqr()>.5;
        double density=FlowerMotion.ease(.18,.82,patch)*(.18+.82*cover(x,z));
        // Native flowers carry their own leaves. A single plant marks the
        // edge of each clearing, with a few smaller companions in denser beds.
        int count=source?5:brief?1:heel?3:1+(int)(3.18*density+.48*fraction(phase));
        shoots=new Shoot[count];
        // Each cluster has its own rotation, centre of growth and gaps. Leave the
        // caster's boots clear. No root crosses into an unapproved neighbouring block.
        double offX=.069*Math.sin(phase+.7),offZ=.078*Math.cos(phase*1.31);
        for (int i=0;i<count;i++) {
            double a=phase+2*Math.PI*i/count+.21*Math.sin(seed+3.52*i);
            Vec3 outward=FlowerGeometry.flat(a);
            double v=fraction(.61803398875*(i+1)+seed*.33591);
            double w=fraction(.754877666*(i+1)+seed*.48497);
            double r=source?.408+.059*v:count==1?.13+.14*v:.274+.134*w;
            double dx=outward.x*r+(source?0:offX),dz=outward.z*r+(source?0:offZ);
            Vec3 root=new Vec3(Math.clamp(dx,-.473,.473),.005,Math.clamp(dz,-.473,.473));
            double fill=bed(x+dx,z+dz);
            double light=Math.clamp(.16+.39*fill+.58*v-.24*w+.16*Math.cos(a*2.5),0,1);
            double size=i==0?.78+.24*v+.11*fill:.58+.26*v+.16*fill;
            if (source || heel) size*=.78+.11*w;
            double lag=source?i*1.09:drift*.84+root.dot(wind)*2.5+i*1.7+.75*Math.sin(a);
            shoots[i]=new Shoot(root,outward,a,size,lag,light);
        }
    }
}
