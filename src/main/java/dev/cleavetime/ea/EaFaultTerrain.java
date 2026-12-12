package dev.cleavetime.ea;

import dev.cleavetime.cleave.TerrainCut;
import dev.cleavetime.world.LoadedBlockView;
import dev.cleavetime.world.TerrainDestruction;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** An advancing fracture through the connected surface first opened by the wind. */
final class EaFaultTerrain {
    private static final int BASE_LENGTH = 104;
    private final int length;
    private final double widthScale;
    private final double depthScale;
    private static final int STEP_HEIGHT = 3;
    private final BlockPos seed;
    private final Vec3 heading;
    private final Vec3 side;
    private final Map<Long, Integer> surface = new HashMap<>();
    private record OriginalFace(BlockPos top, BlockState state) {}
    private final Map<Long, OriginalFace> rayFaces = new HashMap<>();
    private final Set<BlockPos> rayCuts = new HashSet<>();
    private final Map<BlockPos, BlockState> windLogs = new HashMap<>();
    private final ArrayDeque<BlockPos> uprooted = new ArrayDeque<>();
    private final Track[] tracks = {new Track(), new Track(), new Track()};
    private EaPlateRupture plates;
    private int station;
    private boolean firstTick = true;
    private boolean opened;

    EaFaultTerrain(BlockPos seed, Vec3 heading) {
        this(seed,heading,1,Vec3.atCenterOf(seed),new Vec3(0,-1,0));
    }

    EaFaultTerrain(BlockPos seed, Vec3 heading, double power, Vec3 origin, Vec3 axis) {
        double stored = EaCast.overdrive(power);
        this.length = BASE_LENGTH + (int)Math.round(60*stored);
        this.widthScale = 1.16 + 1.14*stored;
        this.depthScale = 1.24 + 1.16*stored;
        this.seed = seed;
        this.heading = heading;
        this.side = EaRift.side(heading);
        if (EaPlateRupture.radius(power) >= 4)
            plates = new EaPlateRupture(seed,heading,origin,axis,power);
    }

    private static long column(int x, int z) { return BlockPos.asLong(x, 0, z); }

    void rememberFace(BlockPos pos, BlockState state) {
        rayFaces.putIfAbsent(column(pos.getX(), pos.getZ()), new OriginalFace(pos, state));
    }

    void confirmRay(LoadedBlockView view, Map<BlockPos, BlockState> cuts) {
        for (var entry : cuts.entrySet()) {
            if (EaScar.faultMaterial(entry.getValue()) && view.getBlockState(entry.getKey()).isAir())
                rayCuts.add(entry.getKey());
            else if (EaFaultTree.upright(entry.getValue()) && view.getBlockState(entry.getKey()).isAir())
                windLogs.put(entry.getKey(), entry.getValue());
        }
        if (!opened && rayCuts.contains(seed)) {
            opened = true;
            surface.put(column(seed.getX(), seed.getZ()), seed.getY());
        }
    }

    boolean finished() { return !opened || (plates == null ? station > length : plates.finished()) && uprooted.isEmpty(); }

    void advance(LoadedBlockView view, ServerPlayer caster) {
        if (finished() || firstTick) {
            firstTick = false;
            return;
        }
        if (plates != null) {
            plates.advance(view,caster,this);
            if (!uprooted.isEmpty()) EaFaultTree.uproot(view,caster,uprooted.removeFirst(),windLogs);
            return;
        }
        // The initial puncture is small. Slow the front once each cross-section carries two broad banks.
        int rows = station < 20 ? 4 : 2;
        if(widthScale > 1.35) rows /= 2;
        int stop = Math.min(length + 1, station + rows);
        for (; station < stop; station++) {
            if (!TerrainDestruction.allowed(view.level()) || !caster.isAlive() || caster.serverLevel() != view.level()) break;
            openRow(view, caster);
        }
        // One certified root per turn keeps consecutive forest rows inside the surface work budget.
        if (!uprooted.isEmpty()) EaFaultTree.uproot(view, caster, uprooted.removeFirst(), windLogs);
    }

    private record Profile(double axis, double left, double right, double depth) {
        double depthAt(double across, boolean main) {
            double offset = across - axis;
            double edge = Math.abs(offset) / (offset < 0 ? left : right);
            if (edge >= 1) return 0;
            // One bank shears almost upright. The opposing plate falls away in discrete benches.
            double face = Math.pow(1 - edge, offset < 0 ? .40 : .70);
            if (main && offset > 0 && edge > .40) face = Math.floor(face * 4) / 4;
            return 1 + Math.floor((depth - 1) * face);
        }
    }

    private Profile[] profiles(int station) {
        double growth = Math.min(1, (station + 1) / 24.0) * Math.min(1, (length + 2 - station) / 22.0);
        double axis = growth * (3.1 * Math.sin(station * .094) + 1.35 * Math.sin(station * .28));
        var main = new Profile(axis, 1.25 + widthScale * growth * (10.8 + 1.2 * Math.sin(station * .16)),
                1.5 + widthScale * growth * (14.3 + 1.7 * Math.cos(station * .12)), 3 + 18 * depthScale * growth);
        return new Profile[]{main, branch(station,axis, .16, .62, -1), branch(station,axis, .39, .89, 1)};
    }

