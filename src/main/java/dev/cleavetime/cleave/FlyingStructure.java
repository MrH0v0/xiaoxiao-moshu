package dev.cleavetime.cleave;

import dev.cleavetime.time.LocalTime;
import dev.cleavetime.time.HourStructures;
import dev.cleavetime.world.TerrainDestruction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.*;

public class FlyingStructure extends Entity {
    private static final EntityDataAccessor<CompoundTag> SHAPE =
        SynchedEntityData.defineId(FlyingStructure.class, EntityDataSerializers.COMPOUND_TAG);
    // Defer neighbour and shape updates until the entire structure has been moved.
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private Map<BlockPos,BlockState> blocks = Map.of();
    private final Map<BlockPos,CompoundTag> contents = new HashMap<>();
    private AABB localBounds;
    private ListTag snapshotBlocks;
    private boolean sharingSnapshot;
    private BlockPos sourceOrigin;
    private boolean impactFeedback = true;

    public FlyingStructure(EntityType<? extends FlyingStructure> type, Level level) {
        super(type,level);
        noPhysics = true;
    }

    public Map<BlockPos,BlockState> getRenderBlocks() { return blocks; }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(SHAPE,new CompoundTag());
    }

    boolean prepare(ServerLevel level, Set<BlockPos> positions, Vec3 motion, boolean impactFeedback) {
        this.impactFeedback = impactFeedback;
        BlockPos origin = positions.iterator().next();
        Map<BlockPos,BlockState> shape = new LinkedHashMap<>();
        for (BlockPos p : positions) {
            BlockPos offset = p.subtract(origin);
            shape.put(offset,level.getBlockState(p));
            BlockEntity be = level.getBlockEntity(p);
            if (be != null) contents.put(offset,be.saveWithFullMetadata(level.registryAccess()));
        }
        setPos(origin.getX(),origin.getY(),origin.getZ());
        setShape(shape);
        if (!LocalTime.transaction(level,getBoundingBox())) return false;
        sourceOrigin = origin.immutable();
        setDeltaMovement(motion);
        return true;
    }

    void removeSource(ServerLevel level) {
        BlockPos origin = blockPosition();
        for (BlockPos offset : blocks.keySet()) {
            BlockPos p = origin.offset(offset);
            LocalTime.beforeBlock(level,p,level.getBlockState(p),level.getBlockEntity(p));
            level.removeBlockEntity(p);
            level.setBlock(p,Blocks.AIR.defaultBlockState(),FLAGS);
        }
        notifyNeighbours(level, origin, true);
    }

    private void setShape(Map<BlockPos,BlockState> shape) {
        snapshotBlocks = null;
        install(shape);
        CompoundTag data = new CompoundTag();
        int[] entries = new int[shape.size()*4];
        int index = 0;
        for (var entry : shape.entrySet()) {
            BlockPos p = entry.getKey();
            entries[index++] = p.getX();
            entries[index++] = p.getY();
            entries[index++] = p.getZ();
            entries[index++] = Block.getId(entry.getValue());
        }
        data.putIntArray("cells",entries);
        entityData.set(SHAPE,data);
    }

    private void install(Map<BlockPos,BlockState> shape) {
        blocks = Collections.unmodifiableMap(shape);
        localBounds = null;
        for (BlockPos p : shape.keySet()) {
            AABB box = new AABB(p);
            localBounds = localBounds == null ? box : localBounds.minmax(box);
        }
        setBoundingBox(makeBoundingBox());
    }

    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (key.equals(SHAPE) && level().isClientSide) {
            int[] entries = entityData.get(SHAPE).getIntArray("cells");
            Map<BlockPos,BlockState> shape = new LinkedHashMap<>();
            for (int i=0;i+3<entries.length;i+=4)
                shape.put(new BlockPos(entries[i],entries[i+1],entries[i+2]),Block.stateById(entries[i+3]));
            install(shape);
        }
    }

    @Override protected AABB makeBoundingBox() {
        return localBounds == null ? super.makeBoundingBox() : localBounds.move(position());
    }

    @Override public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level) || blocks.isEmpty()) return;
        if (HourStructures.advance(level,this)) return;
        Vec3 v = getDeltaMovement();
        v = new Vec3(v.x*0.985, Math.max(-0.95,v.y-0.045), v.z*0.985);
        Vec3 next = position();
        // Move on each axis separately so a wall stops sideways drift while gravity continues.
        for (Vec3 step : List.of(new Vec3(0,v.y,0),new Vec3(v.x,0,0),new Vec3(0,0,v.z))) {
            if (step.lengthSqr() == 0) continue;
            Vec3 target = next.add(step);
            int clear = clearance(level,target);
            if (clear < 0) return; // Wait for the destination chunk.
            if (clear == 1) {
                next = target;
            } else if (step.y < 0) {
                BlockPos anchor = landingAnchor(level,next);
                if (settle(level,anchor)) return;
                setDeltaMovement(Vec3.ZERO);
                return;
            } else if (step.y > 0) v = new Vec3(v.x,0,v.z);
            else if (step.x != 0) v = new Vec3(0,v.y,v.z);
            else v = new Vec3(v.x,v.y,0);
        }
        setPos(next.x,next.y,next.z);
        setDeltaMovement(v);
        hasImpulse = true;
        if (sourceOrigin != null && tickCount >= 5) {
            if (position().distanceToSqr(Vec3.atLowerCornerOf(sourceOrigin)) >= 0.25) shakeCrown(level);
            sourceOrigin = null;
        }
    }

    private static boolean verticalLog(BlockState state) {
        return state.is(BlockTags.LOGS) && state.hasProperty(BlockStateProperties.AXIS)
            && state.getValue(BlockStateProperties.AXIS) == Direction.Axis.Y;
    }

    private void shakeCrown(ServerLevel level) {
        BlockPos cutLog = null, firstLeaf = null, farLeaf = null;
        for (var entry : blocks.entrySet()) {
            BlockPos offset = entry.getKey();
            BlockState state = entry.getValue();
            if (state.is(BlockTags.LEAVES)) {
                if (firstLeaf == null) firstLeaf = farLeaf = offset;
                else if (offset.distSqr(firstLeaf) > farLeaf.distSqr(firstLeaf)) farLeaf = offset;
            } else if (cutLog == null && verticalLog(state) && !blocks.containsKey(offset.below())) {
                BlockState stump = level.getBlockState(sourceOrigin.offset(offset).below());
                if (stump.is(state.getBlock()) && verticalLog(stump)) cutLog = offset;
            }
        }
        if (cutLog == null || firstLeaf == null) return;
        shedMaterial(level, cutLog, 4);
        shedMaterial(level, firstLeaf, 6);
        if (!farLeaf.equals(firstLeaf)) shedMaterial(level, farLeaf, 6);
    }

    private void shedMaterial(ServerLevel level, BlockPos offset, int count) {
        Vec3 at = position().add(Vec3.atCenterOf(offset));
        var material = new BlockParticleOption(ParticleTypes.BLOCK, blocks.get(offset));
        for (var viewer : level.players()) {
            if (viewer.distanceToSqr(at) <= 112 * 112)
                level.sendParticles(viewer, material, true, at.x, at.y, at.z, count, .33, .23, .33, .07);
        }
    }

    private int clearance(ServerLevel level, Vec3 at) {
        BlockPos lo = BlockPos.containing(at.add(1e-8,1e-8,1e-8));
        BlockPos hi = BlockPos.containing(at.add(1-1e-8,1-1e-8,1-1e-8));
        for (BlockPos corner : BlockPos.betweenClosed(lo,hi)) {
            for (BlockPos offset : blocks.keySet()) {
                BlockPos p = offset.offset(corner);
                if (level.isOutsideBuildHeight(p) || !level.getWorldBorder().isWithinBounds(p)) return 0;
                if (!level.hasChunkAt(p)) return -1;
                if (!level.getBlockState(p).isAir()) return 0;
            }
        }
        return 1;
    }

    private BlockPos landingAnchor(ServerLevel level, Vec3 at) {
        BlockPos nearest = BlockPos.containing(at.add(0.5,1e-8,0.5));
        if (clearance(level,Vec3.atLowerCornerOf(nearest.below())) == 0) return nearest;
        // A corner can hit a ledge even when rounding the horizontal centre misses it.
        BlockPos low = BlockPos.containing(at.add(1e-8,1e-8,1e-8));
        BlockPos high = BlockPos.containing(at.add(1-1e-8,1e-8,1-1e-8));
        for (BlockPos p : BlockPos.betweenClosed(low,high))
            if (clearance(level,Vec3.atLowerCornerOf(p.below())) == 0) return p.immutable();
        return nearest;
    }

    private boolean settle(ServerLevel level, BlockPos origin) {
        Vec3 at = Vec3.atLowerCornerOf(origin);
        if (clearance(level,at) != 1 || !LocalTime.transaction(level,localBounds.move(at))) return false;
        blocks.forEach((offset,state) -> level.setBlock(origin.offset(offset),state,FLAGS));
        contents.forEach((offset,tag) -> {
            BlockPos p = origin.offset(offset);
            BlockEntity be = level.getBlockEntity(p);
            if (be != null) {
                be.loadWithComponents(tag,level.registryAccess());
                be.setChanged();
            }
        });
        notifyNeighbours(level,origin,false);
        HourStructures.landed(level,this,origin);
        if (impactFeedback) CleaveEffects.land(level,origin,blocks);
        discard();
        return true;
    }

    /** Reserve the moving entity before taking ownership of the actual blocks and their current inventories. */
    public static FlyingStructure reclaim(ServerLevel level,BlockPos origin,Map<BlockPos,BlockState> oldShape) {
        if(!TerrainDestruction.allowed(level)) return null;
        Set<BlockPos> cells=new LinkedHashSet<>();
        cells.add(origin);
        for(var e:oldShape.entrySet()) {
            BlockPos at=origin.offset(e.getKey());
            if(!level.hasChunkAt(at) || !level.getBlockState(at).equals(e.getValue())) return null;
            cells.add(at);
        }
        var flight=new FlyingStructure(dev.cleavetime.CleaveTime.ASSEMBLY.get(),level);
        if(!flight.prepare(level,cells,Vec3.ZERO,true) || !level.addFreshEntity(flight)) return null;
        flight.removeSource(level);
        flight.sourceOrigin=null;
        return flight;
    }
    public boolean canOccupy(ServerLevel level,Vec3 at) { return clearance(level,at)==1; }
    public boolean landAt(ServerLevel level,BlockPos origin) { return settle(level,origin); }

    private void notifyNeighbours(ServerLevel level, BlockPos origin, boolean removed) {
        blocks.forEach((offset,state) -> {
            BlockPos p = origin.offset(offset);
            level.updateNeighborsAt(p,state.getBlock());
            if (!removed && state.hasAnalogOutputSignal()) level.updateNeighbourForOutputSignal(p,state.getBlock());
        });
    }

    /** History owns the returned tag and treats its shared shape list as immutable. */
    public boolean saveSnapshot(CompoundTag tag) {
        sharingSnapshot = true;
        try { return saveAsPassenger(tag); }
        finally { sharingSnapshot = false; }
    }

    public void loadSnapshot(CompoundTag tag) {
        sharingSnapshot = true;
        try { load(tag); }
        finally { sharingSnapshot = false; }
    }

    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        if (snapshotBlocks == null) snapshotBlocks = encodeBlocks();
        tag.putBoolean("impactFeedback",impactFeedback);
        tag.put("blocks",sharingSnapshot ? snapshotBlocks : snapshotBlocks.copy());
    }

    private ListTag encodeBlocks() {
        ListTag list = new ListTag();
        blocks.forEach((offset,state) -> {
            CompoundTag entry = new CompoundTag();
            entry.putLong("offset",offset.asLong());
            entry.put("state",NbtUtils.writeBlockState(state));
            if (contents.containsKey(offset)) entry.put("data",contents.get(offset).copy());
            list.add(entry);
        });
        return list;
    }

    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        sourceOrigin = null; // Loading or rewinding an existing flight never re-arms the one-shot.
        impactFeedback = !tag.contains("impactFeedback") || tag.getBoolean("impactFeedback");
        ListTag cells = tag.getList("blocks",Tag.TAG_COMPOUND);
        if (sharingSnapshot && cells == snapshotBlocks) return;
        Map<BlockPos,BlockState> shape = new LinkedHashMap<>();
        contents.clear();
        for (Tag item : cells) {
            CompoundTag entry = (CompoundTag)item;
            BlockPos offset = BlockPos.of(entry.getLong("offset"));
            shape.put(offset,NbtUtils.readBlockState(level().registryAccess().lookupOrThrow(Registries.BLOCK),entry.getCompound("state")));
            if (entry.contains("data")) contents.put(offset,entry.getCompound("data").copy());
        }
        setShape(shape);
        if (sharingSnapshot) snapshotBlocks = cells;
    }
}




