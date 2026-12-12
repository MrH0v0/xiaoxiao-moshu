package dev.cleavetime.ea;

import dev.cleavetime.sword.SwordExcavation;
import dev.cleavetime.sword.SwordForm;
import dev.cleavetime.world.LoadedBlockView;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.PriorityQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Follow the connected surface outwards from the puncture. One shoulder drops farther
 * than the other and the original branching axial cut continues through the pressure basin. */
final class EaPlateRupture {
    private record Piece(ChunkPos chunk, ArrayDeque<BlockPos> entries, double distance) {}
    private record Face(BlockPos top, int depth, BlockState material) {}
    private final BlockPos seed;
    private final Vec3 forward, side;
    private final double radius, rear, depth;
    // Only the central tear and the two diverging splits move with the light.
    // Keep the untouched neighbours as seeds for the slower shoulder collapse.
    private final ArrayDeque<BlockPos> shoulders = new ArrayDeque<>();
    private boolean collapsing;
    private final LongOpenHashSet surveyed = new LongOpenHashSet();
    private final LongOpenHashSet approached = new LongOpenHashSet();
    private long firstAdvanceTick = Long.MIN_VALUE;
    private final Long2ObjectOpenHashMap<Piece> queued = new Long2ObjectOpenHashMap<>();
    private final PriorityQueue<Piece> wave = new PriorityQueue<>(Comparator.comparingDouble(Piece::distance)
            .thenComparingLong(p -> p.chunk.toLong()));

    static double radius(double power) {
        return SwordForm.MORGAN.blastRadius * SwordForm.MAX_POWER
                * (Math.clamp(power,1,SwordForm.MAX_POWER)-1)/(SwordForm.MAX_POWER-1);
    }

    EaPlateRupture(BlockPos seed, Vec3 heading, Vec3 origin, Vec3 axis, double power) {
        this.seed=seed;
        forward=heading;
        side=EaRift.side(heading);
        radius=radius(power);
        depth=SwordForm.MORGAN.blastDepth*Math.sqrt(power);
        double run=origin.subtract(Vec3.atCenterOf(seed)).horizontalDistance();
        double downward=Math.clamp((-axis.y-.39)/.45,0,1);
        double runway=Math.min(.76*radius,Math.max(.20*run,run-2.6));
        rear=runway+(.76*radius-runway)*downward;
        offer(seed);
    }

    boolean finished() { return wave.isEmpty() && shoulders.isEmpty(); }

    private void offer(BlockPos from) {
        int x=from.getX(), z=from.getZ();
        if (surveyed.contains(ChunkPos.asLong(x,z)) || !approached.add(from.asLong())) return;
        if (!collapsing) {
            double dx=x-seed.getX(), dz=z-seed.getZ();
            if (tear(dx*forward.x+dz*forward.z,dx*side.x+dz*side.z)<=0) {
                shoulders.addLast(from);
                return;
            }
        }
        enqueue(from);
    }

    private void enqueue(BlockPos from) {
        int x=from.getX(), z=from.getZ();
        long key=ChunkPos.asLong(x>>4,z>>4);
        Piece piece=queued.get(key);
        if (piece==null) {
            var chunk=new ChunkPos(x>>4,z>>4);
            double dx=chunk.getMiddleBlockX()-seed.getX(), dz=chunk.getMiddleBlockZ()-seed.getZ();
            // Start at the puncture and unzip first along the strike. Expanding
            // rings used to erase both banks before the fissure could be seen.
            double axial=dx*forward.x+dz*forward.z, offset=dx*side.x+dz*side.z;
            piece=new Piece(chunk,new ArrayDeque<>(),axial*axial*(axial<0 ? 1.65 : .52)+offset*offset*1.17);
            queued.put(key,piece);
            wave.add(piece);
        }
        piece.entries.addLast(from);
    }

    void advance(LoadedBlockView view, ServerPlayer caster, EaFaultTerrain fault) {
        long now = view.level().getGameTime();
        if (firstAdvanceTick == Long.MIN_VALUE) firstAdvanceTick = now;
        long age=now-firstAdvanceTick;
        if (age<3) return;
        // Give the split a chance to reach both flanks before unseating the
        // sides. No stale surface is written: cut() resamples every entry.
        // At high charge the first branch can reach the edge of the loaded
        // landscape long before the light fades. Release the second wave with
        // the returning pressure, letting the newly exposed cliffs settle.
        if (!collapsing && radius>90 && age<EaRift.FEED_TICKS+5) {
            if (wave.isEmpty() || age%3==0) return;
        } else if (!collapsing && (age>=EaRift.FEED_TICKS+5 || wave.isEmpty())) {
            collapsing=true;
            while (!shoulders.isEmpty()) enqueue(shoulders.removeFirst());
        }
        int pieces=age<EaRift.FEED_TICKS+23 ? 1 : age<EaRift.FEED_TICKS+75 ? 2 : 3;
        long start=System.nanoTime();
        for (int i=0;i<pieces && !wave.isEmpty();i++) {
            Piece piece=wave.remove();
            var chunk=view.level().getChunkSource().getChunkNow(piece.chunk.x,piece.chunk.z);
            // Keep this piece in the index while surveying: newly reached columns in the
            // same chunk join this flood and the client receives a single lighting update.
            if (chunk!=null) cut(view,caster,fault,piece,chunk);
            queued.remove(piece.chunk.toLong());
            if (System.nanoTime()-start>=7_000_000L) break;
        }
    }

