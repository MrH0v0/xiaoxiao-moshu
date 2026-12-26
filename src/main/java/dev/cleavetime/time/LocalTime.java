package dev.cleavetime.time;

import dev.cleavetime.cleave.FlyingStructure;
import dev.cleavetime.mixin.BlockEventAccessor;
import dev.cleavetime.mixin.LivingDeathAccessor;
import dev.cleavetime.mixin.LoadedChunksAccessor;
import dev.cleavetime.world.TerrainDestruction;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockEventData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One bounded, server-thread journal per dimension. Ordinary blocks are observed only on write. */
public final class LocalTime {
    public static final int HISTORY_TICKS = 400;
    public static final int HALF_SIZE = 80;
    public static final int MAX_REWOUND_BLOCKS = 12;
    public enum Result { SUCCESS, HISTORY_UNAVAILABLE, BOUNDARY, CONFLICT, TERRAIN_PROTECTED }
    private static final Map<ServerLevel, Timeline> LEVELS = new IdentityHashMap<>();
    private LocalTime() {}

    static AABB area(BlockPos center) {
        return new AABB(center.getX()-HALF_SIZE,center.getY()-HALF_SIZE,center.getZ()-HALF_SIZE,
            center.getX()+HALF_SIZE,center.getY()+HALF_SIZE,center.getZ()+HALF_SIZE);
    }
    static boolean inside(AABB a, BlockPos p) { return a.contains(p.getX(),p.getY(),p.getZ()); }

    // A whole block ending on the upper plane fits. A point exactly on that plane belongs outside.
    private static AABB point(Vec3 p) {
        return new AABB(p.x,p.y,p.z,Math.nextUp(p.x),Math.nextUp(p.y),Math.nextUp(p.z));
    }
    private static boolean contains(AABB a, AABB b) {
        return b.minX>=a.minX && b.minY>=a.minY && b.minZ>=a.minZ
            && b.maxX<=a.maxX && b.maxY<=a.maxY && b.maxZ<=a.maxZ;
    }
    private static boolean crosses(AABB a, AABB b) { return a.intersects(b) && !contains(a,b); }
    private static AABB extent(Entity entity) {
        return entity instanceof FlyingStructure ? entity.getBoundingBox() : point(entity.position());
    }

