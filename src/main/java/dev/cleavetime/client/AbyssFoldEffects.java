package dev.cleavetime.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.fold.FoldField;
import dev.cleavetime.fold.FoldGait;
import dev.cleavetime.fold.FoldProjectiles;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

@EventBusSubscriber(modid="cleavetime", value=Dist.CLIENT)
public final class AbyssFoldEffects {
    private static final int BATCH = 16;
    private static final float[] lanes = new float[BATCH*12];
    private static final float[] travel = new float[BATCH];
    private static final float[] CLEAR_COLOR = {0,0,0,0}, CLEAR_DEPTH = {1};
    private static final Map<UUID, Echo> echoes = new HashMap<>();
    private static final class Echo {
        FoldField field;
        double seen;
        final FoldRoads roads = new FoldRoads();
        float strength(double now) {
            double age = now-field.opened();
            return (float)(Mth.clamp((age+.5)/6,0,1)*Mth.clamp((FoldField.DURATION-age)/6,0,1)
                    * Mth.clamp(1-(now-seen)/6,0,1));
        }
    }
    private static final Map<Integer, Contact> contacts = new HashMap<>();
    private static final class Contact {
        final long caught;
        final UUID owner;
        final long opened;
        long seen;
        double primed = -1, returned = -1;
        Vec3 point, axis;

        Contact(long caught, FoldField field) {
            this.caught = caught;
            owner = field.owner();
            opened = field.opened();
        }

        boolean belongsTo(FoldField field) {
            return opened == field.opened() && owner.equals(field.owner());
        }
    }
    private static ShaderInstance shader, roadShader, composite, contactShader;
    private static TextureTarget scene, moving;
    private static ClientLevel world;
    private static int lastStride = -1;

    private AbyssFoldEffects() {}

