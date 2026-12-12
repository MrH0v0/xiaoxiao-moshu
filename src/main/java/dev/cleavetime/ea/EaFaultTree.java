package dev.cleavetime.ea;

import dev.cleavetime.cleave.TerrainCut;
import dev.cleavetime.world.LoadedBlockView;
import dev.cleavetime.world.TerrainDestruction;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;

/** A disconnected straight bole and its small, isolated crown can fall into the open ground. */
final class EaFaultTree {
    private static final int MAX_HEIGHT = 18;
    private static final int MAX_CROWN = 160;

    static boolean upright(BlockState state) {
        return (state.is(Blocks.OAK_LOG) || state.is(Blocks.BIRCH_LOG) || state.is(Blocks.SPRUCE_LOG)
                || state.is(Blocks.DARK_OAK_LOG) || state.is(Blocks.JUNGLE_LOG) || state.is(Blocks.ACACIA_LOG)
                || state.is(Blocks.CHERRY_LOG) || state.is(Blocks.MANGROVE_LOG))
                && state.getValue(RotatedPillarBlock.AXIS) == Direction.Axis.Y;
    }

    static void uproot(LoadedBlockView view, ServerPlayer caster, BlockPos root, Map<BlockPos, BlockState> windLogs) {
        if (!view.getBlockState(root.below()).isAir() || !TerrainDestruction.allowed(view.level())) return;
        BlockState wood = original(view, root, windLogs);
        if (!upright(wood)) return;
        var trunk = new LinkedHashMap<BlockPos, BlockState>();
        var leaves = new ArrayDeque<BlockPos>();
        BlockPos cap = root;
        int height = 0;
        while (height < MAX_HEIGHT && original(view, cap, windLogs) == wood) {
            if (!EaScar.canWrite(view, caster, cap)) return;
            if (!view.getBlockState(cap).isAir()) trunk.put(cap, wood);
            for (var side : Direction.Plane.HORIZONTAL) {
                BlockPos neighbor = cap.relative(side);
                BlockState state = view.getBlockState(neighbor);
                if (state.is(BlockTags.LEAVES)) {
                    leaves.add(neighbor);
                } else if (state == wood && view.getBlockState(new BlockPos(neighbor.getX(), root.getY()-1, neighbor.getZ())).isAir()) {
                    // An unsupported second bole may be considered separately when its own root falls.
                    continue;
                } else if (!state.isAir() && !state.canBeReplaced()) {
                    return; // An adjoining beam, supported trunk, roof, wall or other structure holds this column.
                }
            }
            height++;
            cap = cap.above();
        }
        if (height < 3 || height == MAX_HEIGHT || !view.getBlockState(cap).is(BlockTags.LEAVES)) return;
        leaves.add(cap);
        int crownBase = cap.getY() - 3;
        long crownSides = leaves.stream().filter(p -> p.getY() >= crownBase && (p.getX() != root.getX()
                || p.getZ() != root.getZ())).map(p -> BlockPos.asLong(p.getX(),0,p.getZ())).distinct().count();
        if (crownSides < 3) return;

        // Retain a shared or oversized crown for vanilla leaf decay. An isolated compact crown can
        // be cleared immediately, including persistent leaves on hand-grown ornamental trees.
        var crown = new LinkedHashMap<BlockPos, BlockState>();
        var visited = new HashSet<BlockPos>();
        boolean isolated = true;
        while (isolated && !leaves.isEmpty()) {
            var p = leaves.removeFirst();
            if (!visited.add(p)) continue;
            var state = view.getBlockState(p);
            if (!state.is(BlockTags.LEAVES)) continue;
            if (crown.size() >= MAX_CROWN || Math.abs(p.getX()-root.getX()) > 4 || Math.abs(p.getZ()-root.getZ()) > 4
                    || p.getY() < cap.getY()-5 || p.getY() > cap.getY()+3 || !EaScar.canWrite(view,caster,p)
                    || !state.getFluidState().isEmpty() || state.hasBlockEntity()) {
                isolated = false;
                break;
            }
            crown.put(p, state);
            for (Direction side : Direction.values()) {
                var n = p.relative(side);
                var neighbor = view.getBlockState(n);
                if (neighbor.is(BlockTags.LEAVES)) leaves.addLast(n);
                else if (!neighbor.isAir() && !neighbor.canBeReplaced() && !trunk.containsKey(n)) {
                    isolated = false;
                    break;
                }
            }
        }
        if (isolated) trunk.putAll(crown);
        if (!trunk.isEmpty() && TerrainDestruction.allowed(view.level())) {
            TerrainCut.apply(view.level(), trunk);
            view.level().levelEvent(2001, root, Block.getId(wood));
        }
    }

    private static BlockState original(LoadedBlockView view, BlockPos p, Map<BlockPos, BlockState> windLogs) {
        BlockState state = view.getBlockState(p);
        return state.isAir() ? windLogs.getOrDefault(p, state) : state;
    }
}