    // A positive value belongs to the opening wave. Each fork starts inside
    // the trunk, then cuts out across a still intact ridge and narrows to a tip.
    double tear(double along,double across) {
        double span=Math.min(1.,radius/180.);
        double twist=span*(4.3*Math.sin(.077*along)+1.9*Math.sin(.196*along)+.98*Math.sin(.51*along));
        double flank=across-twist;
        double growth=Math.clamp((along+Math.min(31.,rear))/(8+17*span),0,1);
        double end=Math.min(radius*.84+25,91+7*Math.sin(.15*across)+3*Math.sin(.41*across));
        double taper=Math.clamp((end-along)/(15+radius*.069),0,1);
        double width=(3.3+radius*(.111+.018*Math.sin(.089*along)+.012*Math.sin(.24*along)))
                *growth*taper;
        double core=1-Math.abs(flank)/Math.max(.1,width*(flank<0?.94:1.17));
        if (width<=0) core=-1;
        if (along<0) return core;
        double branch=Math.max(fork(along,flank,-1,.016,.328),fork(along,flank,1,.089,.359));
        return Math.max(core,.88*branch);
    }

    private double fork(double along,double across,int sign,double start,double end) {
        double t=(along/radius-start)/(end-start);
        if (t<=0 || t>=1) return -1;
        double lip=radius*(.036+.345*t+.021*Math.sin(10*t)+.012*Math.sin(26*t));
        double width=1+radius*(.015+.048*Math.sin(Math.PI*t))*(1-.37*t);
        return 1-Math.abs(across*sign-lip)/width;
    }

    int layersAt(EaFaultTerrain fault, double along, double across) {
        double u=along/(along<0 ? Math.max(.25,rear) : 1.56*radius);
        double y=across/radius;
        double vertical=fault.axialDepth(along,across);
        // Oblique, intersecting fracture planes leave spurs and slip faces
        // instead of a series of concentric height contours.
        double tooth=.051*Math.sin(.094*along+.069*across)+.022*Math.sin(.202*across-.131*along)
                +.009*Math.sin(.58*across+.37*along);
        double span=(y-.083*u)/(1.02+tooth+.043*Math.sin(.049*along));
        double rest=1-u*u-span*span;
        if(rest<=0) return (int) Math.ceil(vertical);
        double ridge=across+.32*along+2.4*Math.sin(.12*along);
        double plane=along-.66*across-2.1*Math.sin(.18*across);
        double plates=Math.min(Math.abs(Math.sin(.042*ridge)),Math.abs(Math.sin(.066*plane)));
        double slip=Math.atan(8*Math.sin(.042*ridge))*Math.signum(Math.sin(.022*plane))*.125;
        double body=depth*Math.pow(rest,.58)*(.96+.63*plates+slip+.34*y+.72*tooth);
        double fracture=tear(along,across);
        double cut=Math.max(0,fracture);
        double groove=depth*(.32+.73*Math.sqrt(cut))*Math.min(1,7*cut);
        // Broad talus faces meet the cuts on either side of the deeper spine.
        // Bring the main bed up beneath the broken lip so the edge has no
        // vertical wall extending the full depth of the pressure basin.
        double shoulder=Math.min(1,Math.abs(fracture)*1.54);
        body*=.34+.66*Math.sqrt(shoulder);
        // Let high charge break the broad shoulders as well. Taper that
        // displacement to zero at the perimeter, preserving the fault scar.
        body+=.43*depth*Math.sqrt(rest)*Math.min(1,radius/180.);
        return (int)Math.ceil(body+Math.max(.91*vertical,groove)*Math.min(1,rest*4));
    }

