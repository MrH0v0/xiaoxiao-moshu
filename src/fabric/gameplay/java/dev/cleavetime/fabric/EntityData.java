package dev.cleavetime.fabric;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

public interface EntityData {
    String PLAYER_DATA = "PlayerPersisted";

    CompoundTag cleavetime$data();

    static CompoundTag of(Entity entity) {
        return ((EntityData) entity).cleavetime$data();
    }

    static void copyPlayerData(ServerPlayer previous, ServerPlayer next) {
        var saved = of(previous).get(PLAYER_DATA);
        if (saved != null) of(next).put(PLAYER_DATA, saved.copy());
    }
}
