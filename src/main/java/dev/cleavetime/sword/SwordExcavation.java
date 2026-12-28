package dev.cleavetime.sword;

import dev.cleavetime.cleave.TerrainCut;
import dev.cleavetime.world.LoadedBlockView;
import dev.cleavetime.world.TerrainDestruction;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.shapes.CollisionContext;

/** One loaded chunk. Only plain terrain with no removal callbacks, POIs or emitted light
 * uses direct section writes. Other materials keep their normal block lifecycle. */
public final class SwordExcavation {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final Set<Block> TERRAIN = Set.of(Blocks.STONE,Blocks.DIRT,Blocks.GRASS_BLOCK,
            Blocks.COARSE_DIRT,Blocks.PODZOL,Blocks.DEEPSLATE,Blocks.GRANITE,Blocks.ANDESITE,Blocks.DIORITE,
            Blocks.TUFF,Blocks.CALCITE,Blocks.COBBLESTONE,Blocks.STONE_BRICKS,Blocks.GRAVEL,Blocks.SAND,
            Blocks.SANDSTONE,Blocks.RED_SAND,Blocks.RED_SANDSTONE,Blocks.CLAY,Blocks.NETHERRACK,Blocks.END_STONE,
            Blocks.COAL_ORE,Blocks.IRON_ORE,Blocks.COPPER_ORE,Blocks.GOLD_ORE,Blocks.DIAMOND_ORE,
            Blocks.DEEPSLATE_COAL_ORE,Blocks.DEEPSLATE_IRON_ORE,Blocks.DEEPSLATE_COPPER_ORE,
            Blocks.DEEPSLATE_GOLD_ORE,Blocks.DEEPSLATE_DIAMOND_ORE,
            Blocks.BASALT,Blocks.BLACKSTONE,Blocks.TERRACOTTA,Blocks.SNOW_BLOCK);
    // Accessed on the server thread. A later cut in the same chunk supersedes a queued snapshot.
    private static final WeakHashMap<LevelChunk, CompletableFuture<?>> pending = new WeakHashMap<>();
    private final LevelChunk chunk;
    private final int[] bottom = new int[256], top = new int[256];
    private int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
    private int columns;

    public SwordExcavation(LevelChunk chunk) {
        this.chunk = chunk;
        Arrays.fill(bottom,Integer.MAX_VALUE);
        Arrays.fill(top,Integer.MIN_VALUE);
    }

    public void column(int x,int z,int low,int high) {
        int key = (x&15)+16*(z&15);
        low = Math.max(low,chunk.getMinBuildHeight());
        high = Math.min(high,chunk.getMaxBuildHeight()-1);
        if (low>high) return;
        bottom[key] = low;
        top[key] = high;
        minY = Math.min(minY,low);
        maxY = Math.max(maxY,high);
        columns++;
    }

    /** Flush a set of surveyed columns without capturing collision for a later splash. */
    public void apply(ServerPlayer caster) { apply(caster,null); }

    /** A single travelling breach can remove cover before its last damage check.
     * Retain collision only, using the same compact snapshot as the sword. */
    public static final class BreachCover {
        private final SwordBeam.Cover removed=new SwordBeam.Cover();

        @Nullable public net.minecraft.world.phys.shapes.VoxelShape shape(BlockPos pos) {
            return removed.get(pos);
        }
    }

    /** Send confirmed block changes immediately. Lighting follows on its own. */
    public void applyBreach(ServerPlayer caster) { apply(caster,null,true); }

    public void applyBreach(ServerPlayer caster,BreachCover cover) { apply(caster,cover.removed,true); }

    void apply(ServerPlayer caster,@Nullable SwordBeam.Cover cover) { apply(caster,cover,false); }

