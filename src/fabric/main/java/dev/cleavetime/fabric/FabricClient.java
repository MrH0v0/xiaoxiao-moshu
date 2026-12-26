package dev.cleavetime.fabric;

import net.fabricmc.api.ClientModInitializer;

public final class FabricClient implements ClientModInitializer {
    @Override public void onInitializeClient() {
        FabricPackets.client();
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
                (handler, client) -> dev.cleavetime.CleaveConfig.resetPreview());
        ModelHooks.init();
        RenderHooks.init();
    }
}
