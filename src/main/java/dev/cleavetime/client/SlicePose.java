package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.FastColor;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.util.function.IntFunction;

/** A short shear across the blade, followed by a local collapse. No motion is applied to the world. */
final class SlicePose {
    static final int DURATION = 1450;

    static void draw(PoseStack stack, SlicedModel.Piece piece, Vec3 swipe, Vec3 normal,
                     double size, long age, int light, IntFunction<VertexConsumer> materials) {
        if (age >= DURATION) return;
        double open = 1 - Math.pow(1 - Math.clamp(age / 245.0, 0, 1), 3);
        double close = Math.clamp((age - 1040.0) / (DURATION - 1040), 0, 1);
        Vec3 direction = piece.direction();
        double side = direction.dot(normal);
        Vec3 drift = direction.scale(size * (0.017 + 0.19 * open))
                .add(swipe.scale(side * size * open * 0.15));
        Vec3 pivot = direction.scale(size * 0.33).add(0, size * 0.65, 0);
        float scale = (float)(1 - close * close);
        stack.pushPose();
        stack.translate(drift.x, Math.max(-0.02 * size, drift.y) + size * (0.07 * open - 0.25 * close), drift.z);
        stack.translate(pivot.x, pivot.y, pivot.z);
        stack.mulPose(new Quaternionf().rotationAxis((float)(side * open * 0.15),
                (float)swipe.x, (float)swipe.y, (float)swipe.z));
        stack.scale(scale, scale, scale);
        stack.translate(-pivot.x, -pivot.y, -pivot.z);
        float cool = (float)Math.clamp(age / 550.0, 0, 1);
        int face = FastColor.ARGB32.lerp(cool, 0xffe5eaff, 0xff534190);
        PoseStack.Pose pose = stack.last();
        int material = Integer.MIN_VALUE;
        VertexConsumer out = null;
        for (SlicedModel.Quad quad : piece.quads()) {
            if (quad.material() != material) {
                material = quad.material();
                out = materials.apply(material);
            }
            int tint = material == SlicedModel.CAP ? face : 0;
            drawVertex(out, pose, quad.a(), tint, light);
            drawVertex(out, pose, quad.b(), tint, light);
            drawVertex(out, pose, quad.c(), tint, light);
            drawVertex(out, pose, quad.d(), tint, light);
        }
        stack.popPose();
    }

    private static void drawVertex(VertexConsumer out, PoseStack.Pose pose, SlicedModel.Vertex vertex,
                                   int cap, int light) {
        Vec3 p = vertex.point();
        out.addVertex(pose.pose(), (float)p.x, (float)p.y, (float)p.z);
        if (cap != 0) {
            out.setColor(cap);
            return;
        }
        Vec3 n = vertex.normal();
        out.setColor(vertex.color()).setUv(vertex.u(),vertex.v())
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(pose,(float)n.x,(float)n.y,(float)n.z);
    }
}
