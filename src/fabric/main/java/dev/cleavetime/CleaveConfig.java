package dev.cleavetime;

import dev.cleavetime.fabric.FabricPackets;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.Properties;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** The server controls the range. Sync it before calculating client previews. */
public final class CleaveConfig {
    private static final String CHANNELS = "/*protocol*/";
    private static int configured;
    private static int range;

    private record Settings(int range, String protocol) implements CustomPacketPayload {
        static final Type<Settings> TYPE = new Type<>(CleaveTime.id("settings"));
        static final StreamCodec<RegistryFriendlyByteBuf, Settings> CODEC = StreamCodec.of(
                (buf, value) -> buf.writeVarInt(value.range).writeUtf(value.protocol),
                buf -> new Settings(buf.readVarInt(), buf.readUtf()));
        @Override public Type<Settings> type() { return TYPE; }
    }

    static void register() {
        var file = FabricLoader.getInstance().getConfigDir().resolve("cleavetime-server.properties");
        var settings = new Properties();
        try {
            if (!Files.exists(file)) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, "# Maximum Cleave distance in blocks (8-256)\ncleaveRangeBlocks=100\n");
            }
            try (var reader = Files.newBufferedReader(file)) { settings.load(reader); }
            configured = Math.clamp(Integer.parseInt(settings.getProperty("cleaveRangeBlocks", "100").trim()), 8, 256);
            range = configured;
        } catch (IOException failure) { throw new UncheckedIOException(failure); }
        FabricPackets.playToClient(Settings.TYPE, Settings.CODEC, (value, ctx) -> {
            if (!CHANNELS.equals(value.protocol)) throw new IllegalStateException("Incompatible CleaveTime protocol");
            range = Math.clamp(value.range, 8, 256);
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            // Integrated automation and other server-side players have no client receivers.
            if (net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(handler, Settings.TYPE))
                sender.sendPacket(new Settings(configured, CHANNELS));
        });
    }

    public static int rangeBlocks() { return range; }
    public static void resetPreview() { range = configured; }
    private CleaveConfig() {}
}
