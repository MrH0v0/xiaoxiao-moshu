package dev.cleavetime.time;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.phys.Vec3;

/** III. Lend time to the original furnace ticker; recipes, experience, fuel and output remain vanilla. */
public final class ForgeHour {
    public static final int TICKS=74;
    private record Hearth(BlockPos at, AbstractFurnaceBlockEntity furnace) {}
    private final List<Hearth> line=new ArrayList<>();
    private final long start;
    private final ServerPlayer caster;

    private ForgeHour(ServerPlayer p) {
        caster=p;
        start=p.level().getGameTime();
    }

    static ForgeHour cast(ServerPlayer p, BlockPos target,Collection<ForgeHour> active) {
        var job=new ForgeHour(p);
        var l=p.serverLevel();
        var queue=new ArrayDeque<BlockPos>();
        var seen=new HashSet<BlockPos>();
        queue.add(target);
        boolean fuelled=false;
        while(!queue.isEmpty() && job.line.size()<8) {
            var at=queue.remove();
            if(!seen.add(at) || !l.isLoaded(at) || !p.mayInteract(l,at)
                    || !(l.getBlockEntity(at) instanceof AbstractFurnaceBlockEntity furnace)) continue;
            if(active.stream().anyMatch(other->other.line.stream().anyMatch(cell->cell.furnace==furnace))) continue;
            job.line.add(new Hearth(at,furnace));
            if (!furnace.getItem(0).isEmpty() && (!furnace.getItem(1).isEmpty()
                    || l.getBlockState(at).getOptionalValue(net.minecraft.world.level.block.AbstractFurnaceBlock.LIT).orElse(false))) fuelled=true;
            for (var d:Direction.Plane.HORIZONTAL) queue.add(at.relative(d));
        }
        if (!fuelled) return null;
        var centers=job.line.stream().map(h->Vec3.atCenterOf(h.at)).toList();
        HourTrace.show(l,3,p.getId(),TICKS,centers);
        l.playSound(null,target,SoundEvents.FIRECHARGE_USE,SoundSource.PLAYERS,.65f,.72f);
        return job;
    }

    boolean finished(ServerLevel l) {
        int age=(int)(l.getGameTime()-start);
        if (age>=TICKS || caster.isRemoved() || caster.level()!=l || !caster.isAlive()) return true;
        for (int j=0;j<line.size();j++) {
            var slot=line.get(j);
            var pos=slot.at;
            var furnace=slot.furnace;
            int elapsed=age-5-2*j;
            if(elapsed<0 || elapsed>=44 || !l.isLoaded(pos) || furnace.isRemoved() ||
                    l.getBlockEntity(pos)!=furnace || !caster.mayInteract(l,pos) || HourField.waitAt(l,pos)>0) continue;
            int old=furnace.getItem(2).getCount();
            for (int step=0;step<39 && !furnace.getItem(0).isEmpty() && !furnace.isRemoved();step++)
                AbstractFurnaceBlockEntity.serverTick(l,pos,l.getBlockState(pos),furnace);
            if(furnace.getItem(2).getCount()>old) {
                l.playSound(null,pos,SoundEvents.NOTE_BLOCK_BIT.value(),SoundSource.PLAYERS,.42f,.7f+elapsed*.02f);
                HourTrace.show(l,3,-2-net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(furnace.getItem(2).getItem()),
                        13,List.of(Vec3.atCenterOf(pos)));
            }
        }
        return false;
    }
}
