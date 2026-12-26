package dev.cleavetime.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.CompiledShaderProgram;
import net.minecraft.client.renderer.ShaderDefines;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.client.renderer.ShaderProgram;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/** A single world-colour pass. ShaderManager owns the program across resource reloads. */
final class FullscreenPass implements AutoCloseable {
    private final RenderTarget main;
    private final TextureTarget output;
    private final CompiledShaderProgram shader;
    private final int vertexArray;
    private final int[] textures;

    FullscreenPass(Minecraft game, RenderTarget main, String name) throws ShaderManager.CompilationException {
        this.main = main;
        var id = ResourceLocation.fromNamespaceAndPath("cleavetime", "program/" + name);
        var program = new ShaderProgram(id, DefaultVertexFormat.POSITION, ShaderDefines.EMPTY);
        shader = game.getShaderManager().getProgramForLoading(program);
        textures = new int[name.equals("rewind") ? 6 : 1];
        output = new TextureTarget(main.width, main.height, false);
        vertexArray = GlStateManager._glGenVertexArrays();
    }

    RenderTarget output() {
        return output;
    }

    CompiledShaderProgram shader() {
        return shader;
    }

    void resize(int width, int height) {
        if (output.width != width || output.height != height) output.resize(width, height);
    }

    void setUniform(String name, float value) {
        shader.getUniform(name).set(value);
    }

    void draw() {
        shader.bindSampler("DiffuseSampler", main.getColorTextureId());
        shader.getUniform("OutSize").set((float) output.width, (float) output.height);
        shader.getUniform("ProjMat").set(new Matrix4f().setOrtho(0, output.width, 0, output.height, .1f, 1000f));

        int previousProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int previousArray = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int activeTexture = GlStateManager._getActiveTexture();
        for (int i = 0; i < textures.length; i++) {
            RenderSystem.activeTexture(GL13.GL_TEXTURE0 + i);
            textures[i] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        }
        try {
            output.bindWrite(true);
            shader.apply();
            GlStateManager._glBindVertexArray(vertexArray);
            GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
        } finally {
            shader.clear();
            GlStateManager._glUseProgram(previousProgram);
            GlStateManager._glBindVertexArray(previousArray);
            for (int i = 0; i < textures.length; i++) {
                RenderSystem.activeTexture(GL13.GL_TEXTURE0 + i);
                RenderSystem.bindTexture(textures[i]);
            }
            RenderSystem.activeTexture(activeTexture);
        }
    }

    @Override
    public void close() {
        GlStateManager._glDeleteVertexArrays(vertexArray);
        output.destroyBuffers();
    }
}
