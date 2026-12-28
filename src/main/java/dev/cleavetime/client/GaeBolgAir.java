package dev.cleavetime.client;

import net.minecraft.world.phys.Vec3;

import static dev.cleavetime.client.SwordLight.alpha;

/** Soft falloff for the red wind and reflected fire. All positions are relative to the eye. */
final class GaeBolgAir {
    static final Vec3 UP=new Vec3(0,1,0);
    private GaeBolgAir() {}

    static Vec3 transverse(Vec3 direction) {
        Vec3 side=direction.cross(UP);
        return side.lengthSqr()<1e-7?new Vec3(1,0,0):side.normalize();
    }

    // A tinted surround behind the much narrower additive highlight. It may be seen
    // through, but cannot turn blue sky into magenta or put light in front of a wall.
    static void wash(RitualMesh mesh,Vec3 p,double width,double height,int rgb,double strength) {
        if(strength<1 || p.lengthSqr()<.12 || width<.001 || height<.001)return;
        Vec3 side=transverse(p),up=side.cross(p).normalize();
        falloff(mesh,p,side.scale(width),up.scale(height),rgb,strength);
    }

    static void falloff(RitualMesh mesh,Vec3 p,Vec3 across,Vec3 vertical,int rgb,double strength) {
        if(strength<1)return;
        int n=alpha(strength);
        Vec3 a=p.add(across);
        for(int k=1;k<=14;k++) {
            double phi=k*Math.PI/7;
            Vec3 b=p.add(across.scale(Math.cos(phi))).add(vertical.scale(Math.sin(phi)));
            mesh.haze(p,p,b,a,rgb,n,0);
            a=b;
        }
    }

    // A sheared piece of the voxel bed. Keep six faces even for a slab whose far
    // end has nearly split off. Its broad side catches the light from below.
    static void clinker(RitualMesh m,Vec3 p,Vec3 direction,double width,double turn,double life,boolean lit) {
        if(width<.004 || life<.015 || p.lengthSqr()<.27)return;
        Vec3 side=transverse(direction);
        Vec3 vertical=side.cross(direction).normalize();
        Vec3 run=direction.scale(Math.cos(turn)).add(vertical.scale(Math.sin(turn)));
        double tilt=turn*.61;
        Vec3 normal=side.cross(run);
        Vec3 across=side.scale(Math.cos(tilt)).add(normal.scale(Math.sin(tilt)));
        double cut=.5+.5*Math.sin(13.8*direction.x+27.1*direction.z);
        Vec3 w=across.scale((.38+.29*cut)*width),h=across.cross(run).scale((.55-.29*cut)*width);
        Vec3 a=p.subtract(run.scale(.75*width));
        Vec3 b=p.add(run.scale(.66*width)).add(w.scale(.26));
        Vec3 bl=a.subtract(w).subtract(h),br=a.add(w).subtract(h);
        Vec3 tl=a.subtract(w).add(h.scale(.82)),tr=a.add(w).add(h);
        Vec3 fw=w.scale(.33+.56*cut),fh=h.scale(1.18-.67*cut);
        Vec3 l=b.subtract(fw).subtract(fh),r=b.add(fw).subtract(fh);
        Vec3 u=b.subtract(fw).add(fh),v=b.add(fw).add(fh).subtract(run.scale(width*.36*cut));
        int ink=alpha(255*life);
        m.quad(tl,tr,v,u,lit?0x863f2a:0x514043,ink);
        m.quad(bl,br,r,l,0x251a21,ink);
        m.quad(l,r,v,u,lit?0xd86b38:0x463337,ink);
        m.quad(bl,br,tr,tl,0x201b26,ink);
        m.quad(tl,bl,l,u,lit?0x46222a:0x322a2f,ink);
        m.quad(tr,br,r,v,lit?0x5d271c:0x39282f,ink);
    }
}
