package dev.cleavetime.rhongo;

import dev.cleavetime.sword.SwordExcavation;
import dev.cleavetime.world.TerrainDestruction;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/** Advance behind confirmed damage. A travelling beam retains the cover removed by its own wake. */
final class LanceCrater {
    private final ServerLevel level;
    private final BlockPos base;
    private final int height, seals;
    private final double radius;
    private final Vec3 muzzle;
    private final double run, length;
    private SwordExcavation.BreachCover cover;
    private final ArrayList<ChunkPos> chunks=new ArrayList<>();
    private int next, surveyed;
    private final ArrayList<byte[]> beds=new ArrayList<>();
    private final BitSet visited=new BitSet();
    private record Return(int due,double cross,int index) {}
    private final ArrayDeque<Return> front=new ArrayDeque<>();
    private int age;
    private final boolean steep;
    private final double offset;

    static LanceCrater begin(ServerPlayer owner,BlockPos base,int height,int seals,Vec3 launch) {
        var level=owner.serverLevel();
        if (!TerrainDestruction.allowed(level) || !level.mayInteract(owner,base)) return null;
        return new LanceCrater(level,base,height,seals,launch);
    }

    private LanceCrater(ServerLevel level,BlockPos base,int height,int seals,Vec3 launch) {
        this.level=level;
        this.base=base;
        this.height=height;
        this.seals=seals;
        offset=Rhongomyniad.faultPhase(base);
        radius=Rhongomyniad.radius(seals,height);
        muzzle=seals==13 || launch==null ? Vec3.ZERO : launch.subtract(Vec3.atBottomCenterOf(base.above()));
        run=muzzle.horizontalDistance();
        length=Math.hypot(run,muzzle.y-.16);
        steep=Math.abs(muzzle.y-.16)>.27*run;
        int reach=(int)Math.ceil(radius);
        int x0=base.getX(), z0=base.getZ();
        int x1=x0+(int)Math.round(muzzle.x), z1=z0+(int)Math.round(muzzle.z);
        for (int x=(Math.min(x0,x1)-reach)>>4;x<=(Math.max(x0,x1)+reach)>>4;x++) {
            for (int z=(Math.min(z0,z1)-reach)>>4;z<=(Math.max(z0,z1)+reach)>>4;z++) {
                double cx=Math.max(0,Math.abs(x*16+7.5-x0)-8);
                double cz=Math.max(0,Math.abs(z*16+7.5-z0)-8);
                if (cx*cx+cz*cz>radius*radius) {
                    if (seals==13 || muzzle.horizontalDistanceSqr()<.01) continue;
                    double rx=x*16+7.5-x0, rz=z*16+7.5-z0;
                    double u=Math.clamp((rx*muzzle.x+rz*muzzle.z)/muzzle.horizontalDistanceSqr(),0,1);
                    if (Math.hypot(rx-u*muzzle.x,rz-u*muzzle.z)>Rhongomyniad.bank(seals)+12) continue;
                }
                chunks.add(new ChunkPos(x,z));
            }
        }
        // Visit adjacent chunks together. Scattering updates over a thin circular rim
        // invalidates the same eight adjacent render columns on nine separate frames.
        // The central chunk still hits first, even at a four-chunk junction.
        int step=seals==13?2:1;
        chunks.sort(Comparator.comparingLong(c -> {
            int dx=c.x-(x0>>4), dz=c.z-(z0>>4);
            if (dx==0 && dz==0) return -1L;
            int u=Math.floorDiv(dx,step), v=Math.floorDiv(dz,step);
            // Start with the chunks touching the impact, including all four at a chunk seam.
            int x=16*c.x+8-x0, z=16*c.z+8-z0;
            int ring=(int)Math.floor(Math.hypot(x,z)/(step*16));
            return ring*65536L+(u+48)*128L+v;
        }));
        if (seals==13 && radius>48 && launch!=null) scheduleReturn(launch);
    }

