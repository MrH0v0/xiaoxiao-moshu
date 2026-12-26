package dev.cleavetime.world;

import com.mojang.serialization.Dynamic;

/** Vanilla moves GameRules to game_rules but leaves unknown keys in the old format. */
public final class TerrainRuleMigration {
    private TerrainRuleMigration() {}

    public static Dynamic<?> migrate(Dynamic<?> level) {
        return level.update("game_rules", rules -> {
            String old = "cleavetimeTerrainDestruction";
            String current = "cleavetime:terrain_destruction";
            if (rules.get(old).result().isEmpty()) return rules;
            String value = rules.get(old).asString("");
            var migrated = rules.remove(old);
            if (rules.get(current).result().isPresent()) return migrated;
            if ("false".equals(value) || "true".equals(value)) {
                return migrated.set(current, rules.createBoolean(Boolean.parseBoolean(value)));
            }
            return migrated;
        });
    }
}
