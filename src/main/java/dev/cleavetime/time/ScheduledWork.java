package dev.cleavetime.time;

import dev.cleavetime.mixin.PendingTicksAccessor;
import java.util.List;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.AABB;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.LevelTicks;
import net.minecraft.world.ticks.SavedTick;
import net.minecraft.world.ticks.ScheduledTick;

/** Active queue times are absolute. Not-yet-ticking chunks store delays relative to their first tick. */
record ScheduledWork(Queue<Block> blocks, Queue<Fluid> fluids) {
    static final ScheduledWork EMPTY = new ScheduledWork(new Queue<>(List.of(),List.of()),new Queue<>(List.of(),List.of()));

    private record Queue<T>(List<ScheduledTick<T>> active, List<SavedTick<T>> pending) {
        static <T> Queue<T> capture(LevelChunkTicks<T> queue) {
            List<SavedTick<T>> pending=((PendingTicksAccessor<T>)queue).cleavetime$pending();
            return new Queue<>(queue.getAll().toList(),pending==null?List.of():List.copyOf(pending));
        }
        void restore(LevelChunkTicks<T> storage, LevelTicks<T> scheduler, AABB area, long now, long delta) {
            storage.removeIf(t -> LocalTime.inside(area,t.pos()));
            for (var tick : active) if (LocalTime.inside(area,tick.pos())) scheduler.schedule(
                new ScheduledTick<>(tick.type(),tick.pos(),tick.triggerTick()+delta,tick.priority(),tick.subTickOrder()));
            // For a continuously loaded chunk vanilla can unpack its saved list only once.
            // If it has not done so, that same original list is still present in the chunk.
            if (((PendingTicksAccessor<T>)storage).cleavetime$pending()==null) {
                long order=-pending.size();
                for (var tick : pending) {
                    if (LocalTime.inside(area,tick.pos())) scheduler.schedule(tick.unpack(now,order));
                    order++;
                }
            }
        }
    }

    static ScheduledWork capture(LevelChunk chunk) {
        var blocks=(LevelChunkTicks<Block>)chunk.getBlockTicks();
        var fluids=(LevelChunkTicks<Fluid>)chunk.getFluidTicks();
        if (blocks.count()==0 && fluids.count()==0) return EMPTY;
        return new ScheduledWork(Queue.capture(blocks),Queue.capture(fluids));
    }

    void restore(ServerLevel level, LevelChunk chunk, AABB area, long delta) {
        long now=level.getGameTime();
        blocks.restore((LevelChunkTicks<Block>)chunk.getBlockTicks(),level.getBlockTicks(),area,now,delta);
        fluids.restore((LevelChunkTicks<Fluid>)chunk.getFluidTicks(),level.getFluidTicks(),area,now,delta);
    }
}
