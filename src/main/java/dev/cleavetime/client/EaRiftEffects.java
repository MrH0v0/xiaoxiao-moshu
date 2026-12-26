package dev.cleavetime.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.ProgramManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.ea.EaCast;
import dev.cleavetime.ea.EaImpact;
import dev.cleavetime.ea.EaRift;
import dev.cleavetime.ea.EaSignal;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

@EventBusSubscriber(modid = CleaveTime.ID, value = Dist.CLIENT)
public final class EaRiftEffects {
    private static final double FAR = 180;
    private static ShaderInstance pressure;
    private static ShaderInstance faultSurface;
    private static ShaderInstance skyRend;
    private static ClientLevel world;

    private EaRiftEffects() {}

    static boolean hasGroundStrike() { return skyRend != null; }

    @EventBusSubscriber(modid = CleaveTime.ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Programs {
        @SubscribeEvent
        public static void register(RegisterShadersEvent event) {
            EaCloudWeather.register(event);
            try {
                event.registerShader(new ShaderInstance(event.getResourceProvider(), CleaveTime.id("ea_pressure"),
                        DefaultVertexFormat.POSITION_TEX_COLOR), compiled -> pressure = compiled);
            } catch (IOException e) {
                pressure = null;
                LogUtils.getLogger().warn("EA pressure shader unavailable, drawing the vertex-colored surface", e);
            }
            try {
                event.registerShader(new ShaderInstance(event.getResourceProvider(), CleaveTime.id("ea_fault_surface"),
                        DefaultVertexFormat.POSITION_TEX_COLOR), compiled -> faultSurface = compiled);
            } catch (IOException e) {
                faultSurface = null;
                LogUtils.getLogger().warn("EA fault surface shader unavailable", e);
            }
            try {
                event.registerShader(new ShaderInstance(event.getResourceProvider(), CleaveTime.id("ea_sky_rend"),
                        DefaultVertexFormat.POSITION_TEX_COLOR), compiled -> skyRend = compiled);
            } catch (IOException e) {
                skyRend = null;
                LogUtils.getLogger().warn("EA horizon and wind column shader unavailable", e);
            }
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        world = null;
        EaRefraction.release();
        EaCloudWeather.clear();
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void draw(RenderLevelStageEvent event) {
        boolean beforeComposite = event.getStage() == RenderLevelStageEvent.Stage.AFTER_WEATHER;
        if (!beforeComposite && event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        // The vanilla transparency chain blits color to main and clears its world depth.
        // Draw its geometry before that blit, while the world depth is still available.
        boolean transparencyChain = event.getLevelRenderer().getTranslucentTarget() != null;
        if (beforeComposite != transparencyChain) return;
        Minecraft game = Minecraft.getInstance();
        if (game.level != world) {
            world = game.level;
            EaRefraction.release();
        }
        if (world == null) return;
        var releases = EaSignal.releases(world);
        var impacts = EaSignal.impacts(world);
        double now = world.getGameTime() + (double) event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var lighting = beforeComposite ? null : EaRefraction.lightField(event, game, now, releases);
        Vec3 eye = event.getCamera().getPosition();
        var opened = EaSignal.faults(world);
        var faults = EaWorldFault.visible(world, opened, eye, event.getFrustum(), now);
        var clouds = EaCloudWeather.fields(world);
        if (releases.isEmpty() && impacts.isEmpty() && lighting == null && faults.isEmpty() && clouds.isEmpty()) {
            EaRefraction.release();
            return;
        }

        var visible = new ArrayList<Rift>(releases.size());
        var columns = new ArrayList<EaColumn>(releases.size());
        for (EaSignal release : releases) {
            double age = now - release.started() - EaCast.IGNITION_TICKS;
            if (age <= 0 || age >= EaRift.LIFETIME) continue;
            boolean holderView = game.options.getCameraType().isFirstPerson() && game.getCameraEntity()!=null
                    && game.getCameraEntity().getId()==release.actor();
            var column = EaColumn.sample(release, world, eye, event.getFrustum(), age,
                    event.getPartialTick().getGameTimeDeltaPartialTick(false), holderView, event.getCamera());
            if (column != null) columns.add(column);
            Vec3 axis = release.direction();
            double front = EaRift.front(age,release.power());
            double closest = Math.clamp(eye.subtract(release.origin()).dot(axis), 0, front);
            double distance = eye.distanceTo(release.origin().add(axis.scale(closest)));
            if (distance >= FAR || !event.getFrustum().isVisible(EaSkyRend.bounds(release.origin(), axis, front, release.power()))) continue;
            visible.add(new Rift(release.origin().subtract(eye), axis, EaRift.side(axis), EaRift.up(axis),
                    age, front, distance, release.actor() * .57 + (release.started() & 63) * .13, release.power()));
        }
        var contacts = new ArrayList<ContactRift>();
        boolean groundStrike = false;
        for (EaImpact fragment : impacts) {
            double age = now - fragment.started();
            if (!fragment.firstContact() || fragment.airBurst() || age < 0 || age >= EaImpact.LIFETIME) continue;
            if (!fragment.material().isAir()) {
                groundStrike |= hasGroundStrike() && age < 33.5;
                continue;
            }
            if (age <= ContactRift.BEGIN) continue;
            Vec3 ground = Vec3.atCenterOf(fragment.source()).add(0, .46, 0);
            if (eye.distanceToSqr(ground) > 150 * 150) continue;
            Vec3 forward = new Vec3(Math.cos(fragment.heading()), 0, Math.sin(fragment.heading()));
            Vec3 bank = new Vec3(forward.z, 0, -forward.x);
            for (boolean farSide : new boolean[]{false, true}) {
                ContactRift contact = new ContactRift(ground.subtract(eye), forward,
                        farSide ? bank.scale(-1) : bank, age - (farSide ? 1.7 : 0), farSide);
                if (contact.age > ContactRift.BEGIN
                        && event.getFrustum().isVisible(new AABB(ground, contact.center(1).add(eye)).inflate(7))) {
                    contacts.add(contact);
                }
            }
        }
        if (columns.isEmpty() && visible.isEmpty() && contacts.isEmpty() && lighting == null && faults.isEmpty() && !groundStrike && clouds.isEmpty()) return;
        columns.sort(Comparator.comparingDouble(EaColumn::distance).reversed());
        if (columns.size() > 4) columns.subList(0, columns.size()-4).clear();
        visible.sort(Comparator.comparingDouble(Rift::distance).reversed());
        if (visible.size() > 4) visible.subList(0, visible.size() - 4).clear();
        contacts.sort(Comparator.comparingDouble((ContactRift cut) -> cut.origin.lengthSqr()).reversed());
        if (contacts.size() > 8) contacts.subList(0, contacts.size() - 8).clear();
        Vec3 forward = new Vec3(event.getCamera().getLookVector());

        try (var state = new RenderState()) {
            if (!faults.isEmpty()) {
                var ends=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
                EaWorldFault.exposedEdges(ends,world,eye,opened,event.getFrustum(),now);
                var cut=ends.build();
                if (cut!=null) {
                    ShaderInstance flat=GameRenderer.getPositionColorShader();
                    matrices(event,game,flat);
                    flat.COLOR_MODULATOR.set(1f,1f,1f,1f);
                    RenderSystem.depthMask(true);
                    try { drawWorld(flat,cut,game,beforeComposite); }
                    finally { RenderSystem.depthMask(false); }
                }
            }
            if (!clouds.isEmpty()) {
                EaCloudWeather.shadow(game);
                if (skyRend != null) {
                    var cloudBuffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                    EaCasterClouds.draw(cloudBuffer, clouds, eye);
                    EaSkyRend.rotorLights(cloudBuffer,world,event.getCamera(),now,
                            event.getPartialTick().getGameTimeDeltaPartialTick(false));
                    var cloudMesh = cloudBuffer.build();
                    if (cloudMesh != null) {
                        matrices(event, game, skyRend);
                        drawWorld(skyRend, cloudMesh, game, beforeComposite);
                    }
                }
            }
            if (groundStrike) {
                var out = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                int bursts = 0;
                for (int i = impacts.size() - 1; i >= 0 && bursts < 4; i--) {
                    EaImpact hit = impacts.get(i);
                    double age = now - hit.started();
                    if (!hit.firstContact() || hit.airBurst() || hit.material().isAir() || age < 0 || age >= 33.5) continue;
                    Vec3 ground = Vec3.atCenterOf(hit.source());
                    double charge = EaCast.overdrive(hit.power());
                    double reach = 59 + 84*charge, far = 186 + 122*charge;
                    if (eye.distanceToSqr(ground)>far*far || !event.getFrustum().isVisible(
                            new AABB(ground,ground).inflate(reach,17+42*charge,reach))) continue;
                    EaWorldFault.strike(out, world, hit, eye, age);
                    bursts++;
                }
                MeshData sky = out.build();
                if (sky != null) {
                    matrices(event, game, skyRend);
                    drawWorld(skyRend, sky, game, beforeComposite);
                }
            }
            if (!beforeComposite && EaRefraction.available(game)) {
                MeshData mesh = null;
                if (EaRefraction.hasRefraction() && (!visible.isEmpty() || !contacts.isEmpty())) {
                    var shear = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                    for (Rift rift : visible) rift.refract(shear);
                    for (ContactRift contact : contacts) contact.refract(shear);
                    mesh = shear.build();
                }
                EaRefraction.draw(event, game, mesh, lighting, visible, forward, faults);
            }
            if (columns.isEmpty() && visible.isEmpty() && contacts.isEmpty() && faults.isEmpty()) return;
            var color = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            for (Rift rift : visible) {
                rift.wake(color);
                if (pressure == null) rift.wind(color, false);
                rift.storm().crests(color, rift.tail());
            }
            for (ContactRift contact : contacts) contact.draw(color);
            MeshData mesh = color.build();
            if (mesh != null) {
                ShaderInstance shader = GameRenderer.getPositionColorShader();
                matrices(event, game, shader);
                shader.COLOR_MODULATOR.set(1f, 1f, 1f, 1f);
                drawWorld(shader, mesh, game, beforeComposite);
            }
            if (pressure != null) {
                var surfaces = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                for (Rift rift : visible) rift.wind(surfaces, true);
                MeshData surface = surfaces.build();
                if (surface != null) {
                    matrices(event, game, pressure);
                    drawWorld(pressure, surface, game, beforeComposite);
                }
            }
            // The warm discharge follows the authoritative projectile independently of the local storm.
            if (skyRend != null && !visible.isEmpty()) {
                var out = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                for (Rift wave : visible) EaSkyRend.draw(out, wave);
                MeshData shell = out.build();
                if (shell != null) {
                    matrices(event, game, skyRend);
                    drawWorld(skyRend, shell, game, beforeComposite);
                }
            }
            if (!faults.isEmpty()) drawFaultDust(event, game, faults, eye, beforeComposite);
            if (skyRend != null) for (EaColumn column : columns) {
                var out = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                column.draw(out);
                MeshData radiance = out.build();
                if (radiance != null) {
                    matrices(event, game, skyRend);
                    column.uniforms(skyRend);
                    drawWorld(skyRend, radiance, game, beforeComposite);
                }
            }
        }
    }

    private static void drawFaultDust(RenderLevelStageEvent event, Minecraft game, List<EaWorldFault> faults,
                                      Vec3 eye, boolean beforeComposite) {
        if (faultSurface == null) return;
        var out = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (var fault : faults) fault.dust(out, game.level, eye);
        MeshData mesh = out.build();
        if (mesh == null) return;
        matrices(event, game, faultSurface);
        drawWorld(faultSurface, mesh, game, beforeComposite);
    }

    private static void matrices(RenderLevelStageEvent event, Minecraft game, ShaderInstance shader) {
        shader.setDefaultUniforms(VertexFormat.Mode.QUADS, event.getModelViewMatrix(), event.getProjectionMatrix(), game.getWindow());
    }

    private static void drawWorld(ShaderInstance shader, MeshData mesh, Minecraft game, boolean beforeComposite) {
        if (!beforeComposite) {
            drawMesh(shader, mesh);
            return;
        }
        int previous = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, game.getMainRenderTarget().frameBufferId);
        try {
            drawMesh(shader, mesh);
        } finally {
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previous);
        }
    }

    private record ContactRift(Vec3 origin, Vec3 forward, Vec3 bank, double age, boolean farSide) {
        static final double BEGIN = 1;
        private static final int SEGMENTS = 32;
        // Distance along the bank, height, and distance into the strike at each shear corner.
        private static final int[] BREAKS = {0, 5, 12, 20, 26, SEGMENTS};
        private static final Vec3[] NEAR = {
            Vec3.ZERO, new Vec3(2.1, 1.30, 1.4), new Vec3(7.4, 3.05, 2.2),
            new Vec3(13.7, 2.45, 3.4), new Vec3(19.5, 3.85, 5.2), new Vec3(27.5, 4.1, 8.3)
        };
        private static final Vec3[] FAR_BANK = {
            Vec3.ZERO, new Vec3(2.3, .6, 3.1), new Vec3(7.6, 1.3, 6.1),
            new Vec3(12.4, 1.1, 8.0), new Vec3(18.5, 1.6, 11.9), new Vec3(23.5, 1.95, 16.1)
        };

        Vec3 center(double progress) {
            double t = Math.clamp(progress, 0, 1) * SEGMENTS;
            int i = 1;
            while (t > BREAKS[i]) i++;
            Vec3[] path = farSide ? FAR_BANK : NEAR;
            Vec3 p = path[i - 1].lerp(path[i], (t - BREAKS[i - 1]) / (BREAKS[i] - BREAKS[i - 1]));
            return origin.add(bank.scale(p.x)).add(0, p.y, 0).add(forward.scale(p.z));
        }

        Vec3 across() { return bank.scale(.37).add(0, -.929, 0); }

        double progress() { return smooth((age - BEGIN) / 8); }

        ContactSlice slice(double t, Vec3 cross) {
            Vec3 center = center(t);
            double head = progress() + .16 * smooth((age - 8) / 3.5);
            double openness = smooth((head - t) / .145) * (1 - .955 * smooth((age - 19.5) / 10.4));
            double ledge = .94 - .12 * Math.abs(2 * (t * 4.5 - Math.floor(t * 4.5)) - 1);
            double width = (.28 + (farSide ? .82 : 1.91) * Math.sin(Math.PI * t)) * openness * ledge;
            double upperShare = .49 + .23 * (1 - t) + .075 * Math.sin(3.9 * t);
            Vec3 upper = center.subtract(cross.scale(width * upperShare)).subtract(forward.scale(.22 * width));
            Vec3 lower = center.add(cross.scale(width * (1 - upperShare))).add(forward.scale(.13 * width));
            Vec3 flap = upper.subtract(cross.scale(width * (.36 + .29 * (1 - t))))
                    .subtract(forward.scale(width * (.18 + .2 * Math.sin(t * Math.PI))));
            double alpha = smooth((age - BEGIN) / 1.35) * (1 - smooth((age - 27) / 8))
                    * smooth((head - t) / .047) * (.33 + .67 * smooth((1 - t) / .13));
            double fresh = head - t;
            double spark = (.35 + .65 * (1 - smooth(fresh / .49)))
                    * smooth(fresh / .055) * (1 - smooth((age - 10) / 8.0));
            spark += .38 * (petal(t, .31, .12, .083) + .69 * petal(t, .73, .09, .075))
                    * (1 - smooth((age - 13) / 6.0));
            return new ContactSlice(center, upper, lower, flap, width, alpha, spark);
        }

        void draw(VertexConsumer out) {
            Vec3 cross = across();
            ContactSlice a = slice(0, cross);
            double cool = smooth((age - 4.3) / 6.5);
            int inner = ProjectedRelic.blend(0xff8058, farSide ? 0x332533 : 0x98626b, cool);
            int lower = ProjectedRelic.blend(0xb01c42, farSide ? 0x211827 : 0x542639, cool);
            double flash = smooth((age - BEGIN) / .8) * (1 - smooth((age - 3) / 3.4));
            if (flash > .005) {
                double extent = (farSide ? 13 : 18) * smooth((age - BEGIN) / 4.4);
                Vec3 start = origin.add(0, 1.1, 0);
                Vec3 horizon = start.add(bank.scale(extent)).add(forward.scale(.14 * extent)).add(0, .035 * extent, 0);
                stripe(out, start, horizon, new Vec3(0, .8, 0), new Vec3(0, .05, 0), 0xff3542, .86 * flash, .32 * flash);
                stripe(out, start, horizon, new Vec3(0, .24, 0), Vec3.ZERO, 0xffefb8, flash, .65 * flash);
            }
            for (int i = 1; i <= SEGMENTS; i++) {
                ContactSlice b = slice((double) i / SEGMENTS, cross);
                if (a.alpha + b.alpha > .01) {
                    face(out, a.flap, b.flap, b.upper, a.upper, 0x213041, 0x0d1727, a.alpha, b.alpha, .13, .83);
                    face(out, a.upper, b.upper, b.center, a.center, 0x101c30, inner, a.alpha, b.alpha, .68, .32);
                    face(out, a.center, b.center, b.lower, a.lower, inner, lower, a.alpha, b.alpha, .32, .54);
                    // Fractured shelves remain in silhouette against the exposed cold interior.
                    Vec3 tooth = b.upper.lerp(b.lower, .22 + .17 * Math.sin(i * 2.38)).subtract(forward.scale(b.width * .24));
                    face(out, a.upper, b.upper, tooth, a.upper, 0x131827, 0x22273c, a.alpha, b.alpha, .95, .86);
                    stripe(out, a.upper, b.upper, cross.scale(.10 * a.width), cross.scale(.10 * b.width), 0xb183a0,
                            a.alpha * .67 * closeWind(a.upper), b.alpha * .67 * closeWind(b.upper));
                    stripe(out, a.lower, b.lower, cross.scale(.068 * a.width), cross.scale(.068 * b.width), 0x96708c,
                            a.alpha * .54 * closeWind(a.lower), b.alpha * .54 * closeWind(b.lower));
                    if (a.spark + b.spark > .02) {
                        stripe(out, a.upper, b.upper, cross.scale(.57 * a.width), cross.scale(.57 * b.width), 0xf62f66,
                                a.alpha * a.spark * .72 * closeWind(a.upper), b.alpha * b.spark * .72 * closeWind(b.upper));
                        stripe(out, a.upper, b.upper, cross.scale(.102 * a.width), cross.scale(.102 * b.width), 0xffdcba,
                                a.alpha * a.spark * closeWind(a.upper), b.alpha * b.spark * closeWind(b.upper));
                    }
                }
                a = b;
            }
            branch(out, cross);
        }

        void branch(VertexConsumer out, Vec3 cross) {
            double reached = Math.clamp((progress() - .39) / .34, 0, 1);
            double opacity = .57 * smooth(reached * 3.6) * (1 - smooth((age - 17) / 10));
            if (opacity < .01) return;
            Vec3 root = center(.39).add(cross.scale(.34));
            Vec3 kink = center(.51).add(cross.scale(1.52)).add(forward.scale(.71));
            Vec3 tip = center(.66).add(cross.scale(2.40)).add(forward.scale(1.61));
            Vec3 first = root.lerp(kink, Math.min(1, reached / .58));
            stripe(out, root, first, cross.scale(.115), cross.scale(.087 * reached), 0x67435f,
                    opacity * closeWind(root), opacity * .68 * closeWind(first));
            if (reached > .58) {
                Vec3 last = kink.lerp(tip, (reached - .58) / .42);
                stripe(out, kink, last, cross.scale(.087 * reached), Vec3.ZERO,
                        0x946d88, opacity * .68 * closeWind(kink), 0);
            }
        }

        void refract(VertexConsumer out) {
            Vec3 cross = across();
            ContactSlice a = slice(0, cross);
            for (int i = 1; i <= SEGMENTS; i++) {
                ContactSlice b = slice((double) i / SEGMENTS, cross);
                Vec3 highA = a.center.lerp(a.upper, 1.32), lowA = a.center.lerp(a.lower, 1.41);
                Vec3 highB = b.center.lerp(b.upper, 1.32), lowB = b.center.lerp(b.lower, 1.41);
                double aa = a.alpha * Math.min(closeWind(highA), closeWind(lowA));
                double ba = b.alpha * Math.min(closeWind(highB), closeWind(lowB));
                if (aa + ba > .017) {
                    double p = (i - 1) * .75;
                    double q = i * .75;
                    contactShear(out, highA, p, -1, aa * .93);
                    contactShear(out, highB, q, -1, ba * .93);
                    contactShear(out, lowB, q, 1, ba * .93);
                    contactShear(out, lowA, p, 1, aa * .93);
                }
                a = b;
            }
        }

        private void contactShear(VertexConsumer out, Vec3 p, double d, float across, double alpha) {
            if (farSide) {
                shear(out, p, d, across, alpha);
            } else {
                // Relative height registers the upside-down landscape to the real contact plane as the player turns.
                out.addVertex((float)p.x, (float)p.y, (float)p.z).setUv((float)(p.y - origin.y), across)
                        .setColor(0, 255, 255, byteAlpha(alpha));
            }
        }
    }

    private record ContactSlice(Vec3 center, Vec3 upper, Vec3 lower, Vec3 flap,
                                double width, double alpha, double spark) {}

    record Rift(Vec3 origin, Vec3 axis, Vec3 side, Vec3 up, double age, double front, double distance, double phase, double power) {
        Rift(Vec3 origin, Vec3 axis, Vec3 side, Vec3 up, double age, double front, double distance, double phase) {
            this(origin, axis, side, up, age, front, distance, phase, 1);
        }
        Vec3 along(double d) { return origin.add(axis.scale(d)); }
        double localAge(double d) { return age - d * EaRift.TRAVEL_TICKS / EaRift.range(power); }
        double tail() { return (1 - smooth((age - 55) / (EaRift.LIFETIME - 55))) * (1 - smooth((distance - 112) / (FAR - 112))); }
        double step() { return distance < 70 ? 1.15 : 1.8; }

        double volumeStrength(Vec3 forward) {
            if (front <= 0 || age <= 0 || age >= EaRift.TRAVEL_TICKS + 4.5) return 0;
            double depth = origin.dot(forward);
            if (depth + Math.max(0, front * axis.dot(forward)) <= .05) return 0;
            return 1 - smooth((distance - 22) / (FAR - 22));
        }

        // The two banks of the cut lean in opposite directions. The lean only wavers a few degrees
        // down the stroke, so the mouth remains a slanted opening when seen from the caster.
        Section section(double d) {
            double radius = EaRift.radius(d);
            double cant = .92 + .24 * Math.sin(d * .087 + phase) + .10 * Math.sin(d * .23 + phase * .7);
            Vec3 slant = side.scale(Math.cos(cant)).add(up.scale(Math.sin(cant)));
            Vec3 fold = axis.cross(slant);
            Vec3 center = along(d).add(side.scale(radius * .16 * Math.sin(d * .112 + phase)))
                    .add(up.scale(radius * (.18 + .13 * Math.sin(d * .163 + 1.3 + phase))));
            return new Section(center, slant, fold, radius);
        }

        EaStorm storm() { return new EaStorm(origin, axis, side, up, age, front, phase,power); }

        void wind(VertexConsumer out, boolean patterned) {
            storm().draw(out, patterned, tail());
        }

        Shear scar(double d) {
            Section s = section(d);
            double since = localAge(d);
            double open = smooth((since - .65) / 3.1) * (1 - .88 * smooth((since - 16) / 25));
            double ends = smooth((d - 2.5) / 9) * smooth((EaRift.range(power) - d) / 7.5);
            double breakLine = .87 + .15 * Math.sin(d * .71 + phase) + .075 * Math.sin(d * 1.92 + phase);
            double width = s.radius * .26 * open * ends * breakLine;
            Vec3 center = s.center.add(s.slant.scale(width * .12 * Math.sin(.97 * d + phase)));
            Vec3 left = center.subtract(s.slant.scale(width * .69)).add(s.fold.scale(width * .22));
            Vec3 right = center.add(s.slant.scale(width * (1.03 + .23 * Math.sin(d * .4 + phase))))
                    .subtract(s.fold.scale(width * .38));
            double fade = tail() * smooth((since - .85) / 5.3) * (1 - smooth((since - 17) / 25)) * ends
                    * smooth((center.length() - 3.3) / 5.2);
            return new Shear(center, left, right, s.slant, width, fade);
        }

        void wake(VertexConsumer out) {
            double spacing = step();
            Shear a = scar(0);
            for (double d = 0; d < front - .001; d += spacing) {
                double next = Math.min(d + spacing, front);
                Shear b = scar(next);
                if (a.alpha + b.alpha > .013) {
                    face(out, a.left, b.left, b.center, a.center, 0x351b48, 0x1a091f, a.alpha, b.alpha, .22, .70);
                    face(out, a.center, b.center, b.right, a.right, 0x220d30, 0x643474, a.alpha, b.alpha, .73, .29);
                    stripe(out, a.right, b.right, a.slant.scale(.11 * a.width), b.slant.scale(.11 * b.width),
                            0x9c4aa6, a.alpha * .49, b.alpha * .49);
                    if (distance < 100 && Math.sin(.51 * d + phase) > .89) {
                        Vec3 fork = a.right.add(a.slant.scale(a.width * .87)).add(axis.scale(Math.min(3.7, front - d)));
                        stripe(out, a.center, fork, a.slant.scale(.22 * a.width), Vec3.ZERO,
                                0x743a83, a.alpha * .74, 0);
                    }
                }
                a = b;
            }
        }

        void refract(VertexConsumer out) {
            if (distance > 135) return;
            double spacing = step();
            Refraction a = refractionAt(0);
            for (double d = 0; d < front - .001; d += spacing) {
                double next = Math.min(front, d + spacing);
                Refraction b = refractionAt(next);
                if (a.alpha + b.alpha > .012) {
                    shear(out, a.center.subtract(a.span), d, -1, a.alpha);
                    shear(out, b.center.subtract(b.span), next, -1, b.alpha);
                    shear(out, b.center.add(b.span), next, 1, b.alpha);
                    shear(out, a.center.add(a.span), d, 1, a.alpha);
                }
                a = b;
            }
        }

        Refraction refractionAt(double d) {
            Shear scar = scar(d);
            Vec3 normal = axis.cross(scar.center);
            double sideView = smooth(normal.length() / Math.max(2, scar.center.length() * .12));
            Vec3 unit = normal.normalize();
            if (unit.dot(scar.slant) < 0) unit = unit.scale(-1);
            Vec3 span = scar.slant.lerp(unit, sideView).normalize().scale(.65 + scar.width * 1.29);
            double live = 1 - smooth((localAge(d) - 11) / 27);
            return new Refraction(scar.center, span, scar.alpha * live * (.46 + .54 * sideView));
        }
    }

    private record Section(Vec3 center, Vec3 slant, Vec3 fold, double radius) {}
    private record Shear(Vec3 center, Vec3 left, Vec3 right, Vec3 slant, double width, double alpha) {}
    private record Refraction(Vec3 center, Vec3 span, double alpha) {}

    private static double petal(double x, double crest, double entry, double tail) {
        return smooth((x - crest + entry) / entry) * (1 - smooth((x - crest) / tail));
    }

    private static double closeWind(Vec3 point) { return smooth((point.length() - 4.0) / 4.0); }

    private static void face(VertexConsumer out, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int heel, int crest,
                             double alphaA, double alphaB, double inner, double outer) {
        point(out, a, heel, alphaA * inner * closeWind(a));
        point(out, b, heel, alphaB * inner * closeWind(b));
        point(out, c, crest, alphaB * outer * closeWind(c));
        point(out, d, crest, alphaA * outer * closeWind(d));
    }

    private static void shear(VertexConsumer out, Vec3 p, double d, float across, double alpha) {
        out.addVertex((float) p.x, (float) p.y, (float) p.z).setUv((float) d, across).setColor(255, 255, 255, byteAlpha(alpha));
    }

    private static void stripe(VertexConsumer out, Vec3 a, Vec3 b, Vec3 sa, Vec3 sb, int rgb, double x, double y) {
        strip(out, a.subtract(sa), b.subtract(sb), b, a, rgb, 0, 0, y, x);
        strip(out, a, b, b.add(sb), a.add(sa), rgb, x, y, 0, 0);
    }

    private static void strip(VertexConsumer out, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int rgb, double aa, double ab, double ac, double ad) {
        point(out, a, rgb, aa);
        point(out, b, rgb, ab);
        point(out, c, rgb, ac);
        point(out, d, rgb, ad);
    }

    private static void point(VertexConsumer out, Vec3 p, int color, double alpha) {
        out.addVertex((float) p.x, (float) p.y, (float) p.z).setColor(color | byteAlpha(alpha) << 24);
    }

    private static int byteAlpha(double a) { return (int) Math.round(255 * Math.clamp(a, 0, 1)); }

    private static double smooth(double x) {
        x = Math.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    static void drawMesh(ShaderInstance shader, MeshData mesh) {
        shader.apply();
        try {
            BufferUploader.draw(mesh);
        } finally {
            shader.clear();
        }
    }

    private static final class RenderState implements AutoCloseable {
        private final boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        private final boolean write = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        private final boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        private final boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        private final int depthFunction = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        private final int sourceRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        private final int targetRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        private final int sourceAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        private final int targetAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        private final int blendRgb = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB);
        private final int blendAlpha = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);
        private final int program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);

        RenderState() {
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.blendEquation(GL14.GL_FUNC_ADD);
            RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);
        }

        @Override
        public void close() {
            RenderSystem.depthFunc(depthFunction);
            RenderSystem.depthMask(write);
            RenderSystem.blendFuncSeparate(sourceRgb, targetRgb, sourceAlpha, targetAlpha);
            GL20.glBlendEquationSeparate(blendRgb, blendAlpha);
            if (program != 0) ProgramManager.glUseProgram(program);
            if (!depth) RenderSystem.disableDepthTest();
            if (!blend) RenderSystem.disableBlend();
            if (cull) RenderSystem.enableCull();
        }
    }
}