    private void apply(ServerPlayer caster,@Nullable SwordBeam.Cover cover,boolean stream) {
        if (columns==0) return;
        var level = caster.serverLevel();
        if (!TerrainDestruction.allowed(level)) return;
        var view = new LoadedBlockView(level);
        var collision = CollisionContext.of(caster);
        var special = new LinkedHashMap<BlockPos,BlockState>();
        var pos = new BlockPos.MutableBlockPos();
        int baseX=chunk.getPos().getMinBlockX(), baseZ=chunk.getPos().getMinBlockZ();
        int[] lowEdit = new int[256], highEdit = new int[256];
        Arrays.fill(lowEdit,Integer.MAX_VALUE);
        Arrays.fill(highEdit,Integer.MIN_VALUE);
        boolean edited = false;
        var light = level.getChunkSource().getLightEngine();
        int last = Math.min(chunk.getSectionIndex(maxY),chunk.getHighestFilledSectionIndex());
        for (int i=chunk.getSectionIndex(minY); i<=last; i++) {
            var section = chunk.getSection(i);
            if (section.hasOnlyAir()) continue;
            int y0 = chunk.getSectionYFromSectionIndex(i)*16;
            if (cover==null && complete(y0) && !section.maybeHas(s -> !s.isAir() && !TERRAIN.contains(s.getBlock()))) {
                // Replace a homogeneous volume in one operation, retaining its original biomes.
                var air = new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY,AIR,PalettedContainer.Strategy.SECTION_STATES);
                chunk.getSections()[i] = new LevelChunkSection(air,section.getBiomes());
                light.updateSectionStatus(SectionPos.of(chunk.getPos(),y0>>4),true);
                for(int c=0;c<256;c++) {
                    lowEdit[c]=Math.min(lowEdit[c],y0);
                    highEdit[c]=y0+15;
                }
                edited=true;
                continue;
            }
            section.acquire();
            try {
                for(int c=0;c<256;c++) {
                    int first = Math.max(y0,bottom[c]), end = Math.min(y0+15,top[c]);
                    if (first>end) continue;
                    int x=c&15, z=c>>4;
                    for(int y=first;y<=end;y++) {
                        var state = section.getBlockState(x,y&15,z);
                        if (state.isAir()) continue;
                        if (TERRAIN.contains(state.getBlock())) {
                            if (cover!=null) cover.cube(baseX+x,y,baseZ+z);
                            section.setBlockState(x,y&15,z,AIR,false);
                            lowEdit[c]=Math.min(lowEdit[c],y);
                            highEdit[c]=y;
                            edited=true;
                        } else {
                            pos.set(baseX+x,y,baseZ+z);
                            if (state.hasBlockEntity() || state.getDestroySpeed(view,pos)<0
                                    || state.getBlock() instanceof LiquidBlock && !state.is(Blocks.WATER)) continue;
                            BlockPos p = pos.immutable();
                            if (cover!=null) {
                                var shape=state.getCollisionShape(view,p,collision);
                                cover.record(p,shape);
                            }
                            special.put(p,state);
                        }
                    }
                }
            } finally {
                section.release();
            }
            if(section.hasOnlyAir()) light.updateSectionStatus(SectionPos.of(chunk.getPos(),y0>>4),true);
        }
        var supports = new ArrayList<BlockPos>();
        if (edited) {
            chunk.setUnsaved(true);
            // Each heightmap has a different predicate. Revisit its old surface only once.
            for (var entry : chunk.getHeightmaps()) {
                Heightmap map = entry.getValue();
                for(int c=0;c<256;c++) {
                    int x=c&15,z=c>>4,y=map.getHighestTaken(x,z);
                    if(y>=lowEdit[c] && y<=highEdit[c])
                        map.update(x,y,z,chunk.getBlockState(pos.set(baseX+x,y,baseZ+z)));
                }
            }
            chunk.initializeLightSources();
            for(int c=0;c<256;c++) {
                if(highEdit[c]<lowEdit[c])continue;
                int x=baseX+(c&15), z=baseZ+(c>>4);
                var cap = new BlockPos(x,highEdit[c],z);
                light.checkBlock(cap);
                if(highEdit[c]>lowEdit[c])light.checkBlock(new BlockPos(x,lowEdit[c],z));
                if (!chunk.getBlockState(cap.above()).isAir()) supports.add(cap);
            }
            light.propagateLightSources(chunk.getPos());
        }
        SwordBreakEvents.during(level, () -> {
            // Source water evaporates; a waterlogged solid releases its own fluid normally.
            special.entrySet().removeIf(e -> {
                if(!e.getValue().is(Blocks.WATER))return false;
                level.setBlock(e.getKey(),AIR,Block.UPDATE_ALL);
                return true;
            });
            TerrainCut.apply(level,special);
            // Let the cut consume plants before support loss can scatter thousands of seeds.
            // Plants just outside the cut still receive vanilla neighbour updates and drop.
            for (var cap : supports) AIR.updateNeighbourShapes(level,cap,Block.UPDATE_CLIENTS);
        });
        if (edited) {
            var posKey = chunk.getPos();
            // A full packet with empty light masks keeps the current arrays. It
            // cannot install a stale sky snapshot while the threaded engine works.
            // The light-only follow-up dirties the real section meshes on receipt.
            if (stream) {
                var viewers=level.getChunkSource().chunkMap.getPlayers(posKey,false);
                if (!viewers.isEmpty()) {
                    var empty=new java.util.BitSet();
                    var terrain=new ClientboundLevelChunkWithLightPacket(chunk,light,empty,empty);
                    for (var player:viewers) player.connection.send(terrain);
                }
            }
            var ready = light.waitForPendingTasks(posKey.x, posKey.z);
            pending.put(chunk, ready);
            ready.thenRunAsync(() -> {
                if (!pending.remove(chunk, ready)
                        || level.getChunkSource().getChunkNow(posKey.x,posKey.z) != chunk) return;
                // Autosave can run between the edit and completion of threaded skylight.
                chunk.setUnsaved(true);
                var viewers = level.getChunkSource().chunkMap.getPlayers(posKey,false);
                if (viewers.isEmpty()) return;
                var packet = stream
                        ? new net.minecraft.network.protocol.game.ClientboundLightUpdatePacket(posKey,light,null,null)
                        : new ClientboundLevelChunkWithLightPacket(chunk,light,null,null);
                for (var player : viewers) player.connection.send(packet);
            }, level.getServer());
        }
    }

    private boolean complete(int y) {
        if (columns!=256)return false;
        for(int c=0;c<256;c++) if(bottom[c]>y || top[c]<y+15)return false;
        return true;
    }
}