    private record BlockBefore(BlockState state, CompoundTag tag) {
        static BlockBefore capture(ServerLevel level, BlockState state, BlockEntity be) {
            return new BlockBefore(state,be == null ? null : be.saveWithFullMetadata(level.registryAccess()));
        }
    }
    // Age advances even for a seed lying still. Keep the changing values apart so
    // consecutive snapshots can share the rest of the serialized entity.
    private record DropTick(short age, short delay, Vec3 pos, Vec3 motion) {
        static DropTick take(CompoundTag tag) {
            var tick = new DropTick(tag.getShort("Age"),tag.getShort("PickupDelay"),
                    vector(tag,"Pos"),vector(tag,"Motion"));
            tag.remove("Age");
            tag.remove("PickupDelay");
            tag.remove("Pos");
            tag.remove("Motion");
            return tick;
        }
        private static ListTag encode(Vec3 v) {
            var list=new ListTag();
            list.add(net.minecraft.nbt.DoubleTag.valueOf(v.x));
            list.add(net.minecraft.nbt.DoubleTag.valueOf(v.y));
            list.add(net.minecraft.nbt.DoubleTag.valueOf(v.z));
            return list;
        }
        void restore(CompoundTag data) {
            data.putShort("Age",age);
            data.putShort("PickupDelay",delay);
            data.put("Pos",encode(pos));
            data.put("Motion",encode(motion));
        }
    }
    // NeoForge 21.0 only exposes the protected map constructor. Keep the snapshot size hint.
    private static final class SnapshotTag extends CompoundTag {
        SnapshotTag(int size) { super(HashMap.newHashMap(size)); }
    }
    private record EntityBefore(CompoundTag tag, AABB extent, Pose pose, float head, float body, int age, UUID vehicle, DropTick drop) {
        static EntityBefore capture(Entity e, EntityBefore previous) {
            boolean item = e.getClass() == ItemEntity.class;
            CompoundTag tag = previous==null ? new CompoundTag() :
                    new SnapshotTag(previous.tag.size() + (item ? 4 : 0));
            boolean saved = e instanceof FlyingStructure flight ? flight.saveSnapshot(tag) : e.saveAsPassenger(tag);
            if (!saved) return null;
            tag.remove("Passengers");
            DropTick drop=item?DropTick.take(tag):null;
            var box=LocalTime.extent(e);
            if (previous != null) {
                if(box.equals(previous.extent))box=previous.extent;
                if (tag.equals(previous.tag)) tag = previous.tag;
                else {
                    // Large inventories, equipment, attributes and flight shape lists rarely change.
                    for (String key : tag.getAllKeys()) {
                        var old = previous.tag.get(key);
                        if (old != null && old.equals(tag.get(key))) tag.put(key,old);
                    }
                }
            }
            return new EntityBefore(tag,box,e.getPose(),e.getYHeadRot(),
                e instanceof LivingEntity living ? living.yBodyRot : e.getYRot(),e.tickCount,
                e.getVehicle()==null ? null : e.getVehicle().getUUID(),drop);
        }
        CompoundTag forLoad() {
            // Registries and NeoForge attachments may retain nested tags passed to load.
            // Only the flight shape list has a verified immutable sharing contract.
            CompoundTag copy=new CompoundTag();
            for (String key : tag.getAllKeys()) copy.put(key,key.equals("blocks") && tag.getString("id").equals("cleavetime:flying_structure")
                ? tag.get(key) : tag.get(key).copy());
            if(drop!=null)drop.restore(copy);
            return copy;
        }
        void load(Entity e) {
            if (e instanceof LivingEntity living) living.removeAllEffects();
            CompoundTag data=forLoad();
            if (e instanceof FlyingStructure structure) structure.loadSnapshot(data);
            else e.load(data);
            e.setPose(pose);
            e.setYHeadRot(head);
            e.setYBodyRot(body);
            e.tickCount = age;
            if (e instanceof LivingEntity living) {
                if (living.getHealth()>0) ((LivingDeathAccessor)living).cleavetime$setDead(false);
                ((LivingDeathAccessor)living).cleavetime$syncEquipment();
            }
            e.hurtMarked = true;
        }
    }
    private record PlayerBefore(ListTag items, ListTag enderChest, ItemStack carried, int level, int total, float progress) {
        static PlayerBefore capture(ServerPlayer p) {
            return new PlayerBefore(p.getInventory().save(new ListTag()),p.getEnderChestInventory().createTag(p.registryAccess()),p.containerMenu.getCarried().copy(),
                p.experienceLevel,p.totalExperience,p.experienceProgress);
        }
        boolean same(PlayerBefore other) {
            return items.equals(other.items) && enderChest.equals(other.enderChest) && ItemStack.matches(carried,other.carried)
                && level==other.level && total==other.total && progress==other.progress;
        }
        void restore(ServerPlayer p) {
            p.getInventory().load(items.copy());
            p.getEnderChestInventory().fromTag(enderChest.copy(),p.registryAccess());
            p.containerMenu.setCarried(carried.copy());
            p.experienceLevel=level; p.totalExperience=total; p.experienceProgress=progress;
            p.connection.send(new ClientboundSetExperiencePacket(progress,total,level));
            p.inventoryMenu.broadcastChanges();
            p.containerMenu.broadcastChanges();
        }
    }
    private record PlayerSample(PlayerBefore state, Vec3 position) {}
    private record Transfer(UUID player, AABB path, PlayerBefore before) {}
    private record ChunkHistory(LevelChunk chunk, long since) {}

    private static final class Frame {
        final Map<BlockPos,BlockBefore> blocks = new HashMap<>();
        // A null previous entity denotes a birth. containsKey must distinguish this from no edit.
        final Map<UUID,EntityBefore> entities = new HashMap<>();
        final Map<Long,ScheduledWork> schedules = new HashMap<>();
        final List<AABB> transactions = new ArrayList<>();
        final Map<UUID,AABB> travel = new HashMap<>();
        final Map<UUID,AABB> linked = new HashMap<>();
        final Map<UUID,AABB> newDrops = new HashMap<>();
        final List<AABB> gaps = new ArrayList<>();
        final List<Transfer> transfers = new ArrayList<>();
        final List<BlockEventData> events;
        final long gameTime;
        Frame(ServerLevel level) {
            events = List.copyOf(((BlockEventAccessor)level).cleavetime$events());
            gameTime = level.getGameTime();
        }
    }
    private static final class Timeline {
        final Deque<Frame> history = new ArrayDeque<>();
        // ChunkPos packs x and z into a long. Boxed Long hashes collapse nearby
        // diagonals (x ^ z). Reuse primitive-key storage across full-world samples.
        final LongOpenHashSet loaded = new LongOpenHashSet();
        final Long2ObjectOpenHashMap<ChunkHistory> chunks = new Long2ObjectOpenHashMap<>();
        final Map<BlockPos,BlockBefore> blockEntities = new HashMap<>();
        final Map<UUID,EntityBefore> entities = new HashMap<>();
        final Long2ObjectOpenHashMap<ScheduledWork> schedules = new Long2ObjectOpenHashMap<>();
        final Map<UUID,PlayerSample> players = new HashMap<>();
        final Map<UUID,AABB> opened = new HashMap<>();
        final Map<UUID,AABB> paths = new HashMap<>();
        Frame open;
        long tick;
        boolean applying;
        Entity reservation;
    }

