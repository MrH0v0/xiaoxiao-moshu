package dev.cleavetime.mixin;

import java.util.List;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.SavedTick;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LevelChunkTicks.class)
public interface PendingTicksAccessor<T> {
    @Accessor("pendingTicks")
    List<SavedTick<T>> cleavetime$pending();
}
