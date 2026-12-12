package dev.cleavetime.time;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.*;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;

/** VII and IX track the actual ItemEntities. No inventory copies are stored. */
@EventBusSubscriber(modid="cleavetime")
public final class HourDrops {
    private static final String SOURCE="cleavetime:hour_source", LAST="cleavetime:death";
    private HourDrops() {}

    static void mark(ItemEntity item,UUID origin) { item.getPersistentData().putUUID(SOURCE,origin); }
    static UUID source(ItemEntity item) {
        var tag=item.getPersistentData();
        return tag.hasUUID(SOURCE)?tag.getUUID(SOURCE):null;
    }
    public static boolean separate(ItemEntity a,ItemEntity b) {
        return !Objects.equals(source(a),source(b));
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void death(LivingDeathEvent event) {
        if(event.getEntity() instanceof ServerPlayer p)
            p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).remove(LAST);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void drops(LivingDropsEvent event) {
        if(!(event.getEntity() instanceof ServerPlayer p) || event.getDrops().isEmpty()) return;
        var saved=p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        UUID death=UUID.randomUUID();
        for(var item:event.getDrops()) mark(item,death);
        saved.putUUID(LAST,death);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG,saved);
    }

    record Pickup(ServerPlayer player,BlockPos grave,UUID death,long start) {
        static Pickup begin(ServerPlayer p) {
            var saved=p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
            var grave=p.getLastDeathLocation().orElse(null);
            var l=p.serverLevel();
            if(!saved.hasUUID(LAST) || grave==null || !grave.dimension().equals(l.dimension())) return null;
            return new Pickup(p,grave.pos(),saved.getUUID(LAST),l.getGameTime());
        }

        boolean finished(ServerLevel l) {
            if(!player.isAlive() || player.isRemoved() || player.level()!=l) return true;
            long age=l.getGameTime()-start;
            if(age%5!=0 && age!=1) return false;
            // Only the recorded death area is ticketed. POST_TELEPORT expires automatically.
            if(age<=15) l.getChunkSource().addRegionTicket(TicketType.POST_TELEPORT,new ChunkPos(grave),2,player.getId());
            Vec3 hand=player.position().add(0,1,0);
            int count=0;
            for(var item:l.getEntitiesOfClass(ItemEntity.class,new AABB(grave).inflate(32),
                    it->it.isAlive() && death.equals(source(it))
                        && (it.getTarget()==null || it.getTarget().equals(player.getUUID())))) {
                Vec3 direction=item.position().subtract(hand);
                Vec3 from=hand.add(direction.normalize().scale(Math.min(13,direction.length())));
                int icon=BuiltInRegistries.ITEM.getId(item.getItem().getItem());
                HourTrace.show(l,7,-2-icon,22+count%8,List.of(from,hand));
                item.getPersistentData().remove(SOURCE);
                item.teleportTo(player.getX(),player.getY(),player.getZ());
                item.setDeltaMovement(Vec3.ZERO);
                item.setNoPickUpDelay();
                item.playerTouch(player);
                if(item.isAlive()) item.setTarget(player.getUUID());
                count++;
            }
            if(count>0) {
                l.playSound(null,player.blockPosition(),SoundEvents.ALLAY_ITEM_GIVEN,SoundSource.PLAYERS,1,.78f);
                return true;
            }
            if(age<20) return false;
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("mind.cleavetime.h7.aim"),true);
            return true;
        }
    }
}