    public static void tickStart(ServerLevel level) {
        if (LEVELS.containsKey(level)) return;
        Timeline t = new Timeline();
        LEVELS.put(level,t);
        sample(level,t,true);
        t.open = new Frame(level);
    }
    public static void tickEnd(ServerLevel level) {
        tickStart(level);
        Timeline t = LEVELS.get(level);
        sample(level,t,false);
        if (t.history.size() == HISTORY_TICKS) t.history.removeFirst();
        t.history.addLast(t.open);
        t.tick++;
        t.open = new Frame(level);
    }
    public static void unload(ServerLevel level) { LEVELS.remove(level); }
    public static boolean tracking(ServerLevel level) { return LEVELS.containsKey(level); }
    /** Sample this one body's path backwards through the existing journal, stopping at its birth. */
    public static List<Vec3> pastPath(ServerLevel level,Entity entity,int ticks) {
        List<Vec3> result=new ArrayList<>();
        result.add(entity.position());
        Timeline t=LEVELS.get(level);
        if(t==null) return result;
        EntityBefore sample=t.entities.get(entity.getUUID());
        var frames=t.history.descendingIterator();
        while(frames.hasNext() && result.size()<=ticks) {
            Frame f=frames.next();
            if(f.entities.containsKey(entity.getUUID())) sample=f.entities.get(entity.getUUID());
            if(sample==null) break;
            result.add(sample.drop!=null ? sample.drop.pos : vector(sample.tag,"Pos"));
        }
        return result;
    }
    private static Vec3 vector(CompoundTag tag,String name) {
        var v=tag.getList(name,6);
        return new Vec3(v.getDouble(0),v.getDouble(1),v.getDouble(2));
    }
    /** Reprise restores bodily state only. Equipment and container contents remain under their current ownership. */
    static boolean reprise(ServerLevel level, LivingEntity entity,int ticks) {
        Timeline t=LEVELS.get(level);
        if(t==null || t.history.size()<ticks) return false;
        EntityBefore prior=t.entities.get(entity.getUUID());
        var frames=t.history.descendingIterator();
        for(int i=0;i<ticks;i++) {
            Frame f=frames.next();
            if(f.entities.containsKey(entity.getUUID())) prior=f.entities.get(entity.getUUID());
            if(prior==null) return false;
        }
        var tag=prior.tag;
        Vec3 p=vector(tag,"Pos"),motion=vector(tag,"Motion");
        if(!level.hasChunkAt(BlockPos.containing(p)) || !level.getWorldBorder().isWithinBounds(BlockPos.containing(p))
                || !level.noCollision(entity,entity.getBoundingBox().move(p.subtract(entity.position())))) return false;
        entity.stopRiding();
        var rot=tag.getList("Rotation",5);
        entity.moveTo(p.x,p.y,p.z,rot.getFloat(0),rot.getFloat(1));
        entity.setDeltaMovement(motion);
        entity.hurtMarked=true;
        entity.setHealth(tag.getFloat("Health"));
        entity.setRemainingFireTicks(tag.getShort("Fire"));
        entity.setAirSupply(tag.getShort("Air"));
        entity.fallDistance=tag.getFloat("FallDistance");
        level.getChunkSource().broadcast(entity,new ClientboundTeleportEntityPacket(entity));
        return true;
    }
    public static boolean suppressSpawn(ServerLevel level, Entity entity) {
        Timeline t = LEVELS.get(level);
        return t!=null && t.applying && t.reservation!=entity;
    }
    public static void chunkUnloaded(ServerLevel level, ChunkPos pos) {
        Timeline t = LEVELS.get(level);
        if (t!=null) t.chunks.remove(pos.toLong());
    }
    public static void beforeBlock(ServerLevel level, BlockPos pos, BlockState state, BlockEntity be) {
        Timeline t = LEVELS.get(level);
        if (t==null || t.open==null || !level.getServer().isSameThread()) return;
        t.open.blocks.computeIfAbsent(pos.immutable(),key -> {
            BlockBefore baseline = t.blockEntities.get(key);
            return baseline!=null ? baseline : BlockBefore.capture(level,state,be);
        });
    }

