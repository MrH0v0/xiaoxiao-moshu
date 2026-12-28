package dev.cleavetime.client;

import dev.cleavetime.rhongo.RhongoSignal;
import dev.cleavetime.rhongo.Rhongomyniad;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import net.minecraft.world.level.ChunkPos;

/**
 * A 468-block breach invalidates each section once per adjacent light update.
 * Adjacent packets span several frames. Let the last one build the mesh once.
 * Empty sections skip the async queue. Block data, light and collision remain server-authoritative.
 */
public final class RhongoRemesh {
    private RhongoRemesh() {}
    private static final Long2ObjectOpenHashMap<Column> marks=new Long2ObjectOpenHashMap<>();
    private static final class Column {
        int low=Integer.MAX_VALUE, high=Integer.MIN_VALUE, due, latest=tick+6;
    }
    private static ClientLevel level;
    private static int tick, until, originX, originZ, reach;
    private static boolean active;
    private static SwordBed floor;
    private static LevelChunk packet;
    // One beam can replace the same chunk several times as its front moves.
    // Retain the pre-cut heights until the last strip so a new packet cannot
    // retire the part of the bed that still belongs to a previous strip.
    private static final Long2ObjectOpenHashMap<int[]> prior=new Long2ObjectOpenHashMap<>();
    private static final int[] heights=new int[256];
    private static int followUntil;
    // A partly cut section still has a nonempty mesh. Prioritize only the
    // layers that contained the surface before the authoritative packet.
    // Keep a strict per-frame ceiling even when several chunks arrive at once.
    private static final java.util.LinkedHashSet<BlockPos> surfaces=new java.util.LinkedHashSet<>();
    private static final java.util.LinkedHashSet<BlockPos> spine=new java.util.LinkedHashSet<>();
    private static final java.util.LinkedHashSet<BlockPos> banks=new java.util.LinkedHashSet<>();
    private static double alongX,alongZ,laneX,laneZ,laneLength;
    private static BlockPos urgent, checking;
    private static boolean rendered;
    private static RenderRegionCache region;
    private static int surfaceBudget;
    private static int expire, lastPacket;
    private static boolean[] wasSolid=new boolean[0];
    private static BlockPos retiring;
    // Radius of the area lost in actual chunk replacements, in world units.
    // This only drives the secondary dust wall. It cannot predict a hit.
    private static final it.unimi.dsi.fastutil.longs.LongOpenHashSet collapsed=new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
    private static double lastRim, rim;
    static double front(long impact,float partial) {
        return impact==lastCut ? lastRim+(rim-lastRim)*Math.clamp(partial,0f,1f) : 0;
    }
    private static void resetRim() {
        collapsed.clear();
        lastRim=rim=0;
    }

