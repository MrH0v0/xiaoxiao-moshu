package dev.cleavetime.time;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.*;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

/** IX. A short-lived plan of blast holes, not a backup of the area or the player's inventory. */
@EventBusSubscriber(modid="cleavetime")
public final class BlastRepair {
    private record Blast(UUID id,Vec3 center,long time,Map<BlockPos,BlockState> cells) {}
    private static final Map<ServerLevel,Deque<Blast>> RECENT=new WeakHashMap<>();
    private final Blast blast;
    private final Deque<BlockPos> queue;
    private final ServerPlayer caster;
    private final List<ItemEntity> drops;
    private final long start;
    private final int interval;

    private BlastRepair(ServerPlayer p,Blast blast) {
        this.blast=blast;
        this.caster=p;
        start=p.level().getGameTime();
        queue=new ArrayDeque<>(blast.cells.keySet().stream().sorted(Comparator.comparingInt((BlockPos at)->at.getY())
                .thenComparingDouble(pos->pos.distToCenterSqr(blast.center))).toList());
        drops=p.level().getEntitiesOfClass(ItemEntity.class,new AABB(blast.center,blast.center).inflate(20),
                item->blast.id.equals(HourDrops.source(item)) && item.getTarget()==null);
        interval=queue.size()<=32?2:1;
        var frames=queue.stream().filter(p.level()::isEmptyBlock).limit(96).map(Vec3::atCenterOf).toList();
        HourTrace.show(p.serverLevel(),9,p.getId(),Math.min(46,12+frames.size()),frames);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void blast(ExplosionEvent.Detonate e) {
        if(!(e.getLevel() instanceof ServerLevel l) || !e.getExplosion().interactsWithBlocks()) return;
        Map<BlockPos,BlockState> cells=new LinkedHashMap<>();
        for(var pos:e.getAffectedBlocks()) {
            if(cells.size()>=256) break;
            if(!l.isLoaded(pos)) continue;
            var state=l.getBlockState(pos);
            var block=state.getBlock();
            if(state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty()
                    || !(block.asItem() instanceof BlockItem item) || item.getBlock()!=block
                    || state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                    || state.getOptionalValue(BlockStateProperties.SLAB_TYPE).orElse(SlabType.BOTTOM)==SlabType.DOUBLE
                    || !(state.isCollisionShapeFullBlock(l,pos) || block instanceof StairBlock || block instanceof SlabBlock
                    || block instanceof IronBarsBlock || block instanceof WallBlock || block instanceof FenceBlock)) continue;
            cells.put(pos.immutable(),state);
        }
        if(cells.isEmpty()) return;
        var log=RECENT.computeIfAbsent(l,k->new ArrayDeque<>());
        if(log.size()>=24) log.removeLast();
        log.addFirst(new Blast(UUID.randomUUID(),e.getExplosion().center(),l.getGameTime(),cells));
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void drop(EntityJoinLevelEvent event) {
        if(!(event.getEntity() instanceof ItemEntity item) || !(event.getLevel() instanceof ServerLevel l)
                || event.loadedFromDisk() || item.getTarget()!=null || item.getOwner()!=null) return;
        var log=RECENT.get(l);
        if(log==null || HourDrops.source(item)!=null) return;
        for(var blast:log) {
            if(blast.time!=l.getGameTime()) break;
            var state=blast.cells.get(item.blockPosition());
            if(state!=null && item.getItem().is(state.getBlock().asItem())) {
                HourDrops.mark(item,blast.id);
                return;
            }
        }
    }

    static void tick(ServerLevel l) {
        var log=RECENT.get(l);
        if(log==null) return;
        for(var b:log) if(l.getGameTime()-b.time<=1)
            b.cells.keySet().removeIf(at->!l.isLoaded(at) || !l.isEmptyBlock(at));
        log.removeIf(b->b.cells.isEmpty() || l.getGameTime()-b.time>1200);
        if(log.isEmpty()) RECENT.remove(l);
    }

    static void unload(ServerLevel l) { RECENT.remove(l); }

    static BlastRepair cast(ServerPlayer p,Vec3 end) {
        var history=RECENT.get(p.serverLevel());
        if(history==null || !p.mayBuild()) return null;
        Vec3 eye=p.getEyePosition(), dir=p.getLookAngle();
        Blast nearest=null;
        double best=49;
        for(var b:history) {
            double along=b.center.subtract(eye).dot(dir);
            if(along<0 || along>eye.distanceTo(end)+5) continue;
            double miss=b.center.distanceToSqr(eye.add(dir.scale(along)));
            if(miss<best && !b.cells.isEmpty()) { best=miss; nearest=b; }
        }
        return nearest==null?null:new BlastRepair(p,nearest);
    }

    boolean finished(ServerLevel l) {
        if(caster.isRemoved() || !caster.isAlive() || caster.level()!=l || !caster.mayBuild()) return true;
        long age=l.getGameTime()-start;
        if(age<8 || age%interval!=0) return false;
        int placed=0;
        while(!queue.isEmpty() && placed<(interval==2?1:2)) {
            BlockPos at=queue.removeFirst();
            var state=blast.cells.get(at);
            if(state==null || !l.isLoaded(at) || !l.isEmptyBlock(at) || !caster.mayInteract(l,at)
                    || !l.getWorldBorder().isWithinBounds(at) || !state.canSurvive(l,at)
                    || !l.isUnobstructed(state,at,net.minecraft.world.phys.shapes.CollisionContext.empty())) continue;
            var want=new ItemStack(state.getBlock());
            ItemEntity drop=null;
            for(var item:drops) if(item.isAlive() && item.level()==l && item.getTarget()==null
                    && blast.id.equals(HourDrops.source(item)) && ItemStack.isSameItemSameComponents(want,item.getItem())) {
                drop=item; break;
            }
            ItemStack material=drop==null?caster.getInventory().items.stream()
                    .filter(s->ItemStack.isSameItemSameComponents(want,s)).findFirst().orElse(ItemStack.EMPTY):drop.getItem();
            if(material.isEmpty()) continue;
            var snapshot=BlockSnapshot.create(l.dimension(),l,at);
            if(!l.setBlock(at,state,Block.UPDATE_CLIENTS)) continue;
            if(EventHooks.onBlockPlace(caster,snapshot,Direction.UP)) { snapshot.restore(); continue; }
            Vec3 from=drop==null?caster.getEyePosition().add(0,-.45,0):drop.position();
            if(drop!=null) {
                if(material.getCount()==1) drop.discard();
                else drop.setItem(material.copyWithCount(material.getCount()-1));
            } else material.shrink(1);
            blast.cells.remove(at);
            l.updateNeighborsAt(at,state.getBlock());
            HourTrace.show(l,9,-2-BuiltInRegistries.ITEM.getId(want.getItem()),14,List.of(from,Vec3.atCenterOf(at)));
            if(placed++==0) l.playSound(null,at,state.getSoundType().getPlaceSound(),SoundSource.BLOCKS,.6f,1.2f);
        }
        if(queue.isEmpty() && !blast.cells.isEmpty())
            caster.displayClientMessage(net.minecraft.network.chat.Component.translatable("mind.cleavetime.h9.material"),true);
        return queue.isEmpty();
    }
}
