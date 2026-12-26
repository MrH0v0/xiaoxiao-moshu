package dev.cleavetime.fabric;

import dev.cleavetime.client.SpellRegistration;
import dev.cleavetime.client.StructureRenderer;

public final class ModelHooks {
    private ModelHooks() {}

    public static void init() {
        StructureRenderer.register();
        SpellRegistration.init();
    }
}
