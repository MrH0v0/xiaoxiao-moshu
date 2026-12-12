package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.ea.EaHit;
import dev.cleavetime.ea.EaRift;
import dev.cleavetime.ea.EaSignal;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Two pressure lips part on the damaged surface, then the torn filaments stream past the body. */
@EventBusSubscriber(modid = CleaveTime.ID, value = Dist.CLIENT)
public final class EaHitFeedback {
    private EaHitFeedback() {}

    @SubscribeEvent public static void draw(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var game = Minecraft.getInstance();
        if (game.level == null) return;
        var hits = EaSignal.hits(game.level);
        if (hits.isEmpty()) return;
        Vec3 eye = event.getCamera().getPosition();
        var buffers = game.renderBuffers().bufferSource();
        double now = game.level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        boolean drawn = false;
        for (EaHit hit : hits) {
            double age = now - hit.started();
            if (age < 0 || age >= EaHit.LIFETIME || hit.point().distanceToSqr(eye) > 144 * 144) continue;
            Vec3 axis = hit.direction(), side = EaRift.side(axis), up = EaRift.up(axis);
            Vec3 point = hit.point().subtract(eye).subtract(axis.scale(.085));
            VertexConsumer ink = buffers.getBuffer(EaPressure.RADIANCE);
            var pose = event.getPoseStack().last();
            double radius = hit.size() * (hit.central() ? 1 : .78);
            double phase = hit.victim() * 2.13 + (hit.started() % 13) * .49;
            var light = new HandLight(event.getPoseStack(), ink);
            // A sheet splits on either side on contact. Its bright inner edge travels over the contour.
            if (age < 5.5) {
                double k = age / 5.5, spread = radius * (.16 + .82 * Math.sqrt(k));
                for (int bank = 0; bank < 2; bank++) {
                    for (int i = 0; i < 8; i++) {
                        double a = phase + bank * Math.PI + .32 * k + (i - 4) * .22;
                        double b = a + .22;
                        Vec3 left = side.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
                        Vec3 right = side.scale(Math.cos(b)).add(up.scale(Math.sin(b)));
                        Vec3 base = point.add(axis.scale(.09 * age * age));
                        Vec3 p = base.add(left.scale(spread)), q = base.add(right.scale(spread));
                        double taper = Math.sin((i + .5) * Math.PI / 8);
                        double thickness = radius * (.115 - .09 * k) * taper;
                        Vec3 tail = axis.scale(-thickness * 1.7);
                        panel(ink, pose, p, q, q.add(right.scale(thickness)).add(tail), p.add(left.scale(thickness)).add(tail),
                                k < .24 ? 0xffecbf : 0xde2541, (1 - k) * taper);
                        light.stroke(p, q, .017 * radius * taper, .017 * radius * taper,
                                0xffc6a4, (1 - k) * taper);
                    }
                }
            }
            double life = age / EaHit.LIFETIME;
            // The two deflected streams wrap around the body, then bend back into the wind's wake.
            // A single velocity from the hit point would look like an expanding ring of straight spokes.
            for (int i = 0; i < (hit.central() ? 13 : 8); i++) {
                double bank = i % 2 == 0 ? 1 : -1;
                double a = phase + (bank > 0 ? 0 : Math.PI) + .75 * Math.sin(i * 2.41 + phase);
                Vec3 radial = side.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
                Vec3 tangent = radial.cross(axis).scale(bank);
                double t = age - (i % 5) * .34;
                if (t <= 0) continue;
                double fan = radius * (1.22 + .31 * Math.sin(i + phase));
                double tailTime = Math.max(0, t - 1.8);
                Vec3 tail = trace(point, axis, radial, tangent, fan, tailTime);
                Vec3 middle = trace(point, axis, radial, tangent, fan, (tailTime + t) * .5);
                Vec3 head = trace(point, axis, radial, tangent, fan, t);
                double width = radius * (.016 + .015 * (1 - life));
                int color = i % 4 == 0 ? 0xffcba4 : 0xff4c43;
                double opacity = (1 - life) * (1 - life);
                light.stroke(tail, middle, 0, width, color, opacity);
                light.stroke(middle, head, width, 0, color, opacity);
            }
            if (age < 1.8) light.star(point, radius * (.55 - .17 * age), 0xffddac, .94 - .45 * age);
            drawn = true;
        }
        if (drawn) buffers.endBatch(EaPressure.RADIANCE);
    }

    private static Vec3 trace(Vec3 point, Vec3 axis, Vec3 radial, Vec3 tangent, double fan, double time) {
        double outward = 1 - Math.exp(-.34 * time);
        return point.add(radial.scale(fan * (.14 + outward)))
                .add(tangent.scale(fan * .65 * outward * outward))
                .add(axis.scale((.15 + .045 * time) * time)).add(0, -.0035 * time * time, 0);
    }

    private static void panel(VertexConsumer ink, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int rgb, double alpha) {
        int color = rgb | (int)(alpha * 255) << 24;
        vertex(ink, pose, a, color); vertex(ink, pose, b, color); vertex(ink, pose, c, color); vertex(ink, pose, d, color);
        vertex(ink, pose, d, color); vertex(ink, pose, c, color); vertex(ink, pose, b, color); vertex(ink, pose, a, color);
    }

    private static void vertex(VertexConsumer ink, PoseStack.Pose pose, Vec3 p, int color) {
        ink.addVertex(pose.pose(), (float)p.x, (float)p.y, (float)p.z).setColor(color);
    }
}