    // One fracture races back towards the planted spear with the pressure
    // front. The banks part behind it. Queue indices into the same surveyed
    // basin so no cell is cut twice and no new column is added to the impact.
    private void scheduleReturn(Vec3 socket) {
        var path=socket.subtract(Vec3.atBottomCenterOf(base.above()));
        double length=path.horizontalDistance();
        if (length<32) return;
        var order=new ArrayList<Return>();
        for (int i=1;i<chunks.size();i++) {
            var c=chunks.get(i);
            double x=c.getMiddleBlockX()-base.getX(),z=c.getMiddleBlockZ()-base.getZ();
            double along=(path.x*x+path.z*z)/length;
            if (along<=0) continue;
            double cross=Math.hypot((path.x*z-path.z*x)/length,Math.max(0,along-length));
            if (cross>68) continue;
            double wave=RhongoSignal.shockTime(Math.min(radius,Math.hypot(x,z)),radius);
            int due=Math.max(1,(int)Math.floor(wave+.15+Math.max(0,cross-16)*.35));
            order.add(new Return(due,cross,i));
        }
        order.sort(Comparator.comparingInt(Return::due).thenComparingDouble(Return::cross));
        front.addAll(order);
    }

    // Broken terraces and shear faults. Coarse bedding changes slowly across a
    // hill, finer rubble cuts the rim. No block noise in the shaft at the centre.
    private static double tooth(double x) {
        double v=x-Math.floor(x);
        return 1-Math.abs(v*2-1);
    }
    static int depth(double radius,int dx,int dz,double offset) {
        double u=Math.hypot(dx,dz)/radius;
        if (u>1) return 0;
        double a=Math.atan2(dz,dx);
        double fold=Math.sin(dx*.091+dz*.037+offset)*Math.cos(dz*.069-dx*.057);
        double grit=Math.sin(dx*.49+dz*.33)*Math.cos(dz*.71-dx*.12+offset);
        double strata=.5+.5*Math.sin(a*5+offset+fold)*Math.cos(a*3-1.4*u);
        double rim=.855+.047*Math.sin(a*3+offset)+.041*Math.cos(a*7+fold)
                +.036*fold+.018*grit+.021*Math.sin(a*17+1.9*fold);
        double bank=Math.clamp(1-u/rim,0,1);
        double bore=Math.max(0,1-u/.31);
        // Displace the bedrock more than the rim. Thirteen separate rents should
        // run into the strata, not force an exact thirteen-pointed cookie cutter.
        double shift=Math.sin(.058*dx-.022*dz+1.93*offset)*Math.cos(.037*dz+.018*dx-offset);
        double curl=.064*shift+.043*Math.sin(5.7*u+offset+a*3)+.04*fold;
        double split=a-.46*u+.061*Math.sin(a*4.0+u*5.8+offset)+curl+.009*grit;
        double vein=Math.max(0,Math.cos(13*split));
        vein*=vein;
        double crack=vein*vein*vein;
        double reach=.892+.108*strata;
        double spur=crack*Math.max(0,1-Math.pow(u/reach,9));
        if (bank==0 && spur<.082 && !(u<.979 && tooth(6.2*split+.92*u)>.941 && fold>.16)) return 0;
        double shelf=Math.sqrt(bank)*(.304+.091*bank);
        double depth=shelf+.284*bore*bore+.054*bore;
        double shoulder=u*(1-.52*u);
        double scarp=tooth(7.4*bank+fold*.37+grit*.087+strata*.23);
        double fracture=(.081+.173*strata)*spur;
        double ridge=.091*shift+.071*fold+.024*grit+.066*(strata-.5)+.078*(scarp-.47);
        depth+=shoulder*(fracture+ridge);
        if (bank==0) depth=Math.max(.009,.57*depth);
        // Broad scarps break into small individual steps near the shore.
        // Expand the shoulders of the crater instead of extending the centre
        // through the floor of an ordinary Overworld. Cap the bore at 118 blocks.
        double raw=Math.min(160,radius)*depth;
        double ledge=Math.min(5,1+radius*.028);
        raw-=.62*Math.min(1,u*8)*(raw%ledge);
        return Math.clamp((int)Math.ceil(raw),1,118);
    }