    public static void before(LevelChunk chunk) {
        if (chunk.getLevel()!=level || !Minecraft.getInstance().isSameThread()) return;
        packet=null;
        if (floor==null) return;
        var pos=chunk.getPos();
        floor.invalidate(pos);
        if (!active || Math.abs(pos.x-originX)>reach || Math.abs(pos.z-originZ)>reach
                || level.getChunkSource().getChunk(pos.x,pos.z,false)!=chunk) return;
        packet=chunk;
        var sections=chunk.getSections();
        if (wasSolid.length!=sections.length) wasSolid=new boolean[sections.length];
        for (int i=0;i<sections.length;i++) wasSolid[i]=!sections[i].hasOnlyAir();
        for (int i=0;i<256;i++) heights[i]=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,i&15,i>>4);
    }

    public static void after(LevelChunk chunk) {
        if (packet!=chunk || !Minecraft.getInstance().isSameThread()) return;
        packet=null;
        int[] before=heights;
        if (tick<followUntil) {
            before=prior.computeIfAbsent(chunk.getPos().toLong(),k->heights.clone());
            for (int i=0;i<256;i++) before[i]=Math.max(before[i],heights[i]);
        }
        if (floor!=null && floor.breach(chunk,before,tick,tick<followUntil)) {
            lastPacket=tick;
            expire=tick+340;
            // A tower's base and crown disappear in one authoritative chunk update.
            // Vanilla can leave the upper mesh on screen waiting for the light queue.
            // Visit just the newly empty sections, from the skyline down. Never
            // borrow a neighbour from the toroidal ViewArea at the render limit.
            var pos=chunk.getPos();
            collapsed.add(pos.toLong());
            var renderer=Minecraft.getInstance().levelRenderer;
            int first=chunk.getMinBuildHeight()>>4;
            try {
                for (int i=wasSolid.length-1;i>=0 && emptyBudget>0 && emptyNanos<4_000_000L;i--) {
                    if (!wasSolid[i] || !chunk.getSection(i).hasOnlyAir()) continue;
                    retiring=new BlockPos(pos.x<<4,(first+i)<<4,pos.z<<4);
                    renderer.setSectionDirty(pos.x,first+i,pos.z);
                }
            } finally { retiring=null; }
            if (tick<followUntil) updateSkin(chunk,pos,before);
        }
    }

    // The flash can recut the trench before lighting settles. A stale
    // face belongs to the section that actually lost a block. Adjacent
    // sections only gain faces, so leave them on the normal dirty path.
    private static void updateSkin(LevelChunk chunk,ChunkPos pos,int[] before) {
        int low=Integer.MAX_VALUE,high=Integer.MIN_VALUE;
        boolean recut=false;
        for (int i=0;i<256;i++) {
            int top=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,i&15,i>>4);
            if (top>=heights[i]) continue;
            recut|=heights[i]<before[i];
            high=Math.max(high,heights[i]);
            low=Math.min(low,top+1);
        }
        if (low>high) return;
        int roof=high>>4,bottom=Math.max(low>>4,roof-3);
        int x=pos.x,z=pos.z;
        double cx=x*16+8-laneX,cz=z*16+8-laneZ;
        double u=alongX*cx+alongZ*cz;
        // The player also sees the far bank straight down the open bore.
        boolean main=u<=laneLength+11 && Math.abs(alongX*cz-alongZ*cx)<=11;
        for (int i=roof;i>=bottom;i--) {
            BlockPos p=new BlockPos(x<<4,i<<4,z<<4);
            if (air(chunk,p.getY())) continue;
            // Inspect the exact ViewArea slot *before* the neighbour's
            // queued light job can upload a wall that no longer exists.
            checking=p;
            rendered=false;
            try { Minecraft.getInstance().levelRenderer.setSectionDirty(x,i,z); }
            finally { checking=null; }
            if (!rendered) continue;
            if (main) spine.add(p);
            else if (recut) {
                surfaces.remove(p);
                banks.add(p);
            } else if (!banks.contains(p)) surfaces.add(p);
        }
    }

    public static void invalidate(BlockPos pos) {
        if (floor!=null && Minecraft.getInstance().isSameThread()) {
            var key=new ChunkPos(pos);
            var original=prior.get(key.toLong());
            // Only this column should take a fresh baseline on the next strip.
            if (original==null) { floor.invalidate(key); return; }
            original[((pos.getZ()&15)<<4)|(pos.getX()&15)]=Integer.MIN_VALUE;
            floor.edited(key,pos);
        }
    }

    static void draw(Minecraft game,Matrix4f pose,Vec3 eye,Frustum frustum) {
        if (floor!=null && game.level==level && frustum!=null) floor.draw(game,pose,eye,tick,frustum);
    }

    private static int emptyBudget;
    public static boolean cutting() { return active; }
    public static boolean retiring() { return retiring!=null || checking!=null || urgent!=null; }
    public static boolean inspect(BlockPos origin,boolean visible) {
        if (!origin.equals(checking)) return false;
        // Clear first. Cancelling an old mesh can re-mark this section dirty.
        checking=null;
        rendered=visible;
        return true;
    }
    public static RenderRegionCache surface(BlockPos origin) {
        if (!origin.equals(urgent)) return null;
        urgent=null;
        if (region==null) region=new RenderRegionCache();
        return region;
    }
    private static void prioritize(LevelRenderer renderer) {
        // Native rebuilds share a measured time limit with empty retirements.
        // Never borrow a section at the opposite end of the ViewArea.
        // One synchronous pass shares the native snapshots of its neighbours.
        // Never reuse the cache across a packet, an edit or another frame.
        try {
            while ((!spine.isEmpty() || !banks.isEmpty() || !surfaces.isEmpty()) && surfaceBudget>0 && emptyNanos<4_000_000L) {
                BlockPos p=(!spine.isEmpty()?spine:!banks.isEmpty()?banks:surfaces).removeFirst();
                int x=p.getX()>>4,z=p.getZ()>>4;
                var chunk=level.getChunkSource().getChunk(x,z,false);
                if (chunk==null || air(chunk,p.getY())) continue;
                --surfaceBudget;
                urgent=p;
                renderer.setSectionDirty(x,p.getY()>>4,z);
            }
        } finally { urgent=null; region=null; }
    }
    public static boolean retire(BlockPos origin) {
        if (!origin.equals(retiring) || !vacant(origin)) return false;
        retiring=null;
        return true;
    }

    private static boolean air(LevelChunk chunk,int y) {
        int slot=chunk.getSectionIndex(y);
        return slot<0 || slot>=chunk.getSections().length || chunk.getSection(slot).hasOnlyAir();
    }

    private static long emptyNanos, lastCut=Long.MIN_VALUE;
    // Time only the actual fast path. Chained normal meshing, lighting and GPU
    // transfers may take several ms between two empty sections in the same frame.
    static void frameEnd() {
        surfaceBudget=20;
        emptyBudget=3072;
        emptyNanos=0;
    }
    public static void charged(long began) {
        emptyNanos+=System.nanoTime()-began;
    }

    public static boolean vacant(net.minecraft.core.BlockPos origin) {
        if (!active || emptyBudget==0 || emptyNanos>=4_000_000L || level==null || !Minecraft.getInstance().isSameThread()) return false;
        int x=origin.getX()>>4,z=origin.getZ()>>4;
        if (Math.abs(x-originX)>reach || Math.abs(z-originZ)>reach) return false;
        var chunk=level.getChunkSource().getChunk(x,z,false);
        if (chunk==null || !air(chunk,origin.getY())) return false;
        --emptyBudget;
        return true;
    }
    private static double eyeX, eyeZ, playerX, playerZ;

    public static boolean defer(LevelRenderer renderer,int x,int y,int z) {
        if (!active || retiring!=null || checking!=null || Math.abs(x-originX)>reach || Math.abs(z-originZ)>reach) return false;
        var game=Minecraft.getInstance();
        if (!game.isSameThread() || game.levelRenderer!=renderer || game.level!=level) return false;
        double cx=x*16.+8, cz=z*16.+8;
        if (Math.abs(eyeX-cx)<49 && Math.abs(eyeZ-cz)<49
                || Math.abs(playerX-cx)<49 && Math.abs(playerZ-cz)<49) return false;
        long key=ChunkPos.asLong(x,z);
        Column c=marks.get(key);
        if(c==null) {
            c=new Column();
            marks.put(key,c);
        }
        c.low=Math.min(c.low,y);
        c.high=Math.max(c.high,y);
        c.due=Math.min(tick+3,c.latest);
        return true;
    }

    static void clear() {
        active=false;
        marks.clear();
        floor=null;
        packet=null;
        expire=lastPacket=0;
        lastCut=Long.MIN_VALUE;
        resetRim();
        prior.clear();
        surfaces.clear(); spine.clear(); banks.clear();
        tick=until=followUntil=0;
        frameEnd();
        level=null;
    }

    static void update(Minecraft game) {
        active=false; // Re-submit through the regular public path, including other renderers.
        if (game.level!=level) { clear(); level=game.level; }
        if (level==null) return;
        ++tick;
        if (tick>=followUntil) { prior.clear(); surfaces.clear(); spine.clear(); banks.clear(); }
        else prioritize(game.levelRenderer);
        // Start just before contact so the packets arriving on the impact tick
        // do not enqueue a whole first ring before the FLASH packet arrives.
        for (var s:RhongoSignal.active(level)) {
            if (s.base()==null || s.phase()!=RhongoSignal.Phase.FALL && s.phase()!=RhongoSignal.Phase.FLASH) continue;
            long impact=s.started()+(s.phase()==RhongoSignal.Phase.FALL?s.flight():0);
            int travel=s.noble()?0:Rhongomyniad.BEAM-Rhongomyniad.FIRE;
            if (impact<=lastCut || impact-level.getGameTime()>travel+4 || Rhongomyniad.radius(s.spent(),s.height())<48) continue;
            lastCut=impact;
            resetRim();
            if (floor==null) floor=new SwordBed();
            until=tick+travel+(s.noble()?160:65);
            if (travel>0) {
                followUntil=tick+travel+32;
                Vec3 back=s.launchOffset()==null?Vec3.ZERO:s.launchOffset();
                laneX=s.base().getX()+.5;
                laneZ=s.base().getZ()+.5;
                laneLength=back.horizontalDistance();
                alongX=back.x/Math.max(.01,laneLength);
                alongZ=back.z/Math.max(.01,laneLength);
            }
            expire=until+12;
            lastPacket=tick;
            originX=s.base().getX()>>4;
            originZ=s.base().getZ()>>4;
            double radius=Rhongomyniad.radius(s.spent(),s.height());
            if (s.launchOffset()!=null) radius=Math.max(radius,s.launchOffset().horizontalDistance()+Rhongomyniad.bank(s.spent()));
            reach=(int)Math.ceil(radius/16.)+1;
        }
        if (floor!=null && (tick>=expire || tick>until && tick-lastPacket>12
                && marks.isEmpty() && game.levelRenderer.hasRenderedAllSections())) floor=null;
        if (marks.isEmpty() && tick>until) return;
        lastRim=rim;
        rim+=.52*(16*Math.sqrt(collapsed.size()/Math.PI)-rim);
        var it=marks.long2ObjectEntrySet().fastIterator();
        while (it.hasNext()) {
            var row=it.next();
            var c=row.getValue();
            if (tick<c.due && tick<until) continue;
            int x=ChunkPos.getX(row.getLongKey()), z=ChunkPos.getZ(row.getLongKey());
            for (int y=c.low;y<=c.high;y++) game.levelRenderer.setSectionDirty(x,y,z);
            it.remove();
        }
        // Reveal deep faces formerly occluded by the removed streets. This asks for
        // a visibility pass, never a renderer reset or a forced section rebuild.
        if (tick==until-48 || tick==until || tick<until && tick%10==0) game.levelRenderer.needsUpdate();
        if (game.player!=null && tick<until) {
            var p=game.gameRenderer.getMainCamera().getPosition();
            eyeX=p.x; eyeZ=p.z;
            playerX=game.player.getX(); playerZ=game.player.getZ();
            active=true;
        }
    }
}
