package dev.cleavetime.time;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Synchronous fixtures drive journal ticks, keeping vanilla entities and neighboring fixtures stationary. */
public final class HistoryFixture {
    private HistoryFixture() {}
    public static void start(ServerLevel level, BlockPos center) {
        // Only tests load the target volume. Production checks already loaded chunks without tickets.
        for (int x=(center.getX()-80)>>4;x<=(center.getX()+79)>>4;x++)
            for (int z=(center.getZ()-80)>>4;z<=(center.getZ()+79)>>4;z++) level.getChunk(x,z);
        LocalTime.unload(level);
        LocalTime.tickStart(level);
    }
    public static void advance(ServerLevel level, int ticks) {
        for (int i=0;i<ticks;i++) LocalTime.tickEnd(level);
    }
}
