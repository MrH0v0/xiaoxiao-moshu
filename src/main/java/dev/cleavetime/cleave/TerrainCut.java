package dev.cleavetime.cleave;

import dev.cleavetime.world.TerrainDestruction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.*;

public final class TerrainCut {
    static final int MAX_OPENING = 384;
    private static final double EPS = 1e-7;
    private final ServerLevel level;
    private final Vec3 eye;
    private final Vec3 normal;
    private final int range;
    private final Map<BlockPos,List<Integer>> visible=new HashMap<>();

    TerrainCut(ServerLevel level, Vec3 eye, Vec3 normal,int range) {
        this.level=level;
        this.eye=eye;
        this.normal=normal;
        this.range=range;
    }

    static final class Wound {
        final BlockPos firstStrip;
        final List<List<List<BlockPos>>> phases;
        final Map<BlockPos,BlockState> opened=new LinkedHashMap<>();
        Wound(List<List<BlockPos>> face,List<List<BlockPos>> depth,List<List<BlockPos>> other,BlockPos firstStrip) {
            this.firstStrip=firstStrip;
            phases=List.of(face,depth,other);
        }
    }

    int width(Vec3 offset,double distanceSquared) {
        double fraction=Math.min(1,Math.sqrt(distanceSquared)/range);
        // A small continuous radial ripple shifts the two quantization boundaries.
        Vec3 projected=offset.subtract(normal.scale(offset.dot(normal)));
        double ripple=0.12*Math.sin((projected.x+projected.z+projected.y)*0.65);
        return (int)Math.round(4-2*fraction+ripple*Math.sin(Math.PI*fraction));
    }

    record Sample(Vec3 point) {}

    private static final class RayFront {
        BlockPos first;
    }

    void trace(Vec3 start,Vec3 end,Map<BlockPos,Sample> samples) {
        // Canonical traversal keeps contacts and budget ties stable when a stroke is retraced.
        if (start.x>end.x || start.x==end.x && (start.y>end.y || start.y==end.y && start.z>end.z)) {
            Vec3 temp=start; start=end; end=temp;
        }
        double arc=Math.acos(Math.clamp(start.dot(end),-1,1));
        Vec3 tangent=start.cross(end).normalize().cross(start);
        int steps=Math.max(2,2*(int)Math.ceil(arc*range));
        List<Vec3> origins=new ArrayList<>(TRACE_LAYERS.length);
        for (int layer : TRACE_LAYERS) origins.add(eye.add(normal.scale(layer*0.5)));
        for (int i=0;i<=steps;i++) {
            double angle=arc*i/steps;
            Vec3 ray=start.scale(Math.cos(angle)).add(tangent.scale(Math.sin(angle)));
            Vec3 reach=ray.scale(range);
            for (Vec3 origin : origins) {
                RayFront front=new RayFront();
                BlockGetter.traverseBlocks(origin,origin.add(reach),front,(track,p) -> {
                    if (!level.hasChunkAt(p)) return Boolean.TRUE;
                    if (level.isOutsideBuildHeight(p)) return null;
                    if (samples.containsKey(p)) {
                        if (track.first==null && Double.isFinite(entryDistance(p,origin,ray,range)))
                            track.first=p.immutable();
                        return null;
                    }
                    BlockState state=level.getBlockState(p);
                    if (!carvable(level,p,state)) return null;
                    Vec3 offset=Vec3.atCenterOf(p).subtract(eye);
                    double distanceSquared=offset.lengthSqr();
                    if (distanceSquared>range*range) return null;
                    double signed=offset.dot(normal);
                    double half=width(offset,distanceSquared)*0.5;
                    if (signed<=-half+EPS || signed>half+EPS) return null;
                    if (outsideSurfaceStroke(p,offset,ray,half)) return null;
                    double entry=entryDistance(p,origin,ray,range);
                    if (Double.isFinite(entry)) {
                        BlockPos cell=p.immutable();
                        samples.put(cell,new Sample(origin.add(ray.scale(entry))));
                        if (track.first==null) track.first=cell;
                    }
                    return null;
                },track -> Boolean.TRUE);
                // Reserve the first cuttable surface on each ray before spending the budget on depth.
                if (front.first!=null) {
                    List<Integer> angles=visible.computeIfAbsent(front.first,key -> new ArrayList<>());
                    if (angles.isEmpty() || angles.getLast()!=i) angles.add(i);
                }
            }
        }
    }

    private static final int[] TRACE_LAYERS={0,-1,1,-2,2,-3,3,-4,4};

