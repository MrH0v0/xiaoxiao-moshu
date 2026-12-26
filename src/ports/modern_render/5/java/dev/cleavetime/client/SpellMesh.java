package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;
import org.lwjgl.opengl.*;
import org.lwjgl.system.MemoryUtil;

/** Owns a VAO and its buffers. Restore the engine's bindings even if an effect fails. */
final class SpellMesh implements AutoCloseable {
    private final int array = GL30.glGenVertexArrays();
    private final int vertices = GL15.glGenBuffers();
    private final int indices = GL15.glGenBuffers();
    private MeshData.DrawState state;
    private int mode, type;

    void upload(MeshData mesh) {
        int lastArray = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int lastVertices = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        try (mesh) {
            state = mesh.drawState();
            GL30.glBindVertexArray(array);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vertices);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, mesh.vertexBuffer(), GL15.GL_STATIC_DRAW);
            var format = state.format();
            for (var element : format.getElements()) {
                int attribute = switch (format.getElementName(element)) {
                    case "Position" -> 0;
                    case "Color" -> 1;
                    case "UV0" -> 2;
                    case "UV1" -> 3;
                    case "UV2" -> 4;
                    case "Normal" -> 5;
                    default -> -1;
                };
                if (attribute < 0) continue;
                int stride = format.getVertexSize(), offset = format.getOffset(element);
                GL20.glEnableVertexAttribArray(attribute);
                if (attribute == 3 || attribute == 4)
                    GL30.glVertexAttribIPointer(attribute, element.count(), GL11.GL_SHORT, stride, offset);
                else {
                    int kind = attribute == 1 ? GL11.GL_UNSIGNED_BYTE : attribute == 5 ? GL11.GL_BYTE : GL11.GL_FLOAT;
                    GL20.glVertexAttribPointer(attribute, element.count(), kind, kind != GL11.GL_FLOAT, stride, offset);
                }
            }
            mode = switch (state.mode().name()) {
                case "QUADS", "TRIANGLES" -> GL11.GL_TRIANGLES;
                case "TRIANGLE_FAN" -> GL11.GL_TRIANGLE_FAN;
                case "TRIANGLE_STRIP" -> GL11.GL_TRIANGLE_STRIP;
                default -> throw new IllegalArgumentException("Unsupported spell primitive " + state.mode());
            };
            type = 0;
            if (mesh.indexBuffer() != null) {
                GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, indices);
                GL15.glBufferData(GL15.GL_ELEMENT_ARRAY_BUFFER, mesh.indexBuffer(), GL15.GL_STATIC_DRAW);
                type = state.indexType() == VertexFormat.IndexType.SHORT ? GL11.GL_UNSIGNED_SHORT : GL11.GL_UNSIGNED_INT;
            } else if (state.mode() == VertexFormat.Mode.QUADS) {
                var list = MemoryUtil.memAllocInt(state.indexCount());
                try {
                    for (int i = 0; i < state.vertexCount(); i += 4)
                        list.put(i).put(i + 1).put(i + 2).put(i + 2).put(i + 3).put(i);
                    GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, indices);
                    GL15.glBufferData(GL15.GL_ELEMENT_ARRAY_BUFFER, list.flip(), GL15.GL_STATIC_DRAW);
                    type = GL11.GL_UNSIGNED_INT;
                } finally { MemoryUtil.memFree(list); }
            }
        } finally {
            GL30.glBindVertexArray(lastArray);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, lastVertices);
        }
    }

    void draw() {
        int last = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        try {
            GL30.glBindVertexArray(array);
            if (type == 0) GL11.glDrawArrays(mode, 0, state.vertexCount());
            else GL11.glDrawElements(mode, state.indexCount(), type, 0L);
        } finally { GL30.glBindVertexArray(last); }
    }

    void drawWithShader(Matrix4f view, Matrix4f projection, SpellProgram program) {
        program.setDefaultUniforms(state.mode(), view, projection, Minecraft.getInstance().getWindow());
        try {
            program.apply();
            draw();
        } finally { program.clear(); }
    }
    public void close() {
        GL15.glDeleteBuffers(vertices);
        GL15.glDeleteBuffers(indices);
        GL30.glDeleteVertexArrays(array);
    }
}
