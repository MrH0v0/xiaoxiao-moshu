package dev.cleavetime.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.logging.LogUtils;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.time.RewindMemory;
import dev.cleavetime.time.RewindScene;
import java.io.IOException;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

/** Render the small historical model with its own depth. Composite only on exposed
 * water with the world's depth test, or back on the missing faces when dry. */
@EventBusSubscriber(modid="cleavetime",value=Dist.CLIENT)
public final class RewindReflection {
    private static ShaderInstance model, surface;
    private static TextureTarget image;
    private static VertexBuffer blocks, lake;
    private static RewindMemory snapshot;
    private static BlockPos focus;
    private static RewindScene.Pool pool;
    private static final int RADIUS = 17, SIDE = RADIUS*2+1;
    private static final boolean[] water = new boolean[SIDE*SIDE];
    private static double visibility;
    private static long refresh;
    private static boolean failed;
    private static final float[] CLEAR = {0,0,0,0}, FAR = {1};
    private RewindReflection() {}

    @EventBusSubscriber(modid="cleavetime",value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
    public static final class Programs {
        @SubscribeEvent public static void register(RegisterShadersEvent event) throws IOException {
            reset();
            failed = false;
            event.registerShader(new ShaderInstance(event.getResourceProvider(),CleaveTime.id("rewind_model"),
                    DefaultVertexFormat.BLOCK),s -> model = s);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),CleaveTime.id("rewind_surface"),
                    DefaultVertexFormat.POSITION),s -> surface = s);
        }
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { reset(); }

    static void reset() {
        if (blocks != null) blocks.close();
        if (lake != null) lake.close();
        if (image != null) image.destroyBuffers();
        blocks = lake = null;
        image = null;
        snapshot = null;
        focus = null;
        pool = null;
    }

    private static VertexBuffer upload(BufferBuilder builder) {
        var data = builder.build();
        if (data == null) return null;
        var vb = new VertexBuffer(VertexBuffer.Usage.STATIC);
        vb.bind();
        try { vb.upload(data); }
        finally { VertexBuffer.unbind(); }
        return vb;
    }

    private static VertexBuffer bake(ClientLevel level) {
        var cells = RewindScene.models(level,snapshot,focus,pool != null);
        try (var bytes = new ByteBufferBuilder(256*1024)) {
            return bakeModels(level,cells,bytes);
        }
    }

    private static VertexBuffer bakeModels(ClientLevel level, Map<BlockPos,BlockState> cells,
                                           ByteBufferBuilder bytes) {
        var builder = new BufferBuilder(bytes,VertexFormat.Mode.QUADS,DefaultVertexFormat.BLOCK);
        var renderer = Minecraft.getInstance().getBlockRenderer();
        var poses = new PoseStack();
        var random = RandomSource.create(0);
        for (var entry : cells.entrySet()) {
            var p = entry.getKey();
            var state = entry.getValue();
            var baked = renderer.getBlockModel(state);
            random.setSeed(state.getSeed(p));
            poses.pushPose();
            poses.translate(p.getX()-focus.getX(),p.getY()-focus.getY(),p.getZ()-focus.getZ());
            // Faces adjacent to *current* blocks must not cull historical geometry.
            for (var layer : baked.getRenderTypes(state,random,ModelData.EMPTY))
                renderer.renderBatched(state,p,level,poses,builder,false,random,ModelData.EMPTY,layer);
            poses.popPose();
        }
        return upload(builder);
    }

    private static VertexBuffer mask(ClientLevel level) {
        var b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION);
        float y = (float)(pool.height()-focus.getY());
        for (int dz=-RADIUS;dz<=RADIUS;dz++) for (int dx=-RADIUS;dx<=RADIUS;dx++) {
            var p = pool.tile().offset(dx,0,dz);
            boolean flat = RewindScene.flat(level,p);
            water[(dz+RADIUS)*SIDE+dx+RADIUS] = flat;
            if (!flat) continue;
            int x = p.getX()-focus.getX(), z = p.getZ()-focus.getZ();
            b.addVertex(x,y,z); b.addVertex(x,y,z+1); b.addVertex(x+1,y,z+1); b.addVertex(x+1,y,z);
        }
        return upload(b);
    }

    // The clock has opaque enamel across the centre and on its broad hands.
    // Thin only the tiles directly over this reflection, never a deck above it.
    static int enamel(int x, int z, double y, int alpha) {
        if (pool == null || y < pool.height() || y > pool.height()+.5) return alpha;
        int dx = snapshot.center().getX()+x-pool.tile().getX()+RADIUS;
        int dz = snapshot.center().getZ()+z-pool.tile().getZ()+RADIUS;
        return dx>=0 && dz>=0 && dx<SIDE && dz<SIDE && water[dz*SIDE+dx]
                ? (int)(alpha*(1-.79*visibility)) : alpha;
    }

    private static void refresh(ClientLevel level, RewindMemory memory, Vec3 eye) {
        boolean changed = memory != snapshot;
        if (!changed && level.getGameTime() < refresh && (pool == null || eye.y > pool.height()+.04)) return;
        refresh = level.getGameTime()+8;
        var next = RewindScene.focus(level,memory);
        if (next == null) {
            reset();
            snapshot = memory; // All historical cells may be air. Retry on the normal cadence.
            return;
        }
        changed |= !next.equals(focus);
        focus = next;
        snapshot = memory;
        boolean wasWet = pool != null;
        pool = RewindScene.pool(level,eye,Vec3.atCenterOf(focus));
        if (lake != null) { lake.close(); lake = null; }
        if (pool != null) lake = mask(level);
        if (changed || wasWet != (pool != null)) {
            if (blocks != null) blocks.close();
            blocks = bake(level);
        }
    }

    private static void draw(VertexBuffer mesh, ShaderInstance shader, RenderLevelStageEvent event) {
        mesh.bind();
        try { mesh.drawWithShader(event.getModelViewMatrix(),event.getProjectionMatrix(),shader); }
        finally { VertexBuffer.unbind(); }
    }

    // A cast with no drawable past still has an actual point of contact.
    static void trace(RitualMesh m, double ticks, double opacity) {
        for (int i=0;i<3;i++) {
            double t = ((ticks+16*i)%48)/48;
            double a = 2.0944*i - t*2.7;
            double r = (1-t)*1.34+.11;
            Vec3 head = m.p(Math.cos(a)*r,.62+(1-t)*1.86,Math.sin(a)*r);
            Vec3 tail = head.add(m.right().scale(.15*Math.cos(a))).add(0,.32,0);
            double fade = opacity*Math.sin(Math.PI*t);
            m.shaft(head,tail,.075,.01,0x98e5ff,(int)(185*fade),0);
            m.spark(head,.105,0xfff5ce,(int)(205*fade));
        }
    }

    static boolean show(RenderLevelStageEvent event, Minecraft game, RewindMemory memory, double now, double opacity) {
        visibility = 0;
        if (memory == null || memory.cells().isEmpty() || opacity <= 0 || failed || model == null || surface == null) {
            if (snapshot != null) reset();
            return false;
        }
        Vec3 eye = event.getCamera().getPosition();
        try {
            refresh(game.level,memory,eye);
            if (blocks == null || pool != null && lake == null) return false;
            paint(event,game,eye,(float)(now%1200),(float)opacity);
            visibility = opacity;
            return true;
        } catch (RuntimeException ex) {
            reset();
            failed = true;
            LogUtils.getLogger().warn("Could not draw rewind memory",ex);
            return false;
        }
    }

    private static void paint(RenderLevelStageEvent event, Minecraft game, Vec3 eye, float clock, float opacity) {
        var main = game.getMainRenderTarget();
        var previous = RenderSystem.getShader();
        int tex0 = RenderSystem.getShaderTexture(0), tex1 = RenderSystem.getShaderTexture(1);
        int active = GlStateManager._getActiveTexture();
        int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING), draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        boolean test = GL11.glIsEnabled(GL11.GL_DEPTH_TEST), write = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND), cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        int func = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        int sr = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), dr = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int sa = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), da = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        try {
            if (image == null) image = new TextureTarget(main.width,main.height,true,Minecraft.ON_OSX);
            else if (image.width != main.width || image.height != main.height) image.resize(main.width,main.height,Minecraft.ON_OSX);
            image.bindWrite(false);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
            RenderSystem.disableCull();
            RenderSystem.disableBlend();
            GL30.glClearBufferfv(GL11.GL_COLOR,0,CLEAR);
            GL30.glClearBufferfv(GL11.GL_DEPTH,0,FAR);
            var clip = event.getProjectionMatrix().mul(event.getModelViewMatrix(),new Matrix4f());
            Vec3 origin = Vec3.atLowerCornerOf(focus).subtract(eye);
            boolean wet = pool != null;
            for (var shader : new ShaderInstance[]{model,surface}) {
                shader.getUniform("WorldToClip").set(clip);
                shader.getUniform("Origin").set((float)origin.x,(float)origin.y,(float)origin.z);
                shader.getUniform("Wet").set(wet ? 1 : 0);
                shader.getUniform("Clock").set(clock);
            }
            model.getUniform("Plane").set(wet ? (float)(pool.height()-focus.getY()) : 0f);
            model.getUniform("Lit").set(memoryLight(game.level) ? 1f : 0f);
            RenderSystem.setShaderTexture(0,TextureAtlas.LOCATION_BLOCKS);
            draw(blocks,model,event);

            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,draw);
            RenderSystem.depthMask(false);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderTexture(0,image.getColorTextureId());
            RenderSystem.setShaderTexture(1,image.getDepthTextureId());
            surface.getUniform("Opacity").set(opacity);
            if (wet) draw(lake,surface,event);
            else {
                RenderSystem.setShader(() -> surface);
                var quad = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION);
                quad.addVertex(-1,-1,0); quad.addVertex(1,-1,0); quad.addVertex(1,1,0); quad.addVertex(-1,1,0);
                BufferUploader.drawWithShader(quad.buildOrThrow());
            }
        } finally {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,read);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,draw);
            RenderSystem.setShader(() -> previous);
            RenderSystem.setShaderTexture(0,tex0);
            RenderSystem.setShaderTexture(1,tex1);
            RenderSystem.activeTexture(active);
            RenderSystem.depthFunc(func);
            RenderSystem.depthMask(write);
            RenderSystem.blendFuncSeparate(sr,dr,sa,da);
            if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
            if (test) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
        }
    }

    private static boolean memoryLight(ClientLevel level) {
        return snapshot.cells().get(focus).getLightEmission(level,focus) > 0;
    }
}
