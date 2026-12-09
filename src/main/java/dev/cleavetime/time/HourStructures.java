package dev.cleavetime.time;

import dev.cleavetime.cleave.FlyingStructure;
import dev.cleavetime.world.TerrainDestruction;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;

@EventBusSubscriber(modid="cleavetime")
public final class HourStructures {
    private record Landing(BlockPos origin,Map<BlockPos,BlockState> shape,List<Vec3> ascent,long at) {}
    private static final class Guided {
        final FlyingStructure flight; final List<Vec3> ascent; final UUID caster; final long expires;
        int step,dropStep,dropTicks; BlockPos target; Vec3 apex;
        Guided(FlyingStructure flight,Landing old,ServerPlayer caster) {
            this.flight=flight; ascent=old.ascent; this.caster=caster.getUUID(); expires=caster.level().getGameTime()+200;
        }
    }
    private record Placed(BlockPos pos,BlockState state,long at) {}
    private record Build(List<Placed> cells,int next) {}
    private static final class Ledger {
        final Deque<Landing> landed=new ArrayDeque<>();
        final Map<UUID,Guided> guided=new HashMap<>();
        final Map<UUID,List<Placed>> hands=new HashMap<>();
        final Map<UUID,Build> builds=new HashMap<>();
    }
    private static final Map<ServerLevel,Ledger> LEVELS=new WeakHashMap<>();
    private static Ledger ledger(ServerLevel l) { return LEVELS.computeIfAbsent(l,k->new Ledger()); }
    private HourStructures() {}
    public static void landed(ServerLevel l,FlyingStructure flight,BlockPos anchor) {
        var history=LocalTime.pastPath(l,flight,80);
        int peak=0;
        for(int i=1;i<history.size();i++) if(history.get(i).y>history.get(peak).y) peak=i;
        if(peak==0) return;
        Ledger book=ledger(l);
        if(book.landed.size()>=24) book.landed.removeFirst();
        book.landed.addLast(new Landing(anchor,flight.getRenderBlocks(),List.copyOf(history.subList(0,peak+1)),l.getGameTime()));
    }
    static boolean lift(ServerPlayer p,BlockPos hit) {
        var l=p.serverLevel(); Ledger book=ledger(l);
        if(book.guided.values().stream().anyMatch(g->g.caster.equals(p.getUUID()))) return false;
        var iter=book.landed.descendingIterator();
        while(iter.hasNext()) {
            Landing old=iter.next();
            if(l.getGameTime()-old.at>240 || !old.shape.containsKey(hit.subtract(old.origin))) continue;
            var f=FlyingStructure.reclaim(l,old.origin,old.shape);
            if(f==null) return false;
            iter.remove();
            book.guided.put(f.getUUID(),new Guided(f,old,p));
            HourTrace.show(l,6,f.getId(),200,old.ascent);
            return true;
        }
        return false;
    }
    private static Guided guided(ServerPlayer p) {
        var book=LEVELS.get(p.serverLevel());
        if(book!=null) for(var g:book.guided.values()) if(g.caster.equals(p.getUUID())) return g;
        return null;
    }
    static void release(ServerPlayer p,BlockPos site) {
        var g=guided(p); if(g==null) return;
        int minY=g.flight.getRenderBlocks().keySet().stream().mapToInt(BlockPos::getY).min().orElse(0);
        BlockPos anchor=site==null?null:site.offset(0,-minY,0);
        if(anchor==null || !g.flight.canOccupy(p.serverLevel(),Vec3.atLowerCornerOf(anchor))) {
            cancel(p);
            p.displayClientMessage(Component.translatable("mind.cleavetime.h6.aim"),true);
            return;
        }
        g.target=anchor;
        HourTrace.show(p.serverLevel(),6,g.flight.getId(),22,List.of(Vec3.atCenterOf(site)));
    }
    static void cancel(ServerPlayer p) {
        var book=LEVELS.get(p.serverLevel());
        if(book!=null) book.guided.values().removeIf(g->g.caster.equals(p.getUUID()) && g.target==null);
    }
    public static boolean advance(ServerLevel l,FlyingStructure f) {
        var book=LEVELS.get(l); if(book==null) return false;
        var g=book.guided.get(f.getUUID()); if(g==null) return false;
        Vec3 next;
        if(g.target==null && (l.getGameTime()>=g.expires || l.getPlayerByUUID(g.caster)==null)) {
            book.guided.remove(f.getUUID()); return false;
        }
        if(g.step<g.ascent.size()) next=g.ascent.get(g.step++);
        else if(g.target==null) return true;
        else {
            Vec3 finish=Vec3.atLowerCornerOf(g.target);
            if(g.apex==null) {
                g.apex=f.position();
                g.dropTicks=Math.max(8,(int)Math.ceil(g.apex.distanceTo(finish)*2));
            }
            double t=Math.min(1,(double)++g.dropStep/g.dropTicks);
            Vec3 course=g.apex.lerp(finish,t);
            next=course.add(0,4*t*(1-t)*Math.min(6,1+g.apex.distanceTo(finish)*.12),0);
            if(t==1) { book.guided.remove(f.getUUID()); return f.landAt(l,g.target); }
        }
        if(!f.canOccupy(l,next)) { book.guided.remove(f.getUUID()); return false; }
        f.setPos(next); f.setDeltaMovement(Vec3.ZERO); f.hasImpulse=true; return true;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void placed(BlockEvent.EntityPlaceEvent e) {
        if(e.getLevel() instanceof ServerLevel l && e.getEntity() instanceof ServerPlayer p && p.mayBuild()) {
            if(e instanceof BlockEvent.EntityMultiPlaceEvent multi) {
                for(var snap:multi.getReplacedBlockSnapshots()) record(p,snap.getPos(),l.getBlockState(snap.getPos()));
            } else record(p,e.getPos(),e.getPlacedBlock());
        }
    }
    static void record(ServerPlayer p,BlockPos pos,BlockState state) {
        var list=ledger(p.serverLevel()).hands.computeIfAbsent(p.getUUID(),k->new ArrayList<>());
        long now=p.level().getGameTime();
        if(!list.isEmpty() && (now-list.getLast().at>350 || pos.distSqr(list.getLast().pos)>16*16)) list.clear();
        list.removeIf(cell->cell.pos.equals(pos));
        if(list.size()>=128) list.removeFirst();
        list.add(new Placed(pos.immutable(),state,now));
    }
    static boolean build(ServerPlayer p,BlockPos towards) {
        var l=p.serverLevel(); var book=ledger(l);
        List<Placed> hand=book.hands.getOrDefault(p.getUUID(),List.of());
        if(hand.isEmpty() || book.builds.containsKey(p.getUUID())) return false;
        List<Placed> source=hand.stream().filter(c->l.hasChunkAt(c.pos) && l.getBlockState(c.pos).equals(c.state)).toList();
        if(source.isEmpty()) return false;
        BlockPos first=source.getFirst().pos;
        int dx=towards.getX()-first.getX(), dz=towards.getZ()-first.getZ();
        boolean eastWest=Math.abs(dx)>=Math.abs(dz);
        Direction d=eastWest?(dx>=0?Direction.EAST:Direction.WEST):(dz>=0?Direction.SOUTH:Direction.NORTH);
        var span=source.stream().mapToInt(c->eastWest?c.pos.getX():c.pos.getZ()).summaryStatistics();
        int pitch=span.getMax()-span.getMin()+1;
        int distance=eastWest?Math.abs(dx):Math.abs(dz);
        int bays=Math.min(8,(distance+pitch/2)/pitch);
        List<Placed> dest=new ArrayList<>();
        for(int b=1;b<=bays;b++) {
            List<Placed> bay=new ArrayList<>();
            for(var cell:source) {
                var at=cell.pos.relative(d,b*pitch);
                if(!free(l,at)) break;
                bay.add(new Placed(at,cell.state,0));
            }
            if(bay.size()!=source.size()) break;
            dest.addAll(bay);
        }
        if(dest.isEmpty()) return false;
        book.builds.put(p.getUUID(),new Build(dest,0)); return true;
    }
    private static boolean free(ServerLevel l,BlockPos p) {
        if(l.isOutsideBuildHeight(p) || !l.getWorldBorder().isWithinBounds(p) || !l.hasChunkAt(p)) return false;
        var state=l.getBlockState(p);
        return state.isAir() || state.liquid() && TerrainDestruction.allowed(l);
    }
    static void tick(ServerLevel l) {
        var b=LEVELS.get(l); if(b==null) return;
        long now=l.getGameTime();
        b.landed.removeIf(f->now-f.at>240);
        b.guided.values().removeIf(g->g.flight.isRemoved());
        b.hands.values().removeIf(c->c.isEmpty() || now-c.getLast().at>1200);
        if(now%2!=0) return;
        var it=b.builds.entrySet().iterator();
        while(it.hasNext()) {
            var e=it.next(); var job=e.getValue(); Placed cell=job.cells.get(job.next);
            if(!free(l,cell.pos) || !l.setBlock(cell.pos,cell.state,Block.UPDATE_ALL)) { it.remove(); continue; }
            // Only a genuinely placed block state is repeated. Block-entity inventories are never cloned.
            HourTrace.show(l,9,-1,9,List.of(Vec3.atCenterOf(cell.pos).add(0,.55,0)));
            if(job.next+1==job.cells.size()) it.remove();
            else e.setValue(new Build(job.cells,job.next+1));
        }
    }
    public static void unload(ServerLevel l) { LEVELS.remove(l); }
}
