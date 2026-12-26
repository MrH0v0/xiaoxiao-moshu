package dev.cleavetime.fabric;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.cleave.SkyCut;
import dev.cleavetime.fold.FoldSpell;
import dev.cleavetime.time.HourSpells;
import dev.cleavetime.time.TimeInteractions;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.world.InteractionResult;

public final class GameplayHooks {
    private GameplayHooks() {}

    public static void init() {
        ServerTickEvents.START_WORLD_TICK.register(level -> {
            CleaveTime.beforeTick(level);
            FoldSpell.tick(level);
        });
        ServerTickEvents.END_WORLD_TICK.register(CleaveTime::afterTick);
        ServerWorldEvents.UNLOAD.register((server, level) -> {
            CleaveTime.onUnload(level);
            FoldSpell.unload(level);
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> SkyCut.login(handler.player));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> CleaveTime.onLogout(handler.player));
        ServerPlayerEvents.COPY_FROM.register((previous, next, alive) -> EntityData.copyPlayerData(previous, next));
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> TimeInteractions.left(level, entity));
        ServerChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> TimeInteractions.unloaded(level, chunk));
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            TimeInteractions.useBlock(level, player, hit.getBlockPos());
            return InteractionResult.PASS;
        });
    }
}
