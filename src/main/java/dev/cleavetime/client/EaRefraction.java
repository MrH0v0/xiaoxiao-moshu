package dev.cleavetime.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.ea.EaCast;
import dev.cleavetime.ea.EaRift;
import dev.cleavetime.ea.EaSignal;
import java.io.IOException;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;

@EventBusSubscriber(modid = CleaveTime.ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class EaRefraction {
    private static final ResourceLocation WIND_TEXTURE = CleaveTime.id("textures/effect/sword_currents.png");
    private static ShaderInstance shader;
    private static ShaderInstance airLight;
    private static ShaderInstance vortex;
    private static ShaderInstance faultLight;
    private static final float[] faultOrigins = new float[4 * EaWorldFault.MAX_VISIBLE];
    private static final float[] faultPlans = new float[4 * EaWorldFault.MAX_VISIBLE];
    private static TextureTarget scene;
    private static VertexBuffer clipQuad;
    private static final double MIN_LIGHT = .002;
    private static HoldLight lastHold;

    private EaRefraction() {}

    @SubscribeEvent
    public static void register(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), CleaveTime.id("ea_fault_light"),
                    DefaultVertexFormat.POSITION), compiled -> faultLight = compiled);
        } catch (IOException e) {
            faultLight = null;
            LogUtils.getLogger().warn("EA fault lighting shader unavailable", e);
        }
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), CleaveTime.id("ea_refraction"),
                    DefaultVertexFormat.POSITION_TEX_COLOR), compiled -> shader = compiled);
        } catch (IOException e) {
            shader = null;
            LogUtils.getLogger().warn("EA scene refraction shader unavailable", e);
        }
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), CleaveTime.id("ea_air_light"),
                    DefaultVertexFormat.POSITION), compiled -> airLight = compiled);
        } catch (IOException e) {
            airLight = null;
            LogUtils.getLogger().warn("EA scene lighting shader unavailable", e);
        }
        vortex = null;
        try {
            var program = new ShaderInstance(event.getResourceProvider(), CleaveTime.id("ea_vortex"), DefaultVertexFormat.POSITION);
            for (String name : List.of("ClipToWorld", "Origin", "Axis", "Across", "Motion", "Travel")) {
                if (program.getUniform(name) == null) {
                    program.close();
                    LogUtils.getLogger().warn("EA vortex uniform {} unavailable, drawing the wind mesh", name);
                    return;
                }
            }
            event.registerShader(program, compiled -> vortex = compiled);
        } catch (IOException e) {
            LogUtils.getLogger().warn("EA vortex shader unavailable, drawing the wind mesh", e);
        }
    }

    record Field(Vec3 source, Vec3 axis, double age, double front, double strength, double vault, double contact,
                 double range, double pressure, double strike) {
        Field scaled(double amount) {
            return new Field(source, axis, age, front, strength * amount, vault, contact, range, pressure, strike);
        }
    }

    private record HoldLight(Field field, double seen) {}

    static Field lightField(RenderLevelStageEvent event, Minecraft game, double now, List<EaSignal> releases) {
        if (airLight == null || game.options.screenEffectScale().get() <= 0) {
            lastHold = null;
            return null;
        }
        var world = game.level;
        var camera = event.getCamera();
        Vec3 eye = camera.getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Field strongest = null;
        for (var player : world.players()) {
            EaSignal hold = EaSignal.held(world, player.getId());
            if (hold == null || !player.isAlive() || player.isSpectator() || player.isInvisible()) continue;
            double age = now - hold.started();
            double onset = hold.summoning() ? EaCast.DRAW_TICKS : 4;
            double charge = smooth((age - onset) / (hold.readyTicks() - onset));
            double seal = hold.summoning() ? smooth((age - EaTreasury.RUNE_START) / 14)
                    * (1 - smooth((age - EaTreasury.KEY_RETREATS) / (EaTreasury.HILT_APPEARS - EaTreasury.KEY_RETREATS))) : 0;
            double metal = hold.summoning() ? .29 * smooth(age / EaTreasury.KEY_SEATED)
                    * (1 - smooth((age - EaTreasury.KEY_RETREATS) / 8)) : 0;
            charge = Math.max(charge, Math.max(metal, .97 * seal));
            if (charge < MIN_LIGHT) continue;
            Vec3 axis = player.getViewVector(partial).normalize();
            int hand = player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
            Vec3 source = player.getEyePosition(partial).add(axis.scale(.79)).add(EaRift.side(axis).scale(.48 * hand))
                    .add(0, -.30, 0);
            if (seal > .03) source = EaTreasury.vaultRoot(player, partial)
                    .lerp(EaTreasury.aperture(player, age), EaKey.retreat(age));
            double distance = source.distanceTo(eye);
            boolean ownView = camera.getEntity() == player;
            double stored=EaCast.overdrive(hold.powerAt(age));
            double strength = charge * (seal>.01 ? 1 : .48+.52*stored)
                    * (ownView ? 1 : 1 - smooth((distance - 7) / (61+94*stored)));
            if (strength < MIN_LIGHT || strongest != null && strongest.strength >= strength) continue;
            if (!ownView && (!event.getFrustum().isVisible(new AABB(source, source.add(0, 5, 0)).inflate(1.25))
                    || world.clip(new ClipContext(eye, source, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                            camera.getEntity())).getType() != HitResult.Type.MISS)) continue;
            strongest = new Field(source, axis, age, 0, strength, seal, -1, EaRift.RANGE,
                    ownView && !camera.isDetached() ? 0 : stored, -1);
        }
        if (strongest != null) {
            lastHold = new HoldLight(strongest, now);
        } else if (lastHold != null) {
            strongest = lastHold.field.scaled(1 - smooth((now - lastHold.seen) / 5));
            if (strongest.strength < MIN_LIGHT) {
                strongest = null;
                lastHold = null;
            }
        }

        for (EaSignal wave : releases) {
            double age = now - wave.started();
            double flight = age - EaCast.IGNITION_TICKS;
            if (flight <= 0 || flight >= EaRift.BEAM_END) continue;
            Vec3 source = EaColumn.mouth(wave,world,partial);
            var casterCamera=event.getCamera();
            if (!casterCamera.isDetached() && casterCamera.getEntity()!=null && casterCamera.getEntity().getId()==wave.actor())
                source=EaRelicHands.muzzleForWorld(wave,casterCamera,source);
            Vec3 axis = wave.target().subtract(source).normalize();
            double front = EaRift.front(flight,wave.power())-source.subtract(wave.source(world,partial)).dot(axis);
            if (front<=.01) continue;
            var hit = world.clip(new ClipContext(source,source.add(axis.scale(front)),
                    ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,CollisionContext.empty()));
            Vec3 head = hit.getLocation();
            front = source.distanceTo(head);
            double along = Math.clamp(eye.subtract(source).dot(axis), 0, front);
            double distance = eye.distanceTo(source.add(axis.scale(along)));
            double proximity = 1 - smooth((distance - 20) / 170);
            double strength = (1.20 + .32 * EaCast.overdrive(wave.power())) * proximity
                    * smooth((flight + .55) / 1.3) * EaRift.feed(flight,.75);
            if (strength < MIN_LIGHT || strongest != null && strongest.strength >= strength
                    || !event.getFrustum().isVisible(new AABB(source, head).inflate(26))) continue;
            // Follow the newly exposed face. A vanished surface must not glow in empty air.
            double contact = hit.getType()==HitResult.Type.BLOCK ? front : -1;
            boolean firstPerson = !casterCamera.isDetached() && casterCamera.getEntity()!=null
                    && casterCamera.getEntity().getId()==wave.actor();
            double range=EaRift.range(wave.power());
            // The pressure front stays at the original surface even after the bore cuts through it.
            double strike=wave.reach()<range-.10 ? source.distanceTo(wave.target()) : -1;
            strongest = new Field(source, axis, flight, front, strength, 0, contact, range,
                    firstPerson ? 0 : .33+.67*EaCast.overdrive(wave.power()), strike);
        }
        return strongest == null ? null : new Field(strongest.source.subtract(eye), strongest.axis,
                strongest.age, strongest.front, strongest.strength, strongest.vault, strongest.contact, strongest.range,
                strongest.pressure, strongest.strike);
    }

    private static double smooth(double value) {
        double t = Math.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }

    static boolean hasRefraction() { return shader != null; }

    static boolean available(Minecraft game) {
        if ((shader == null && airLight == null && vortex == null && faultLight == null) || game.options.screenEffectScale().get() <= 0) return false;
        RenderTarget main = game.getMainRenderTarget();
        if (!main.useDepth || main.getDepthTextureId() <= 0 || main.getColorTextureId() <= 0 || main.frameBufferId <= 0
                || main.width <= 0 || main.height <= 0) return false;
        if (GL11.glIsEnabled(GL11.GL_SCISSOR_TEST) || GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING) != main.frameBufferId
                || GL11.glGetInteger(GL13.GL_SAMPLE_BUFFERS) != 0) return false;
        return attachment(GL30.GL_DEPTH_ATTACHMENT, main.getDepthTextureId())
                && attachment(GL30.GL_COLOR_ATTACHMENT0, main.getColorTextureId());
    }

    private static boolean attachment(int slot, int texture) {
        return GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, slot,
                GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE) == GL11.GL_TEXTURE
                && GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, slot,
                GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME) == texture;
    }

    static void draw(RenderLevelStageEvent event, Minecraft game, MeshData mesh, Field field,
                        List<EaRiftEffects.Rift> waves, Vec3 forward, List<EaWorldFault> faults) {
        // Upload also closes its buffer result. Closing here covers rejected targets and setup failures.
        try (mesh) {
            boolean wind = vortex != null && waves.stream().anyMatch(wave -> wave.volumeStrength(forward) > 0);
            if (mesh == null && field == null && !wind && faults.isEmpty()) return;
            composite(event, game, mesh, field, waves, forward, wind, faults);
        }
    }

    private static void composite(RenderLevelStageEvent event, Minecraft game, MeshData mesh, Field field,
                                     List<EaRiftEffects.Rift> waves, Vec3 forward, boolean wind, List<EaWorldFault> faults) {
        RenderTarget main = game.getMainRenderTarget();
        int[] viewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        if (viewport[0] != 0 || viewport[1] != 0 || viewport[2] != main.width || viewport[3] != main.height) return;
        float bend = game.options.screenEffectScale().get().floatValue();
        Matrix4f inverse = field == null && !wind && faults.isEmpty() ? null
                : event.getProjectionMatrix().mul(event.getModelViewMatrix(), new Matrix4f()).invert();
        boolean unproject = inverse != null && inverse.isFinite();
        boolean illumination = airLight != null && field != null && unproject;
        boolean ground = faultLight != null && !faults.isEmpty() && unproject;
        boolean refract = shader != null && mesh != null;
        try (var bindings = new Bindings()) {
            int texture = 0;
            if (wind && unproject) {
                var currents = game.getTextureManager().getTexture(WIND_TEXTURE);
                if (currents != MissingTextureAtlasSprite.getTexture()) texture = currents.getId();
            }
            if (!illumination && !refract && !ground && texture <= 0) return;
            ensureTarget(main, viewport);
            bind(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
            bind(GL30.GL_DRAW_FRAMEBUFFER, scene.frameBufferId);
            GL30.glBlitFramebuffer(0, 0, main.width, main.height, 0, 0, main.width, main.height,
                    GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
            bind(GL30.GL_READ_FRAMEBUFFER, bindings.read);
            bind(GL30.GL_DRAW_FRAMEBUFFER, main.frameBufferId);

            if (refract) {
                shader.setDefaultUniforms(VertexFormat.Mode.QUADS, event.getModelViewMatrix(), event.getProjectionMatrix(), game.getWindow());
                sampleScene(shader);
                shader.getUniform("Pixel").set(1f / main.width, 1f / main.height);
                shader.getUniform("Bend").set(bend);
                EaRiftEffects.drawMesh(shader, mesh);
            }
            if (!illumination && !ground && texture <= 0) return;
            drawScreens(illumination ? field : null, inverse, bend, waves, forward, texture, ground ? faults : List.of());
        }
    }

    private static void sampleScene(ShaderInstance program) {
        program.setSampler("Sampler0", scene.getColorTextureId());
        program.setSampler("Sampler1", scene.getDepthTextureId());
    }

    private static void illuminate(Field field, Matrix4f inverse, float bend) {
        sampleScene(airLight);
        airLight.getUniform("ClipToWorld").set(inverse);
        airLight.getUniform("Origin").set((float) field.source.x, (float) field.source.y, (float) field.source.z);
        airLight.getUniform("Axis").set((float) field.axis.x, (float) field.axis.y, (float) field.axis.z);
        airLight.getUniform("Energy").set((float) field.age, (float) field.front, (float) field.strength * bend);
        airLight.safeGetUniform("Vault").set((float) field.vault);
        airLight.getUniform("Contact").set((float)field.contact);
        airLight.getUniform("Pressure").set((float) field.pressure, (float) field.strike);
        airLight.getUniform("Travel").set((float)field.range, (float)(EaRift.TRAVEL_TICKS / field.range));
        drawQuad(airLight);
    }

    private static void drawScreens(Field field, Matrix4f inverse, float bend, List<EaRiftEffects.Rift> waves,
                                       Vec3 forward, int texture, List<EaWorldFault> faults) {
        boolean depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        int vertexArray = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int vertexBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        RenderSystem.disableDepthTest();
        BufferUploader.invalidate();
        try {
            bindQuad();
            if (field != null) illuminate(field, inverse, bend);
            if (!faults.isEmpty()) illuminateFaults(faults, inverse, bend);
            if (texture <= 0) return;

            vortex.setSampler("Sampler0", scene.getDepthTextureId());
            vortex.setSampler("Sampler1", texture);
            vortex.getUniform("ClipToWorld").set(inverse);
            for (var wave : waves) {
                double range = EaRift.range(wave.power());
                vortex.getUniform("Travel").set((float)range,(float)(EaRift.TRAVEL_TICKS / range));
                float strength = (float) wave.volumeStrength(forward) * bend;
                if (strength <= 0) continue;
                var origin = wave.origin();
                var axis = wave.axis();
                var across = wave.side();
                vortex.getUniform("Origin").set((float) origin.x, (float) origin.y, (float) origin.z);
                vortex.getUniform("Axis").set((float) axis.x, (float) axis.y, (float) axis.z);
                vortex.getUniform("Across").set((float) across.x, (float) across.y, (float) across.z);
                vortex.getUniform("Motion").set((float) wave.age(), (float) wave.front(), (float) wave.phase(), strength);
                drawQuad(vortex);
            }
        } finally {
            GlStateManager._glBindVertexArray(vertexArray);
            GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, vertexBuffer);
            if (depthTest) RenderSystem.enableDepthTest();
        }
    }

    private static void illuminateFaults(List<EaWorldFault> faults, Matrix4f inverse, float strength) {
        // The reflective ground pass runs over every terrain pixel. Prioritise the
        // brightest, largest visible banks.
        var lights = faults;
        if (faults.size() > 12) {
            lights = new java.util.ArrayList<>(faults);
            lights.sort(java.util.Comparator.comparingDouble(EaRefraction::groundLightWeight).reversed());
            lights = lights.subList(0,12);
        }
        int i = 0;
        for (EaWorldFault fault : lights) {
            Vec3 center = fault.center(), half = fault.end().subtract(fault.start()).scale(.5);
            faultOrigins[i] = (float) center.x;
            faultOrigins[i+1] = (float) center.y;
            faultOrigins[i+2] = (float) center.z;
            faultOrigins[i+3] = (float) fault.age();
            faultPlans[i] = (float) half.x;
            faultPlans[i+1] = (float) half.z;
            faultPlans[i+2] = (float) fault.left();
            faultPlans[i+3] = (float) fault.right();
            i += 4;
        }
        sampleScene(faultLight);
        faultLight.getUniform("ClipToWorld").set(inverse);
        faultLight.getUniform("Origins[0]").set(faultOrigins);
        faultLight.getUniform("Plans[0]").set(faultPlans);
        faultLight.getUniform("Count").set(i / 4);
        faultLight.getUniform("Strength").set(strength);
        drawQuad(faultLight);
    }

    private static double groundLightWeight(EaWorldFault fault) {
        double span=Math.max(fault.left(),fault.right()) + .5*fault.start().distanceTo(fault.end());
        return span/(8+fault.distance()) * (1-.88*smooth((fault.age()-10)/68));
    }

    private static void bindQuad() {
        if (clipQuad != null) {
            clipQuad.bind();
            return;
        }
        var quad = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        quad.addVertex(-1, -1, 0);
        quad.addVertex(1, -1, 0);
        quad.addVertex(1, 1, 0);
        quad.addVertex(-1, 1, 0);
        var buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        try (MeshData mesh = quad.buildOrThrow()) {
            buffer.bind();
            buffer.upload(mesh);
            clipQuad = buffer;
        } finally {
            if (clipQuad == null) buffer.close();
        }
    }

    private static void drawQuad(ShaderInstance program) {
        program.apply();
        try {
            clipQuad.draw();
        } finally {
            program.clear();
        }
    }

    private static void ensureTarget(RenderTarget main, int[] viewport) {
        if (scene != null && scene.width == main.width && scene.height == main.height
                && scene.isStencilEnabled() == main.isStencilEnabled()) return;
        float[] clear = new float[4];
        GL11.glGetFloatv(GL11.GL_COLOR_CLEAR_VALUE, clear);
        double depthClear = GL11.glGetDouble(GL11.GL_DEPTH_CLEAR_VALUE);
        try {
            if (scene != null) scene.destroyBuffers();
            scene = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
            if (main.isStencilEnabled()) scene.enableStencil();
            scene.setFilterMode(GL11.GL_LINEAR);
        } finally {
            // TextureTarget clears its new attachments with a changed viewport and clear values.
            RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            GlStateManager._clearColor(clear[0], clear[1], clear[2], clear[3]);
            GlStateManager._clearDepth(depthClear);
        }
    }

    static void release() {
        lastHold = null;
        if (clipQuad != null) {
            clipQuad.close();
            clipQuad = null;
        }
        if (scene == null) return;
        try (var bindings = new Bindings()) {
            scene.destroyBuffers();
            scene = null;
        }
    }

    private static void bind(int target, int id) { GlStateManager._glBindFramebuffer(target, id); }

    private static final class Bindings implements AutoCloseable {
        private final int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        private final int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        private final int active = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        private final int texture1 = textureOn(GL13.GL_TEXTURE1);
        private final int texture0 = textureOn(GL13.GL_TEXTURE0);

        private static int textureOn(int unit) {
            activate(unit);
            return GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        }

        private static void activate(int unit) {
            GlStateManager._activeTexture(unit);
            if (GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE) != unit) GL13.glActiveTexture(unit);
        }

        private static void texture(int unit, int id) {
            activate(unit);
            GlStateManager._bindTexture(id);
            if (GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D) != id) GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
        }

        @Override
        public void close() {
            bind(GL30.GL_READ_FRAMEBUFFER, read);
            bind(GL30.GL_DRAW_FRAMEBUFFER, draw);
            texture(GL13.GL_TEXTURE0, texture0);
            texture(GL13.GL_TEXTURE1, texture1);
            activate(active);
        }
    }
}
