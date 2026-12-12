package dev.cleavetime.time;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;

/** I. The nominal throw before vanilla adds random spread. Never request an unloaded chunk. */
public record PearlVision(List<Vec3> arc, boolean safe) {
    public static PearlVision project(Player p,Vec3 eye,Vec3 look) {
        var l=p.level();
        var path=new ArrayList<Vec3>();
        Vec3 v=p.getDeltaMovement();
        Vec3 speed=look.scale(1.5).add(v.x,p.onGround()?0:v.y,v.z);
        Vec3 at=eye.add(0,-.1,0);
        path.add(at);
        for(int i=0;i<135;i++) {
            var next=at.add(speed);
            var cell=BlockPos.containing(next);
            if(!l.isInWorldBounds(cell) || !l.hasChunkAt(cell)) break;
            var hit=l.clip(new ClipContext(at,next,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
            Vec3 stop=hit.getLocation();
            // COLLIDER ignores fluids. A pearl can pass through a shallow lava sheet and
            // hit ordinary stone far below it, which must never produce a green landing.
            if(l.getFluidState(BlockPos.containing(at)).is(FluidTags.LAVA)
                    || l.getFluidState(BlockPos.containing(at.lerp(stop,.5))).is(FluidTags.LAVA)
                    || l.getFluidState(BlockPos.containing(stop)).is(FluidTags.LAVA)) {
                path.add(stop);
                return new PearlVision(path,false);
            }
            var target=ProjectileUtil.getEntityHitResult(l,p,at,stop,new AABB(at,stop).inflate(.6),
                    e->e!=p && !e.isSpectator() && e.isPickable() && !p.isPassengerOfSameVehicle(e));
            if(target!=null || hit.getType()!=HitResult.Type.MISS) {
                // In 1.21.1 the pearl's current position (before the colliding step) is the arrival.
                var body=p.getDimensions(Pose.STANDING).makeBoundingBox(at);
                var floor=l.clip(new ClipContext(at,at.add(0,-3.2,0),ClipContext.Block.COLLIDER,ClipContext.Fluid.ANY,p));
                var ground=l.getBlockState(floor.getBlockPos());
                boolean ok=floor.getType()==HitResult.Type.BLOCK && !ground.getFluidState().is(FluidTags.LAVA)
                        && !ground.is(Blocks.MAGMA_BLOCK) && !ground.is(Blocks.POWDER_SNOW)
                        && l.noCollision(p,body) && l.getWorldBorder().isWithinBounds(body)
                        && l.getBlockStates(body).noneMatch(s->s.getFluidState().is(FluidTags.LAVA) || s.is(Blocks.FIRE));
                return new PearlVision(path,ok);
            }
            speed=speed.scale(l.getFluidState(BlockPos.containing(at)).is(FluidTags.WATER)?.8:.99).add(0,-.03,0);
            path.add(next);
            at=next;
        }
        return new PearlVision(path,false);
    }
}
