package dev.cleavetime.client;

import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.cleavetime.CleaveTime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.RenderType;
import org.lwjgl.opengl.*;

/** Draw the mod's buffered spell geometry at the original flush point. */
final class SpellBatch extends RenderType {
    private final VertexFormat format;
    private final Material material;

    SpellBatch(String name, VertexFormat format, int size, boolean sort, Material material) {
        super(name, size, false, sort, () -> {}, () -> {});
        this.format = format;
        this.material = material;
    }

    @Override public VertexFormat format() { return format; }
    @Override public VertexFormat.Mode mode() { return VertexFormat.Mode.QUADS; }
    @Override public RenderTarget getRenderTarget() { return material.target(); }
    @Override public RenderPipeline getRenderPipeline() { return material.additive ? RenderPipelines.LIGHTNING : RenderPipelines.DEBUG_QUADS; }
    @Override public void draw(MeshData mesh) { material.draw(mesh); }

    record Material(String program, String texture, boolean blend, boolean additive,
                    boolean cull, boolean write, boolean weather) {
        RenderTarget target() {
            var game = Minecraft.getInstance();
            if (weather && game.levelRenderer.getWeatherTarget() != null)
                return game.levelRenderer.getWeatherTarget();
            return game.getMainRenderTarget();
        }
        void draw(MeshData mesh) {
            int last = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            int previous = SpellGL.getShaderTexture(0);
            var shader = SpellGL.getShader();
            boolean wasBlend = GL11.glIsEnabled(GL11.GL_BLEND), wasCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
            boolean wasTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST), mask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
            int src = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), dst = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
            int srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
            int depth = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
            try {
                GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, SpellGL.fbo(target()));
                GlStateManager._enableDepthTest();
                GlStateManager._depthFunc(GL11.GL_LEQUAL);
                GlStateManager._depthMask(write);
                if (cull) GlStateManager._enableCull(); else GlStateManager._disableCull();
                if (blend || additive) {
                    GlStateManager._enableBlend();
                    if (additive) GlStateManager._blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE);
                    else SpellGL.defaultBlendFunc();
                } else GlStateManager._disableBlend();
                if (texture != null) SpellGL.setShaderTexture(0, CleaveTime.id(texture));
                SpellGL.setShader(SpellPrograms.get(program));
                SpellGL.drawWithShader(mesh);
            } finally {
                SpellGL.setShader(shader);
                SpellGL.setShaderTexture(0, previous);
                GlStateManager._depthFunc(depth);
                GlStateManager._depthMask(mask);
                if (!wasTest) GlStateManager._disableDepthTest();
                if (wasBlend) GlStateManager._enableBlend(); else GlStateManager._disableBlend();
                GlStateManager._blendFuncSeparate(src, dst, srcAlpha, dstAlpha);
                if (wasCull) GlStateManager._enableCull(); else GlStateManager._disableCull();
                GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, last);
            }
        }
    }
}
