package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.ea.EaFault;
import dev.cleavetime.ea.EaImpact;
import dev.cleavetime.ea.EaRift;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.FastColor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One station of the actual excavation, relative to the eye. The animation clock travels with the cut. */
record EaWorldFault(Vec3 start, Vec3 end, Vec3 bank, double left, double right,
                    double age, double seed, double distance, int surface) {
    static final int MAX_VISIBLE = 32;
    private static final Vec3 UP = new Vec3(0, 1, 0);

    static List<EaWorldFault> visible(ClientLevel level, List<EaFault> faults, Vec3 eye, Frustum frustum, double now) {
        if (faults.isEmpty()) return List.of();
        var visible = new ArrayList<EaWorldFault>(Math.min(MAX_VISIBLE, faults.size()));
        for (EaFault fault : faults) {
            double age = now - fault.started();
            if (age < 0 || age >= EaFault.LIFETIME) continue;
            Vec3 delta = fault.end().subtract(fault.start()).multiply(1, 0, 1);
            if (delta.lengthSqr() < .01) continue;
            double width = Math.max(fault.leftWidth(), fault.rightWidth());
            double distance = eye.distanceTo(fault.start().lerp(fault.end(), .5));
            if (distance > 180 + width || !frustum.isVisible(new AABB(fault.start(), fault.end())
                    .inflate(2.0 * width + 11, 1.9 * fault.depth() + 8, 2.0 * width + 11))) continue;
            Vec3 forward = delta.normalize();
            BlockPos pos = BlockPos.containing(fault.start());
            long hash = (pos.asLong() ^ Long.rotateLeft(pos.asLong(), 25)) * 0x9e3779b97f4a7c15L;
            int surface = fault.material().getMapColor(level, pos).col;
            visible.add(new EaWorldFault(fault.start().subtract(eye), fault.end().subtract(eye),
                    EaRift.side(forward), fault.leftWidth(), fault.rightWidth(),
                    age, (hash >>> 44) * (1. / 1048576), distance, surface == 0 ? 0x89745a : surface));
        }
        if (visible.size() > MAX_VISIBLE) {
            // Keep new impacts among simultaneous casts; distant settled dust yields first.
            visible.sort(Comparator.comparingDouble(s -> s.distance + Math.max(0, s.age - 12) * 1.7));
            visible.subList(MAX_VISIBLE, visible.size()).clear();
        }
        visible.sort(Comparator.comparingDouble(EaWorldFault::distance).reversed());
        return visible;
    }

    // The particle budget favours the viewer. Freshly exposed walls can be at
    // the opposite end of the cut, so use the untrimmed events, newest first.
    // Only cover loaded solid faces, inset behind the textured terrain until
    // the vanilla section mesh is ready.
    static void exposedEdges(VertexConsumer out, ClientLevel level, Vec3 eye,
                             List<EaFault> opened, Frustum frustum, double now) {
        var used = new it.unimi.dsi.fastutil.longs.LongOpenHashSet(64);
        var probe = new BlockPos.MutableBlockPos();
        for (int i=opened.size()-1; i>=0 && used.size()<64; i--) {
            var f=opened.get(i);
            double age=now-f.started();
            if (age<0 || age>=EaFault.LIFETIME) continue;
            Vec3 mid=f.start().lerp(f.end(),.5);
            double distance=mid.distanceTo(eye);
            if (distance>199) continue;
            BlockPos center=BlockPos.containing(mid);
            int cx=center.getX()>>4, cz=center.getZ()>>4;
            if (!frustum.isVisible(new AABB(cx<<4,center.getY()-146,cz<<4,
                    (cx+1)<<4,center.getY()+7,(cz+1)<<4))) continue;
            if (!used.add(net.minecraft.world.level.ChunkPos.asLong(cx,cz))) continue;
            var inside=level.getChunkSource().getChunkNow(cx,cz);
            if (inside==null) continue;
            int top=Math.min(level.getMaxBuildHeight()-1,center.getY()+5);
            int bottom=Math.max(level.getMinBuildHeight(),center.getY()-145);
            // The bottom is also newly exposed, even if the entire section
            // above it has already disappeared. Batch runs of equal height.
            int x0=cx<<4, z0=cz<<4;
            for(int z=z0;z<z0+16;z++) {
                int first=x0, previous=Integer.MIN_VALUE;
                for(int x=x0;x<=x0+16;x++) {
                    int height=x==x0+16 ? Integer.MIN_VALUE : inside.getHeight(Heightmap.Types.WORLD_SURFACE,x,z);
                    if (height<bottom || height>=center.getY()-3 || height+1>=eye.y
                            || !inside.getBlockState(probe.set(x,height,z)).isSolidRender(level,probe))
                        height=Integer.MIN_VALUE;
                    if (height!=Integer.MIN_VALUE && (age<23 || distance>72)) {
                        // The fork can bisect a chunk. Its internal cliff is
                        // just as exposed as the four section boundaries.
                        int dx=eye.x<x+.5?1:-1, dz=eye.z<z+.5?1:-1;
                        if ((x+dx)>>4==cx) cliff(out,level,inside,probe,eye,x,z,dx,0,height+1,top,distance);
                        if ((z+dz)>>4==cz) cliff(out,level,inside,probe,eye,x,z,0,dz,height+1,top,distance);
                    }
                    if (height==previous) continue;
                    if (previous!=Integer.MIN_VALUE) {
                        double y=previous+.975-eye.y;
                        int shade=0xff51464a;
                        edge(out,first-eye.x,y,z-eye.z,shade); edge(out,x-eye.x,y,z-eye.z,shade);
                        edge(out,x-eye.x,y,z+1-eye.z,shade); edge(out,first-eye.x,y,z+1-eye.z,shade);
                    }
                    first=x;
                    previous=height;
                }
            }
            for (var face:Direction.Plane.HORIZONTAL) {
                int dx=face.getStepX(), dz=face.getStepZ();
                int x=(cx<<4)+(dx>0 ? 15 : 0), z=(cz<<4)+(dz>0 ? 15 : 0);
                if ((eye.x-x-.5)*dx+(eye.z-z-.5)*dz>.5) continue;
                var outside=level.getChunkSource().getChunkNow(cx+dx,cz+dz);
                if (outside==null) continue;
                for (int lane=0;lane<16;lane++) {
                    int bx=x+(dx==0?lane:0), bz=z+(dz==0?lane:0);
                    int floor=Math.max(bottom,inside.getHeight(Heightmap.Types.WORLD_SURFACE,bx,bz)+1);
                    cliff(out,level,outside,probe,eye,bx,bz,dx,dz,floor,top,distance);
                }
            }
        }
    }

    private static void cliff(VertexConsumer out, ClientLevel level, net.minecraft.world.level.chunk.LevelChunk rock,
                              BlockPos.MutableBlockPos probe, Vec3 eye, int bx,int bz,int dx,int dz,
                              int floor,int top,double distance) {
        int cap=Math.min(top,rock.getHeight(Heightmap.Types.WORLD_SURFACE,bx+dx,bz+dz));
        if (floor>cap) return;
        int high=cap+1;
        for (int y=cap;y>=floor-1;y--) {
            if (y>=floor && rock.getBlockState(probe.set(bx+dx,y,bz+dz)).isSolidRender(level,probe)) continue;
            if(high>y+1) {
                double inset=.009+Math.min(.09,distance*.00068);
                double px=bx+(dx>0?1:0)+dx*inset-eye.x;
                double pz=bz+(dz>0?1:0)+dz*inset-eye.z;
                double qx=px+Math.abs(dz), qz=pz+Math.abs(dx);
                int tint=dx!=0?0xff74645c:0xff615659;
                edge(out,px,high-eye.y,pz,tint); edge(out,qx,high-eye.y,qz,tint);
                edge(out,qx,y+1-eye.y,qz,0xff312d39); edge(out,px,y+1-eye.y,pz,0xff312d39);
            }
            high=y;
        }
    }

    private static void edge(VertexConsumer out,double x,double y,double z,int color) {
        out.addVertex((float)x,(float)y,(float)z).setColor(color);
    }

    Vec3 center() { return start.lerp(end, .5); }
    // Dust is emitted by a measured break, not by the projected ray. Unlike
    // the low ground haze, this cloud keeps its momentum after the lip gives way.
    private void plume(VertexConsumer out) {
        double width=Math.max(left,right);
        if(width<1.25 || age<=0 || age>48 || distance<3.) return;
        double size=Math.min(1.,width/5.4);
        for(int i=0;i<3;i++) {
            double phase=(seed+.38197*i)%1.;
            double t=(age-3.2*i)/(32.+9.*phase);
            if(t<=0 || t>=1.) continue;
            Vec3 away=bank.scale(phase<.5 ? -1 : 1);
            double travel=1.-Math.exp(-3.*t);
            Vec3 origin=start.lerp(end,(i+.12+.73*phase)/3.);
            Vec3 core=origin.add(away.scale(size*(1.+(4.+9.*phase)*travel)))
                    .add(0,size*(1.7+8.*phase)*travel-.40,0);
            double w=size*(1.6+3.1*phase+4.4*travel), h=w*(.64+.48*phase);
            Vec3 side=EaRift.side(core.normalize()).scale(w);
            Vec3 crest=core.add(away.scale(w*.44)).add(0,h,0);
            Vec3 base=core.add(0,-h,0);
            double opacity=(.52+.30*size)*smooth(t/.15)*(1.-smooth((t-.36)/.64))
                    *smooth((core.length()-w)/5.);
            int shade=FastColor.ARGB32.lerp(.86f,surface,0x392632);
            int lit=FastColor.ARGB32.lerp((float)smooth(t),0xffca84,0x958493);
            double u=2.+2.*Math.floor(phase*40);
            vert(out,base.subtract(side),u,0,shade,opacity);
            vert(out,base.add(side),u+1,0,shade,opacity);
            vert(out,crest.add(side),u+1,1,lit,opacity);
            vert(out,crest.subtract(side),u,1,lit,opacity);
        }
    }

    void dust(VertexConsumer out, ClientLevel level, Vec3 eye) {
        plume(out);
        if (age <= 2 || age >= 32) return;
        double t = (age - 2) / 30;
        double offset = seed < .5 ? -left : right;
        Vec3 lip = start.lerp(end, .18 + .64 * seed).add(eye).add(bank.scale(offset * (.96 + .23 * t)));
        Vec3 ground = groundAt(level, lip);
        // A cleared column has no lip here anymore. Do not leave dust at its old height.
        if (ground == null || Math.abs(ground.y - lip.y) > 1.5) return;
        BlockPos support = BlockPos.containing(ground).below();
        var state = level.getBlockState(support);
        if (!state.getFluidState().isEmpty() || !state.isFaceSturdy(level, support, Direction.UP)) return;
        Vec3 base = ground.subtract(eye);
        double width = (.43 + .38 * seed) * (.62 + .70 * t);
        Vec3 tangent = EaRift.side(base.normalize()).scale(width);
        Vec3 high = base.add(0, .36 + .60 * t, 0);
        int tint = FastColor.ARGB32.lerp(.83f, surface, 0x997c67);
        double opacity = .45 * smooth(t / .13) * (1 - smooth((t - .22) / .78));
        vert(out, base.subtract(tangent), 0, 0, tint, opacity);
        vert(out, base.add(tangent), 1, 0, tint, opacity);
        vert(out, high.add(tangent), 1, 1, tint, opacity);
        vert(out, high.subtract(tangent), 0, 1, tint, opacity);
    }

    /** One contact flash and its low outward pressure edge, on the first measured material hit only. */
    static void strike(VertexConsumer out, ClientLevel level, EaImpact hit, Vec3 eye, double age) {
        Vec3 ground = Vec3.atBottomCenterOf(hit.source()).add(0, 1.03, 0);
        Vec3 ahead = new Vec3(Math.cos(hit.heading()), 0, Math.sin(hit.heading()));
        Vec3 side = EaRift.side(ahead);
        double stored=dev.cleavetime.ea.EaCast.overdrive(hit.power());
        double line = smooth((age + .45) / 1.2) * (1 - smooth((age - 4) / 7));
        if (line > .01) {
            double reach = .35 + (43 + 66*stored) * smooth(age / (8.2+2*stored));
            // The first blade of light contacts the real bank. It widens sideways several ticks
            // before the lower, slower dust front has reached the same spot.
            for (int i = 0; i < 18; i++) {
                double x = (i - 9) / 9., y = (i - 8) / 9.;
                Vec3 a = groundAt(level, ground.add(side.scale(x * reach)).add(ahead.scale(x*x * 2.8)));
                Vec3 b = groundAt(level, ground.add(side.scale(y * reach)).add(ahead.scale(y*y * 2.8)));
                if (a == null || b == null || Math.abs(a.y - b.y) > 3.) continue;
                a = a.subtract(eye);
                b = b.subtract(eye);
                double wa = 1 - smooth((Math.abs(x) - .64) / .36), wb = 1 - smooth((Math.abs(y) - .64) / .36);
                for (int pass = 0; pass < 2; pass++) {
                    Vec3 n = UP.scale(pass == 0 ? .68 : .16);
                    int color = pass == 0 ? 0xff942e : 0xfff3b7;
                    vert(out, a.subtract(n.scale(wa)), 0, 8, color, line * wa * .38);
                    vert(out, b.subtract(n.scale(wb)), 1, 8, color, line * wb * .38);
                    vert(out, b.add(n.scale(wb)), 1, 9, color, line * wb);
                    vert(out, a.add(n.scale(wa)), 0, 9, color, line * wa);
                }
            }
        }
        double t = age - 2.5;
        if (t <= 0 || t >= 31.) return;
        double power = smooth(t / 3.1) * (1 - smooth((t - 13) / 18));
        double radius = 1.8 + (39 + 62*stored) * (1 - Math.exp(-.050 * t));
        int samples=40;
        Vec3[] foot=new Vec3[samples+1], directions=new Vec3[samples+1];
        int[] color={0x553337,0xc97946,0xffca81,0xab9192};
        double[] density={0,.35,.57,0};
        for (int wing = -1; wing <= 1; wing += 2) {
            Vec3[] prev = new Vec3[4], next = new Vec3[4];
            double pa = 0;
            for (int i=0;i<=samples;i++) {
                double angle = ((double)i/samples - .5) * 2.65;
                Vec3 radial = side.scale(wing * Math.cos(angle)).add(ahead.scale(.61 * Math.sin(angle)));
                double lobe = .88 + .14 * Math.sin(2. * angle + .26 * wing)
                        + .055 * Math.sin(7 * angle + .13 * age);
                foot[i]=groundAt(level,ground.add(radial.scale(radius*lobe)));
                directions[i]=radial;
            }
            for (int i=0;i<=samples;i++) {
                if(foot[i]==null) { prev[0]=null; continue; }
                Vec3 pos=foot[i].subtract(eye), radial=directions[i];
                double f=(double)i/samples, angle=(f-.5)*2.65;
                double bank = smooth(f / .20) * (1 - smooth((f - .78) / .22));
                // A tower, treetop or newly opened cliff breaks the rolling front.
                // Feather both sides of the break before the missing strip.
                if(i>0 && i<samples) {
                    bank*=support(foot[i],foot[i-1])*support(foot[i],foot[i+1]);
                }
                double h = (1.1 + (3.6+4.1*stored)*bank)*(.86+.14*Math.sin(5*angle+.15*age));
                double curl=smooth(t/7.)*(1-smooth((t-13)/15.));
                next[0] = pos.subtract(radial.scale(4.9+.20*t)).add(0, .08, 0);
                next[1] = pos.subtract(radial.scale(2.2)).add(0, h*.38, 0);
                next[2] = pos.add(radial.scale(1.6*curl)).add(0, h*.70, 0);
                next[3] = pos.subtract(radial.scale(.60)).add(0, h*1.22, 0);
                if (prev[0] != null && Math.abs(prev[0].y - next[0].y) <= 3.) {
                    for (int k = 0; k < 3; k++) {
                        vert(out, prev[k], (i-1)*.74-t*.19, 14 + k/3., color[k], density[k]*pa*power);
                        vert(out, next[k], i*.74-t*.19, 14 + k/3., color[k], density[k]*bank*power);
                        vert(out, next[k+1], i*.74-t*.19, 14 + (k+1)/3., color[k+1], density[k+1]*bank*power);
                        vert(out, prev[k+1], (i-1)*.74-t*.19, 14 + (k+1)/3., color[k+1], density[k+1]*pa*power);
                    }
                }
                Vec3[] swap = prev; prev = next; next = swap; pa = bank;
            }
        }
    }

    private static double support(Vec3 here, Vec3 neighbor) {
        return neighbor==null ? 0 : 1-smooth((Math.abs(here.y-neighbor.y)-1.)/2.);
    }

    private static Vec3 groundAt(ClientLevel level, Vec3 p) {
        BlockPos pos = BlockPos.containing(p);
        if (!level.hasChunkAt(pos)) return null;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ());
        return y > level.getMinBuildHeight() ? new Vec3(p.x, y + .08, p.z) : null;
    }


    private static void vert(VertexConsumer out, Vec3 p, double u, double v, int rgb, double a) {
        out.addVertex((float) p.x, (float) p.y, (float) p.z).setUv((float) u, (float) v)
                .setColor(rgb & 0xffffff | (int) (255 * Math.clamp(a, 0, 1)) << 24);
    }

    private static double smooth(double x) {
        double t = Math.clamp(x, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
