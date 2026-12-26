package dev.cleavetime.fabric;

import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public final class ClientPackets {
    private ClientPackets() {}

    static <T extends CustomPacketPayload> void bind(CustomPacketPayload.Type<T> type,
            BiConsumer<T, FabricPackets.Context> handler) {
        if (!ClientPlayNetworking.registerGlobalReceiver(type, (payload, ctx) ->
                handler.accept(payload, new FabricPackets.Context(ctx.player()))))
            throw new IllegalStateException("Duplicate client handler " + type.id());
    }

    public static void send(CustomPacketPayload value) {
        ClientPlayNetworking.send(value);
    }
}
