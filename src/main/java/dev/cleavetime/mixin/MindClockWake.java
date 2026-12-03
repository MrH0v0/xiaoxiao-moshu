package dev.cleavetime.mixin;

import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(MinecraftServer.class)
public interface MindClockWake {
    @Accessor("nextTickTimeNanos") long cleavetime$nextTick();
    @Accessor("nextTickTimeNanos") void cleavetime$nextTick(long time);
    @Accessor("delayedTasksMaxNextTickTimeNanos") long cleavetime$delayedTick();
    @Accessor("delayedTasksMaxNextTickTimeNanos") void cleavetime$delayedTick(long time);

}
