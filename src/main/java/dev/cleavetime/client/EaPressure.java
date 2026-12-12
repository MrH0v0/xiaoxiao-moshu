package dev.cleavetime.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.ea.EaCast;
import dev.cleavetime.ea.EaRift;
import dev.cleavetime.ea.EaSignal;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import net.minecraft.world.level.ClipContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

@EventBusSubscriber(modid = CleaveTime.ID, value = Dist.CLIENT)
public final class EaPressure {
    private static final RenderType WIND = RenderType.entityTranslucentEmissive(CleaveTime.id("textures/effect/ea_surface.png"), false);
    private static final RenderType CURRENT = RenderType.entityTranslucentEmissive(CleaveTime.id("textures/effect/ea_wind.png"), false);
    // The clouds sample scene depth later. A transparent glint must never cut a disk out of them.
    static final RenderType RADIANCE=RenderType.create("cleavetime_ea_radiance",DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS,1536,false,true,RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_LIGHTNING_SHADER)
                    .setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setOutputState(RenderStateShard.WEATHER_TARGET)
                    .setCullState(RenderStateShard.NO_CULL).createCompositeState(false));
    private static final MultiBufferSource.BufferSource worldInk = MultiBufferSource.immediate(new ByteBufferBuilder(32768));

    private EaPressure() {}

    /** Air arrives from outside the raised relic, winds down to the stone, then vents at the tip. */
    static void blade(PoseStack poses, MultiBufferSource buffers, EaRelic.Placement at, double age, int ready, double charge,
                      boolean firstPerson, double rootTurn, double waistTurn, double pointTurn, boolean mirror, boolean holding) {
        poses.pushPose();
        at.apply(poses);
        if (mirror) poses.scale(-1, 1, 1);
        VertexConsumer ink = buffers.getBuffer(CURRENT);
        for (int lane = 0; lane < 3; lane++) {
            double phase = age * (lane % 2 == 0 ? .113 : -.083) + lane * 2.399;
            double strength = .78 * charge * smooth((charge - .18 - .11 * lane) / .62);
            double slide = age * (lane % 2 == 0 ? .067 : .052);
            FlowEdge previous = intake(phase, lane, 0, charge);
            for (int i = 1; i <= 27; i++) {
                double t = i / 27.;
                FlowEdge next = intake(phase, lane, t, charge);
                flowing(ink, poses.last(), previous, next, (i-1) / 27. - slide, t - slide, strength);
                previous = next;
            }
        }
        var faces = buffers.getBuffer(WIND);
        double lock = Math.exp(-Math.pow((age - ready) / 1.15, 2));
        double stored = Math.clamp((charge-1)/.58,0,1);
        for (int rotor = 0; rotor < 3; rotor++) {
            double pulse = .5 + .5 * Math.cos(age * .205 - rotor * 2.25);
            double pull = smooth((charge - .09 - rotor * .12) / .53);
            double turn = rotor == 0 ? rootTurn : rotor == 1 ? waistTurn : pointTurn;
            // The lip pinches against the groove before a broad sheet peels off.
            // Stored pressure travels from the guard to the tip across all three drums.
            double cycle = (age - ready - 3.3*rotor) / 26.;
            double sweep = cycle - Math.floor(cycle);
            double billow = stored * smooth(sweep/.19) * (1-smooth((sweep-.19)/.58));
            if (pull > .006) rotorWind(faces, poses.last(), rotor, turn, pulse, pull*(.72+.40*stored), lock, billow);
            // Counter-rotating incandescent seams stay near the drum even when
            // its tip leaves the first-person frame.
            if (pull>.1 && holding) {
                Vec3 prev=null;
                double arc=.94+2.56*stored;
                for(int k=0;k<=16;k++){
                    double t=k/16., a=turn*(rotor==1?.59:.74)+(rotor==1?-1:1)*arc*t;
                    double r=EaRelic.rotorRadius(rotor)+.006+.051*stored*t;
                    Vec3 p=new Vec3(r*Math.cos(a),EaRelic.rotorOrigin(rotor)+.042+.24*t,r*Math.sin(a));
                    if(prev!=null) {
                        Vec3 edge=new Vec3(0,(.003+.020*stored)*Math.sin(t*3.02),0);
                        panel(faces,poses.last(),prev.subtract(edge),p.subtract(edge),p.add(edge),prev.add(edge),
                                t<.66 ? 0xff4035 : 0xffe4bd,pull*(.4+.58*stored));
                    }
                    prev=p;
                }
            }
        }
        if (charge > .15) {
            var speck = faces;
            for (int i = 0; i < 14; i++) {
                int lane = i % 3;
                double phase = age * (lane % 2 == 0 ? .113 : -.083) + lane * 2.399;
                double cycle = age * (.034 + .002 * lane) + i * .38197;
                double t = cycle - Math.floor(cycle);
                FlowEdge current = intake(phase, lane, t, charge);
                Vec3 head = current.left().lerp(current.right(), .5);
                FlowEdge back = intake(phase, lane, Math.max(0, t - .016 - .009 * t), charge);
                Vec3 tail = back.left().lerp(back.right(), .5);
                Vec3 mid = tail.lerp(head, .71);
                double glint = charge * Math.sin(Math.PI * t);
                Vec3 width = current.right().subtract(current.left()).normalize().scale(.0012 + glint * .0010);
                panel(speck, poses.last(), tail, mid.add(width), head, mid.subtract(width),
                        i % 4 == 0 ? 0xffd2a3 : 0xfa7052, .94 * glint);
            }
        }
        // The whiter discharge jumps between two etched courses of the raised drums, then dies out.
        double leap = smooth((charge - .61) / .35);
        if (leap > .01) {
            double cycle = age % 16;
            double envelope = smooth(cycle / 1.25) * (1 - smooth((cycle - 1.25) / 2.0)) * leap;
            if (envelope > .012) {
                var arc = new HandLight(poses, buffers.getBuffer(RADIANCE));
                double facet = Math.floor(age / 16) * 2.399;
                Vec3 last = null;
                for (int i = 0; i < 8; i++) {
                    double rad = .12 + .030 * Math.sin(i * 2.9);
                    double angle = facet + i*.58 + .27 * Math.sin(i * 4.7);
                    Vec3 p = new Vec3(rad*Math.cos(angle), .78 + i*.159, rad*Math.sin(angle));
                    if (last != null) arc.stroke(last, p, .0032, .0024, 0xff87a8, .83 * envelope);
                    last = p;
                }
            }
        }
        poses.popPose();
        if (!holding || charge < .29) return;
        crown(poses, buffers, at, age, charge * charge, -1);
        if (!firstPerson && leap > .015)
            tipLight(poses, buffers, at, 1.55 + 3.6*stored + .13 * Math.sin(age * .11), leap);
    }

    static void tipLight(PoseStack poses, MultiBufferSource buffers, EaRelic.Placement at, double size, double power) {
        Vec3 tip = at.along(EaRelic.TIP);
        Matrix4f view = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(poses.last().pose());
        double depth = -view.transformPosition(tip.toVector3f()).z;
        double radius = Math.min(size * at.scale(), .065 * depth / Math.abs(RenderSystem.getProjectionMatrix().m11()));
        if (radius <= .001 || power <= .005) return;
        var light = new HandLight(poses, buffers.getBuffer(RADIANCE));
        light.star(tip, radius, 0xf9284b, .92 * power);
        light.star(tip, radius * .25, 0xffdbb8, .98 * power);
    }

    private static void rotorWind(VertexConsumer out, PoseStack.Pose pose, int rotor, double turn,
                                 double pulse, double strength, double lock, double billow) {
        double sign = rotor == 1 ? -1 : 1;
        double bearing = (rotor == 0 ? 1.17 : rotor == 1 ? .26 : 1.30) - turn;
        Vec3[] last = new Vec3[4], next = new Vec3[4];
        int[] previous = new int[4], colors = new int[4];
        for (int i = 0; i <= 24; i++) {
            double t = i / 24., swell = Math.sin(Math.PI * t);
            // The root stays in the cut. The pale pressure lip peels away and then
            // flares into a blade-shaped tip; the three wakes cross at different depths.
            double angle = bearing + sign * ((2.9 + .57 * pulse) * t + 1.25 * t*t);
            Vec3 radial = new Vec3(Math.cos(angle), 0, Math.sin(angle));
            double reach = EaRelic.rotorRadius(rotor)+.003 + strength * (.16*t + (.50+.29*pulse+.95*billow)*t*t);
            double y = EaRelic.rotorOrigin(rotor) + (.74+.38*pulse)*t + .15 * Math.sin(2.5*t);
            Vec3 center = radial.scale(reach).add(0,y,0);
            double width = (.014*(1-t) + (.078+.071*pulse+.11*billow)*Math.pow(swell,.71)) * strength;
            Vec3 edge = radial.scale(.68 - .57*t).add(0, .91, 0).scale(width);
            next[0] = center.subtract(edge.scale(1.45));
            next[1] = center.subtract(edge.scale(.46));
            next[2] = center.add(edge.scale(.35));
            next[3] = center.add(edge);
            double light = strength * (.57+.43*pulse) * (1-smooth((t-.82)/.18));
            colors[0] = faded(0xffbe123d,0);
            colors[1] = faded(0xffff92a5,light * .96);
            colors[2] = faded(0xfffff6ed,Math.min(1,light * (1.25+.09*lock)));
            colors[3] = faded(0xffff8eae,light * .10);
            if(i>0) for(int j=0;j<3;j++) {
                vertex(out,pose,last[j],previous[j],0,0); vertex(out,pose,next[j],colors[j],1,0);
                vertex(out,pose,next[j+1],colors[j+1],1,1); vertex(out,pose,last[j+1],previous[j+1],0,1);
            }
            Vec3[] posSwap=last; last=next; next=posSwap;
            int[] colorSwap=previous; previous=colors; colors=colorSwap;
        }
    }

    static void crown(PoseStack poses, MultiBufferSource buffers, EaRelic.Placement at,
                      double age, double heat, double releaseAge) {
        double flash = heat * smooth((releaseAge - EaCast.IGNITION_TICKS + 3) / 1.8);
        Vec3 tip = at.along(EaRelic.TIP);
        Vec3 side = at.right(), up = side.cross(at.axis());
        double scale = at.scale();
        // Three bright seams arrive along the rotating drum, then meet at a long, pinched point.
        var ink = buffers.getBuffer(WIND);
        double radius = (.018 + .025 * heat) * scale;
        Vec3 heel = tip.subtract(at.axis().scale(.124 * scale));
        Vec3 throat = tip.add(at.axis().scale(.025 * scale));
        Vec3 nose = tip.add(at.axis().scale((.105 + .25 * heat + .16 * flash) * scale));
        for (int j = 0; j < 6; j++) {
            double a = age * .27 + j * Math.PI / 3, b = a + Math.PI / 3;
            Vec3 left = side.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
            Vec3 right = side.scale(Math.cos(b)).add(up.scale(Math.sin(b)));
            Vec3 x = throat.add(left.scale(radius)), y = throat.add(right.scale(radius));
            panel(ink, poses.last(), heel, x, y, heel, 0xe24546, heat * .70);
            panel(ink, poses.last(), x, nose, nose, y, j % 2 == 0 ? 0xffddd0 : 0xff775e, heat);
        }
        var light = new HandLight(poses, buffers.getBuffer(RADIANCE));
        light.stroke(heel, throat, .002 * scale, .009 * scale, 0xff694f, heat);
        light.stroke(throat, nose, .009 * scale, .0009 * scale, 0xffdec4, heat);
        if (releaseAge>=4 && releaseAge<EaCast.IGNITION_TICKS+.5) {
            double draw=smooth((releaseAge-4)/3.4);
            double close=smooth((releaseAge-6.3)/4.4);
            double gain=draw*Math.min(1.,heat)*(.58+.42*close);
            // Six spirals terminate at the actual tip. The last part collapses
            // to a diffraction cross before the shaft replaces it.
            var energy=new HandLight(poses,buffers.getBuffer(RADIANCE));
            for(int j=0;j<6;j++){
                Vec3 prev=tip;
                for(int k=1;k<=18;k++){
                    double t=k/18., phi=j*Math.PI/3+2.42*t-.32*releaseAge;
                    double radial=scale*(.064+(.66+.23*(j%2))*(1-close))*t;
                    Vec3 p=tip.add(side.scale(Math.cos(phi)*radial)).add(up.scale(Math.sin(phi)*radial))
                            .add(at.axis().scale(scale*(.066-.37*t*t)*(1-close)));
                    double width=(.005+.024*Math.sin(t*Math.PI))*scale*(1-.65*close);
                    energy.stroke(prev,p,width,width*(1-t*.35),0xed042c,gain*(1-t*t));
                    prev=p;
                }
            }
            tipLight(poses,buffers,at,.29+.36*close,gain);
        }
        if (flash > .005) ignitionCap(poses, buffers, at, releaseAge - EaCast.IGNITION_TICKS + 3, flash);
    }

    private static final double[] CORE_RADIUS = {0, .68, 1.00, 1.30, 2.05, 3.35};
    private static final int[] CORE_COLOR = {0xffffffed, 0xfffff3c7, 0xfffeb583, 0xbce93045, 0x69f23b45, 0x00dc2945};

    private static void ignitionCap(PoseStack poses, MultiBufferSource buffers, EaRelic.Placement at,
                                    double age, double flash) {
        Vec3 tip = at.along(EaRelic.TIP);
        Matrix4f view = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(poses.last().pose());
        double depth = -view.transformPosition(tip.toVector3f()).z;
        if (depth < .05) return;
        Vec3 eye = new Vec3(view.invert().transformPosition(new Vector3f()));
        Vec3 facing = eye.subtract(tip).normalize();
        Vec3 transverse = at.axis().cross(facing);
        transverse = transverse.lengthSqr() > .00001 ? transverse.normalize() : at.right();
        Vec3 lengthwise = facing.cross(transverse).normalize();
        // Small physical cap just past the tip, on its visible face; side views keep its world size.
        double gathered = smooth((age - 1.35) / 1.55);
        double radius = Math.min(.058 * at.scale(), .023 * depth / Math.abs(RenderSystem.getProjectionMatrix().m11()));
        radius *= .93 - .36 * gathered;
        double axial = facing.dot(at.axis());
        Vec3 nearSide = facing.subtract(at.axis().scale(axial));
        nearSide = nearSide.lengthSqr() < .00001 ? lengthwise : nearSide.normalize();
        // Seen down its axis, the last rotor's visible rim projects ahead of the narrower physical tip.
        // Carry the glow onto the near face of that rim while its root remains on the actual tip.
        double rim = .114 * at.scale() * smooth((-axial - .73) / .22);
        Vec3 root = tip.add(at.axis().scale(.039 * at.scale())).add(facing.scale(.094 * at.scale()));
        Vec3 anchor = root.add(nearSide.scale(rim)).add(lengthwise.scale(.39 * radius));
        double power = Math.max(flash, smooth(age/.86) * (1-smooth((age-3.26)/1.13)));
        double flare = smooth((age - .12) / 1.45) * (1 - smooth((age - 3.1) / 2.2));
        if (flare > .005) {
            var rays = new HandLight(poses, buffers.getBuffer(RADIANCE));
            Vec3 x = transverse.scale(.97).add(lengthwise.scale(.23));
            Vec3 y = lengthwise.scale(.97).subtract(transverse.scale(.23));
            double reach = radius * (7.1 + 10.0 * flare) * (1 - .45 * gathered);
            for (int sign = -1; sign <= 1; sign += 2) {
                rays.stroke(anchor, anchor.add(x.scale(sign * reach)), .64 * radius, 0, 0xff302d, flare);
                rays.stroke(anchor, anchor.add(y.scale(sign * reach * .79)), .55 * radius, 0, 0xff4b30, flare);
                rays.stroke(anchor, anchor.add(x.scale(sign * reach * .75)), .21 * radius, 0, 0xffe8a4, flare);
                rays.stroke(anchor, anchor.add(y.scale(sign * reach * .62)), .17 * radius, 0, 0xfff0bc, flare);
            }
        }
        var ink = buffers.getBuffer(WIND);
        Vec3 shoulder = root.lerp(anchor, .74);
        Vec3 hotEdge = transverse.scale(.53 * radius);
        panel(ink, poses.last(), root, shoulder.add(hotEdge), anchor, shoulder.subtract(hotEdge), 0xffa579, power);
        for (int slice = 0; slice < 20; slice++) {
            double a = slice * Math.PI / 10, b = a + Math.PI / 10;
            Vec3 x = transverse.scale(Math.cos(a)*radius).add(lengthwise.scale(Math.sin(a)*radius*1.08));
            Vec3 y = transverse.scale(Math.cos(b)*radius).add(lengthwise.scale(Math.sin(b)*radius*1.08));
            for (int ring = CORE_RADIUS.length-1; ring > 0; ring--) {
                double outer = CORE_RADIUS[ring], inner = CORE_RADIUS[ring-1];
                int outerInk = faded(CORE_COLOR[ring], power), innerInk = faded(CORE_COLOR[ring-1], power);
                vertex(ink,poses.last(),anchor.add(x.scale(outer)),outerInk,0,0);
                vertex(ink,poses.last(),anchor.add(y.scale(outer)),outerInk,1,0);
                vertex(ink,poses.last(),anchor.add(y.scale(inner)),innerInk,1,1);
                vertex(ink,poses.last(),anchor.add(x.scale(inner)),innerInk,0,1);
            }
        }
    }

    private static int faded(int argb,double power) {
        return (argb & 0xffffff) | (int)((argb >>> 24)*Math.clamp(power,0,1)) << 24;
    }

    private record FlowEdge(Vec3 left, Vec3 right, double alpha) {}

    private static FlowEdge intake(double phase, int lane, double t, double charge) {
        double outside = 1 - t;
        double turn = lane % 2 == 0 ? 4.65 : -3.90;
        double angle = phase + turn * t + .34 * Math.sin(phase * .81 + t * 5.5);
        double r = .098 - .070 * smooth((t - .90) / .10)
                + (.16 + charge * (.30 + .065 * lane)) * outside * outside;
        double y = .48 + t * (EaRelic.TIP - .48 - .052 * lane)
                + outside * (.32 * Math.sin(phase + 1.1) + .12 * lane);
        double width = (.006 + .037 * outside) * (.32 + .68 * Math.sin(Math.PI * t)) * (.6 + .4 * charge);
        Vec3 radial = new Vec3(Math.cos(angle), 0, Math.sin(angle));
        Vec3 center = radial.scale(r).add(0, y, 0);
        Vec3 curl = radial.scale(width * .64).add(0, width, 0);
        double fade = Math.clamp(t * 5.4, 0, 1) * Math.clamp(outside * 9, 0, 1);
        double crest = .5 + .5 * Math.cos(t * 7.8 - phase * (lane % 2 == 0 ? 1.48 : -1.7) + lane);
        return new FlowEdge(center.subtract(curl), center.add(curl), fade * (.38 + .60 * crest * crest));
    }

    private static void flowing(VertexConsumer ink, PoseStack.Pose pose, FlowEdge a, FlowEdge b,
                                double ua, double ub, double strength) {
        int ca = 0xffffff | (int) (Math.clamp(a.alpha * strength, 0, 1) * 255) << 24;
        int cb = 0xffffff | (int) (Math.clamp(b.alpha * strength, 0, 1) * 255) << 24;
        vertex(ink, pose, a.left, ca, (float) ua, 0);
        vertex(ink, pose, b.left, cb, (float) ub, 0);
        vertex(ink, pose, b.right, cb, (float) ub, 1);
        vertex(ink, pose, a.right, ca, (float) ua, 1);
    }

    static void fromTipInView(PoseStack poses, MultiBufferSource buffers, EaRelic.Placement at, EaSignal wave, double age) {
        Minecraft game = Minecraft.getInstance();
        var camera = game.gameRenderer.getMainCamera();
        Vec3 eye = camera.getPosition();
        if (wave.direction().dot(new Vec3(camera.getLookVector())) < .85) return;
        double front = EaRift.front(age - EaCast.IGNITION_TICKS,wave.power());
        if (front <= 0) return;
        double partial = game.getTimer().getGameTimeDeltaPartialTick(false);
        Vec3 mouth = EaRelicHands.muzzleForWorld(wave,camera,EaColumn.mouth(wave, game.level, (float)partial));
        Vec3 target = mouth.lerp(wave.target(), Math.min(1, Math.min(8.,front) / wave.reach()));
        var hit = game.level.clip(new ClipContext(eye, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, game.player));
        if (hit.getType() == HitResult.Type.BLOCK) target = hit.getLocation();
        Vec3 end = EaRelicHands.worldPointInHand(poses, target.subtract(eye));
        if (end.subtract(at.along(EaRelic.TIP)).dot(at.axis()) <= .01) return;
        double flight = age - EaCast.IGNITION_TICKS;
        double strength = smooth((front - 3.5) / 4.5) * (1 - smooth((flight - 4.5) / 3.5));
        if (strength < .01) return;
        Vec3 axis = wave.direction(), side = EaRift.side(axis), up = EaRift.up(axis);
        EaStorm field = new EaStorm(wave.origin(),axis,side,up,flight,front,
                wave.actor()*.57+(wave.started()&63)*.13,wave.power());
        Vec3 tip = at.along(EaRelic.TIP);
        var ink = buffers.getBuffer(WIND);
        for (int lane = 0; lane < 2; lane++) {
            double station = Math.min(front*.82, 5.0 + lane*1.6);
            Vec3 join = field.ridgeAt(station,lane);
            if (game.level.clip(new ClipContext(eye,join,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,
                    game.player)).getType() != HitResult.Type.MISS) continue;
            Vec3 targetHand = EaRelicHands.worldPointInHand(poses,join.subtract(eye));
            Vec3 inner = EaRelicHands.worldPointInHand(poses,field.ridgeAt(station*.79,lane).subtract(eye));
            // The curve inherits both the sword direction at its base and the world wind's tangent at the join.
            Vec3 guideA = tip.add(end.subtract(tip).scale(.25));
            Vec3 guideB = targetHand.subtract(targetHand.subtract(inner).scale(.72));
            Vec3 last = tip;
            for (int i = 1; i <= 10; i++) {
                double t = i / 10., rest = 1-t;
                Vec3 point = tip.scale(rest*rest*rest).add(guideA.scale(3*rest*rest*t))
                        .add(guideB.scale(3*rest*t*t)).add(targetHand.scale(t*t*t));
                Vec3 normal = point.subtract(last).cross(last).normalize();
                double envelope = Math.sin(t*Math.PI);
                double w = (.004 + .025 * t) * envelope * strength;
                Vec3 lip = normal.scale(w);
                panel(ink, poses.last(), last.subtract(lip),point.subtract(lip),point.add(lip),last.add(lip),
                        lane == 1 ? 0xf53747 : 0xfd7759, strength*(.32+.57*envelope));
                if (lane == 0) {
                    Vec3 line = lip.scale(.26);
                    panel(ink, poses.last(),last.subtract(line),point.subtract(line),point.add(line),last.add(line),
                            0xffd8b8,.91*envelope*strength);
                }
                last=point;
            }
        }
    }

    static void discharge(PoseStack poses, MultiBufferSource buffers, EaRelic.Placement at, Vec3 end, double age) {
        double flight = age - EaCast.IGNITION_TICKS;
        double power = smooth(flight / .36) * EaRift.feed(flight, 0);
        if (power < .009) return;
        Vec3 tip = at.along(EaRelic.TIP);
        Vec3 path = end.subtract(tip).scale(smooth(flight / .85));
        end = tip.add(path);
        double length = path.length();
        if (length < .01) return;
        Vec3 axis = path.scale(1 / length);
        Vec3 side = at.right().subtract(axis.scale(axis.dot(at.right()))).normalize();
        Vec3 up = side.cross(axis);
        var ink = buffers.getBuffer(WIND);
        Vec3 middle = tip.add(path.scale(.45));
        double w = Math.min(.29, length * .082) * power;
        // A solid four-facet spine also reads when seen nearly end-on.
        for (int j = 0; j < 4; j++) {
            double a = j * Math.PI / 2, b = a + Math.PI / 2;
            Vec3 x = middle.add(side.scale(w*Math.cos(a))).add(up.scale(w*Math.sin(a)));
            Vec3 y = middle.add(side.scale(w*Math.cos(b))).add(up.scale(w*Math.sin(b)));
            int tint = j % 2 == 0 ? 0xffcbb1 : 0xfe4a48;
            panel(ink, poses.last(), tip, x, y, tip, tint, power);
            panel(ink, poses.last(), x, end, end, y, tint, .89 * power);
        }
        var light = new HandLight(poses, buffers.getBuffer(RADIANCE));
        light.stroke(tip, middle, .032 * power, .095 * power, 0xff7c32, power);
        light.stroke(middle, end, .095 * power, .078 * power, 0xffeab2, power);
        for (int j = 0; j < 2; j++) {
            double a = (j == 0 ? 2.56 : -.56) + (j == 0 ? 1 : -1) * .30 * Math.sin(age * .58);
            Vec3 offset = side.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
            Vec3 shoulder = tip.add(path.scale(.64)).add(offset.scale(Math.min(.135, length*.06)*power));
            light.stroke(tip, shoulder, .001, .004*power, 0xf73f4a, .9*power);
            light.stroke(shoulder, end, .004*power, .0008, 0xffb391, .85*power);
        }
    }

    @SubscribeEvent public static void draw(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) return;
        Minecraft game = Minecraft.getInstance();
        ClientLevel world = game.level;
        if (world == null) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now = world.getGameTime() + (double) partial;
        Vec3 eye = event.getCamera().getPosition();
        boolean drew = false;
        if (!EaRiftEffects.hasGroundStrike()) {
            for (var hit : EaSignal.impacts(world)) {
                if (!hit.firstContact() || hit.airBurst() || hit.material().isAir()) continue;
                double age = now - hit.started();
                Vec3 start = Vec3.atCenterOf(hit.source()).subtract(eye);
                if (age <= 0 || age >= 18 || start.lengthSqr() > 112 * 112) continue;
                impact(event.getPoseStack(), start, hit.heading(), age);
                drew = true;
            }
        }
        for (var actor : world.players()) {
            if (actor.isInvisible()) continue;
            var hold = EaSignal.held(world, actor.getId());
            if (actor.distanceToSqr(eye) <= 180 * 180)
                drew |= EaIndraft.draw(event.getPoseStack(), worldInk, WIND, world, actor, hold, eye, now, partial);
            if (hold == null || !hold.summoning()) continue;
            double age = now - hold.started();
            if (age >= EaTreasury.RUNE_START && age < EaTreasury.GATE_END && event.getFrustum().isVisible(EaTreasury.bounds(actor, partial))) {
                EaTreasury.draw(event.getPoseStack(), worldInk, hold, actor, eye, age, event.getProjectionMatrix().m11());
                drew = true;
            }
        }
        if (drew) worldInk.endBatch();
    }

    private static double smooth(double value) {
        double t = Math.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static void impact(PoseStack poses, Vec3 start, double heading, double age) {
        double rise = 1 - Math.pow(1 - Math.min(age / 9., 1), 2);
        double force = Math.min(1, age / 1.4) * Math.min(1, (18 - age) / 9.);
        Vec3 forward = new Vec3(Math.cos(heading), 0, Math.sin(heading));
        Vec3 across = new Vec3(-forward.z, 0, forward.x);
        VertexConsumer ink = worldInk.getBuffer(WIND);
        for (int lip = 0; lip < 2; lip++) {
            double sign = lip == 1 ? -1 : 1;
            double reach = lip == 0 ? 7.2 : 3.65;
            Vec3 lastFoot = start, lastRidge = start, lastLight = start;
            for (int i = 1; i <= 16; i++) {
                double t = i / 16.;
                double arch = Math.max(0, 1 - Math.abs(t - .38) / (t < .38 ? .38 : .62));
                Vec3 base = start.add(forward.scale(rise * (2.7 * t + (lip == 0 ? 3.3 : -2.1) * t * t)))
                        .add(across.scale(sign * rise * reach * t));
                double curl = rise * (lip == 0 ? .63 : .46) * arch;
                Vec3 foot = base.add(0, .43 + curl + 1.2 * t * rise - age * .019, 0);
                Vec3 ridge = foot.add(across.scale(sign * curl * .55)).add(0, curl * (2.0 - .35 * lip), 0);
                Vec3 light = ridge.lerp(foot, .12 + .10 * t);
                panel(ink, poses.last(), lastFoot, foot, ridge, lastRidge, lip == 1 ? 0x653f48 : 0x97635a, force * .49);
                panel(ink, poses.last(), lastLight, light, ridge, lastRidge, lip == 1 ? 0xe9a593 : 0xffd5a2, force * .91);
                lastFoot = foot; lastRidge = ridge; lastLight = light;
            }
        }
    }

    private static void panel(VertexConsumer ink, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color, double opacity) {
        int rgba = color | (int) (255 * opacity) << 24;
        vertex(ink, pose, a, rgba, 0, 0);
        vertex(ink, pose, b, rgba, 0, 1);
        vertex(ink, pose, c, rgba, 1, 1);
        vertex(ink, pose, d, rgba, 1, 0);
    }

    private static void vertex(VertexConsumer ink, PoseStack.Pose pose, Vec3 p, int rgba, float u, float v) {
        ink.addVertex(pose.pose(), (float) p.x, (float) p.y, (float) p.z).setColor(rgba).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0, 1, 0);
    }
}