    @EventBusSubscriber(modid="cleavetime", value=Dist.CLIENT, bus=EventBusSubscriber.Bus.MOD)
    public static final class Programs {
        @SubscribeEvent public static void register(RegisterShadersEvent event) throws IOException {
            clearEchoes();
            event.registerShader(new ShaderInstance(event.getResourceProvider(), CleaveTime.id("abyss_fold"),
                    DefaultVertexFormat.POSITION), compiled -> shader = compiled);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), CleaveTime.id("fold_road"),
                    DefaultVertexFormat.BLOCK), compiled -> roadShader = compiled);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), CleaveTime.id("fold_composite"),
                    DefaultVertexFormat.POSITION), compiled -> composite = compiled);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), CleaveTime.id("fold_contact"),
                    DefaultVertexFormat.POSITION), compiled -> contactShader = compiled);
        }
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clearEchoes();
        lastStride = -1;
        world = null;
        if (scene != null) { scene.destroyBuffers(); scene = null; }
        if (moving != null) { moving.destroyBuffers(); moving = null; }
    }

    private static void clearEchoes() {
        echoes.values().forEach(e -> e.roads.close());
        echoes.clear();
        contacts.clear();
    }

    @SubscribeEvent public static void suspended(FoldProjectiles.Suspended event) {
        var shot = event.shot;
        if (shot.level() != world) return;
        long tick = world.getGameTime();
        Contact contact = contacts.get(shot.getId());
        if (contact == null || tick - contact.seen > 1 || !contact.belongsTo(event.field)) {
            contact = new Contact(tick,event.field);
            contacts.put(shot.getId(), contact);
        }
        contact.seen = tick;
        contact.point = shot.position();
        // The suspension check accepts nonzero speeds below Vec3.normalize's cutoff.
        Vec3 speed = shot.getDeltaMovement();
        contact.axis = speed.scale(1 / speed.length());
    }

    @SubscribeEvent public static void returned(FoldField.StarReturn event) {
        if (world == null) return;
        long now = world.getGameTime();
        for (Contact contact : contacts.values()) {
            if (contact.belongsTo(event.previous) && now-contact.seen<=1) contact.returned = now;
        }
    }

    @SubscribeEvent public static void walkingInput(ClientTickEvent.Post event) {
        var game = Minecraft.getInstance();
        var player = game.player;
        if (player == null || FoldGait.boundStride(player) < 0) { lastStride = -1; return; }
        int stride = FoldGait.input(player);
        if (stride == lastStride && (stride == 0 || player.tickCount % 6 != 0)) return;
        if (game.getConnection() != null && game.getConnection().hasChannel(FoldGait.Input.TYPE)) {
            PacketDistributor.sendToServer(new FoldGait.Input(stride));
            lastStride = stride;
        }
    }

    @SubscribeEvent public static void draw(RenderLevelStageEvent event) {
        // Fold the mine and rails first. Vanilla then draws each walker's feet at their actual contact point.
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS || shader == null) return;
        var game = Minecraft.getInstance();
        if (world != game.level) { world = game.level; clearEchoes(); }
        if (world == null) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now = world.getGameTime() + partial;
        Vec3 eye = event.getCamera().getPosition();
        for (FoldField field : FoldField.in(world)) {
            if (!field.live(world.getGameTime()) || eye.distanceToSqr(field.origin()) >= 80*80) continue;
            var echo = echoes.computeIfAbsent(field.owner(), id -> new Echo());
            if (echo.field != null && echo.field.opened() != field.opened()) echo.roads.close();
            echo.field = field;
            echo.seen = now;
            echo.roads.update(world,field,now);
        }
        echoes.values().removeIf(e -> {
            if (now-e.seen <= 6 && now < e.field.opened()+FoldField.DURATION) return false;
            e.roads.close();
            return true;
        });
        contacts.values().removeIf(contact -> contact.returned >= 0
                ? now-contact.returned >= 9 : now-contact.seen >= 5);
        if (echoes.isEmpty() && contacts.isEmpty()) return;

        var main = game.getMainRenderTarget();
        copyScene(main);
        var projection = event.getProjectionMatrix().mul(event.getModelViewMatrix(), new Matrix4f());
        var inverse = projection.invert(new Matrix4f());
        shader.getUniform("WorldToClip").set(projection);
        shader.getUniform("ClipToWorld").set(inverse);
        shader.getUniform("Clock").set((float)(now%1200));
        shader.getUniform("Pixel").set(1f/main.width, 1f/main.height);
        float bend = game.options.screenEffectScale().get().floatValue();
        shader.getUniform("Bend").set(bend);
        var previous = RenderSystem.getShader();
        int[] textures = new int[4];
        for (int i=0;i<textures.length;i++) textures[i]=RenderSystem.getShaderTexture(i);
        boolean test = GL11.glIsEnabled(GL11.GL_DEPTH_TEST), write = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        int depthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        try {
            RenderSystem.disableBlend();
            if (roadShader != null && composite != null && bend > 0 &&
                    drawRoads(main,eye,now,bend,event,projection,inverse)) copyScene(main);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.setShader(() -> shader);
            RenderSystem.setShaderTexture(0, scene.getColorTextureId());
            RenderSystem.setShaderTexture(1, scene.getDepthTextureId());
            int count = 0;
            for (var echo : echoes.values()) {
                FoldField field = echo.field;
                float strength = echo.strength(now);
                var player = world.getPlayerByUUID(field.owner());
                float halfHeight = player == null ? 0 : player.getBbHeight()*.5f;
                Vec3 caster = player == null ? Vec3.ZERO : player.getPosition(partial).add(0,halfHeight,0).subtract(eye);
                Vec3 start = field.origin().subtract(eye);
                for (var road : echo.roads.lanes()) {
                    travel[count] = road.travel(echo.seen);
                    put(count++, start, road.end.subtract(eye), strength, false, field.automatic(), caster, halfHeight);
                    if (count == BATCH) { flush(count); count = 0; }
                }
                if (field.retreat() != null) {
                    travel[count] = 0;
                    put(count++, start, field.retreat().subtract(eye), strength, true, field.automatic(), caster, halfHeight);
                    if (count == BATCH) { flush(count); count = 0; }
                }
            }
            if (count > 0) flush(count);
            if (!contacts.isEmpty() && contactShader != null) drawContacts(projection,event.getFrustum(),eye,now,partial,bend);
        } finally {
            main.bindWrite(false);
            for (int i=0;i<textures.length;i++) RenderSystem.setShaderTexture(i,textures[i]);
            RenderSystem.setShader(() -> previous);
            RenderSystem.depthFunc(depthFunc);
            RenderSystem.depthMask(write);
            if (test) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            if (blend) RenderSystem.enableBlend();
        }
    }

    // Each facet occupies a small world-space quad. The mine occludes it and the projectile renders over it.
    private static void drawContacts(Matrix4f projection, Frustum frustum, Vec3 eye, double now, float partial, float bend) {
        int src = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), dst = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        try {
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
            RenderSystem.setShader(() -> contactShader);
            contactShader.getUniform("WorldToClip").set(projection);
            contactShader.getUniform("Bend").set(bend);
            var player = Minecraft.getInstance().player;
            for (var entry : contacts.entrySet()) {
                Contact contact = entry.getValue();
                boolean ready = player != null && player.isShiftKeyDown() && player.getUUID().equals(contact.owner);
                if (!ready) contact.primed = -1;
                else if (contact.primed < 0) contact.primed = now;
                Vec3 p = contact.point.subtract(eye);
                if (p.lengthSqr() < .25 || p.lengthSqr() > 48*48) continue;
                double size = contact.returned < 0 ? 1.4 : 2.1;
                if (!frustum.isVisible(AABB.ofSize(contact.point,size,size,size))) continue;
                Vec3 axis = contact.axis;
                float burst = contact.returned < 0 ? -1 : (float)(now-contact.returned);
                float release = burst >= 0 ? 0 : Mth.clamp((float)(now-contact.seen-1)/4,0,1);
                float prime = burst >= 0 ? 1 : ready ? Mth.clamp((float)(now-contact.primed)/4,0,1) : 0;
                contactShader.getUniform("Contact").set((float)p.x,(float)p.y,(float)p.z,(float)(now-contact.caught));
                contactShader.getUniform("Flight").set((float)axis.x,(float)axis.y,(float)axis.z,release);
                contactShader.getUniform("Star").set(prime,burst,0f);
                quad();
                // The second crease follows the real flight. Do not draw a predicted trail through an obstruction.
                if (burst < 0 || burst >= 4) continue;
                var shot = world.getEntity(entry.getKey());
                if (shot == null) continue;
                Vec3 step = shot.getPosition(partial).subtract(contact.point);
                if (step.dot(axis) >= -.02 || step.lengthSqr() >= 36) continue;
                Vec3 echo = p.add(step.scale(.62));
                contactShader.getUniform("Contact").set((float)echo.x,(float)echo.y,(float)echo.z,(float)(now-contact.caught));
                contactShader.getUniform("Star").set(1f,burst,1f);
                quad();
            }
        } finally {
            RenderSystem.blendFuncSeparate(src,dst,srcAlpha,dstAlpha);
            RenderSystem.disableBlend();
        }
    }

    private static boolean drawRoads(RenderTarget main, Vec3 eye, double now, float bend, RenderLevelStageEvent event,
                                     Matrix4f projection, Matrix4f inverse) {
        FoldRoads.Road pending = null;
        Vec3 pendingOrigin = null;
        boolean active = false;
        for (var echo : echoes.values()) {
            for (var road : echo.roads.lanes()) {
                if (road.travel(echo.seen) < .001f) continue;
                active = true;
                if (road.needsCheck(echo.field.origin(),world.getGameTime()) && (pending == null || road.priority() < pending.priority())) {
                    pending = road;
                    pendingOrigin = echo.field.origin();
                }
            }
        }
        if (!active) return false;
        if (pending != null) pending.refresh(world,pendingOrigin,world.getGameTime());
        if (moving == null) moving = new TextureTarget(main.width,main.height,true,Minecraft.ON_OSX);
        else if (moving.width != main.width || moving.height != main.height) moving.resize(main.width,main.height,Minecraft.ON_OSX);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(true);
        moving.bindWrite(false);
        GL30.glClearBufferfv(GL11.GL_COLOR,0,CLEAR_COLOR);
        GL30.glClearBufferfv(GL11.GL_DEPTH,0,CLEAR_DEPTH);
        roadShader.getUniform("WorldToClip").set(projection);
        roadShader.getUniform("ClipToWorld").set(inverse);
        roadShader.getUniform("Pixel").set(1f/main.width,1f/main.height);
        RenderSystem.setShaderTexture(0,TextureAtlas.LOCATION_BLOCKS);
        RenderSystem.setShaderTexture(1,scene.getDepthTextureId());
        Minecraft.getInstance().gameRenderer.lightTexture().turnOnLightLayer();
        boolean drawn = false;
        for (var echo : echoes.values()) {
            Vec3 origin = echo.field.origin();
            roadShader.getUniform("FloorOnly").set(echo.field.automatic() ? 1 : 0);
            for (var road : echo.roads.lanes()) {
                drawn |= road.draw(roadShader,origin,eye,echo.strength(now)*bend,echo.seen,
                        event.getModelViewMatrix(),event.getProjectionMatrix());
            }
        }
        main.bindWrite(false);
        if (!drawn) return false;
        RenderSystem.depthFunc(GL11.GL_ALWAYS);
        RenderSystem.setShader(() -> composite);
        RenderSystem.setShaderTexture(0,scene.getColorTextureId());
        RenderSystem.setShaderTexture(1,scene.getDepthTextureId());
        RenderSystem.setShaderTexture(2,moving.getColorTextureId());
        RenderSystem.setShaderTexture(3,moving.getDepthTextureId());
        quad();
        return true;
    }

    private static void copyScene(RenderTarget main) {
        if (scene == null || scene.isStencilEnabled() != main.isStencilEnabled()) {
            if (scene != null) scene.destroyBuffers();
            scene = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
            if (main.isStencilEnabled()) scene.enableStencil();
        } else if (scene.width != main.width || scene.height != main.height) {
            scene.resize(main.width, main.height, Minecraft.ON_OSX);
        }
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, scene.frameBufferId);
        GL30.glBlitFramebuffer(0,0,main.width,main.height,0,0,main.width,main.height,
                GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
        main.bindWrite(false);
    }

    private static void put(int index, Vec3 a, Vec3 b, float opacity, boolean shortLane, boolean floorOnly, Vec3 caster, float halfHeight) {
        int i = index*12;
        lanes[i]=(float)a.x; lanes[i+1]=(float)a.y; lanes[i+2]=(float)a.z; lanes[i+3]=opacity;
        lanes[i+4]=(float)b.x; lanes[i+5]=(float)b.y; lanes[i+6]=(float)b.z;
        lanes[i+7]=(shortLane ? 1 : 0) + (floorOnly ? 2 : 0);
        lanes[i+8]=(float)caster.x; lanes[i+9]=(float)caster.y; lanes[i+10]=(float)caster.z; lanes[i+11]=halfHeight;
    }

    private static void flush(int count) {
        shader.getUniform("LaneCount").set(count);
        shader.getUniform("Lanes").set(lanes);
        shader.getUniform("Travel").set(travel);
        quad();
    }

    private static void quad() {
        var vertices = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        vertices.addVertex(-1,-1,0); vertices.addVertex(1,-1,0);
        vertices.addVertex(1,1,0); vertices.addVertex(-1,1,0);
        BufferUploader.drawWithShader(vertices.buildOrThrow());
    }
}