    public static boolean transaction(ServerLevel level, AABB bounds) {
        Timeline t = LEVELS.get(level);
        if (t!=null && t.open!=null && !t.applying) t.open.transactions.add(bounds);
        return true;
    }
    public static void transfer(Entity a, Entity b) {
        AABB path=extent(a).minmax(extent(b));
        link(a,path);
        link(b,path);
    }
    public static void link(Entity participant, AABB path) {
        if (!(participant.level() instanceof ServerLevel level)) return;
        Timeline t=LEVELS.get(level);
        if (t==null || t.open==null || t.applying) return;
        t.open.linked.merge(participant.getUUID(),path,AABB::minmax);
    }
    public static void opening(ServerLevel level, UUID player, BlockPos pos) {
        Timeline t = LEVELS.get(level);
        if (t==null) return;
        AABB bounds = new AABB(pos);
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock chest &&
            ChestBlock.getContainer(chest,state,level,pos,false) instanceof CompoundContainer combined) {
            BlockPos other = pos.relative(ChestBlock.getConnectedDirection(state));
            if (level.getBlockEntity(other) instanceof Container half && combined.contains(half)) bounds=bounds.minmax(new AABB(other));
        }
        t.opened.merge(player,bounds,AABB::minmax);
    }
    public static void joined(ServerLevel level, Entity e, boolean disk) {
        Timeline t = LEVELS.get(level);
        if (t==null || t.open==null || e instanceof Player || !level.getServer().isSameThread()) return;
        t.paths.merge(e.getUUID(),extent(e),AABB::minmax);
        if (!t.applying && (e instanceof ItemEntity || e instanceof ExperienceOrb)) t.open.newDrops.put(e.getUUID(),extent(e));
        if (disk) t.open.gaps.add(extent(e));
    }
    public static void left(ServerLevel level, Entity e) {
        Timeline t = LEVELS.get(level);
        if (t==null || t.open==null || !level.getServer().isSameThread()) return;
        if (e instanceof ServerPlayer p) {
            samplePlayer(t,p,false);
            t.players.remove(p.getUUID());
            t.opened.remove(p.getUUID());
            return;
        }
        t.paths.merge(e.getUUID(),extent(e),AABB::minmax);
        if (e.getRemovalReason()==null || !e.getRemovalReason().shouldDestroy()) t.open.gaps.add(extent(e));
    }

    private static void sample(ServerLevel level, Timeline t, boolean initial) {
        var loaded=t.loaded;
        loaded.clear();
        Map<BlockPos,BlockBefore> nextBlocks = new HashMap<>();
        for (var holder : ((LoadedChunksAccessor)level.getChunkSource().chunkMap).cleavetime$loadedChunks()) {
            ChunkPos pos = holder.getPos();
            LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x,pos.z);
            if (chunk==null) continue;
            long key=pos.toLong();
            loaded.add(key);
            ChunkHistory old=t.chunks.get(key);
            // When first observed mid-tick, the next boundary is the first complete baseline.
            if (old==null || old.chunk!=chunk) t.chunks.put(key,new ChunkHistory(chunk,t.tick+(initial?0:1)));
            ScheduledWork queue = ScheduledWork.capture(chunk);
            ScheduledWork prior = t.schedules.getOrDefault(key,ScheduledWork.EMPTY);
            if (!queue.equals(prior)) {
                if (!initial) t.open.schedules.putIfAbsent(key,prior);
                if (queue==ScheduledWork.EMPTY) t.schedules.remove(key);
                else t.schedules.put(key,queue);
            }
            for (var bePos : chunk.getBlockEntitiesPos()) {
                BlockBefore before=t.blockEntities.get(bePos);
                BlockBefore now=BlockBefore.capture(level,chunk.getBlockState(bePos),chunk.getBlockEntity(bePos));
                if (before!=null && !before.equals(now) && !initial) t.open.blocks.putIfAbsent(bePos,before);
                nextBlocks.put(bePos,now.equals(before)?before:now);
            }
        }
        t.chunks.keySet().retainAll(loaded);
        t.schedules.keySet().retainAll(loaded);
        if (!initial) {
            for (var entry : t.blockEntities.entrySet()) if (!nextBlocks.containsKey(entry.getKey()) &&
                loaded.contains(ChunkPos.asLong(entry.getKey()))) t.open.blocks.putIfAbsent(entry.getKey(),entry.getValue());
        }
        t.blockEntities.clear();
        t.blockEntities.putAll(nextBlocks);

        Map<UUID,EntityBefore> next = new HashMap<>();
        for (Entity e : level.getAllEntities()) {
            if (e instanceof ServerPlayer p) { samplePlayer(t,p,initial); continue; }
            if (e instanceof Player) continue;
            UUID id=e.getUUID();
            EntityBefore old=t.entities.get(id);
            EntityBefore current=EntityBefore.capture(e,old);
            if (current==null) {
                if (!initial) t.open.gaps.add(extent(e));
                continue;
            }
            next.put(id,current);
            if (!initial && !current.equals(old)) recordEntity(t,id,old,current.extent);
            if (!initial && (e instanceof FlyingStructure || e.isPassenger() || e.isVehicle()) && old!=null && !old.extent.equals(current.extent))
                t.open.transactions.add(old.extent.minmax(current.extent));
        }
        if (!initial) {
            for (var entry : t.entities.entrySet()) if (!next.containsKey(entry.getKey())) recordEntity(t,entry.getKey(),entry.getValue(),entry.getValue().extent);
            t.paths.forEach((id,path) -> t.open.travel.merge(id,path,AABB::minmax));
        }
        t.paths.clear();
        t.entities.clear();
        t.entities.putAll(next);
    }
    private static void recordEntity(Timeline t, UUID id, EntityBefore before, AABB end) {
        if (!t.open.entities.containsKey(id)) t.open.entities.put(id,before);
        if (before!=null && !before.extent.equals(end)) t.paths.merge(id,before.extent.minmax(end),AABB::minmax);
        else if (t.paths.containsKey(id)) t.paths.merge(id,end,AABB::minmax);
    }
    private static void samplePlayer(Timeline t, ServerPlayer p, boolean initial) {
        UUID id=p.getUUID();
        PlayerBefore now=PlayerBefore.capture(p);
        PlayerSample old=t.players.put(id,new PlayerSample(now,p.position()));
        if (!initial && old!=null && !old.state.same(now)) {
            AABB path=point(old.position).minmax(point(p.position()));
            AABB menu=t.opened.get(id);
            t.open.transfers.add(new Transfer(id,menu==null?path:path.minmax(menu),old.state));
        }
        if (p.containerMenu==p.inventoryMenu) t.opened.remove(id);
    }

    private static final class Plan {
        final Map<BlockPos,BlockBefore> blocks = new LinkedHashMap<>();
        final Map<BlockPos,BlockEntity> preparedBlocks = new HashMap<>();
        final Map<UUID,EntityBefore> entities = new HashMap<>();
        final Map<UUID,Entity> spawn = new HashMap<>();
        final Map<Long,ScheduledWork> queues = new HashMap<>();
        PlayerBefore inventory;
    }

    /** Pins the twenty seconds selected at button release until the clock strikes. */
    public static final class RewindPoint {
        private final Timeline timeline;
        private final long releaseTick;
        private final List<Frame> history;

        private RewindPoint(Timeline timeline) {
            this.timeline = timeline;
            this.releaseTick = timeline.tick;
            this.history = List.copyOf(timeline.history);
        }
    }

    public static RewindPoint mark(ServerLevel level) {
        Timeline timeline = LEVELS.get(level);
        return timeline == null || timeline.history.size() < HISTORY_TICKS ? null : new RewindPoint(timeline);
    }

    /** Read the first edit at or after the earliest possible release minus twenty seconds.
     * Never reserve a rewind, load a chunk, serialize a container or write to the world here. */
    public static Map<BlockPos,BlockState> preview(ServerLevel level, BlockPos center, int ticksUntilReady) {
        Timeline t = LEVELS.get(level);
        if (t == null || ticksUntilReady < 0 || ticksUntilReady >= HISTORY_TICKS) return Map.of();
        long target = t.tick + ticksUntilReady - HISTORY_TICKS;
        if (target < t.tick - t.history.size()) return Map.of();
        long tick = t.tick - t.history.size();
        var seen = new LongOpenHashSet();
        var cells = new TreeMap<BlockPos,BlockState>(Comparator.comparingDouble((BlockPos p) -> p.distSqr(center))
                .thenComparingLong(BlockPos::asLong));
        // Bound work even after a very large terrain cut. Oldest first preserves the
        // correct historical state of every selected cell even if the scan ends early.
        int budget = 32768;
        boolean protectedTerrain = !TerrainDestruction.allowed(level);
        var frames = new ArrayList<>(t.history);
        frames.add(t.open);
        scan: for (Frame f : frames) {
            if (tick++ < target) continue;
            for (var entry : f.blocks.entrySet()) {
                if (--budget < 0) break scan;
                BlockPos p = entry.getKey();
                if (p.distSqr(center) > RewindMemory.RADIUS*RewindMemory.RADIUS || !seen.add(p.asLong())) continue;
                ChunkHistory chunk = t.chunks.get(ChunkPos.asLong(p));
                if (chunk == null || chunk.since > target ||
                        level.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4) != chunk.chunk) continue;
                BlockState old = entry.getValue().state, live = chunk.chunk.getBlockState(p);
                if (old == live || protectedTerrain && !live.isAir() && live.getBlock() != old.getBlock()) continue;
                if (old.getRenderShape() != RenderShape.MODEL && live.getRenderShape() != RenderShape.MODEL) continue;
                cells.put(p,old);
                if (cells.size() > RewindMemory.LIMIT) cells.pollLastEntry();
            }
        }
        return cells;
    }

    public static Result check(ServerPlayer caster, BlockPos center, RewindPoint point) {
        return rewind(caster, center, point, false, null);
    }

    public static Result restore(ServerPlayer caster, BlockPos center) {
        return restore(caster, center, null);
    }

    /** The callback receives only block-state writes from a successfully committed rewind. */
    public static Result restore(ServerPlayer caster, BlockPos center,
                                 java.util.function.Consumer<List<BlockPos>> onRestored) {
        return restore(caster, center, mark(caster.serverLevel()), onRestored);
    }

    public static Result restore(ServerPlayer caster, BlockPos center, RewindPoint point,
                                 java.util.function.Consumer<List<BlockPos>> onRestored) {
        return rewind(caster, center, point, true, onRestored == null ? null : (samples, landing) -> onRestored.accept(samples));
    }

    public static Result restoreWithLanding(ServerPlayer caster, BlockPos center, RewindPoint point,
                                 java.util.function.BiConsumer<List<BlockPos>,BlockPos> onRestored) {
        return rewind(caster, center, point, true, onRestored);
    }

    private static Result rewind(ServerPlayer caster, BlockPos center, RewindPoint point, boolean apply,
                                 java.util.function.BiConsumer<List<BlockPos>,BlockPos> onRestored) {
        ServerLevel level=caster.serverLevel();
        Timeline t=LEVELS.get(level);
        if (point==null || point.timeline!=t || t.tick-point.releaseTick>t.history.size())
            return Result.HISTORY_UNAVAILABLE;
        sample(level,t,false); // Include changes between normal level ticks and earlier releases in this tick.
        long targetTick=point.releaseTick-HISTORY_TICKS;
        AABB area=area(center);
        Plan plan=new Plan();
        int minX=(center.getX()-HALF_SIZE)>>4, maxX=(center.getX()+HALF_SIZE-1)>>4;
        int minZ=(center.getZ()-HALF_SIZE)>>4, maxZ=(center.getZ()+HALF_SIZE-1)>>4;
        for (int x=minX;x<=maxX;x++) for (int z=minZ;z<=maxZ;z++) {
            long key=ChunkPos.asLong(x,z);
            ChunkHistory chunk=t.chunks.get(key);
            if (chunk==null || chunk.since>targetTick || level.getChunkSource().getChunkNow(x,z)!=chunk.chunk)
                return Result.HISTORY_UNAVAILABLE;
            plan.queues.put(key,t.schedules.getOrDefault(key,ScheduledWork.EMPTY));
        }
        List<Frame> frames=new ArrayList<>(point.history);
        // Changes made while the clock closes are part of the same rewind. Recheck
        // transactions and chunk continuity against the live world before applying it.
        if (t.tick > point.releaseTick) {
            long index = t.tick - t.history.size();
            for (Frame frame : t.history) if (index++ >= point.releaseTick) frames.add(frame);
        }
        frames.add(t.open);
        boolean outsideInventory=false;
        Set<UUID> crossing=new HashSet<>();
        Map<UUID,AABB> movement=new HashMap<>();
        Map<UUID,AABB> links=new HashMap<>();
        Set<AABB> reversedTransactions=new LinkedHashSet<>();
        AABB inventoryPath=null;
        for (Frame f : frames) {
            for (AABB gap : f.gaps) if (area.intersects(gap)) return Result.HISTORY_UNAVAILABLE;
            for (AABB bounds : f.transactions) {
                if (crosses(area,bounds)) return Result.BOUNDARY;
                if (area.intersects(bounds)) reversedTransactions.add(bounds);
            }
            f.travel.forEach((id,path) -> movement.merge(id,path,AABB::minmax));
            f.linked.forEach((id,path) -> links.merge(id,path,AABB::minmax));
            // Loose drops created by an edited block or death belong to that source.
            // Match the few cells around the drop rather than scanning all modified terrain.
            for (var birth : f.newDrops.entrySet()) {
                AABB contact=birth.getValue().inflate(1.25);
                BlockPos base=BlockPos.containing(contact.minX,contact.minY,contact.minZ);
                BlockPos end=BlockPos.containing(contact.maxX,contact.maxY,contact.maxZ);
                for (BlockPos p : BlockPos.betweenClosed(base,end)) if (f.blocks.containsKey(p))
                    links.merge(birth.getKey(),birth.getValue().minmax(new AABB(p)),AABB::minmax);
                for (AABB tx : f.transactions) if (contact.intersects(tx)) links.merge(birth.getKey(),tx.minmax(birth.getValue()),AABB::minmax);
                for (Transfer transfer : f.transfers) if (contact.intersects(transfer.path))
                    links.merge(birth.getKey(),transfer.path.minmax(birth.getValue()),AABB::minmax);
            }
            for (Transfer transfer : f.transfers) {
                if (!area.intersects(transfer.path)) {
                    if (transfer.player.equals(caster.getUUID())) outsideInventory=true;
                } else {
                    if (!transfer.player.equals(caster.getUUID()) || !contains(area,transfer.path)) return Result.BOUNDARY;
                    if (plan.inventory==null) plan.inventory=transfer.before;
                    inventoryPath=inventoryPath==null?transfer.path:inventoryPath.minmax(transfer.path);
                }
            }
        }
        if (plan.inventory!=null && outsideInventory) return Result.BOUNDARY;
        for (var entry : movement.entrySet()) if (crosses(area,entry.getValue())) {
            crossing.add(entry.getKey());
            AABB dependency=links.get(entry.getKey());
            if (dependency!=null && area.intersects(dependency)) return Result.BOUNDARY;
        }
        for (AABB dependency : links.values()) if (crosses(area,dependency)) return Result.BOUNDARY;
        for (Frame f : frames.reversed()) {
            for (var entry : f.blocks.entrySet()) if (inside(area,entry.getKey())) plan.blocks.put(entry.getKey(),entry.getValue());
            plan.entities.putAll(f.entities);
            f.schedules.forEach((key,queue) -> { if (plan.queues.containsKey(key)) plan.queues.put(key,queue); });
        }
        boolean terrainDestruction=TerrainDestruction.allowed(level);
        for (var it=plan.blocks.entrySet().iterator();it.hasNext();) {
            var entry=it.next();
            BlockPos pos=entry.getKey();
            BlockBefore before=entry.getValue();
            BlockState live=level.getBlockState(pos);
            if (!terrainDestruction && !live.isAir() && live.getBlock()!=before.state.getBlock())
                return Result.TERRAIN_PROTECTED;
            if (before.equals(BlockBefore.capture(level,live,level.getBlockEntity(pos)))) { it.remove(); continue; }
            if (before.tag!=null) {
                BlockEntity prepared=BlockEntity.loadStatic(pos,before.state,before.tag.copy(),level.registryAccess());
                if (prepared==null) return Result.CONFLICT;
                plan.preparedBlocks.put(pos,prepared);
            }
        }
        for (var it=plan.entities.entrySet().iterator();it.hasNext();) {
            var entry=it.next();
            UUID id=entry.getKey();
            if (crossing.contains(id)) { it.remove(); continue; }
            EntityBefore past=entry.getValue();
            Entity current=level.getEntity(id);
            if ((past==null || !area.intersects(past.extent)) && (current==null || !area.intersects(extent(current)))) { it.remove(); continue; }
            if (past!=null && !contains(area,past.extent) || current!=null && !contains(area,extent(current))) return Result.BOUNDARY;
            if (current instanceof Player || current!=null && (current.getVehicle() instanceof Player ||
                current.getPassengers().stream().anyMatch(Player.class::isInstance))) return Result.BOUNDARY;
            if (past!=null && current==null) {
                Entity prepared=EntityType.loadEntityRecursive(past.forLoad(),level,e -> e);
                if (prepared==null || !prepared.getUUID().equals(id)) return Result.CONFLICT;
                plan.spawn.put(id,prepared);
            }
        }
        for (EntityBefore rider : plan.entities.values()) {
            if (rider==null || rider.vehicle==null) continue;
            if (plan.entities.containsKey(rider.vehicle)) {
                if (plan.entities.get(rider.vehicle)==null) return Result.CONFLICT;
            } else {
                Entity mount=level.getEntity(rider.vehicle);
                if (mount==null || mount instanceof Player || !contains(area,extent(mount))) return Result.BOUNDARY;
            }
        }

        if (!apply) return Result.SUCCESS;
        // Reserve every historical UUID before changing any block, inventory or existing entity.
        t.applying=true;
        try {
            List<Entity> added=new ArrayList<>();
            for (Entity entity : plan.spawn.values()) {
                t.reservation=entity;
                if (!level.addFreshEntity(entity)) {
                    added.forEach(Entity::discard);
                    return Result.CONFLICT;
                }
                added.add(entity);
            }
            t.reservation=null;
            BlockPos observer = caster.blockPosition();
            Comparator<BlockPos> nearest = Comparator.comparingDouble((BlockPos p) -> p.distSqr(observer))
                    .thenComparingLong(BlockPos::asLong);
            PriorityQueue<BlockPos> samples = new PriorityQueue<>(MAX_REWOUND_BLOCKS, nearest.reversed());
            // Keep the existing twelve nearest samples in their original order. A
            // restored lamp at the break can be farther away than all twelve.
            class Landing {
                BlockPos pos;
                double score = Double.POSITIVE_INFINITY;
                void consider(BlockPos p, BlockState state) {
                    if (state.getRenderShape() != RenderShape.MODEL) return;
                    double d = p.distSqr(center);
                    if (d <= RewindMemory.RADIUS*RewindMemory.RADIUS && state.getLightEmission(level,p) > 0)
                        d -= RewindMemory.RADIUS*RewindMemory.RADIUS + 1;
                    if (d < score || d == score && p.asLong() < pos.asLong()) { score = d; pos = p; }
                }
            }
            Landing landing = new Landing();
            plan.entities.forEach((id,before) -> {
                if (before==null) level.getEntity(id).discard();
            });
            plan.blocks.forEach((pos,before) -> {
                BlockState state=level.getBlockState(pos);
                beforeBlock(level,pos,state,level.getBlockEntity(pos));
                if (state!=before.state) {
                    level.removeBlockEntity(pos);
                    boolean changed = level.setBlock(pos,before.state,2|16|32);
                    if (changed && onRestored != null && level.getBlockState(pos) == before.state) {
                        landing.consider(pos,before.state);
                        if (samples.size() < MAX_REWOUND_BLOCKS) samples.add(pos);
                        else if (nearest.compare(pos, samples.element()) < 0) {
                            samples.remove();
                            samples.add(pos);
                        }
                    }
                }
                if (before.tag!=null) {
                    BlockEntity existing=level.getBlockEntity(pos);
                    if (existing==null || existing.getType()!=plan.preparedBlocks.get(pos).getType()) {
                        existing=plan.preparedBlocks.get(pos);
                        level.setBlockEntity(existing);
                    } else existing.loadWithComponents(before.tag.copy(),level.registryAccess());
                    existing.setChanged();
                    level.sendBlockUpdated(pos,before.state,before.state,2);
                }
            });
            plan.entities.forEach((id,before) -> {
                if (before==null) return;
                Entity e=level.getEntity(id);
                before.load(e);
                level.getChunkSource().broadcast(e,new ClientboundTeleportEntityPacket(e));
            });
            plan.entities.forEach((id,before) -> {
                if (before==null) return;
                Entity rider=level.getEntity(id);
                Entity mount=before.vehicle==null?null:level.getEntity(before.vehicle);
                if (rider.getVehicle()!=mount) {
                    rider.stopRiding();
                    if (mount!=null) rider.startRiding(mount,true);
                }
            });
            Frame target=frames.getFirst();
            long offset=level.getGameTime()-target.gameTime;
            plan.queues.forEach((key,queue) -> queue.restore(level,t.chunks.get(key).chunk,area,offset));
            var events=((BlockEventAccessor)level).cleavetime$events();
            events.removeIf(event -> inside(area,event.pos()));
            for (var event : target.events) if (inside(area,event.pos())) events.add(event);
            if (plan.inventory!=null) plan.inventory.restore(caster);
            // Replaying unrelated blocks does not bind them into one 160-block transaction.
            // Keep actual cut/transfer dependencies alive when the original tick ages out.
            if (!plan.blocks.isEmpty() || !plan.entities.isEmpty() || plan.inventory!=null) {
                for (AABB bounds : reversedTransactions) if (!t.open.transactions.contains(bounds)) t.open.transactions.add(bounds);
                if (inventoryPath!=null) t.open.transactions.add(inventoryPath);
                links.forEach((id,bounds) -> {
                    if (plan.entities.containsKey(id) && contains(area,bounds)) t.open.linked.merge(id,bounds,AABB::minmax);
                });
            }
            sample(level,t,false);
            if (onRestored != null) onRestored.accept(samples.stream().sorted(nearest).toList(),landing.pos);
            return Result.SUCCESS;
        } finally {
            t.reservation=null;
            t.applying=false;
        }
    }
}
