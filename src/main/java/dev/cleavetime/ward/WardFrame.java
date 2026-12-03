package dev.cleavetime.ward;

import dev.cleavetime.CleaveTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public record WardFrame(UUID owner, Vec3 origin, Vec3 normal, long opened, long sampled, int mask,
                        List<Integer> breaks, List<Vec3> fractureUV, long struck, Vec3 impact, int hitLayer, boolean released)
        implements CustomPacketPayload {
    public static final Type<WardFrame> TYPE = new Type<>(
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(CleaveTime.ID,"rho_aias"));
    public static final StreamCodec<FriendlyByteBuf, WardFrame> CODEC = StreamCodec.of((b, f) -> {
        b.writeUUID(f.owner); b.writeVec3(f.origin); b.writeVec3(f.normal);
        b.writeVarLong(f.opened); b.writeVarLong(f.sampled); b.writeByte(f.mask);
        for (int i=0; i<WardGeometry.LAYERS; i++) {
            int tick=f.breaks.get(i); b.writeVarInt(tick);
            if (tick>=0) { var uv=f.fractureUV.get(i); b.writeFloat((float)uv.x); b.writeFloat((float)uv.y); }
        }
        b.writeVarLong(f.struck); b.writeVec3(f.impact); b.writeByte(f.hitLayer); b.writeBoolean(f.released);
    }, b -> {
        var id = b.readUUID(); var origin = b.readVec3(); var normal = b.readVec3();
        long start = b.readVarLong(), time = b.readVarLong(); int mask = b.readUnsignedByte();
        var ticks = new Integer[WardGeometry.LAYERS];
        var fractures = new Vec3[WardGeometry.LAYERS];
        for (int i=0; i<ticks.length; i++) {
            ticks[i]=b.readVarInt();
            fractures[i]=ticks[i]<0 ? Vec3.ZERO : new Vec3(b.readFloat(),b.readFloat(),0);
        }
        return new WardFrame(id, origin, normal, start, time, mask, List.of(ticks),List.of(fractures),
                b.readVarLong(), b.readVec3(), b.readByte(), b.readBoolean());
    });
    @Override public Type<WardFrame> type() { return TYPE; }

    private static final Map<Level, Map<UUID, WardFrame>> views = new WeakHashMap<>();
    public void receive(Level level) { views.computeIfAbsent(level, k -> new HashMap<>()).put(owner, this); }
    public static WardFrame get(Level level, UUID owner) {
        return views.getOrDefault(level, Map.of()).get(owner);
    }
    public static Collection<WardFrame> visible(Level level) {
        var map = views.get(level);
        if (map == null) return List.of();
        map.values().removeIf(f -> level.getGameTime() - f.sampled > (f.released ? 9 : 40));
        return map.values();
    }
}
