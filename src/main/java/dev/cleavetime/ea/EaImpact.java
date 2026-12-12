package dev.cleavetime.ea;

import dev.cleavetime.CleaveTime;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/** A fault opens here. A non-air material identifies a block which actually left its bank. */
public record EaImpact(BlockPos source, BlockState material, long started, float yaw, float heading,
                       boolean firstContact, boolean airBurst, float power) implements CustomPacketPayload {
    public static final int LIFETIME = 36;
    public EaImpact(BlockPos source, BlockState material, long started, float yaw, float heading,
                    boolean firstContact, boolean airBurst) {
        this(source,material,started,yaw,heading,firstContact,airBurst,1);
    }
    public EaImpact(BlockPos source, BlockState material, long started, float yaw, float heading, boolean firstContact) {
        this(source, material, started, yaw, heading, firstContact, false);
    }
    public static final Type<EaImpact> TYPE = new Type<>(CleaveTime.id("ea_impact"));
    public static final StreamCodec<FriendlyByteBuf, EaImpact> CODEC = StreamCodec.of((buf, fragment) -> {
        buf.writeBlockPos(fragment.source);
        buf.writeVarInt(Block.getId(fragment.material));
        buf.writeVarLong(fragment.started);
        buf.writeFloat(fragment.yaw);
        buf.writeFloat(fragment.heading);
        buf.writeBoolean(fragment.firstContact);
        buf.writeBoolean(fragment.airBurst);
        buf.writeFloat(fragment.power);
    }, buf -> new EaImpact(buf.readBlockPos(), Block.stateById(buf.readVarInt()), buf.readVarLong(),
            buf.readFloat(), buf.readFloat(), buf.readBoolean(), buf.readBoolean(), buf.isReadable() ? buf.readFloat() : 1));

    @Override public Type<EaImpact> type() { return TYPE; }

    void broadcast(ServerLevel world) {
        Vec3 center = Vec3.atCenterOf(source);
        double audience = firstContact ? 160 + 148 * EaCast.overdrive(power) : 128;
        for (var viewer : world.players()) {
            if (viewer.distanceToSqr(center) < audience * audience && viewer.connection.hasChannel(TYPE))
                PacketDistributor.sendToPlayer(viewer, this);
        }
    }
}
