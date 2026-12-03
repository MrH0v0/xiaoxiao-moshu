package dev.cleavetime;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class CleaveConfig {
    private static final ModConfigSpec.IntValue RANGE;
    static final ModConfigSpec SPEC;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        RANGE = builder.comment("Maximum Cleave distance from the caster's eyes, in blocks.")
                .translation("cleavetime.configuration.cleaveRangeBlocks")
                .defineInRange("cleaveRangeBlocks", 100, 8, 256);
        SPEC = builder.build();
    }

    private CleaveConfig() {}

    public static int rangeBlocks() {
        return RANGE.getAsInt();
    }
}
