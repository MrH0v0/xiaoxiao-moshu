package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import dev.cleavetime.cleave.CleaveEffects.Slices;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@EventBusSubscriber(modid="cleavetime", value=Dist.CLIENT)
public final class MobPieces {
    private static final Map<UUID,Snapshot> models = new HashMap<>();
    private static final int MAX_MODELS = 96, MAX_FACES = 65536;

    private static final class Snapshot {
        final Mob mob;
        final Slices slice;
        final List<RenderType> materials;
        final int light;
        final double size;
        List<SlicedModel.Piece> pieces;
        long reveal = -1;
        boolean sawDeath;

        Snapshot(Mob mob, Slices slice, SliceCapture capture, List<SlicedModel.Piece> pieces, int light) {
            this.mob = mob;
            this.slice = slice;
            this.materials = capture.materials;
            this.pieces = pieces;
            this.light = light;
            size = Math.clamp(Math.max(mob.getBbWidth(), mob.getBbHeight() * 0.52), 0.45, 1.5);
            sawDeath = !mob.isAlive();
        }
    }

    public static void show(Slices slice) {
        Minecraft game = Minecraft.getInstance();
        if (game.level == null || game.player == null || !(game.level.getEntity(slice.entityId()) instanceof Mob mob)
                || !mob.getUUID().equals(slice.uuid()) || mob.isInvisibleTo(game.player)
                || models.size() >= MAX_MODELS) return;
        int used = 0;
        for (Snapshot model : models.values())
            for (var piece : model.pieces) used += piece.quads().size();
        if (used >= MAX_FACES) return;

        // Use the registered renderer once, at the original pose. This preserves
        // the actual skin, model layers, scale and orientation of the creature.
        var dispatcher = game.getEntityRenderDispatcher();
        var renderer = dispatcher.getRenderer(mob);
        var capture = new SliceCapture();
        int light = dispatcher.getPackedLightCoords(mob, 1);
        int deathTime = mob.deathTime;
        try {
            mob.deathTime = 0;
            PoseStack poses = new PoseStack();
            Vec3 offset = renderer.getRenderOffset(mob, 1);
            poses.translate(offset.x, offset.y, offset.z);
            renderer.render(mob, mob.getYRot(), 1, poses, capture, light);
        } catch (RuntimeException error) {
            LogUtils.getLogger().warn("Could not capture phase cut mesh for {}", mob.getType(), error);
            return;
        } finally {
            mob.deathTime = deathTime;
        }
        var pieces = SlicedModel.cut(capture.finish(), slice.cuts());
        for (var piece : pieces) used += piece.quads().size();
        if (pieces.size() >= 2 && used <= MAX_FACES)
            models.put(slice.uuid(), new Snapshot(mob, slice, capture, pieces, light));
    }

    // Hide only the exact model successfully replaced, including the ordinary
    // sideways death pose, shadow and name tag. A rewound entity can reuse its UUID.
    public static boolean replaces(Entity entity) {
        Snapshot model = models.get(entity.getUUID());
        return model != null && model.mob == entity && !(model.sawDeath && entity.isAlive());
    }

    @SubscribeEvent public static void joined(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) models.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        models.clear();
    }

    @SubscribeEvent public static void draw(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || models.isEmpty()) return;
        Minecraft game = Minecraft.getInstance();
        long now = Util.getMillis();
        var buffers = game.renderBuffers().bufferSource();
        PoseStack pose = event.getPoseStack();
        for (var it = models.values().iterator(); it.hasNext();) {
            Snapshot model = it.next();
            if (model.mob.level() != game.level || model.sawDeath && model.mob.isAlive()) {
                it.remove();
                continue;
            }
            model.sawDeath |= !model.mob.isAlive();
            if (model.reveal < 0 && !StaffControls.needsSwingFrame() && !CasterImpact.awaitingColor(now))
                model.reveal = now;
            long age = model.reveal < 0 ? 0 : now - model.reveal;
            if (age >= SlicePose.DURATION) {
                // A boss or a slowed world can keep the vanilla death animation
                // alive longer than the pieces. Release the geometry immediately.
                model.pieces = List.of();
                if (model.mob.isRemoved() || model.mob.isAlive()) it.remove();
                continue;
            }
            Vec3 origin = model.slice.origin().subtract(event.getCamera().getPosition());
            pose.pushPose();
            pose.translate(origin.x, origin.y, origin.z);
            for (var piece : model.pieces) {
                SlicePose.draw(pose, piece, model.slice.swipe(), model.slice.cuts().getFirst().normal(),
                    model.size, age, model.light, index -> buffers.getBuffer(index == SlicedModel.CAP
                        ? RenderType.debugQuads() : model.materials.get(index)));
            }
            pose.popPose();
            buffers.endBatch(RenderType.debugQuads());
            for (RenderType type : model.materials) buffers.endBatch(type);
        }
    }
}
