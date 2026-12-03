package dev.cleavetime.client;

import net.minecraft.world.phys.Vec3;

/** Small solid timbers, pieces of enamel and particles, with three visible voxel faces at most. */
final class ClockVoxels {
    static void box(RitualMesh m,Vec3 center,Vec3 halfX,Vec3 halfY,Vec3 halfZ,int rgb,int alpha) {
        if (alpha<=0) return;
        face(m,center,halfX,halfY,halfZ,rgb,alpha);
        face(m,center,halfY,halfZ,halfX,rgb,alpha);
        face(m,center,halfZ,halfX,halfY,rgb,alpha);
    }

    private static void face(RitualMesh m,Vec3 center,Vec3 normal,Vec3 u,Vec3 v,int rgb,int alpha) {
        // The eye is the origin. Within this slab neither of its two outward faces is visible.
        double depth=m.fromEye(center).dot(normal), extent=normal.lengthSqr();
        if (Math.abs(depth)<=extent || extent<1e-10) return;
        Vec3 outward=depth<0 ? normal : normal.scale(-1);
        Vec3 side=center.add(outward), a=side.subtract(u), b=side.add(u);
        double light=.80+(.17*outward.y-.11*outward.x+.055*outward.z)/Math.sqrt(extent);
        int red=(int)Math.min(255,(rgb>>16&255)*light), green=(int)Math.min(255,(rgb>>8&255)*light);
        int blue=(int)Math.min(255,(rgb&255)*light);
        m.quad(a.subtract(v),b.subtract(v),b.add(v),a.add(v),red<<16|green<<8|blue,alpha);
    }

    private ClockVoxels() {}
}
