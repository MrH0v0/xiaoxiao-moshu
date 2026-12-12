package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.ea.EaCast;
import dev.cleavetime.ea.EaSignal;
import java.util.WeakHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Strata of air peel off the terrain and feed the raised drums. All stations are in the world. */
final class EaIndraft {
    private record Lift(Vec3 feet, Vec3 heading, double age, double time, double force, double stored) {}
    private record CrossSection(Vec3 back, Vec3 fold, Vec3 rim, Vec3 feather, double opacity, double crest) {}
    private static final WeakHashMap<Player, Lift> last = new WeakHashMap<>();

    private EaIndraft() {}

    static boolean draw(PoseStack poses, MultiBufferSource buffers, RenderType material, ClientLevel level,
                        Player actor, EaSignal hold, Vec3 eye, double now, float partial) {
        Lift lift;
        double close = 0;
        if (hold != null) {
            double age = now - hold.started();
            double begins = hold.summoning() ? EaCast.DRAW_TICKS - 5 : 0;
            double force = smooth((age - begins) / (hold.readyTicks() - begins));
            if (force < .012) { last.remove(actor); return false; }
            Vec3 heading = new Vec3(hold.direction().x, 0, hold.direction().z);
            if (heading.lengthSqr() < .0001) heading = Vec3.directionFromRotation(0, actor.getYRot());
            lift = new Lift(actor.getPosition(partial), heading.normalize(), age, now, force, EaCast.overdrive(hold.powerAt(age)));
            last.put(actor, lift);
        } else {
            lift = last.get(actor);
            if (lift == null) return false;
            close = Math.clamp((now - lift.time) / 5.5, 0, 1);
            if (close >= 1) { last.remove(actor); return false; }
        }
        Vec3 side = new Vec3(lift.heading.z, 0, -lift.heading.x);
        Vec3 center = lift.feet.subtract(eye);
        double age = lift.age + Math.max(0, now - lift.time);
        double stored = lift.stored;
        VertexConsumer ink = buffers.getBuffer(material);
        for (int lane = 0; lane < 3; lane++) {
            double force = smooth((lift.force - lane * .115) / (.74 - lane * .08));
            if (force <= .002) continue;
            double sign = lane == 1 ? 1 : -1;
            double distant = 23 + 8 * lane + 6 * force + 17 * stored;
            double lateral = sign * (15 + (lane == 2 ? 9 : lane * 3) + 10 * stored + 2.2 * Math.sin(age * .038 + lane));
            Vec3 source = lift.feet.add(lift.heading.scale(distant)).add(side.scale(lateral));
            BlockPos column = BlockPos.containing(source);
            if (!level.hasChunkAt(column)) continue;
            int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
            double bank = Math.clamp(ground - lift.feet.y, -35, 9);
            double fed = Math.clamp(force * 1.56, 0, 1);
            CrossSection a = station(center, lift.heading, side, distant, lateral, bank, lane, age, force, close, 0);
            for (int i = 1; i <= 36; i++) {
                double t = i * fed / 36.;
                CrossSection b = station(center, lift.heading, side, distant, lateral, bank, lane, age, force, close, t);
                face(ink, poses.last(), a.back, b.back, b.fold, a.fold, 0x15172f, 0x6c77a3, a.opacity*.70, b.opacity*.70);
                face(ink, poses.last(), a.fold, b.fold, b.rim, a.rim, 0x5a5289, 0xcca3d8, a.crest, b.crest);
                face(ink, poses.last(), a.rim, b.rim, b.feather, a.feather, 0xb38fd6, 0x2e3363, a.opacity*.34, b.opacity*.34);
                a = b;
            }
        }
        return true;
    }

    private static CrossSection station(Vec3 center, Vec3 forward, Vec3 side, double distant, double lateral,
                                        double ground, int lane, double age, double force, double close, double t) {
        double outer = 1 - t, arch = Math.sin(Math.PI * t), sign = Math.signum(lateral);
        double lift = smooth(t);
        double curl = Math.sin(t * (4.2 + .6*lane) - age*.048 + 1.65*lane);
        double run = 2.8 + (distant - 2.8) * outer * outer + arch * (3.2 + 1.4*curl);
        double across = sign * (2.1 + (Math.abs(lateral) - 2.1) * outer + arch * (1.4 + 4.0 * curl));
        double y = (ground + .30) * (1 - lift) + (1.2 + .47*lane) * lift
                + arch * (1.8 + 2.4*lane + 2.1*curl) * force;
        Vec3 p = center.add(forward.scale(run)).add(side.scale(across)).add(0, y, 0);
        double flow = .5 + .5*Math.sin(14.0*t - .19*age + lane + .61*Math.sin(t*22 - age*.12));
        double edge = Math.pow(Math.max(0, arch), .71);
        double width = (.07 + .58 * outer + .28 * arch) * edge * (.37 + .63*force);
        Vec3 fold = side.scale(sign * width * (.56 + .36*curl)).add(0, width*(.93 - .34*curl), 0);
        double opacity = .58 * edge * force * (.17 + .83*flow*flow) * (1 - smooth(close));
        return new CrossSection(p.subtract(fold), p, p.add(fold.scale(.14)), p.add(fold.scale(.51)),
                opacity, opacity*(.43 + .56*flow));
    }

    private static void face(VertexConsumer ink, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                             int foot, int lip, double opacityA, double opacityB) {
        vertex(ink, pose, a, foot, opacityA, 0, 0); vertex(ink, pose, b, foot, opacityB, 1, 0);
        vertex(ink, pose, c, lip, opacityB, 1, 1); vertex(ink, pose, d, lip, opacityA, 0, 1);
    }

    private static void vertex(VertexConsumer ink, PoseStack.Pose pose, Vec3 p, int rgb, double alpha, float u, float v) {
        ink.addVertex(pose.pose(), (float)p.x, (float)p.y, (float)p.z).setColor(rgb | (int)(alpha*255) << 24)
                .setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0, 1, 0);
    }

    private static double smooth(double t) {
        t = Math.clamp(t, 0, 1);
        return t*t*(3-2*t);
    }
}
