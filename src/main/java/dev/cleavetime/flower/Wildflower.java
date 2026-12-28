package dev.cleavetime.flower;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** A real specimen teaches its colour. Neither the biome nor another caster's display teaches one. */
public enum Wildflower {
    DANDELION(Blocks.DANDELION, 0xffcf42),
    POPPY(Blocks.POPPY, 0xff5544),
    DAISY(Blocks.OXEYE_DAISY, 0xfff7e4),
    CORNFLOWER(Blocks.CORNFLOWER, 0x709aff);

    private static final String KEY = "cleavetime:flower_memory";
    private static final Wildflower[] KINDS = values();
    public final Block block;
    public final int colour;

    Wildflower(Block block, int colour) { this.block = block; this.colour = colour; }

    public static Wildflower sample(ItemStack item) {
        for (var kind : KINDS) if (item.is(kind.block.asItem())) return kind;
        return null;
    }

    static Wildflower growing(BlockState state) {
        for (var kind : KINDS) if (state.is(kind.block)) return kind;
        return null;
    }

    public record Memory(int seen, Wildflower last) {
        public boolean knows(Wildflower kind) { return (seen & (1 << kind.ordinal())) != 0; }

        // One patch shares a colour. Bias the edges towards familiar local flowers only.
        Wildflower at(ServerLevel level, BlockPos at, int distance) {
            if (distance < 3 || Integer.bitCount(seen) == 1) return last;
            int hash = (Math.floorDiv(at.getX(),3)*73471) ^ (Math.floorDiv(at.getZ(),3)*19391);
            if (Math.floorMod(hash,5) < 3) return last;
            // BiomeManager's interpolation can reach into an ungenerated neighbour.
            var chunk = level.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4);
            if (chunk == null) return last;
            var biome = chunk.getNoiseBiome(at.getX() >> 2, at.getY() >> 2, at.getZ() >> 2);
            Wildflower local = biome.is(Biomes.RIVER) || biome.is(Biomes.FROZEN_RIVER) ? CORNFLOWER
                    : biome.is(Biomes.FLOWER_FOREST) ? POPPY : (hash & 1) == 0 ? DANDELION : DAISY;
            return knows(local) ? local : last;
        }
    }

    public static Memory memory(ServerPlayer player) {
        var root = player.getPersistentData();
        if (root.get(Player.PERSISTED_NBT_TAG) instanceof CompoundTag data) {
            int value = data.getInt(KEY);
            int seen = value & 15;
            Wildflower last = KINDS[(value >> 4) & 3];
            if ((seen & (1 << last.ordinal())) != 0) return new Memory(seen, last);
        }
        return new Memory(0, null);
    }

    static Memory remember(ServerPlayer player, Wildflower kind) {
        var old = memory(player);
        if (old.last == kind) return old;
        var known = new Memory(old.seen | (1 << kind.ordinal()), kind);
        var root = player.getPersistentData();
        var data = root.getCompound(Player.PERSISTED_NBT_TAG);
        data.putInt(KEY, known.seen | (kind.ordinal() << 4));
        root.put(Player.PERSISTED_NBT_TAG, data);
        return known;
    }
}