    /** Only arithmetic during the flight. Never read a block, take a chunk ticket,
     * invalidate lighting or create a client-side hole ahead of the server hit. */
    void survey(int budget) {
        if (seals!=13) return;
        for (int i=0;i<budget && surveyed<chunks.size();i++) beds.add(profile(chunks.get(surveyed++)));
    }

    private byte[] profile(ChunkPos c) {
        byte[] depths=new byte[256];
        int ox=c.getMinBlockX()-base.getX(), oz=c.getMinBlockZ()-base.getZ();
        boolean changed=false;
        for (int h=0;h<256;h++) {
            int n=depth(radius,ox+(h&15),oz+(h>>4),offset);
            depths[h]=(byte)n;
            changed|=n>0;
        }
        return changed?depths:null;
    }
    boolean matches(ServerLevel world,int clearance) {
        return level==world && height==clearance;
    }
    private void fall(SwordExcavation cut,int x,int z,int dx,int dz,int below) {
        if (below<=0) return;
        double u=Math.hypot(dx,dz)/radius;
        int above=(int)Math.ceil(Math.min(height-1,radius*Math.max(0,1-u)*.69+.94*below));
        cut.column(x,z,base.getY()+1-below,base.getY()+above);
    }

    /** Compress the back of a close strike along the axis, leaving the launch bank intact. */
    static double blastDistanceSqr(Vec3 muzzle,double radius,double dx,double dz) {
        double run=muzzle.horizontalDistance();
        if (run<.01) return dx*dx+dz*dz;
        double back=Math.max(0,(dx*muzzle.x+dz*muzzle.z)/run);
        double rear=Rhongomyniad.rearReach(muzzle,radius);
        return dx*dx+dz*dz+back*back*Math.max(0,radius*radius/(rear*rear)-1);
    }

    SwordExcavation.BreachCover cover() { return cover; }

    // Use the same flight curve as damage and the visible jet. Project each
    // column onto the frozen muzzle axis so oblique shots leave no seams.
    void follow(ServerPlayer owner,int age) {
        if (run<=2.6 || owner.serverLevel()!=level || !TerrainDestruction.allowed(level)
                || !level.mayInteract(owner,base)) return;
        double from=Math.max(2.6,run*Rhongomyniad.frontAt(age-1,length));
        double to=Math.min(run-1,run*Rhongomyniad.frontAt(age,length));
        if (to<=from) return;
        if (cover==null) cover=new SwordExcavation.BreachCover();
        var pos=new BlockPos.MutableBlockPos();
        double width=Rhongomyniad.bank(seals);
        for (var c:chunks.reversed()) {
            double cx=c.getMinBlockX()+7.5-base.getX(), cz=c.getMinBlockZ()+7.5-base.getZ();
            double ahead=run-(cx*muzzle.x+cz*muzzle.z)/run;
            // The furthest column centre is just under eleven blocks from here.
            if (ahead+11<=from || ahead-11>to || Math.abs(cx*muzzle.z-cz*muzzle.x)>run*(width+11)) continue;
            var chunk=level.getChunkSource().getChunkNow(c.x,c.z);
            if (chunk==null) continue;
            var cut=new SwordExcavation(chunk);
            for (int x=c.getMinBlockX();x<=c.getMaxBlockX();x++) {
                for (int z=c.getMinBlockZ();z<=c.getMaxBlockZ();z++) {
                    int dx=x-base.getX(), dz=z-base.getZ();
                    double along=run-(dx*muzzle.x+dz*muzzle.z)/run;
                    if (along<=from || along>to) continue;
                    pos.set(x,base.getY(),z);
                    if (!level.getWorldBorder().isWithinBounds(pos) || !level.mayInteract(owner,pos)) continue;
                    beam(cut,x,z,dx,dz,along,false);
                }
            }
            cut.applyBreach(owner,cover);
        }
    }

