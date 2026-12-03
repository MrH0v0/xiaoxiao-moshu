package dev.cleavetime.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import dev.cleavetime.net.SpellNet;
import dev.cleavetime.time.LocalTime;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** Filters the visible world at the server's rewind coordinates, before the hand and HUD. */
final class RewindExposure {
    private static final Matrix4f clipToWorld = new Matrix4f();
    private static RenderTarget main;
    private static TextureTarget filtered;
    private static PostPass pass;
    private static boolean unavailable;

    static void prepare(Minecraft game) {
        RenderTarget target = game.getMainRenderTarget();
        if (unavailable || pass != null && main == target && filtered.width == target.width && filtered.height == target.height) return;
        int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        try {
            if (main != target || pass == null) {
                reset();
                main = target;
                filtered = new TextureTarget(target.width, target.height, false, Minecraft.ON_OSX);
                pass = new PostPass(game.getResourceManager(), "cleavetime:rewind", target, filtered, false);
                var effect = pass.getEffect();
                // Fabulous composites colour into main and clears its depth. The translucent
                // and particle targets retain the opaque scene depth as well as their own surfaces.
                effect.setSampler("WorldDepth", () -> depth(game.levelRenderer.getTranslucentTarget()));
                effect.setSampler("ItemDepth", () -> depth(game.levelRenderer.getItemEntityTarget()));
                effect.setSampler("ParticleDepth", () -> depth(game.levelRenderer.getParticlesTarget()));
                effect.setSampler("WeatherDepth", () -> depth(game.levelRenderer.getWeatherTarget()));
                effect.setSampler("CloudDepth", () -> depth(game.options.getCloudsType() == CloudStatus.OFF
                        ? game.levelRenderer.getTranslucentTarget() : game.levelRenderer.getCloudsTarget()));
            } else {
                filtered.resize(target.width, target.height, Minecraft.ON_OSX);
            }
            pass.setOrthoMatrix(new Matrix4f().setOrtho(0, target.width, 0, target.height, .1f, 1000f));
        } catch (Exception e) {
            reset();
            unavailable = true;
            LogUtils.getLogger().warn("Unable to prepare the rewind field", e);
        } finally {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
        }
    }

    private static int depth(RenderTarget layer) {
        return (layer == null ? main : layer).getDepthTextureId();
    }

    static float recoveryStrength(double age) {
        if (age < 0 || age >= SpellNet.RELEASE_EFFECT_TICKS) return 0;
        return (float)(1 - RitualFrame.smooth((age - (SpellNet.RELEASE_EFFECT_TICKS - 4)) / 4));
    }

    static void apply(RenderLevelStageEvent event, SpellNet.State committed, double age) {
        Minecraft game = Minecraft.getInstance();
        BlockPos center = committed.targetBlock();
        float strength = game.options.screenEffectScale().get().floatValue();
        if (center == null || strength <= 0 || !game.isWindowActive() || game.getOverlay() != null) return;
        prepare(game);
        if (pass == null) return;
        var eye = event.getCamera().getPosition();
        event.getProjectionMatrix().mul(event.getModelViewMatrix(), clipToWorld).invert();
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND), depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        int depthFunction = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        int activeTexture = GlStateManager._getActiveTexture();
        int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING), draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        try {
            var effect = pass.getEffect();
            effect.safeGetUniform("ClipToWorld").set(clipToWorld);
            // Subtract as doubles before upload so the boundary stays on its block at large coordinates.
            effect.safeGetUniform("EyeInField").set((float)(eye.x-center.getX()), (float)(eye.y-center.getY()), (float)(eye.z-center.getZ()));
            var anchor = committed.anchor();
            effect.safeGetUniform("FocusInField").set((float)(anchor.x-center.getX()),
                    (float)(anchor.y-center.getY()+TemporalEffects.SURFACE_OFFSET+RewindFinale.FOCUS_Y), (float)(anchor.z-center.getZ()));
            effect.safeGetUniform("HalfExtent").set((float)LocalTime.HALF_SIZE);
            effect.safeGetUniform("FieldAge").set((float)age);
            effect.safeGetUniform("FieldFade").set(recoveryStrength(age));
            effect.safeGetUniform("LayeredDepth").set(game.levelRenderer.getTranslucentTarget() == null ? 0f : 1f);
            effect.safeGetUniform("Strength").set(strength);
            RenderSystem.disableBlend();
            RenderSystem.disableDepthTest();
            pass.process(0);
            // Copy back only colour. A normal return PostPass clears main's world depth.
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, filtered.frameBufferId);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, main.frameBufferId);
            GlStateManager._glBlitFrameBuffer(0,0,main.width,main.height,0,0,main.width,main.height,
                    GL11.GL_COLOR_BUFFER_BIT,GL11.GL_NEAREST);
        } catch (Exception e) {
            reset();
            unavailable = true;
            LogUtils.getLogger().warn("Unable to draw the rewind field",e);
        } finally {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            // EffectInstance.clear leaves the last depth sampler active.
            RenderSystem.activeTexture(activeTexture);
            RenderSystem.depthFunc(depthFunction);
            RenderSystem.defaultBlendFunc();
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            if (depthTest) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
        }
    }

    static void reset() {
        if (pass != null) pass.close();
        if (filtered != null) filtered.destroyBuffers();
        pass = null;
        filtered = null;
        main = null;
        unavailable = false;
    }

    private RewindExposure() {}
}
