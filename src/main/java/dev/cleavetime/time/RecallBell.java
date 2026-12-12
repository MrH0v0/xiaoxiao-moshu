package dev.cleavetime.time;

import dev.cleavetime.mixin.LivingDeathAccessor;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;

@EventBusSubscriber(modid="cleavetime")
public final class RecallBell {
    private record Drop(UUID id,ItemStack stack) {}
    private record Fallen(CompoundTag body,Vec3 at,long time,List<Drop> drops,UUID owner) {}
    private record Toll(Vec3 at,long tick) {}
    private static final Map<ServerLevel,List<Toll>> TOLLS=new WeakHashMap<>();
    private static final Map<ServerLevel,Map<UUID,Fallen>> DEAD=new WeakHashMap<>();
    private RecallBell() {}
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void death(LivingDeathEvent e) {
        var mob=e.getEntity();
        if(!(mob.level() instanceof ServerLevel l)) return;
        UUID owner=null;
        if(mob instanceof TamableAnimal pet && pet.isTame()) owner=pet.getOwnerUUID();
        else if(mob instanceof net.minecraft.world.entity.animal.horse.AbstractHorse horse && horse.isTamed())
            owner=horse.getOwnerUUID();
        if(owner==null && !(mob instanceof Villager || mob instanceof IronGolem)) return;
        CompoundTag tag=new CompoundTag();
        if(!mob.saveAsPassenger(tag)) return;
        tag.remove("Passengers"); tag.putFloat("Health",mob.getMaxHealth()); tag.putShort("DeathTime",(short)0);
        tag.putShort("HurtTime",(short)0); tag.putShort("Fire",(short)0);
        var list=DEAD.computeIfAbsent(l,k->new LinkedHashMap<>());
        if(list.size()>=128) list.remove(list.keySet().iterator().next());
        list.put(mob.getUUID(),new Fallen(tag,mob.position(),l.getGameTime(),new ArrayList<>(),owner));
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void drops(LivingDropsEvent e) {
        if(!(e.getEntity().level() instanceof ServerLevel l)) return;
        var f=DEAD.getOrDefault(l,Map.of()).get(e.getEntity().getUUID()); if(f==null) return;
        for(var item:e.getDrops()) f.drops.add(new Drop(item.getUUID(),item.getItem().copy()));
    }
    /** Vanilla merges compatible whole stacks. Keep each death's claim on exactly its own items. */
    public static void merged(ItemEntity source,ItemEntity target) {
        if(!(source.level() instanceof ServerLevel l) || !source.isRemoved()) return;
        var log=DEAD.get(l); if(log==null) return;
        for(var f:log.values()) {
            for(int i=0;i<f.drops.size();i++) {
                Drop d=f.drops.get(i);
                if(d.id.equals(source.getUUID())) f.drops.set(i,new Drop(target.getUUID(),d.stack));
            }
        }
    }
    static boolean ring(ServerPlayer p,Vec3 center) {
        var l=p.serverLevel(); var log=DEAD.get(l); if(log==null) return false;
        boolean changed=false;
        var it=log.entrySet().iterator();
        while(it.hasNext()) {
            var row=it.next(); Fallen f=row.getValue();
            if(f.owner!=null && !f.owner.equals(p.getUUID())) continue;
            if(l.getGameTime()-f.time>400 || center.distanceToSqr(f.at)>24*24
                    || !l.hasChunkAt(net.minecraft.core.BlockPos.containing(f.at))) continue;
            var old=l.getEntity(row.getKey());
            if(old!=null && (!(old instanceof LivingEntity living) || living.isAlive())) continue;
            List<ItemEntity> items=new ArrayList<>();
            Map<UUID,ItemStack> totals=new LinkedHashMap<>();
            for(var d:f.drops) {
                ItemStack total=totals.get(d.id);
                if(total==null) totals.put(d.id,d.stack.copy()); else total.grow(d.stack.getCount());
            }
            for(var entry:totals.entrySet()) {
                var d=new Drop(entry.getKey(),entry.getValue());
                if(!(l.getEntity(d.id) instanceof ItemEntity item) || !item.isAlive()
                        || !ItemStack.isSameItemSameComponents(d.stack,item.getItem())
                        || item.getItem().getCount()<d.stack.getCount()) break;
                items.add(item);
            }
            if(items.size()!=totals.size()) continue;
            LivingEntity revived;
            if(old instanceof LivingEntity body) {
                revived=body;
                revived.load(f.body.copy());
                ((LivingDeathAccessor)revived).cleavetime$setDead(false);
                revived.deathTime=0;
            } else {
                var body=EntityType.create(f.body.copy(),l).orElse(null);
                if(!(body instanceof LivingEntity living) || !l.addFreshEntity(body)) continue;
                revived=living;
            }
            for(int i=0;i<items.size();i++) {
                var item=items.get(i);
                int itemIcon=net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(item.getItem().getItem());
                HourTrace.show(l,11,-2-itemIcon,16,List.of(item.position(),f.at.add(0,revived.getBbHeight()*.65,0)));
                var rest=item.getItem().copy(); rest.shrink(totals.get(item.getUUID()).getCount());
                if(rest.isEmpty()) item.discard(); else item.setItem(rest);
            }
            HourTrace.show(l,11,revived.getId(),56,List.of(f.at.add(0,6,0),f.at));
            it.remove(); changed=true;
        }
        if(changed) {
            var anchor=center.distanceToSqr(p.position())<36?p.position().add(p.getLookAngle().multiply(1,0,1).normalize().scale(9)):center;
            HourTrace.show(l,11,-1,60,List.of(anchor));
            var tolls=TOLLS.computeIfAbsent(l,k->new ArrayList<>());
            for(int i=1;i<=2;i++) tolls.add(new Toll(anchor,l.getGameTime()+i*16));
            l.playSound(null,p.blockPosition(),SoundEvents.BELL_BLOCK,SoundSource.PLAYERS,1F,.65F);
        }
        return changed;
    }
    static void tick(ServerLevel l) {
        var tolls=TOLLS.get(l);
        if(tolls!=null) tolls.removeIf(t->{
            if(l.getGameTime()<t.tick) return false;
            l.playSound(null,net.minecraft.core.BlockPos.containing(t.at),SoundEvents.BELL_BLOCK,SoundSource.PLAYERS,1.5F,.82F);
            return true;
        });
        var log=DEAD.get(l); if(log!=null) log.values().removeIf(f->l.getGameTime()-f.time>400);
    }
    public static void unload(ServerLevel l) { DEAD.remove(l); TOLLS.remove(l); }
}
