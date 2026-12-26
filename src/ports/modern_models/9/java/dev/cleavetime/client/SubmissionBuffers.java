package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;

/** Store transformed vertices before the hand and model poses are restored. */
public final class SubmissionBuffers {
    private SubmissionBuffers() {}

    static void drawItem(ItemStackRenderState item, PoseStack poses, MultiBufferSource buffers, int light, int overlay) {
        item.submit(poses, new ModelCapture(buffers), light, overlay, 0);
    }

    public static MultiBufferSource forNodes(SubmitNodeCollector nodes) {
        return type -> {
            var batch = new Batch();
            nodes.submitCustomGeometry(new PoseStack(), type, (pose, out) -> batch.draw(out));
            return batch;
        };
    }

    private static final class Vertex {
        final float x, y, z;
        int color = -1, overlay, light;
        float u, v, nx, ny, nz;

        Vertex(float x, float y, float z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    private static final class Batch implements VertexConsumer {
        private final ArrayList<Vertex> vertices = new ArrayList<>();
        private Vertex current;

        @Override public VertexConsumer addVertex(float x, float y, float z) {
            current = new Vertex(x, y, z);
            vertices.add(current);
            return this;
        }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) {
            current.color = a << 24 | r << 16 | g << 8 | b;
            return this;
        }
        @Override public VertexConsumer setColor(int color) {
            current.color = color;
            return this;
        }
        @Override public VertexConsumer setUv(float u, float v) {
            current.u = u;
            current.v = v;
            return this;
        }
        @Override public VertexConsumer setUv1(int u, int v) {
            current.overlay = u & 65535 | v << 16;
            return this;
        }
        @Override public VertexConsumer setUv2(int u, int v) {
            current.light = u & 65535 | v << 16;
            return this;
        }
        @Override public VertexConsumer setNormal(float x, float y, float z) {
            current.nx = x;
            current.ny = y;
            current.nz = z;
            return this;
        }

        void draw(VertexConsumer out) {
            for (var point : vertices) {
                out.addVertex(point.x, point.y, point.z).setColor(point.color)
                        .setUv(point.u, point.v).setOverlay(point.overlay).setLight(point.light)
                        .setNormal(point.nx, point.ny, point.nz);
            }
        }
    }
}
