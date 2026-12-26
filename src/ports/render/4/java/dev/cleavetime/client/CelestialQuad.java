package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.function.BiConsumer;
import net.minecraft.util.ARGB;

/** SkyRenderer supplies four transformed POSITION_TEX_COLOR vertices with the same weather tint. */
final class CelestialQuad implements VertexConsumer {
    private final float[] corners = new float[20];
    private final BiConsumer<float[], Integer> draw;
    private int offset;

    CelestialQuad(BiConsumer<float[], Integer> draw) { this.draw = draw; }

    public VertexConsumer addVertex(float x, float y, float z) {
        corners[offset] = x;
        corners[offset + 1] = y;
        corners[offset + 2] = z;
        return this;
    }

    public VertexConsumer setUv(float u, float v) {
        corners[offset + 3] = u;
        corners[offset + 4] = v;
        return this;
    }

    public VertexConsumer setColor(int r, int g, int b, int a) {
        offset += 5;
        if (offset == corners.length) draw.accept(corners, ARGB.color(a, r, g, b));
        return this;
    }

    public VertexConsumer setNormal(float x, float y, float z) { throw new IllegalStateException("Sky normal"); }
    public VertexConsumer setUv1(int u, int v) { throw new IllegalStateException("Sky overlay"); }
    public VertexConsumer setUv2(int u, int v) { throw new IllegalStateException("Sky light"); }
}
