package dev.cleavetime.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.cleavetime.client.*;
import dev.cleavetime.fold.FoldField;
import dev.cleavetime.fold.FoldProjectiles;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

public final class RenderHooks {
    private RenderHooks() {}

    public static void init() {
        FoldControls.register();
        FoldProjectiles.Suspended.EVENT.register(AbyssFoldEffects::suspended);
        FoldField.StarReturn.EVENT.register(AbyssFoldEffects::returned);
        ClientEntityEvents.ENTITY_LOAD.register(MobPieces::joined);
        ClientChunkEvents.CHUNK_LOAD.register(SwordEffects::terrain);
        ClientTickEvents.END_CLIENT_TICK.register(game -> {
            StaffControls.tick();
            AbyssFoldEffects.walkingInput();
            EaAtmosphere.tick();
            RhongoLight.dust();
            ExplosionCaster.listen();
            SwordChargeAudio.update();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((connection, game) -> {
            StaffControls.logout();
            AbyssFoldEffects.logout();
            CasterImpact.logout();
            EaImpactBurst.logout();
            EaRiftEffects.logout();
            ExplosionEffects.logout();
            HomecomingEffect.logout();
            MobPieces.logout();
            RewindReflection.logout();
            SwordAtmosphere.logout();
            RhongoLight.logout();
            WardLight.logout();
        });
    }

    public enum Stage {
        AFTER_SKY, AFTER_CUTOUT_BLOCKS, AFTER_ENTITIES, AFTER_BLOCK_ENTITIES,
        AFTER_PARTICLES, AFTER_WEATHER, AFTER_LEVEL
    }

    /** Per-pass matrices and camera captured from the active world render. */
    public record Frame(Stage stage, Camera camera, DeltaTracker partialTick, LevelRenderer levelRenderer,
                        Matrix4f modelViewMatrix, Matrix4f projectionMatrix, Frustum frustum, PoseStack poseStack) {}

    public static void draw(Stage stage, Matrix4f view, Matrix4f projection, Frustum frustum) {
        var game = Minecraft.getInstance();
        var frame = new Frame(stage, game.gameRenderer.getMainCamera(), game.getDeltaTracker(),
                game.levelRenderer, view, projection, frustum, new PoseStack());
        if (stage==Stage.AFTER_ENTITIES) RhongoLight.draw(frame);
        switch (stage) {
            case AFTER_SKY -> {
                StaffControls.captureCamera(frame);
                CasterImpact.project(frame);
                ExplosionEffects.render(frame);
            }
            case AFTER_CUTOUT_BLOCKS -> AbyssFoldEffects.draw(frame);
            case AFTER_ENTITIES -> MobPieces.draw(frame);
            case AFTER_BLOCK_ENTITIES -> {
                EaPressure.draw(frame);
                WardLight.draw(frame);
            }
            case AFTER_PARTICLES -> {
                EaCloudWeather.prepare(frame);
                EaHitFeedback.draw(frame);
                ExplosionEffects.render(frame);
                MoonEffects.render(frame);
                HourEffects.render(frame);
                GaeBolgEffects.render(frame);
                RhoAiasEffects.draw(frame);
                StructureRenderer.WorldEffects.render(frame);
                TemporalEffects.render(frame);
            }
            case AFTER_WEATHER -> {
                SwordEffects.world(frame);
                VaultEffects.render(frame);
                EaRiftEffects.draw(frame);
            }
            case AFTER_LEVEL -> {
                EaRelicHands.worldProjection(frame);
                EaImpactBurst.locate(frame);
                SwordAtmosphere.draw(frame);
                RhongoLight.draw(frame);
                TemporalEffects.render(frame);
                EaRiftEffects.draw(frame);
            }
        }
    }

    public static final class Angles {
        public final Camera camera;
        public final float partialTick;
        public float yaw, pitch, roll;

        public Angles(Camera camera, float partialTick, float yaw, float pitch, float roll) {
            this.camera = camera;
            this.partialTick = partialTick;
            this.yaw = yaw;
            this.pitch = pitch;
            this.roll = roll;
        }

        public Camera camera() { return camera; }
        public float partialTick() { return partialTick; }

        public void apply() {
            CasterImpact.camera(this);
            EaImpactBurst.discharge(this);
            ExplosionCaster.recoil(this);
            RhoAiasEffects.pressure(this);
            RhongoImpulse.shake(this);
            SwordEffects.landingTremor(this);
            SwordEffects.recoil(this);
            VaultEffects.camera(this);
        }
    }

    public static final class Lens {
        public final float partialTick;
        public final boolean usedConfiguredFov;
        public double fov;

        public Lens(double fov, float partialTick, boolean configured) {
            this.fov = fov;
            this.partialTick = partialTick;
            usedConfiguredFov = configured;
        }

        public float partialTick() { return partialTick; }

        public double apply() {
            ExplosionCaster.framing(this);
            RhoAiasEffects.fov(this);
            RhongoImpulse.lens(this);
            SwordEffects.lens(this);
            return fov;
        }
    }

    public record Hand(InteractionHand hand, ItemStack itemStack, float partialTick, float swingProgress,
                       float equipProgress, PoseStack poseStack, MultiBufferSource buffers, int packedLight) {}

    public static boolean hand(Hand hand) {
        return EaRelicHands.hand(hand) || PalmCasting.hand(hand) || SwordEffects.hand(hand);
    }
}
