package dev.cleavetime.ea;

import dev.cleavetime.CleaveTime;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/** Surface stations and measured banks of a section of ground actually opened by Ea. */
public record EaFault(Vec3 start, Vec3 end, long started, float leftWidth, float rightWidth,
                      float depth, BlockState material) implements CustomPacketPayload {
    public static final int LIFETIME = 88;
    public static final Type<EaFault> TYPE = new Type<>(CleaveTime.id("ea_fault_section"));
    public static final StreamCodec<FriendlyByteBuf, EaFault> CODEC = StreamCodec.of((buf, fault) -> {
        buf.writeVec3(fault.start);
        buf.writeVec3(fault.end);
        buf.writeVarLong(fault.started);
        buf.writeFloat(fault.leftWidth);
        buf.writeFloat(fault.rightWidth);
        buf.writeFloat(fault.depth);
        buf.writeVarInt(Block.getId(fault.material));
    }, buf -> new EaFault(buf.readVec3(), buf.readVec3(), buf.readVarLong(), buf.readFloat(),
            buf.readFloat(), buf.readFloat(), Block.stateById(buf.readVarInt())));

    @Override public Type<EaFault> type() { return TYPE; }

    public void broadcast(ServerLevel level) {
        Vec3 center = start.lerp(end, .5);
        for (var viewer : level.players()) {
            if (viewer.distanceToSqr(center) <= 256 * 256 && viewer.connection.hasChannel(TYPE)) {
                PacketDistributor.sendToPlayer(viewer, this);
            }
        }
    }
}