    private void beam(SwordExcavation cut,int x,int z,int dx,int dz,double along,boolean burst) {
        double r2=burst?blastDistanceSqr(muzzle,radius,dx,dz)/(radius*radius):1;
        int low=Integer.MAX_VALUE, high=Integer.MIN_VALUE;
        if (r2<1) {
            double section=Math.sqrt(1-r2);
            low=1-(int)Math.ceil(section*Math.min(radius,Rhongomyniad.armyDepth(seals)));
            high=Math.min(height-1,(int)Math.ceil(section*Rhongomyniad.armyCrown(seals)));
        }
        // Resolve the final metre with the burst. Never plough the whole
        // trench a second time, including blocks placed behind the light.
        double u=run<.01 ? 0 : (dx*muzzle.x+dz*muzzle.z)/(run*run);
        if (along>2.6 && u>0 && u<1 && (!burst || along>run-1)) {
            double lateral=Math.hypot(dx-muzzle.x*u,dz-muzzle.z*u);
            double width=Rhongomyniad.bankAt(seals,along,height);
            if (lateral<width) {
                double axis=.16+(muzzle.y-.16)*u;
                double profile=(1-lateral*lateral/(width*width))*(.58+.42*Math.min(1,along/12));
                double scale=profile*Math.sqrt(Rhongomyniad.armyPower(seals));
                // Follow a diving shot in 3D. Never connect the middle of an
                // airborne shot to the floor of the impact crater.
                double drop=steep?Math.min(3,scale*1.14):5*scale;
                low=Math.min(low,(int)Math.floor(axis-drop));
                high=Math.max(high,(int)Math.ceil(axis+2*scale));
            }
        }
        if (low<=high) cut.column(x,z,base.getY()+low,base.getY()+high);
    }

    /** Only coordinates and profiles survive a tick. A chunk that left simulation is never brought back. */
    boolean advance(ServerPlayer owner) {
        if (owner.serverLevel()!=level || !TerrainDestruction.allowed(level)) return true;
        cover=null; // The last splash has checked every original occluder.
        long start=System.nanoTime();
        var pos=new BlockPos.MutableBlockPos();
        int edits=0;
        while (next<chunks.size()) {
            boolean rush=!front.isEmpty() && front.peek().due<=age;
            int index=rush?front.remove().index:next++;
            if (visited.get(index)) continue;
            visited.set(index);
            ChunkPos c=chunks.get(index);
            // If the ceiling changed, compute just the requested profile.
            byte[] bed=seals!=13?null:index<surveyed?beds.get(index):profile(c);
            if (seals==13 && bed==null) continue;
            var chunk=level.getChunkSource().getChunkNow(c.x,c.z);
            if (chunk==null) continue;
            var cut=new SwordExcavation(chunk);
            for (int x=c.getMinBlockX();x<=c.getMaxBlockX();x++) {
                for (int z=c.getMinBlockZ();z<=c.getMaxBlockZ();z++) {
                    int d=bed!=null?bed[(x&15)+16*(z&15)]:0;
                    if (bed!=null && d==0) continue;
                    pos.set(x,base.getY(),z);
                    if (!level.getWorldBorder().isWithinBounds(pos) || !level.mayInteract(owner,pos)) continue;
                    int dx=x-base.getX(), dz=z-base.getZ();
                    if (seals==13) fall(cut,x,z,dx,dz,d);
                    else beam(cut,x,z,dx,dz,run<.01?0:run-(dx*muzzle.x+dz*muzzle.z)/run,true);
                }
            }
            if (seals<13 || radius>=48) cut.applyBreach(owner);
            else cut.apply(owner);
            if (++edits>=(seals==13?32:20) || System.nanoTime()-start>=14_000_000L) break;
        }
        age++;
        return next==chunks.size();
    }
}
