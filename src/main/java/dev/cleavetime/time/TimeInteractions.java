package dev.cleavetime.time;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

@EventBusSubscriber(modid = "cleavetime")
public final class TimeInteractions {
    @SubscribeEvent
    public static void recordBlast(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var center = event.getExplosion().center();
        AABB bounds = new AABB(center,center);
        for (var pos : event.getAffectedBlocks()) bounds = bounds.minmax(new AABB(pos));
        for (var entity : event.getAffectedEntities()) bounds = bounds.minmax(entity.getBoundingBox());
        LocalTime.transaction(level,bounds);
    }
    @SubscribeEvent
    public static void damage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel level)) return;
        var target = event.getEntity();
        var direct = event.getSource().getDirectEntity();
        AABB bounds = target.getBoundingBox();
        if (direct != null) {
            bounds = bounds.minmax(direct.getBoundingBox());
            LocalTime.transfer(direct,target);
        }
        LocalTime.transaction(level,bounds);
    }
    @SubscribeEvent
    public static void useBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel() instanceof ServerLevel level) {
            LocalTime.opening(level,event.getEntity().getUUID(),event.getPos());
        }
    }
    @SubscribeEvent
    public static void toss(net.neoforged.neoforge.event.entity.item.ItemTossEvent event) {
        LocalTime.transfer(event.getPlayer(),event.getEntity());
    }
    @SubscribeEvent
    public static void piston(net.neoforged.neoforge.event.level.PistonEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var resolver = event.getStructureHelper();
        AABB bounds = new AABB(event.getPos()).minmax(new AABB(event.getFaceOffsetPos()));
        if (resolver != null && resolver.resolve()) {
            for (var pos : resolver.getToPush()) bounds = bounds.minmax(new AABB(pos)).minmax(new AABB(pos.relative(resolver.getPushDirection())));
            for (var pos : resolver.getToDestroy()) bounds = bounds.minmax(new AABB(pos));
        }
        LocalTime.transaction(level,bounds);
    }
    @SubscribeEvent
    public static void joined(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level)
            LocalTime.joined(level,event.getEntity(),event.loadedFromDisk());
    }

    @SubscribeEvent
    public static void left(net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level) LocalTime.left(level,event.getEntity());
    }

    @SubscribeEvent
    public static void unloaded(net.neoforged.neoforge.event.level.ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) LocalTime.chunkUnloaded(level,event.getChunk().getPos());
    }
}
