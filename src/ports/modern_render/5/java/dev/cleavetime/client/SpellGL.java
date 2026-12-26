package dev.cleavetime.client;

import com.mojang.blaze3d.opengl.GlDevice;
import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.vertex.MeshData;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.lwjgl.opengl.*;

/** Access to MC's OpenGL-backed attachments. The game owns all texture and FBO lifetimes. */
public final class SpellGL {
    private static final int[] textures = new int[16];
    private static SpellProgram shader;
    private static final Matrix4f projection = new Matrix4f();
    public static void projection(Matrix4f value) { projection.set(value); }
    static Matrix4f getProjectionMatrix() { return RenderSystem.getProjectionMatrix(); }
    static Matrix4f getModelViewMatrix() { return RenderSystem.getModelViewMatrix(); }

    static int id(GpuTexture texture) { return texture == null ? 0 : ((GlTexture)texture).glId(); }
    static int fbo(RenderTarget target) {
        var device = (GlDevice)RenderSystem.getDevice();
        return ((GlTexture)target.getColorTexture()).getFbo(device.directStateAccess(), target.getDepthTexture());
    }
    static void bind(RenderTarget target, boolean viewport) {
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo(target));
        if (viewport) GlStateManager._viewport(0, 0, target.viewWidth, target.viewHeight);
    }
    static void defaultBlendFunc() {
        GlStateManager._blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
    }
    static void setShader(SpellProgram value) { shader = value; }
    static SpellProgram getShader() { return shader; }
    static void setShaderTexture(int index, ResourceLocation path) {
        textures[index] = id(Minecraft.getInstance().getTextureManager().getTexture(path).getTexture());
    }
    static void setShaderTexture(int index, int name) { textures[index] = name; }
    static int getShaderTexture(int index) { return textures[index]; }

    static void draw(MeshData data) {
        try (SpellMesh mesh = new SpellMesh()) {
            mesh.upload(data);
            mesh.draw();
        }
    }
    static void drawWithShader(MeshData data) {
        var active = getShader();
        active.setDefaultUniforms(data.drawState().mode(), getModelViewMatrix(), getProjectionMatrix(),
                Minecraft.getInstance().getWindow());
        try {
            active.apply();
            draw(data);
        } finally {
            active.clear();
        }
    }
}
