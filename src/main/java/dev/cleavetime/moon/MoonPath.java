package dev.cleavetime.moon;

import dev.cleavetime.world.LoadedBlockView;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** The arch is parameterised by arc length so a stroke covers the same distance at every grade. */
public record MoonPath(Vec3 start, Vec3 end, Vec3 crest, Vec3 side, Vec3 along, Vec3 normal,
                       double radius, double angle, double rise, double length) {
    public static final double SPEED = .25, WIDTH = .64, LIP = .55;
    public static final int SCOOP = 10, JOIN = 120, SWIM = 240, RAIN = 38;
    public record Pool(BlockPos cell, Vec3 center) {}
    public record Aim(MoonPath path, Vec3 obstruction) {
        public boolean open() { return obstruction == null; }
    }
    public static MoonPath between(Vec3 start, Vec3 end) {
        Vec3 flat = end.subtract(start).multiply(1,0,1).normalize();
        Vec3 crest = end.add(0,LIP,0).subtract(flat.scale(1.5));
        Vec3 chord=crest.subtract(start), side=new Vec3(-flat.z,0,flat.x);
        Vec3 along=chord.normalize();
        // The first tangent must still point away from the bank, even on a short high climb.
        double angle=Math.min(.63,.8*Math.atan2(chord.horizontalDistance(),chord.y));
        double radius=chord.length()/(2*Math.sin(angle));
        double rise=2*angle*radius;
        return new MoonPath(start,end,crest,side,along,side.cross(along),radius,angle,rise,rise+1.5+LIP);
    }
    public double progress(Vec3 pos) {
        double flat=pos.subtract(start).dot(new Vec3(side.z,0,-side.x));
        double run=crest.subtract(start).horizontalDistance();
        if (flat>=run) return Math.min(rise+1.5,rise+flat-run);
        Vec3 rel=pos.subtract(start);
        double theta=Math.atan2(rel.dot(along)-radius*Math.sin(angle),rel.dot(normal)+radius*Math.cos(angle));
        return Math.clamp(radius*(theta+angle),0,rise);
    }
    public Vec3 point(double distance, double lateral) {
        double d=Math.clamp(distance,0,length);
        double theta=d/radius-angle;
        Vec3 p = d<rise ? start.add(along.scale(radius*(Math.sin(theta)+Math.sin(angle))))
                .add(normal.scale(radius*(Math.cos(theta)-Math.cos(angle)))) : d<rise+1.5 ?
                crest.lerp(end.add(0,LIP,0),(d-rise)/1.5) : end.add(0,length-d,0);
        return p.add(side.scale(lateral * Math.min(1, Math.min(d,length-d)/1.5)));
    }
    private static BlockGetter view(Level level) {
        return level instanceof ServerLevel server ? new LoadedBlockView(server) : level;
    }
    private static boolean loaded(Level level,BlockPos pos) {
        return !level.isOutsideBuildHeight(pos) && level.getWorldBorder().isWithinBounds(pos) && level.hasChunkAt(pos);
    }
    private static boolean water(Level level,BlockPos pos) {
        if (!loaded(level,pos) || !level.getBlockState(pos).is(Blocks.WATER) || !level.getBlockState(pos.above()).isAir()) return false;
        return level.getFluidState(pos).isSource();
    }
    public static boolean poolAt(Level level, BlockPos pos) {
        if (!water(level,pos)) return false;
        for (int dx : new int[]{-1,1}) for (int dz : new int[]{-1,1})
            if (water(level,pos.offset(dx,0,0)) && water(level,pos.offset(0,0,dz)) && water(level,pos.offset(dx,0,dz))) return true;
        return false;
    }
    private static BlockPos first(Player p, double range, boolean water) {
        Level level=p.level();
        Vec3 eye=p.getEyePosition(), end=eye.add(p.getLookAngle().scale(range));
        BlockGetter world=view(level);
        return BlockGetter.traverseBlocks(eye,end,CollisionContext.of(p),(ctx,pos)->{
            if (!loaded(level,pos)) return pos.immutable();
            var state=world.getBlockState(pos);
            if (state.isAir()) return null;
            if (state.getShape(world,pos,ctx).clip(eye,end,pos)!=null) return pos.immutable();
            if (water && !state.getFluidState().isEmpty() && state.getFluidState().getShape(world,pos).clip(eye,end,pos)!=null)
                return pos.immutable();
            return null;
        },ctx->null);
    }
    public static Pool pool(Player p) {
        BlockPos hit=first(p,5,true);
        if (hit==null || !poolAt(p.level(),hit)) return null;
        var fluid=p.level().getFluidState(hit);
        return new Pool(hit,Vec3.atBottomCenterOf(hit).add(0,fluid.getHeight(p.level(),hit)+.018,0));
    }
    // 0 is full, 4 is new. A roof or a daylit sky gives a pale borrowed crescent.
    public static int phase(Level level, BlockPos source) {
        long time=level.getDayTime(), hour=Math.floorMod(time,24000L);
        if (!level.dimensionType().hasSkyLight() || !level.canSeeSky(source.above()) || hour<13000 || hour>23000) return 8;
        return Math.floorMod(Math.floorDiv(time,24000L),8);
    }
    private static boolean unsafe(BlockState b) {
        return b.is(BlockTags.FIRE) || b.is(BlockTags.PORTALS) || b.is(Blocks.MAGMA_BLOCK) || b.is(Blocks.CACTUS)
                || b.is(Blocks.POWDER_SNOW) || b.is(Blocks.WITHER_ROSE) || b.is(Blocks.SWEET_BERRY_BUSH)
                || b.is(Blocks.POINTED_DRIPSTONE) || CampfireBlock.isLitCampfire(b);
    }
    private static boolean loaded(Level level,AABB box) {
        if (box.minY<level.getMinBuildHeight() || box.maxY>level.getMaxBuildHeight()
                || !level.getWorldBorder().isWithinBounds(box)) return false;
        for (int x=(int)Math.floor(box.minX-1)>>4;x<=((int)Math.floor(box.maxX+1)>>4);x++)
            for (int z=(int)Math.floor(box.minZ-1)>>4;z<=((int)Math.floor(box.maxZ+1)>>4);z++)
                if (!level.hasChunkAt(new BlockPos(x<<4,(int)box.minY,z<<4))) return false;
        return true;
    }
    public static boolean clear(Player p, Vec3 from, Vec3 to) {
        var box=p.getDimensions(Pose.STANDING).makeBoundingBox(from).expandTowards(to.subtract(from)).deflate(1e-5);
        var level=p.level();
        return loaded(level,box) && !level.getBlockCollisions(p,box).iterator().hasNext()
                && level.getBlockStates(box).noneMatch(b->unsafe(b) || !b.getFluidState().isEmpty());
    }
    public static boolean safe(Player p, Vec3 at) {
        var pos=BlockPos.containing(at.add(0,-.02,0));
        if (!loaded(p.level(),pos) || !clear(p,at,at)) return false;
        var b=p.level().getBlockState(pos);
        return !unsafe(b) && b.isFaceSturdy(p.level(),pos,Direction.UP);
    }
    public static Aim aim(Player p, Vec3 start) {
        BlockPos hit=first(p,30,false);
        if (hit==null || !loaded(p.level(),hit)) return null;
        for (int dy=0;dy<=3;dy++) {
            Vec3 end=Vec3.atBottomCenterOf(hit.above(dy+1));
            double span=end.subtract(start).horizontalDistance();
            if (span<4 || span>24 || end.y-start.y>12) break;
            if (end.y<start.y || !safe(p,end)) continue;
            MoonPath path=between(start,end);
            Vec3 last=start;
            for (double d=SPEED;d<path.length+SPEED;d+=SPEED) {
                Vec3 next=path.point(d,0);
                if (!clear(p,last,next)) return new Aim(path,next);
                last=next;
            }
            return new Aim(path,null);
        }
        return null;
    }
    public boolean entrance(Player p) {
        if (!p.onGround() || p.distanceToSqr(start)>4 || !safe(p,p.position())) return false;
        Vec3 diff=start.add(0,.18,0).subtract(p.getEyePosition());
        double along=diff.dot(p.getLookAngle());
        return along>0 && diff.lengthSqr()-along*along<=.76*.76 && clear(p,p.position(),start);
    }
}