    // Find fluid surfaces in the neighbouring apron once per chunk, never
    // force-loading a neighbour. Preserve the water and grade its supporting
    // bank instead of leaving a one-block aqueduct above the ravine.
    private static int[] shoreDistance(LoadedBlockView view,ChunkPos chunk) {
        final int pad=19, size=16+2*pad;
        int[] field=null;
        var probe=new BlockPos.MutableBlockPos();
        for(int z=0;z<size;z++) {
            int bz=chunk.getMinBlockZ()+z-pad;
            for(int x=0;x<size;x++) {
                int bx=chunk.getMinBlockX()+x-pad;
                var near=view.chunk(probe.set(bx,0,bz));
                if (near==null) continue;
                int height=near.getHeight(Heightmap.Types.WORLD_SURFACE,bx,bz);
                if (height<view.getMinBuildHeight() ||
                        near.getFluidState(probe.set(bx,height,bz)).isEmpty()) continue;
                if (field==null) {
                    field=new int[size*size];
                    java.util.Arrays.fill(field,pad+1);
                }
                field[z*size+x]=0;
            }
        }
        if (field==null) return null;
        for(int i=0;i<field.length;i++) {
            if (i>=size) field[i]=Math.min(field[i],1+field[i-size]);
            if (i%size>0) field[i]=Math.min(field[i],1+field[i-1]);
        }
        for(int i=field.length-1;i>=0;i--) {
            if (i+size<field.length) field[i]=Math.min(field[i],1+field[i+size]);
            if (i%size<size-1) field[i]=Math.min(field[i],1+field[i+1]);
        }
        int[] result=new int[256];
        for(int z=0;z<16;z++) System.arraycopy(field,(z+pad)*size+pad,result,z*16,16);
        return result;
    }

    private void cut(LoadedBlockView view, ServerPlayer caster, EaFaultTerrain fault, Piece piece, LevelChunk chunk) {
        var edit=new SwordExcavation(chunk);
        var faces=new ArrayList<Face>(256);
        int[] shore=null;
        boolean checkedShore=false;
        var probe=new BlockPos.MutableBlockPos();
        while (!piece.entries.isEmpty()) {
            BlockPos from=piece.entries.removeFirst();
            int x=from.getX(), z=from.getZ();
            long key=ChunkPos.asLong(x,z);
            if (surveyed.contains(key)) continue;
            double dx=x-seed.getX(), dz=z-seed.getZ();
            double along=dx*forward.x+dz*forward.z, across=dx*side.x+dz*side.z;
            int layers=layersAt(fault,along,across);
            if (layers<=0) continue;
            BlockPos top=fault.originalSurface(view,from);
            if (top==null || !EaScar.canWrite(view,caster,top)) continue;
            if (!checkedShore) {
                shore=shoreDistance(view,piece.chunk);
                checkedShore=true;
            }
            if (shore!=null) {
                int d=shore[(z&15)*16+(x&15)];
                if (d<=19) layers=Math.min(layers,1+d+(d*d)/4);
            }
            int bottom=Math.max(view.getMinBuildHeight(),top.getY()-layers+1);
            BlockState material=null;
            int y=top.getY();
            for (;y>=bottom;y--) {
                probe.set(x,y,z);
                var state=chunk.getBlockState(probe);
                if (state.isAir() && fault.removedByRay(probe)) continue;
                if (!EaScar.faultMaterial(state) || state.hasBlockEntity() || !state.getFluidState().isEmpty()
                        || state.getDestroySpeed(view,probe)<0 || !view.level().mayInteract(caster,probe)) break;
                if (material==null) material=state;
            }
            if (y==top.getY()) continue;
            surveyed.add(key);
            for (var direction : Direction.Plane.HORIZONTAL) offer(top.relative(direction));
            if (material==null) continue;
            edit.column(x,z,y+1,top.getY());
            faces.add(new Face(top,top.getY()-y,material));
        }
        if (faces.isEmpty()) return;
        edit.apply(caster);
        Face first=null,last=null;
        double low=Double.POSITIVE_INFINITY, high=Double.NEGATIVE_INFINITY;
        for (var face : faces) {
            if (!chunk.getBlockState(face.top).isAir()) continue;
            fault.checkTree(view,face.top.above());
            double along=face.top.getX()*forward.x+face.top.getZ()*forward.z;
            if (along<low) { low=along; first=face; }
            if (along>high) { high=along; last=face; }
        }
        if (high-low<3 || faces.size()<16) return;
        // Only the arc actually cleared in this piece gets a travelling lip.
        Vec3 start=Vec3.atBottomCenterOf(first.top).add(0,1,0), end=Vec3.atBottomCenterOf(last.top).add(0,1,0);
        float width=(float)Math.clamp(.46*faces.size()/Math.max(1,start.distanceTo(end)),1,9);
        new EaFault(start,end,view.level().getGameTime(),width,width,
                Math.min(first.depth,last.depth),first.material).broadcast(view.level());
    }
}