    // On a grazing face the parallel trace layers spread out by 1/sin(incidence).
    // Measure the footprint there from the actual pen ray, including at endpoints.
    private boolean outsideSurfaceStroke(BlockPos p,Vec3 offset,Vec3 ray,double half) {
        Direction.Axis axis=Direction.getNearest(normal.x,normal.y,normal.z).getAxis();
        double travel=ray.get(axis);
        if (Math.abs(normal.get(axis))<Math.sqrt(0.5) || Math.abs(travel)<EPS) return false;
        int side=travel>0 ? -1 : 1;
        double t=(offset.get(axis)+side*0.5)/travel;
        if (t<=0) return false;
        // The centre is half a block behind the face.
        if (offset.distanceToSqr(ray.scale(t))<=half*half+0.25+EPS) return false;
        BlockPos outside=p.relative(axis,side);
        if (!level.hasChunkAt(outside) || !level.getBlockState(outside).isAir()) return false;
        // A ledge can expose both its top and its front. Keep a direct hit on
        // the front even when the ray crossed the top plane far short of it.
        double entry=entryDistance(p,eye,ray,range);
        if (Double.isFinite(entry)) {
            for (Direction.Axis other:AXES) {
                if (other==axis || Math.abs(ray.get(other))<EPS) continue;
                int facing=ray.get(other)>0 ? -1 : 1;
                if (Math.abs(offset.get(other)+facing*0.5-entry*ray.get(other))>EPS) continue;
                BlockPos neighbor=p.relative(other,facing);
                if (level.hasChunkAt(neighbor) && level.getBlockState(neighbor).isAir()) return false;
            }
        }
        return true;
    }

    private static boolean carvable(ServerLevel level,BlockPos p,BlockState state) {
        return !state.isAir() && !state.hasBlockEntity()
            && state.getDestroySpeed(level,p)>=0;
    }

    private BlockPos column(BlockPos p) {
        return switch (Direction.getNearest(normal.x,normal.y,normal.z).getAxis()) {
            case X -> new BlockPos(0,p.getY(),p.getZ());
            case Y -> new BlockPos(p.getX(),0,p.getZ());
            case Z -> new BlockPos(p.getX(),p.getY(),0);
        };
    }

    void planOpenings(Set<BlockPos> samples,Vec3 swipe,Vec3 forward,List<Wound> wounds) {
        Set<BlockPos> remaining=new LinkedHashSet<>(samples);
        while (!remaining.isEmpty()) {
            BlockPos seed=remaining.iterator().next();
            remaining.remove(seed);
            Map<BlockPos,List<BlockPos>> surface=new LinkedHashMap<>();
            ArrayDeque<BlockPos> queue=new ArrayDeque<>();
            queue.add(seed);
            while (!queue.isEmpty()) {
                BlockPos p=queue.remove();
                surface.computeIfAbsent(column(p),key -> new ArrayList<>()).add(p);
                for (BlockPos q:BlockPos.betweenClosed(p.offset(-1,-1,-1),p.offset(1,1,1)))
                    if (remaining.remove(q)) queue.add(q.immutable());
            }
            wounds.add(prioritize(surface.values(),swipe,forward));
        }
    }

    private record Strip(List<BlockPos> cells,double angle,double distance) {}
    private Wound prioritize(Collection<List<BlockPos>> columns,Vec3 swipe,Vec3 forward) {
        if (swipe.x<0 || swipe.x==0 && (swipe.y<0 || swipe.y==0 && swipe.z<0)) swipe=swipe.reverse();
        List<Strip> strips=new ArrayList<>();
        Map<Integer,Set<List<BlockPos>>> faceByAngle=new TreeMap<>();
        double min=Double.POSITIVE_INFINITY,max=Double.NEGATIVE_INFINITY;
        for (List<BlockPos> cells:columns) {
            cells.sort(BlockPos::compareTo);
            Vec3 offset=Vec3.atCenterOf(cells.getFirst()).lerp(Vec3.atCenterOf(cells.getLast()),0.5).subtract(eye);
            double angle=Math.atan2(offset.dot(swipe),offset.dot(forward));
            double depth=Math.hypot(offset.dot(swipe),offset.dot(forward));
            strips.add(new Strip(cells,angle,depth));
            min=Math.min(min,angle); max=Math.max(max,angle);
            for (BlockPos cell : cells)
                for (int index : visible.getOrDefault(cell,List.of()))
                    faceByAngle.computeIfAbsent(index,key -> new LinkedHashSet<>()).add(cells);
        }
        double middle=(min+max)*0.5;
        strips.sort(Comparator.comparingDouble((Strip strip) -> strip.distance*Math.cos(strip.angle))
            .thenComparingDouble(strip -> Math.abs(strip.angle-middle)).thenComparing(strip -> strip.cells.getFirst()));
        Set<List<BlockPos>> face=balancedFace(new ArrayList<>(faceByAngle.values()));
        List<Strip> spine=new ArrayList<>();
        List<List<BlockPos>> other=new ArrayList<>();
        for (Strip strip : strips) {
            if (face.contains(strip.cells)) continue;
            if (Math.abs(Math.sin(strip.angle-middle))*strip.distance<=0.51) spine.add(strip);
            else other.add(strip.cells);
        }
        spine.sort(Comparator.comparingDouble(Strip::distance));
        return new Wound(new ArrayList<>(face),spine.stream().map(Strip::cells).toList(),other,strips.getFirst().cells.getFirst());
    }

