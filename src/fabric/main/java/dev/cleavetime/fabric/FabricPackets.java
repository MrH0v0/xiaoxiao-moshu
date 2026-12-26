package dev.cleavetime.fabric;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** Bind payload codecs on both sides. Only the client entrypoint installs client receivers. */
public final class FabricPackets {
    public record Context(Player player) {}
    private static final List<Runnable> CLIENT = new ArrayList<>();

    private FabricPackets() {}

    public static <T extends CustomPacketPayload> void playToServer(Type<T> type,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec, BiConsumer<T, Context> handler) {
        PayloadTypeRegistry.playC2S().register(type, codec);
        if (!ServerPlayNetworking.registerGlobalReceiver(type, (payload, ctx) ->
                handler.accept(payload, new Context(ctx.player()))))
            throw new IllegalStateException("Duplicate server handler " + type.id());
    }

    public static <T extends CustomPacketPayload> void playToClient(Type<T> type,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec, BiConsumer<T, Context> handler) {
        PayloadTypeRegistry.playS2C().register(type, codec);
        CLIENT.add(() -> ClientPackets.bind(type, handler));
    }

    public static void client() {
        CLIENT.forEach(Runnable::run);
        CLIENT.clear();
    }

    public static boolean supports(ServerPlayer player, Type<?> type) {
        return player.connection != null && ServerPlayNetworking.canSend(player, type);
    }

    public static void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        if (supports(player, payload.type())) ServerPlayNetworking.send(player, payload);
    }

    public static void sendToPlayersTrackingEntity(Entity entity, CustomPacketPayload payload) {
        for (ServerPlayer player : PlayerLookup.tracking(entity)) sendToPlayer(player, payload);
    }
}
