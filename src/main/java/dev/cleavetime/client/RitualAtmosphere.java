package dev.cleavetime.client;

import dev.cleavetime.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Air and sand connect the square on the ground to the suspended instrument. */
final class RitualAtmosphere {
    private static final double TAU = Math.PI * 2;
    private static final int AMBER = 0xffa035, GOLD = 0xffce74, PEARL = 0xfff4c6, BLUE = 0x759de4;
    private static final int[][] QUARTERS = {{1,1}, {-1,1}, {-1,-1}, {1,-1}};
    private static final double[] HAZE_RADII = {0, 24, 56, 79};
    private static final int[] HAZE_DENSITY = {139, 116, 64, 0};

    private record LitBlock(int x, double y, int z, double intensity) {}
    record Footprints(List<LitBlock> blocks, double[] springHeights, RitualPavement.Dial pavement, List<LitBlock> footlights) {}

    static Footprints terrain(ClientLevel level, Vec3 anchor, Vec3 facing) {
        int cx = (int)Math.floor(anchor.x), cz = (int)Math.floor(anchor.z);
        var blocks = new ArrayList<LitBlock>();
        double[] heights = new double[4];
        var pos = new BlockPos.MutableBlockPos();
        // Sample only loaded top faces, once per cast. This lets hills, roofs and the
        // forest canopy catch the gold light without writing to the world or its lightmap.
        for (int source = -1; source < 4; source++) {
            int sx = source < 0 ? 0 : QUARTERS[source][0]*73;
            int sz = source < 0 ? 0 : QUARTERS[source][1]*73;
            int radius = source < 0 ? 7 : 5;
            for (int dx = -radius; dx <= radius; dx++) for (int dz = -radius; dz <= radius; dz++) {
                double distance = Math.hypot(dx,dz)/radius;
                if (distance >= 1) continue;
                int x = cx+sx+dx, z = cz+sz+dz;
                var chunk = level.getChunkSource().getChunkNow(x>>4,z>>4);
                if (chunk == null) continue;
                int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING,x,z);
                double relative = y+1-anchor.y;
                if (Math.abs(relative) >= LocalTime.HALF_SIZE) continue;
                pos.set(x,y,z);
                if (!chunk.getBlockState(pos).isFaceSturdy(level,pos,Direction.UP)) continue;
                if (source >= 0 && dx == 0 && dz == 0) heights[source] = relative;
                blocks.add(new LitBlock(x-cx,relative+.018,z-cz,(1-distance)*(1-distance)));
            }
        }
        return new Footprints(blocks,heights,RitualPavement.sample(level,anchor),footlights(level,anchor,facing));
    }

    // A narrow reflection spills from each keyway onto the walkable surface around it.
    // Only sampled top faces catch light. A hill can bury a shoe instead of glowing through it.
    private static List<LitBlock> footlights(ClientLevel level,Vec3 anchor,Vec3 facing) {
        var result=new ArrayList<LitBlock>();
        var pos=new BlockPos.MutableBlockPos();
        int cx=(int)Math.floor(anchor.x), cz=(int)Math.floor(anchor.z);
        for (int i=0;i<8;i++) {
            double angle=RitualArcade.bearing(i), c=Math.cos(angle), s=Math.sin(angle);
            double dx=-facing.z*c+facing.x*s, dz=facing.x*c+facing.z*s;
            double x0=dx*(RitualArcade.FOOT_RADIUS-1.4), z0=dz*(RitualArcade.FOOT_RADIUS-1.4);
            int ix=(int)Math.floor(x0), iz=(int)Math.floor(z0);
            for(int x=ix-5;x<=ix+5;x++) for(int z=iz-5;z<=iz+5;z++) {
                double u=x-x0, v=z-z0;
                double along=(u*dx+v*dz)/4.8, across=(v*dx-u*dz)/2.9;
                double falloff=1-along*along-across*across;
                if (falloff<=0) continue;
                int wx=cx+x, wz=cz+z;
                var chunk=level.getChunkSource().getChunkNow(wx>>4,wz>>4);
                if (chunk==null) continue;
                int top=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING,wx,wz);
                double height=top+1-anchor.y;
                if (Math.abs(height)>3) continue;
                pos.set(wx,top,wz);
                if (chunk.getBlockState(pos).isFaceSturdy(level,pos,Direction.UP))
                    result.add(new LitBlock(x,height+.019,z,falloff*falloff));
            }
        }
        return result;
    }

    static void draw(RitualMesh m, RitualFrame s, ParticleStatus detail, Footprints surface) {
        double strength = RitualFrame.smooth(s.progress() / .38);
        if (s.cancelled()) strength *= 1 - RitualFrame.smooth(s.end() / .84);
        if (s.released()) strength *= (.25 + .45*RitualFrame.smooth(s.end()/.48))
                * (1-RitualFrame.smooth((s.releaseTicks()-15)/19));
        if (strength <= .001) return;
        double clock = s.time();
        int grains = switch (detail) {
            case ALL -> 44;
            case DECREASED -> 25;
            case MINIMAL -> 9;
        };
        penumbra(m, strength, grains);
        for (LitBlock block : surface.blocks) {
            double shimmer = .82 + .18*Math.sin(block.x*.75+block.z*.43-clock*.067);
            m.groundLight(block.x,block.y,block.z,AMBER,(int)(123*block.intensity*shimmer*strength));
        }
        double spill=s.released()?1+.72*(1-RitualFrame.smooth(s.end()/.56)):1;
        for (LitBlock pool : surface.footlights)
            m.groundLight(pool.x,pool.y,pool.z,0xffa54a,(int)(98*pool.intensity*strength*spill));
        for (int i = 0; i < QUARTERS.length; i++) {
            sandfall(m, s, i, clock, strength, grains, surface.springHeights[i]);
            windowLight(m,s,i,strength);
        }
    }

    private static Vec3 sky(RitualMesh m, double radius, double angle) {
        return m.world(radius * Math.cos(angle), 79.5 - radius * radius * .00136, radius * Math.sin(angle));
    }

    private static void penumbra(RitualMesh m, double strength, int grains) {
        // A local patch of indigo sky behind the crown. Its edge tapers to transparent
        // and terrain still blocks it from view. No change to the world's time or sky.
        for (int shell = 1; shell < HAZE_RADII.length; shell++) {
            double inner = HAZE_RADII[shell-1], outer = HAZE_RADII[shell];
            int inside = (int)(HAZE_DENSITY[shell-1]*strength), outside = (int)(HAZE_DENSITY[shell]*strength);
            for (int i = 0; i < 32; i++) {
                double a = TAU*i/32, b = TAU*(i+1)/32;
                m.haze(sky(m,inner,a),sky(m,inner,b),sky(m,outer,b),sky(m,outer,a),0x121335,inside,outside);
            }
        }
        for (int i = 0; i < grains; i++) {
            double angle = i * 2.39996;
            double radius = 12 + 62 * Math.sqrt(fract(i*.754877 + .34));
            Vec3 star = sky(m,radius,angle).add(0,-1.4,0);
            m.spark(star, i%7 == 0 ? .80 : .38, i%3 == 0 ? BLUE : PEARL, (int)(166*strength));
        }
    }

    private static void windowLight(RitualMesh m, RitualFrame s, int quarter, double strength) {
        // Light entering through the crown's open arches spreads and fades before
        // it reaches the lock leaves. Each shaft has a narrow source and a soft foot.
        double angle = Math.PI*.25 + quarter*Math.PI*.50;
        double intensity = strength*(.58+.42*RitualFrame.smooth((s.progress()-.42)/.50));
        for (int slit=0; slit<2; slit++) {
            double a = angle+.052*slit;
            double x = Math.cos(a), z = Math.sin(a);
            Vec3 source = m.p(x*54,72,z*54);
            Vec3 knee = m.p(x*(50-1.5*slit),55,z*(50-1.5*slit));
            Vec3 foot = m.p(x*(34-3*slit),12,z*(34-3*slit));
            double width = slit == 0 ? 8 : 3.1;
            int hue = slit == 0 ? 0xffbd68 : 0xffe3a6;
            m.shaft(source,knee,.55,width*.52,hue,(int)(108*intensity),(int)(46*intensity));
            m.shaft(knee,foot,width*.52,width*1.65,hue,(int)(46*intensity),0);
        }
    }

    private static void sandfall(RitualMesh m, RitualFrame s, int quarter, double clock, double strength, int count, double groundY) {
        int sx = QUARTERS[quarter][0], sz = QUARTERS[quarter][1];
        double edge = LocalTime.HALF_SIZE - 7;
        double reach = RitualFrame.smooth((s.progress() - .035 * (quarter % 2)) / .5);
        double y = 2 + reach * 26;
        Vec3 base = m.world(sx*edge,groundY+.32,sz*edge), crest = m.world(sx*edge,groundY+y,sz*edge);
        int power = (int)(255*strength);
        m.glow(base,crest,3.4,AMBER,(int)(54*strength));
        m.glow(base,crest,.58,GOLD,(int)(180*strength));
        m.spark(crest,1.65,PEARL,power);

        double sweep = s.released() ? 1.8 * RitualFrame.smooth(s.end()) : 0;
        double collapse = s.cancelled() ? RitualFrame.smooth(s.end()) : 0;
        for (int i = 0; i < count; i++) {
            double seed = fract(i*.618034 + quarter*.271);
            double t = fract(seed + clock*(.0025 + .0011*fract(i*.75488)) - sweep);
            if (t > reach) continue;
            double spread = (fract(i*.56984 + .31)-.5)*2;
            double sway = (fract(i*.41421 + .68)-.5)*2;
            Vec3 p = streamPoint(m,sx,sz,t,spread,sway,collapse,groundY);
            double fade = strength * Math.min(1,t*13) * Math.min(1,(1-t)*10);
            double radius = .19 + .39*fract(i*.38197+.43);
            int color = (i%7 == 2) ? BLUE : (i%4 == 0 ? PEARL : GOLD);
            if (i%5 == 0) {
                Vec3 tail = streamPoint(m,sx,sz,Math.max(0,t-.026),spread,sway,collapse,groundY);
                m.glow(tail,p,.32,color,(int)(164*fade));
                m.spark(p,radius*2.1,AMBER,(int)(76*fade));
            }
            m.spark(p,radius,color,(int)(248*fade));
        }
        // A short luminous train travels through each sand stream. Only the moving
        // head is traced, leaving clear air between the four sources and the glass.
        double head = fract(clock*.0056 + quarter*.235 - sweep);
        if (head < reach) {
            for (int j = 0; j < 6; j++) {
                double t = head-j*.017;
                if (t <= 0) break;
                Vec3 a = streamPoint(m,sx,sz,Math.max(0,t-.017),0,0,collapse,groundY);
                Vec3 b = streamPoint(m,sx,sz,t,0,0,collapse,groundY);
                m.glow(a,b,1.2-j*.12,GOLD,(int)((178-24*j)*strength));
            }
        }
    }

    private static Vec3 streamPoint(RitualMesh m, int sx, int sz, double t, double spread, double sway, double collapse, double groundY) {
        double bend = Math.sin(Math.PI*t);
        double distance = 73*(1-t) + 5*t;
        double sideways = 18*bend + spread*(.8 + 6*bend);
        double y = (groundY+2)*(1-t) + RitualFrame.GLASS_HEIGHT*t + 19*bend + sway*5*bend - 12*collapse;
        return m.world(sx*distance - sz*sideways, y, sz*distance + sx*sideways);
    }

    private static double fract(double x) { return x-Math.floor(x); }
    private RitualAtmosphere() {}
}