    // When the entire visible face exceeds the cap, keep complete strips at both
    // ends and the middle, then bisect the remaining angular intervals.
    private static Set<List<BlockPos>> balancedFace(List<Set<List<BlockPos>>> bins) {
        Set<List<BlockPos>> face=new LinkedHashSet<>();
        if (bins.isEmpty()) return face;
        int last=bins.size()-1;
        face.addAll(bins.get(last/2));
        face.addAll(bins.getFirst());
        face.addAll(bins.getLast());
        ArrayDeque<int[]> intervals=new ArrayDeque<>();
        intervals.add(new int[]{0,last/2});
        intervals.add(new int[]{last/2,last});
        while (!intervals.isEmpty()) {
            int[] span=intervals.remove();
            if (span[1]-span[0]<2) continue;
            int middle=(span[0]+span[1])/2;
            face.addAll(bins.get(middle));
            intervals.add(new int[]{span[0],middle});
            intervals.add(new int[]{middle,span[1]});
        }
        return face;
    }

    static List<Map<BlockPos,BlockState>> allocate(ServerLevel level,Vec3 eye,int range,List<Wound> wounds) {
        Set<BlockPos> allocated=new HashSet<>();
        List<Wound> ordered=new ArrayList<>(wounds);
        ordered.sort(Comparator.comparing(wound -> wound.firstStrip));
        for (int phase=0;phase<3 && allocated.size()<MAX_OPENING;phase++) {
            Map<Wound,Iterator<List<BlockPos>>> pending=new LinkedHashMap<>();
            for (Wound wound : ordered) pending.put(wound,wound.phases.get(phase).iterator());
            while (!pending.isEmpty() && allocated.size()<MAX_OPENING) {
                for (var it=pending.entrySet().iterator();it.hasNext() && allocated.size()<MAX_OPENING;) {
                    var entry=it.next();
                    Iterator<List<BlockPos>> strips=entry.getValue();
                    while (strips.hasNext()) {
                        Map<BlockPos,BlockState> eligible=new LinkedHashMap<>();
                        for (BlockPos p:strips.next()) {
                            if (allocated.contains(p) || !level.hasChunkAt(p) ||
                                level.isOutsideBuildHeight(p) || Vec3.atCenterOf(p).distanceToSqr(eye)>range*range) continue;
                            BlockState state=level.getBlockState(p);
                            if (carvable(level,p,state)) eligible.put(p,state);
                        }
                        if (eligible.isEmpty() || allocated.size()+eligible.size()>MAX_OPENING) continue;
                        entry.getKey().opened.putAll(eligible);
                        allocated.addAll(eligible.keySet());
                        break;
                    }
                    if (!strips.hasNext()) it.remove();
                }
            }
        }
        return wounds.stream().map(w -> w.opened).filter(cells -> !cells.isEmpty()).toList();
    }

    private static final Direction.Axis[] AXES=Direction.Axis.values();

    private static double entryDistance(BlockPos p,Vec3 start,Vec3 direction,double length) {
        double enter=0,exit=length;
        for (Direction.Axis axis:AXES) {
            double velocity=direction.get(axis);
            double low=p.get(axis)-start.get(axis);
            if (velocity==0) {
                if (low>0 || low+1<0) return Double.NaN;
                continue;
            }
            double a=low/velocity,b=(low+1)/velocity;
            enter=Math.max(enter,Math.min(a,b));
            exit=Math.min(exit,Math.max(a,b));
        }
        return exit-enter>1e-8 ? enter : Double.NaN;
    }

    public static void apply(ServerLevel level,Map<BlockPos,BlockState> opening) {
        apply(level,opening,false);
    }

    static void apply(ServerLevel level,Map<BlockPos,BlockState> opening,boolean cutFluid) {
        if (!TerrainDestruction.allowed(level)) return;
        int staged=Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
        opening.forEach((p,state) -> level.setBlock(p,cutFluid ? Blocks.AIR.defaultBlockState()
            : state.getFluidState().createLegacyBlock(),staged));
        // Let vanilla schedule falling blocks/flow and update attached blocks after the complete
        // slit exists. Other spells still release the fluid in waterlogged blocks.
        opening.forEach((p,old) -> {
            BlockState now=level.getBlockState(p);
            level.updateNeighborsAt(p,old.getBlock());
            old.updateIndirectNeighbourShapes(level,p,Block.UPDATE_CLIENTS);
            now.updateNeighbourShapes(level,p,Block.UPDATE_CLIENTS);
            now.updateIndirectNeighbourShapes(level,p,Block.UPDATE_CLIENTS);
        });
    }
}
