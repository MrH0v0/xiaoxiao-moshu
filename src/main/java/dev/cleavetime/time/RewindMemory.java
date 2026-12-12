package dev.cleavetime.time;

import dev.cleavetime.CleaveTime;
import io.netty.handler.codec.DecoderException;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** The caster sees only changed block states. No inventory, entity or block-entity data. */
public record RewindMemory(int cast, BlockPos center, boolean committed, Map<BlockPos,BlockState> cells)
        implements CustomPacketPayload {
    static final int LIMIT = 512;
    static final int RADIUS = 32;
    private static final Type<RewindMemory> TYPE = new Type<>(CleaveTime.id("rewind_memory"));
    static final StreamCodec<FriendlyByteBuf,RewindMemory> CODEC = StreamCodec.of((b,v) -> {
        b.writeVarInt(v.cast);
        b.writeBlockPos(v.center);
        b.writeBoolean(v.committed);
        b.writeVarInt(v.cells.size());
        v.cells.forEach((p,state) -> {
            b.writeByte(p.getX()-v.center.getX());
            b.writeByte(p.getY()-v.center.getY());
            b.writeByte(p.getZ()-v.center.getZ());
            b.writeVarInt(Block.getId(state));
        });
    }, b -> {
        int cast = b.readVarInt();
        BlockPos center = b.readBlockPos();
        boolean committed = b.readBoolean();
        int count = b.readVarInt();
        if (count < 0 || count > (committed ? 1 : LIMIT)) throw new DecoderException("Bad rewind memory size");
        var cells = new LinkedHashMap<BlockPos,BlockState>();
        for (int i=0;i<count;i++) {
            BlockPos p = center.offset(b.readByte(),b.readByte(),b.readByte());
            BlockState state = Block.BLOCK_STATE_REGISTRY.byId(b.readVarInt());
            if (state == null || !valid(center,p,committed) || cells.put(p,state) != null)
                throw new DecoderException("Invalid rewind memory cell");
        }
        return new RewindMemory(cast,center,committed,cells);
    });

    public RewindMemory {
        if (cells.size() > (committed ? 1 : LIMIT) || cells.keySet().stream().anyMatch(p -> !valid(center,p,committed)))
            throw new IllegalArgumentException("Invalid rewind memory");
        cells = Map.copyOf(cells);
    }

    private static boolean valid(BlockPos center, BlockPos p, boolean committed) {
        return committed ? LocalTime.inside(LocalTime.area(center),p) : p.distSqr(center) <= RADIUS*RADIUS;
    }

    @Override public Type<RewindMemory> type() { return TYPE; }

    private record Received(Level level, RewindMemory memory) {}
    private static Received preview, landing;

    public static void register(PayloadRegistrar registrar) {
        registrar.playToClient(TYPE,CODEC,(memory,context) -> {
            var received = new Received(context.player().level(),memory);
            if (memory.committed) landing = received;
            else preview = received;
        });
    }

    public static RewindMemory forCast(Level level, int cast, BlockPos center, boolean committed) {
        Received latest = committed ? landing : preview;
        return latest != null && latest.level == level && latest.memory.cast == cast
                && latest.memory.center.equals(center) ? latest.memory : null;
    }

    public static void clearClient() { preview = landing = null; }

    public static boolean supported(ServerPlayer player) { return player.connection.hasChannel(TYPE); }

    public void send(ServerPlayer player) {
        if (supported(player)) PacketDistributor.sendToPlayer(player,this);
    }
}
