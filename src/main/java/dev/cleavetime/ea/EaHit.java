package dev.cleavetime.ea;

import dev.cleavetime.CleaveTime;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/** A confirmed pressure hit. The contact survives the death or movement of the victim. */
public record EaHit(int actor, int victim, long started, Vec3 point, Vec3 direction, float size,
                    boolean central) implements CustomPacketPayload {
    public static final int LIFETIME = 15;
    public static final Type<EaHit> TYPE = new Type<>(CleaveTime.id("ea_hit"));
    public static final StreamCodec<FriendlyByteBuf, EaHit> CODEC = StreamCodec.of((buf, hit) -> {
        buf.writeVarInt(hit.actor);
        buf.writeVarInt(hit.victim);
        buf.writeVarLong(hit.started);
        buf.writeVec3(hit.point);
        buf.writeVec3(hit.direction);
        buf.writeFloat(hit.size);
        buf.writeBoolean(hit.central);
    }, buf -> new EaHit(buf.readVarInt(), buf.readVarInt(), buf.readVarLong(), buf.readVec3(), buf.readVec3(),
            buf.readFloat(), buf.readBoolean()));

    @Override public Type<EaHit> type() { return TYPE; }

    void broadcast(ServerLevel level) {
        for (var viewer : level.players()) {
            if ((viewer.getId() == actor || viewer.distanceToSqr(point) < 144 * 144) && viewer.connection.hasChannel(TYPE))
                PacketDistributor.sendToPlayer(viewer, this);
        }
    }
}
