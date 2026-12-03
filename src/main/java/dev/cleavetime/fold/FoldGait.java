package dev.cleavetime.fold;

import dev.cleavetime.CleaveTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/** A selected walker spends its stride on the folded road while its feet stay in place. */
public final class FoldGait {
    private static final int UNITS = FoldDistance.UNITS;
    private static final int MAX = UNITS / 4; // Vanilla's walk animation saturates at 0.25 blocks/tick.
    private record Report(int stride, int expires) {}
    private static final Map<ServerPlayer, Report> playerInput = new WeakHashMap<>();

    private FoldGait() {}

    public static int boundStride(LivingEntity entity) {
        int stride = -1;
        long now = entity.level().getGameTime();
        for (var field : FoldField.in(entity.level())) {
            if (field.live(now)) stride = Math.max(stride, field.targets().getOrDefault(entity.getId(), -1));
        }
        return stride;
    }

    public static boolean onFoot(LivingEntity entity) {
        return entity.isAlive() && !entity.isPassenger() && !entity.isFallFlying() && entity.hurtTime == 0;
    }

    public static int input(LivingEntity entity) {
        if (!onFoot(entity)) return 0;
        double drive = Math.hypot(entity.xxa, entity.zza);
        return Mth.clamp((int)Math.round(UNITS * Math.min(entity.getSpeed(), drive)), 0, MAX);
    }

    private static int measured(LivingEntity entity) {
        if (entity instanceof ServerPlayer player) {
            Report report = playerInput.get(player);
            if (report != null && player.tickCount < report.expires) return report.stride;
        }
        return input(entity);
    }

    static Map<Integer, Integer> snapshot(List<LivingEntity> entities) {
        var targets = new HashMap<Integer, Integer>();
        for (var entity : entities) targets.put(entity.getId(), measured(entity));
        return targets;
    }

    public static float animationDistance(LivingEntity entity, float ordinary) {
        int stride = boundStride(entity);
        if (stride < 0 || !onFoot(entity)) return ordinary;
        if (!entity.level().isClientSide() || entity.isControlledByLocalInstance()) stride = measured(entity);
        return Math.max(ordinary, FoldDistance.blocksPerTick(stride));
    }

    // A remote player's walking keys are only available on that player's client.
    // This cosmetic value never changes binding, collision or position on the server.
    public record Input(int stride) implements CustomPacketPayload {
        public static final Type<Input> TYPE = new Type<>(CleaveTime.id("fold_gait"));
        public static final StreamCodec<FriendlyByteBuf, Input> CODEC = StreamCodec.of(
                (buf, p) -> buf.writeByte(p.stride), buf -> new Input(buf.readUnsignedByte()));
        @Override public Type<Input> type() { return TYPE; }
        public void accept(ServerPlayer player) {
            if (stride <= MAX && boundStride(player) >= 0)
                playerInput.put(player, new Report(stride, player.tickCount + 12));
        }
    }
}
