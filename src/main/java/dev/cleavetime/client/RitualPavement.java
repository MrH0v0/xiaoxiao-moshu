package dev.cleavetime.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** A full-size enamel clock mosaic seated on the individual block surfaces beneath it. */
final class RitualPavement {
    private static final double TAU = Math.PI * 2;
    private static final int R = 68, SIDE = 2 * R + 1;
    private static final int INK = 0x28354b, BLUE = 0x395575, GOLD = 0xf3c772, BRASS = 0xc18c4b;
    private static final int BRONZE = 0x97673f, CREAM = 0xffe6b5, BONE = 0xe9cca0, RED = 0xbd4b37;
    private static final String[] HOURS = {"XII","I","II","III","IV","V","VI","VII","VIII","IX","X","XI"};
    private static final int[] I = {7,2,2,2,2,2,7};
    private static final int[] V = {17,17,17,10,10,4,4};
    private static final int[] X = {17,17,10,4,10,17,17};

    private record TileRun(int x, int end, int z, double height, int color, double radius) {}
    private static final int[] MOSAIC = pattern();
    private static final byte[] CHAPTERS = chapters();

    private static byte[] chapters() {
        byte[] result = new byte[SIDE*SIDE];
        for (int z=-R; z<=R; z++) for (int x=-R; x<=R; x++)
            result[index(x,z)] = (byte)Math.floorMod((int)Math.round(Math.atan2(x,-z)*12/TAU),12);
        return result;
    }

    static Dial sample(ClientLevel level, Vec3 anchor) {
        return new Dial(level, anchor);
    }

    private static int[] pattern() {
        int[] colors = new int[SIDE * SIDE];
        for (int z = -R; z <= R; z++) {
            for (int x = -R; x <= R; x++) colors[index(x,z)] = pigment(x,z);
        }
        return colors;
    }

    private static int index(int x, int z) {
        return (z + R) * SIDE + x + R;
    }

    private static int pigment(int x, int z) {
        double r = Math.hypot(x,z);
        if (r > R) return 0;
        double turn = Math.atan2(x,-z) / TAU;
        int hour = (int)Math.round(turn * 12);
        double chapter = TAU * hour / 12;
        double minuteDistance = Math.abs(turn * 60 - Math.rint(turn * 60));
        double tangential = x * Math.cos(chapter) + z * Math.sin(chapter);
        double radial = x * Math.sin(chapter) - z * Math.cos(chapter);
        double offset = Math.abs(tangential);

        if (r >= 66.0) return r >= 67.0 ? GOLD : BRONZE;
        if (r >= 63.4) return minuteDistance < .17 ? GOLD : INK;
        if (r >= 57.3) {
            if (offset < 1.40 || minuteDistance < .105 && r >= 60) return INK;
            if (r < 58.1 || r > 62.7) return BRASS;
            return CREAM;
        }
        if (r >= 43.6) {
            if (offset > 11.8 || r > 55.6) return r > 56.3 ? GOLD : 0;
            if (r < 44.8 || r > 54.4 || offset > 10.9) return BRONZE;
            if (numeral(HOURS[Math.floorMod(hour,12)], tangential, radial-49.4)) return INK;
            return (hour & 1) == 0 ? CREAM : BONE;
        }
        if (r >= 39.9 && r < 41.0) return BRASS;
        if (r >= 12.6 && r <= 13.7) return GOLD;
        if (r < 6.4) return r <= 4.7 ? INK : BRASS;
        // Open foliate ornaments between the hour chapters and the inner chapter rail.
        if (r >= 29 && r < 39 && offset < (r < 34 ? .8 : (39-r)*.50+.70)) return BRASS;
        if (r >= 34 && r <= 37 && offset < 1.15) return CREAM;
        return 0;
    }

    private static boolean numeral(String word, double across, double above) {
        final double cell = 1.22;
        int width = -1;
        for (int i = 0; i < word.length(); i++) width += word.charAt(i) == 'I' ? 4 : 6;
        int column = (int)Math.floor(across / cell + width * .5);
        int row = (int)Math.floor(3.5 - above / cell);
        if (row < 0 || row >= 7 || column < 0 || column >= width) return false;
        for (int i = 0; i < word.length(); i++) {
            char c = word.charAt(i);
            int w = c == 'I' ? 3 : 5;
            if (column < w) {
                int bits = (c == 'I' ? I : c == 'V' ? V : X)[row];
                return (bits & (1 << (w-1-column))) != 0;
            }
            if (column == w) return false;
            column -= w+1;
        }
        return false;
    }

    static final class Dial {
        private final double originY;
        private final double[] heights = new double[SIDE * SIDE];
        private final List<List<TileRun>> chapters = new ArrayList<>(12);

        Dial(ClientLevel level, Vec3 anchor) {
            originY = anchor.y+TemporalEffects.SURFACE_OFFSET;
            for (int hour=0; hour<12; hour++) chapters.add(new ArrayList<>());
            int cx = (int)Math.floor(anchor.x), cz = (int)Math.floor(anchor.z);
            int seat = (int)Math.floor(anchor.y);
            var origin = level.getChunkSource().getChunkNow(cx >> 4, cz >> 4);
            boolean underground = origin != null && origin.getHeight(Heightmap.Types.MOTION_BLOCKING,cx,cz) > seat+4;
            var pos = new BlockPos.MutableBlockPos();
            for (int z = -R; z <= R; z++) {
                LevelChunk chunk = null;
                for (int x = -R; x <= R; x++) {
                    int wx = cx+x, wz = cz+z, i = index(x,z);
                    if (x == -R || (wx & 15) == 0) chunk = level.getChunkSource().getChunkNow(wx >> 4,wz >> 4);
                    heights[i] = x*x+z*z > R*R || chunk == null ? Double.NaN
                            : top(level,chunk,pos,wx,wz,seat,underground) - originY;
                }
                int x = -R;
                while (x <= R) {
                    int i = index(x,z), color = MOSAIC[i];
                    double height = heights[i];
                    int end = x+1;
                    if (color != 0 && Double.isFinite(height)) {
                        int hour=CHAPTERS[i];
                        while (end <= R && MOSAIC[index(end,z)] == color && heights[index(end,z)] == height
                                && CHAPTERS[index(end,z)] == hour) end++;
                        chapters.get(hour).add(new TileRun(x,end,z,height,color,Math.hypot((x+end-1)*.5,z)));
                    }
                    x = end;
                }
            }
        }
    }