    private Profile branch(int station,double mainAxis, double start, double end, int sign) {
        double along = station/(double)length;
        if (along < start || along >= end) return null;
        double t = (along - start) / (end - start);
        double size = Math.sin(Math.PI * t);
        double offset = sign * (4 + 31 * t + 1.2 * Math.sin(8 * t));
        return new Profile(mainAxis + offset*widthScale, .75 + 3.7 * size*widthScale,
                1 + 4.4 * size*widthScale, 2 + 9 * size*depthScale);
    }

    double axialDepth(double along,double across) {
        int row = Mth.floor(along + .5);
        if (row < 0 || row > length) return 0;
        if (rowProfiles == null) rowProfiles = new Profile[length+1][];
        Profile[] banks = rowProfiles[row];
        if (banks == null) rowProfiles[row] = banks = profiles(row);
        double depth = 0;
        for (int i=0;i<banks.length;i++) if (banks[i]!=null)
            depth=Math.max(depth,banks[i].depthAt(across,i==0));
        return depth;
    }
    private Profile[][] rowProfiles;

    BlockPos originalSurface(LoadedBlockView view, BlockPos from) {
        OriginalFace original=rayFaces.get(column(from.getX(),from.getZ()));
        if (original!=null && Math.abs(original.top.getY()-from.getY())<=STEP_HEIGHT && rayCuts.contains(original.top))
            return original.top;
        return face(view,from);
    }

    boolean removedByRay(BlockPos p) { return rayCuts.contains(p); }
    void checkTree(LoadedBlockView view, BlockPos root) {
        if (EaFaultTree.upright(view.getBlockState(root)) || windLogs.containsKey(root)) uprooted.addLast(root);
    }

    private record Cell(int x, int z, double across) {}
    private record Cut(Cell cell, BlockPos top, BlockState material, int depth) {}

    private void openRow(LoadedBlockView view, ServerPlayer caster) {
        Profile[] banks = profiles(station);
        double left = banks[0].axis - banks[0].left, right = banks[0].axis + banks[0].right;
        for (var bank : banks) if (bank != null) {
            left = Math.min(left, bank.axis - bank.left);
            right = Math.max(right, bank.axis + bank.right);
        }
        List<Cell> cells = raster(left - 1, right + 1);
        // Connect the new strip to the previous intact face first. Fill outward from its centre,
        // then back across any diagonal pixels which initially had no surveyed neighbour.
        cells.sort(Comparator.comparingDouble(c -> Math.abs(c.across - banks[0].axis)));
        for (var c : cells) survey(view, c);
        for (int i = cells.size() - 1; i >= 0; i--) survey(view, cells.get(i));

        var opening = new LinkedHashMap<BlockPos, BlockState>();
        var cuts = new ArrayList<Cut>();
        for (Cell c : cells) {
            Integer y = surface.get(column(c.x, c.z));
            if (y == null) continue;
            int depth = 0;
            for (int i = 0; i < banks.length; i++)
                if (banks[i] != null) depth = Math.max(depth, (int)banks[i].depthAt(c.across, i == 0));
            if (depth == 0) continue;
            BlockPos top = new BlockPos(c.x, y, c.z);
            if (!exposed(view, top)) continue;
            BlockState material = view.getBlockState(top);
            var original = rayFaces.get(column(c.x, c.z));
            if (material.isAir() && original != null && original.top.equals(top)) material = original.state;
            int count = 0;
            for (; count < depth; count++) {
                BlockPos p = top.below(count);
                if (!EaScar.canWrite(view, caster, p)) break;
                BlockState state = view.getBlockState(p);
                if (state.isAir() && rayCuts.contains(p)) continue;
                if (!EaScar.faultMaterial(state) || state.hasBlockEntity() || !state.getFluidState().isEmpty()
                        || state.getDestroySpeed(view, p) < 0) break;
                if (material.isAir()) material = state;
                opening.put(p, state);
            }
            if (count > 0 && !material.isAir()) cuts.add(new Cut(c, top, material, count));
        }
        if (!opening.isEmpty()) TerrainCut.apply(view.level(), opening);
        cuts.removeIf(c -> !view.getBlockState(c.top).isAir() || !view.getBlockState(c.top.below(c.depth - 1)).isAir());
        for (var cut : cuts) {
            BlockPos root = cut.top.above();
            if (EaFaultTree.upright(view.getBlockState(root)) || windLogs.containsKey(root)) uprooted.addLast(root);
        }
        cuts.sort(Comparator.comparingDouble(c -> c.cell.across));
        for (int i = 0; i < banks.length; i++) {
            Profile bank = banks[i];
            boolean visible = bank != null && (i == 0 || banks[0].depthAt(bank.axis, true) == 0);
            tracks[i].append(view, visible ? measure(cuts, bank) : null);
        }
    }

