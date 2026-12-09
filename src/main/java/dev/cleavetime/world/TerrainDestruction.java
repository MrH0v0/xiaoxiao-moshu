package dev.cleavetime.world;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;

/** Shared world rule for spell effects that remove or overwrite terrain. */
public final class TerrainDestruction {
    public static final GameRules.Key<GameRules.BooleanValue> RULE = GameRules.register(
            "cleavetimeTerrainDestruction", GameRules.Category.PLAYER, GameRules.BooleanValue.create(true));

    private TerrainDestruction() {}

    public static void register() {
        // Initialize the key on the common setup work queue, before worlds and commands are created.
    }

    public static boolean allowed(ServerLevel level) {
        return level.getGameRules().getBoolean(RULE);
    }
}