    private static double top(ClientLevel level, LevelChunk chunk, BlockPos.MutableBlockPos pos,
                              int x, int z, int seat, boolean underground) {
        int roof = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING,x,z);
        int y = underground ? Math.min(roof,seat+3) : roof;
        if (y < seat-80 || y > seat+78) return Double.NaN;
        int floor = Math.max(level.getMinBuildHeight(),seat-80);
        boolean open = y >= roof || chunk.getBlockState(pos.set(x,y+1,z)).getCollisionShape(level,pos).isEmpty();
        for (; y >= floor; y--) {
            var state = chunk.getBlockState(pos.set(x,y,z));
            if (open) {
                var shape = state.getCollisionShape(level,pos);
                if (!shape.isEmpty()) return y + shape.max(Direction.Axis.Y);
                var fluid = state.getFluidState();
                if (!fluid.isEmpty()) return y + fluid.getHeight(level,pos);
            }
            open = state.getCollisionShape(level,pos).isEmpty();
        }
        return Double.NaN;
    }

    static void draw(RitualMesh mesh, RitualFrame frame, Dial dial) {
        double opening = RitualFrame.smooth(frame.progress() / .45);
        if (opening <= .002) return;
        double withdrawing = frame.cancelled() ? RitualFrame.smooth(frame.end() / .76) : 0;
        for (int hour=0; hour<12; hour++) {
            if (frame.released()) RewindFinale.chapter(mesh,frame.releaseTicks(),hour);
            for (TileRun row : dial.chapters.get(hour)) {
                double coverage = Math.clamp(opening * 1.42 - .40 * row.radius / R - withdrawing,0,1);
                if (coverage > .002) tile(mesh,dial,row.x,row.end,row.z,row.height+.075,row.color,(int)(255*coverage));
            }
        }
        if (frame.released()) RewindFinale.place(mesh,frame,RewindFinale.Body.FLOOR);
        int alpha = (int)(255 * Math.max(0, opening-withdrawing));
        if (alpha == 0) return;
        double time = RitualClockDials.train(frame);
        needle(mesh,dial,RitualClockDials.angle(time,920,5.12),33,7.5,.16,0,alpha);
        needle(mesh,dial,RitualClockDials.angle(time,206,.55),48,9,.24,1,alpha);
        needle(mesh,dial,RitualClockDials.angle(time,68,3.0),59,12.5,.33,2,alpha);
        for (int z = -3; z <= 3; z++) {
            for (int x = -3; x <= 3; x++) {
                int d = x*x+z*z;
                double h = dial.heights[index(x,z)];
                if (d <= 11 && Double.isFinite(h)) tile(mesh,dial,x,x+1,z,h+.42,d <= 3 ? CREAM : BRASS,alpha);
            }
        }
    }

    private static void needle(RitualMesh mesh, Dial dial, double angle, double length, double tail,
                               double lift, int style, int alpha) {
        double dx = Math.sin(angle), dz = -Math.cos(angle);
        double headX = dx*length, headZ = dz*length, tailX = -dx*tail, tailZ = -dz*tail;
        int minX = (int)Math.floor(Math.min(headX,tailX))-4, maxX = (int)Math.ceil(Math.max(headX,tailX))+4;
        int minZ = (int)Math.floor(Math.min(headZ,tailZ))-4, maxZ = (int)Math.ceil(Math.max(headZ,tailZ))+4;
        for (int z = minZ; z <= maxZ; z++) {
            for (int x = minX; x <= maxX; x++) {
                double along = x*dx + z*dz;
                if (along < -tail || along > length) continue;
                double side = Math.abs(x*dz-z*dx);
                double fraction = along/length;
                double width = switch (style) {
                    case 0 -> fraction < .49 ? 1.85 : Math.max(.60,3.9*(1-Math.abs(fraction-.67)/.34));
                    case 1 -> fraction < .65 ? 1.35 : Math.max(.55,2.65*(1-Math.abs(fraction-.78)/.23));
                    default -> along < -5 && along > -11 ? 1.95 : .73;
                };
                double height = dial.heights[index(x,z)];
                if (side > width || !Double.isFinite(height)) continue;
                int color = switch (style) {
                    case 0 -> side < width*.60 ? INK : GOLD;
                    case 1 -> side < width*.62 ? CREAM : BLUE;
                    default -> along > length-4 ? GOLD : RED;
                };
                tile(mesh,dial,x,x+1,z,height+lift,color,alpha);
            }
        }
    }

    private static void tile(RitualMesh m,Dial dial,int x,int end,int z,double y,int color,int alpha) {
        while (x < end) {
            int a = RewindReflection.enamel(x,z,dial.originY+y,alpha);
            int stop = x+1;
            while (stop < end && RewindReflection.enamel(stop,z,dial.originY+y,alpha) == a) stop++;
            m.quad(m.world(x-.5,y,z-.5),m.world(x-.5,y,z+.5),
                    m.world(stop-.5,y,z+.5),m.world(stop-.5,y,z-.5),color,a);
            x = stop;
        }
    }

    private RitualPavement() {}
}
