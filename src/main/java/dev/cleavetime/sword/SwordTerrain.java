package dev.cleavetime.sword;

import dev.cleavetime.world.LoadedBlockView;
import dev.cleavetime.world.TerrainDestruction;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/** Advance the trench with the blade, then clear the loaded footprint of its eruption. */
final class SwordTerrain {
    private SwordTerrain() {}

    static void open(ServerPlayer caster, SwordBeam beam, double from, double to, SwordBeam.Cover tornCover) {
        if (!TerrainDestruction.allowed(caster.serverLevel())) return;
        Vec3 origin = beam.origin(), axis = beam.end().subtract(origin).normalize();
        double horizontal = axis.horizontalDistance();
        from = Math.max(from,SwordBeam.LAUNCH_CLEARANCE);
        if (horizontal < .05 || to <= from) return;
        boolean dark = beam.form() == SwordForm.MORGAN;
        double width = beam.form().pathWidth(beam.held());
        double heightScale = beam.heightScale();
        Vec3 start = origin.add(axis.scale(from)), end = origin.add(axis.scale(to));
        double halfX = width*Math.abs(axis.z)/horizontal, halfZ = width*Math.abs(axis.x)/horizontal;
        var view = new LoadedBlockView(caster.serverLevel());
        var slices = new LinkedHashMap<ChunkPos,SwordExcavation>();
        for (int x=(int)Math.floor(Math.min(start.x,end.x)-halfX); x<=Math.max(start.x,end.x)+halfX; x++) {
            for (int z=(int)Math.floor(Math.min(start.z,end.z)-halfZ); z<=Math.max(start.z,end.z)+halfZ; z++) {
                double dx=x+.5-origin.x, dz=z+.5-origin.z;
                double d=(dx*axis.x+dz*axis.z)/(horizontal*horizontal);
                if (d <= from || d > to) continue;
                double across=(dx*axis.z-dz*axis.x)/horizontal;
                double flare=.58+.42*Math.min(d/12,1);
                double irregular=.93+.07*Math.sin(.48*d+1.7*Math.signum(across));
                double edge=Math.abs(across)/(width*flare*irregular);
                if (edge >= 1) continue;
                int top=(int)Math.floor(origin.y+d*axis.y-.36);
                int surface=top;
                while (surface>=top-4 && view.getBlockState(new BlockPos(x,surface,z)).isAir()) surface--;
                double cut=heightScale*flare*(1-edge*edge);
                int depth=(int)Math.ceil((dark ? 8 : 5)*cut);
                int bottom=surface>=top-4 ? surface-depth+1 : top+1;
                int crest=top+(int)Math.ceil((dark ? 3 : 2)*cut);
                var pos = new BlockPos(x,top,z);
                var chunk = view.chunk(pos);
                if (chunk != null && view.level().mayInteract(caster,pos)) {
                    slices.computeIfAbsent(chunk.getPos(),k -> new SwordExcavation(chunk)).column(x,z,bottom,crest);
                }
            }
        }
        for (var cut : slices.values()) cut.apply(caster,tornCover);
    }

    static final class Crater {
        private final SwordBeam beam;
        private final double backX, backZ;
        private final ArrayList<ChunkPos> chunks = new ArrayList<>();
        private int next;

        Crater(ServerPlayer caster, SwordBeam beam) {
            this.beam = beam;
            Vec3 end = beam.landfall();
            double r = beam.blastRadius();
            // On a level shot the rear half of the excavation must meet the
            // trench without undermining the launch bank. Compress only this
            // half of the ellipsoid along the shot. Use the release position,
            // so walking away cannot drag the clearing boundary across chunks.
            Vec3 axis = beam.end().subtract(beam.origin());
            double run = axis.horizontalDistance();
            double rear = Math.max(run*.20,run-SwordBeam.LAUNCH_CLEARANCE);
            double scale = beam.levelStroke() && run>1e-6 && rear<r
                    ? Math.sqrt(r*r/(rear*rear)-1)/run : 0;
            backX = -axis.x*scale;
            backZ = -axis.z*scale;
            var source = caster.serverLevel().getChunkSource();
            for (int x=(int)Math.floor((end.x-r)/16); x<=(end.x+r)/16; x++) {
                for (int z=(int)Math.floor((end.z-r)/16); z<=(end.z+r)/16; z++) {
                    if (distanceSqr(x*16+8-end.x,z*16+8-end.z,8)<r*r
                            && source.getChunkNow(x,z)!=null) chunks.add(new ChunkPos(x,z));
                }
            }
            // Keep coordinates, not chunk tickets or millions of block positions.
            chunks.sort(Comparator.comparingDouble(c -> end.distanceToSqr(c.getMiddleBlockX(),end.y,c.getMiddleBlockZ())));
        }

        // Exact for a block centre, a conservative lower bound for a chunk.
        // Reject untouched chunks before requesting or scheduling any work.
        private double distanceSqr(double dx,double dz,double half) {
            double x=Math.max(0,Math.abs(dx)-half), z=Math.max(0,Math.abs(dz)-half);
            double back=Math.max(0,dx*backX+dz*backZ-half*(Math.abs(backX)+Math.abs(backZ)));
            return x*x+z*z+back*back;
        }

        boolean advance(ServerPlayer caster) {
            if (!TerrainDestruction.allowed(caster.serverLevel())) return true;
            // Bound both the serialization burst and time spent on dense structures per game tick.
            long started = System.nanoTime();
            int limit = Math.min(chunks.size(),next+12);
            while (next<limit) {
                openChunk(caster,chunks.get(next++));
                if (System.nanoTime()-started>=8_000_000L) break;
            }
            return next==chunks.size();
        }

        private void openChunk(ServerPlayer caster, ChunkPos pos) {
            var level = caster.serverLevel();
            var chunk = level.getChunkSource().getChunkNow(pos.x,pos.z);
            if (chunk==null) return;
            Vec3 end = beam.landfall();
            double r2 = beam.blastRadius()*beam.blastRadius();
            double depth = beam.blastHeight(-1), crown = beam.blastHeight(1);
            var cut = new SwordExcavation(chunk);
            for (int x = pos.getMinBlockX(); x<=pos.getMaxBlockX(); x++) {
                for (int z = pos.getMinBlockZ(); z<=pos.getMaxBlockZ(); z++) {
                    double dx = x+.5-end.x, dz = z+.5-end.z;
                    double remaining = 1-distanceSqr(dx,dz,0)/r2;
                    if (remaining<=0 || !level.mayInteract(caster,BlockPos.containing(x,end.y,z))) continue;
                    double height = Math.sqrt(remaining);
                    int bottom = (int)Math.ceil(end.y-.5-depth*height);
                    int top = (int)Math.floor(end.y-.5+crown*height);
                    cut.column(x,z,bottom,top);
                }
            }
            cut.apply(caster,null);
        }
    }
}