    /** Project a one-block-thick perpendicular strip onto its dominant transverse coordinate.
     * Each lattice column belongs to exactly one station, including at 45 degrees. */
    private List<Cell> raster(double left, double right) {
        var result = new ArrayList<Cell>();
        boolean xForward = Math.abs(heading.x) >= Math.abs(heading.z);
        double f = xForward ? heading.x : heading.z, g = xForward ? heading.z : heading.x;
        double transverse = xForward ? side.z : side.x;
        double a = station * g + left * transverse, b = station * g + right * transverse;
        for (int minor = Mth.floor(Math.min(a, b)) - 1; minor <= Mth.ceil(Math.max(a, b)) + 1; minor++) {
            double mid = (station - minor * g) / f;
            for (int major = Mth.floor(mid) - 1; major <= Mth.ceil(mid) + 1; major++) {
                int dx = xForward ? major : minor, dz = xForward ? minor : major;
                double along = dx * heading.x + dz * heading.z;
                double across = dx * side.x + dz * side.z;
                if (Mth.floor(along + .5) == station && across >= left && across <= right)
                    result.add(new Cell(seed.getX() + dx, seed.getZ() + dz, across));
            }
        }
        return result;
    }

    private void survey(LoadedBlockView view, Cell cell) {
        long key = column(cell.x, cell.z);
        if (surface.containsKey(key)) return;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            Integer from = surface.get(column(cell.x + dx, cell.z + dz));
            if (from == null) continue;
            OriginalFace original = rayFaces.get(key);
            if (original != null && rayCuts.contains(original.top) && Math.abs(original.top.getY() - from) <= STEP_HEIGHT) {
                surface.put(key, original.top.getY());
                return;
            }
            BlockPos next = face(view, new BlockPos(cell.x, from, cell.z));
            if (next != null) {
                surface.put(key, next.getY());
                return;
            }
        }
    }

    private static BlockPos face(LoadedBlockView view, BlockPos pos) {
        if (view.chunk(pos) == null) return null;
        if (EaScar.faultMaterial(view.getBlockState(pos))) {
            for (int step = 0; step < STEP_HEIGHT && EaScar.faultMaterial(view.getBlockState(pos.above())); step++)
                pos = pos.above();
        } else {
            for (int step = 0; step < STEP_HEIGHT && cover(view, pos); step++) pos = pos.below();
        }
        return EaScar.faultMaterial(view.getBlockState(pos)) && exposed(view, pos) ? pos : null;
    }

    static boolean exposed(LoadedBlockView view, BlockPos top) { return cover(view, top.above()); }

    private static boolean cover(LoadedBlockView view, BlockPos p) {
        var state = view.getBlockState(p);
        return state.isAir() || state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES)
                || state.getFluidState().isEmpty() && state.canBeReplaced() && !state.hasBlockEntity()
                    && !EaScar.faultMaterial(state);
    }

    private record Section(Vec3 center, float left, float right, int depth, BlockState material) {}

    /** Only contiguous, confirmed air columns on the same arm count towards its reported width. */
    private Section measure(List<Cut> cuts, Profile bank) {
        int nearest = -1;
        double distance = 1.25;
        for (int i = 0; i < cuts.size(); i++) {
            double d = Math.abs(cuts.get(i).cell.across - bank.axis);
            if (d < distance) { nearest = i; distance = d; }
        }
        if (nearest < 0) return null;
        Cut mid = cuts.get(nearest);
        double left = mid.cell.across, right = left;
        for (int i = nearest - 1; i >= 0; i--) {
            double v = cuts.get(i).cell.across;
            if (left - v > 1.5 || v < bank.axis - bank.left) break;
            left = v;
        }
        for (int i = nearest + 1; i < cuts.size(); i++) {
            double v = cuts.get(i).cell.across;
            if (v - right > 1.5 || v > bank.axis + bank.right) break;
            right = v;
        }
        return new Section(Vec3.atBottomCenterOf(mid.top).add(0, 1, 0),
                (float)(mid.cell.across - left + .5), (float)(right - mid.cell.across + .5), mid.depth, mid.material);
    }

    private final class Track {
        private Section start;
        private int since;
        private float left, right;
        private int depth;

        void append(LoadedBlockView view, Section end) {
            if (end == null) { start = null; return; }
            if (start != null) {
                left = Math.min(left, end.left); right = Math.min(right, end.right); depth = Math.min(depth, end.depth);
                if (++since < 6 && station < length) return;
                Vec3 horizontal = end.center.subtract(start.center).multiply(1, 0, 1).normalize();
                float projection = (float)Math.max(0, horizontal.dot(heading));
                if (projection > 0 && TerrainDestruction.allowed(view.level()))
                    new EaFault(start.center, end.center, view.level().getGameTime(),
                            left * projection, right * projection, depth, end.material).broadcast(view.level());
            }
            start = end; since = 0; left = end.left; right = end.right; depth = end.depth;
        }
    }
}
