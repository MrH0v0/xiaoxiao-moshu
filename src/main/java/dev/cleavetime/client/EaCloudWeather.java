package dev.cleavetime.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import dev.cleavetime.CleaveTime;
import java.io.IOException;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

/** Daylight under the revolving cloud bank and its junction with the vanilla cloud deck. */
@EventBusSubscriber(modid = CleaveTime.ID, value = Dist.CLIENT)
public final class EaCloudWeather {
    private static ShaderInstance shade, cloudMaterial;
    private static List<EaCasterClouds.Field> fields = List.of();
    private static final float[] centers = new float[EaCasterClouds.MAX_FIELDS * 4];
    private static final ResourceLocation NOISE = CleaveTime.id("textures/effect/ea_cloud_noise.png");
    private static final float[] decks = new float[EaCasterClouds.MAX_FIELDS];
    private static final float[] pressure = new float[EaCasterClouds.MAX_FIELDS];
    private static final Matrix4f clipToWorld = new Matrix4f();
    private static ClientLevel world;
    private static double daylight, exposure;
    private static int count, cloudCount, colorFramebuffer;

    static void register(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), CleaveTime.id("ea_overcast"),
                    DefaultVertexFormat.POSITION), p -> shade = p);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), CleaveTime.id("ea_native_cloud"),
                    DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), p -> cloudMaterial = p);
        } catch (IOException e) {
            LogUtils.getLogger().warn("EA local cloud lighting unavailable", e);
        }
    }

    static void clear() {
        world = null;
        fields = List.of();
        count = cloudCount = 0;
        EaCasterClouds.clear();
        if (colorFramebuffer != 0) {
            GL30.glDeleteFramebuffers(colorFramebuffer);
            colorFramebuffer = 0;
        }
    }

    // This stage precedes both the vanilla depth-only and color draws, on both transparency paths.
    @SubscribeEvent public static void prepare(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var level = Minecraft.getInstance().level;
        if (level != world) { clear(); world = level; }
        if (level == null) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 eye = event.getCamera().getPosition();
        fields = EaCasterClouds.sample(level, eye, level.getGameTime() + (double)partial, partial);
        count = cloudCount = 0;
        // Only share the depth/colour mask. A lance must never create an EA shadow or pressure field.
        if (fields.isEmpty()) {
            cloudCount = RhongoLight.cloudOpenings(level, eye, partial, centers, 0);
            if (cloudCount != 0) {
                event.getProjectionMatrix().mul(event.getModelViewMatrix(), clipToWorld).invert();
                if (!clipToWorld.isFinite()) cloudCount = 0;
            }
            return;
        }
        // cos(dayAngle) peaks at noon. Sunrise and sunset retain their original sky color.
        daylight = EaCasterClouds.smooth((Math.cos(level.getTimeOfDay(partial) * 2 * Math.PI) + .10) / .76);
        exposure = EaCasterClouds.smooth(level.getBrightness(LightLayer.SKY, BlockPos.containing(eye)) / 13.);
        event.getProjectionMatrix().mul(event.getModelViewMatrix(), clipToWorld).invert();
        if (!clipToWorld.isFinite()) return;
        for (var f : fields) {
            if (f.cover() < .008 && f.charge() < .008) continue;
            Vec3 p = f.center().subtract(eye);
            centers[4 * count] = (float)p.x;
            centers[4 * count+1] = (float)p.y;
            centers[4 * count+2] = (float)p.z;
            centers[4 * count+3] = (float)f.cover();
            pressure[count] = (float)f.stored();
            // Lower the weather ceiling into the circling banks. It stays above a caster already in the clouds.
            double drawnDown = Math.max(0, f.deck() - (67 - 41*f.stored())) * f.cover();
            decks[count] = (float)(p.y + f.deck() - drawnDown);
            count++;
        }
        cloudCount = RhongoLight.cloudOpenings(level, eye, partial, centers, count);
    }

    static List<EaCasterClouds.Field> fields(ClientLevel level) { return level == world ? fields : List.of(); }
    static double daylight() { return daylight; }

    private static void uniforms(ShaderInstance shader) {
        shader.getUniform("ClipToWorld").set(clipToWorld);
        shader.getUniform("Centers").set(centers);
        shader.getUniform("Count").set(count);
    }

    public static ShaderInstance nativeMaterial(ShaderInstance original) {
        if (cloudCount == 0 || cloudMaterial == null || shade == null
                || Minecraft.getInstance().level != world || original != GameRenderer.getRendertypeCloudsShader()) return original;
        uniforms(cloudMaterial);
        cloudMaterial.getUniform("Count").set(cloudCount);
        return cloudMaterial;
    }

    // Draw into the main color texture while sampling its depth from a different FBO.
    // No scene copy is needed and HUD, hand, and other worlds never enter this pass.
    static boolean shadow(Minecraft game) {
        if (shade == null || count == 0) return false;
        var main = game.getMainRenderTarget();
        if (!main.useDepth || main.getDepthTextureId() <= 0 || main.getColorTextureId() <= 0
                || GL11.glGetInteger(GL13.GL_SAMPLE_BUFFERS) != 0) return false;
        int previous = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int unit = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GlStateManager._activeTexture(GL13.GL_TEXTURE1);
        int noiseBinding = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GlStateManager._activeTexture(GL13.GL_TEXTURE0);
        int texture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        if (colorFramebuffer == 0) colorFramebuffer = GL30.glGenFramebuffers();
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, colorFramebuffer);
        try {
            GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, main.getColorTextureId(), 0);
            if (GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) return false;
            RenderSystem.disableDepthTest();
            RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);
            uniforms(shade);
            shade.getUniform("Day").set((float)daylight);
            shade.getUniform("Exposure").set((float)exposure);
            shade.getUniform("Decks").set(decks[0], decks[1], decks[2], decks[3]);
            shade.getUniform("Pressure").set(pressure[0], pressure[1], pressure[2], pressure[3]);
            double time = fields.getFirst().time();
            shade.getUniform("Motion").set((float)Math.cos(time*.013), (float)Math.sin(time*.013),
                    (float)Math.cos(time*.039), (float)Math.sin(time*.039));
            shade.setSampler("Sampler0", main.getDepthTextureId());
            shade.setSampler("Sampler1", game.getTextureManager().getTexture(NOISE).getId());
            var q = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
            q.addVertex(-1,-1,0); q.addVertex(1,-1,0); q.addVertex(1,1,0); q.addVertex(-1,1,0);
            EaRiftEffects.drawMesh(shade, q.buildOrThrow());
            return true;
        } finally {
            GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, 0, 0);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previous);
            GlStateManager._activeTexture(GL13.GL_TEXTURE1);
            GlStateManager._bindTexture(noiseBinding);
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
            GlStateManager._bindTexture(texture);
            GlStateManager._activeTexture(unit);
            RenderSystem.enableDepthTest();
            RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);
        }
    }
}
