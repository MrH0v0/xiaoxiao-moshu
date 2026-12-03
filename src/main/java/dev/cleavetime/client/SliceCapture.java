package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Capture the renderer's posed and tinted faces, including its choice of texture for each layer. */
final class SliceCapture implements MultiBufferSource {
    final List<RenderType> materials = new ArrayList<>();
    private final List<Buffer> buffers = new ArrayList<>();
    private final Buffer ignored = new Buffer(-1);
    private int count;

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        if (type.mode() != VertexFormat.Mode.QUADS || type.format() != DefaultVertexFormat.NEW_ENTITY)
            return ignored;
        int index = materials.indexOf(type);
        if (index < 0) {
            index = materials.size();
            materials.add(type);
        }
        return vertices(index);
    }

    VertexConsumer vertices(int material) {
        while (buffers.size() <= material) buffers.add(new Buffer(buffers.size()));
        return buffers.get(material);
    }

    List<SlicedModel.Quad> finish() {
        List<SlicedModel.Quad> model = new ArrayList<>(count);
        for (Buffer buffer : buffers) {
            buffer.commit();
            model.addAll(buffer.faces);
        }
        return model;
    }

    private final class Buffer implements VertexConsumer {
        final int material;
        final List<SlicedModel.Quad> faces = new ArrayList<>();
        final SlicedModel.Vertex[] face = new SlicedModel.Vertex[4];
        int corners, color = -1;
        Vec3 point, normal = Vec3.ZERO;
        float u, v;

        Buffer(int material) { this.material = material; }

        // Finish on the next position so alternate renderers may write attributes in any order.
        void commit() {
            if (point == null) return;
            face[corners++] = new SlicedModel.Vertex(point, u, v, color, normal);
            point = null;
            if (corners == 4) {
                faces.add(new SlicedModel.Quad(material, face[0], face[1], face[2], face[3]));
                corners = 0;
                count++;
            }
        }

        @Override public VertexConsumer addVertex(float x, float y, float z) {
            commit();
            if (material >= 0 && count <= SlicedModel.MAX_INPUT) point = new Vec3(x,y,z);
            return this;
        }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) {
            color = a << 24 | r << 16 | g << 8 | b;
            return this;
        }
        @Override public VertexConsumer setUv(float u, float v) { this.u = u; this.v = v; return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) {
            if (point != null) normal = new Vec3(x,y,z);
            return this;
        }
    }
}
