package dev.cleavetime.fabric;

import dev.cleavetime.time.HourStructures;
import java.util.LinkedHashSet;
import java.util.Set;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class BlockHooks {
    private BlockHooks() {}

    @FunctionalInterface
    public interface Change {
        boolean allow(ServerPlayer player, BlockPos pos, BlockState oldState, BlockState newState);
    }

    @FunctionalInterface
    public interface Grown {
        void accept(ServerLevel level, BlockPos pos, BlockState previous);
    }

    public static final Event<Change> REPAIR = EventFactory.createArrayBacked(Change.class, listeners ->
            (player, pos, before, after) -> {
                for (var listener : listeners)
                    if (!listener.allow(player, pos, before, after)) return false;
                return true;
            });
    public static final Event<Change> GROW = EventFactory.createArrayBacked(Change.class, listeners ->
            (player, pos, before, after) -> {
                for (var listener : listeners)
                    if (!listener.allow(player, pos, before, after)) return false;
                return true;
            });
    public static final Event<Grown> GROWN = EventFactory.createArrayBacked(Grown.class, listeners ->
            (level, pos, before) -> {
                for (var listener : listeners) listener.accept(level, pos, before);
            });

    public static boolean repair(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state) {
        var previous = level.getBlockState(pos);
        if (!level.setBlock(pos, state, Block.UPDATE_CLIENTS)) return false;
        if (!REPAIR.invoker().allow(player, pos, previous, state)) {
            level.setBlock(pos, previous, Block.UPDATE_ALL);
            return false;
        }
        HourStructures.placed(player, Set.of(pos));
        return true;
    }

    // A single item use can place several blocks, such as both halves of a door.
    public record Placement(ServerPlayer player, Set<BlockPos> positions) {
        public Placement(ServerPlayer player) {
            this(player, new LinkedHashSet<>());
        }
    }

    public static final ThreadLocal<Placement> CURRENT = new ThreadLocal<>();
}
