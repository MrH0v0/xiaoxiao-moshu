package dev.cleavetime.time;

import dev.cleavetime.world.TerrainDestruction;
import java.util.*;
import java.util.function.BooleanSupplier;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.tags.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;

/** VIII. Dig one two-block section per beat using the caster's own tools and permissions. */
final class EchoMiner {
    private final ServerPlayer p;
    private final Direction heading;
    private final BlockPos start;
    private final long opened;
    private final ItemStack pick;
    private int section;

    private EchoMiner(ServerPlayer player,BlockPos start,ItemStack tool) {
        this.p=player;
        this.start=start;
        heading=p.getDirection();
        opened=p.level().getGameTime();
        pick=tool;
    }

    static EchoMiner cast(ServerPlayer p,BlockHitResult hit) {
        if(hit.getType()==HitResult.Type.MISS || hit.getDirection().getAxis().isVertical()) return null;
        var at=hit.getBlockPos();
        if(hit.getLocation().y>=p.getY()+1) at=at.below();
        for(var stack:p.getInventory().items) if(stack.is(ItemTags.PICKAXES)) {
            var miner=new EchoMiner(p,at,stack);
            if(miner.safe(p.serverLevel(),at)) return miner;
        }
        return null;
    }

    private boolean canDig(ServerLevel l,BlockPos at) {
        if(!l.isLoaded(at) || !TerrainDestruction.allowed(l) || !p.mayBuild() || !p.mayInteract(l,at)
                || !l.getWorldBorder().isWithinBounds(at) || HourField.waitAt(l,at)>0) return false;
        var state=l.getBlockState(at);
        if(!state.isAir() && (!(state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.BASE_STONE_NETHER)
                || state.is(Blocks.COBBLESTONE) || state.is(Blocks.COBBLED_DEEPSLATE))
                || state.hasBlockEntity() || !pick.isCorrectToolForDrops(state))) return false;
        for(var d:Direction.values()) {
            var beside=at.relative(d);
            if(!l.isLoaded(beside) || !l.getFluidState(beside).isEmpty()) return false;
        }
        return true;
    }

    private boolean safe(ServerLevel l,BlockPos at) {
        if(pick.isEmpty() || !p.getInventory().items.contains(pick) || !canDig(l,at) || !canDig(l,at.above())) return false;
        var floor=l.getBlockState(at.below());
        return !(l.isEmptyBlock(at) && l.isEmptyBlock(at.above())) && floor.isFaceSturdy(l,at.below(),Direction.UP)
                && !floor.is(Blocks.MAGMA_BLOCK) && !(l.getBlockState(at.above(2)).getBlock() instanceof FallingBlock);
    }

    private boolean use(ItemStack stack,BooleanSupplier action) {
        var inv=p.getInventory();
        int from=inv.items.indexOf(stack), hand=inv.selected;
        if(from<0) return false;
        Collections.swap(inv.items,hand,from);
        try { return action.getAsBoolean(); }
        finally { Collections.swap(inv.items,hand,from); }
    }

    boolean finished(ServerLevel l) {
        if(p.isRemoved() || !p.isAlive() || p.level()!=l || !TerrainDestruction.allowed(l)) return true;
        long age=l.getGameTime()-opened;
        var at=start.relative(heading,section);
        if(age==1 || age%10==0) {
            if(!safe(l,at)) return true;
            var foot=Vec3.atBottomCenterOf(at);
            var step=Vec3.atLowerCornerOf(heading.getNormal());
            HourTrace.show(l,8,-2-p.getId(),age==1?9:10,List.of(foot.subtract(step.scale(1.72)),foot.subtract(step.scale(.72))));
        }
        if(age%10!=6) return false;
        if(!safe(l,at)) return true;
        for(var pos:List.of(at.above(),at)) {
            if(l.isEmptyBlock(pos)) continue;
            if(pick.isEmpty() || !canDig(l,pos)) return true;
            var old=l.getBlockState(pos);
            if(!use(pick,()->p.gameMode.destroyBlock(pos)) || !l.isEmptyBlock(pos)) return true;
            l.levelEvent(2001,pos,Block.getId(old));
        }
        if(section%5==0 && TerrainDestruction.allowed(l) && p.mayInteract(l,at.below()) && l.isEmptyBlock(at)) {
            for(var torch:p.getInventory().items) if(torch.is(Items.TORCH)) {
                var hit=new BlockHitResult(Vec3.atBottomCenterOf(at),Direction.UP,at.below(),false);
                use(torch,()->p.gameMode.useItemOn(p,l,torch,InteractionHand.MAIN_HAND,hit).consumesAction());
                break;
            }
        }
        return ++section>=12;
    }
}
