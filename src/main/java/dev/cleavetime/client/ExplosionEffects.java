package dev.cleavetime.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.explosion.ExplosionCast;
import dev.cleavetime.explosion.ExplosionScene;
import java.io.IOException;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;

@EventBusSubscriber(modid=CleaveTime.ID,value=Dist.CLIENT)
public final class ExplosionEffects {
    static final ResourceLocation ARRAY=CleaveTime.id("textures/effect/explosion_array.png");
    private static final ResourceLocation TURBULENCE=CleaveTime.id("textures/effect/explosion_volume.png");
    private static ShaderInstance shader;
    private static VertexBuffer quad;
    private static TextureTarget sceneDepth;

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e) {
        if (sceneDepth!=null) { sceneDepth.destroyBuffers(); sceneDepth=null; }
    }

    // Sample the actual visible surface as the crater opens, including its walls and remaining blocks.
    private static void copyDepth(Minecraft game) {
        var main=game.getMainRenderTarget();
        int read=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int draw=GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        try {
            if (sceneDepth==null || sceneDepth.isStencilEnabled()!=main.isStencilEnabled()) {
                if (sceneDepth!=null) sceneDepth.destroyBuffers();
                sceneDepth=new TextureTarget(main.width,main.height,true,Minecraft.ON_OSX);
                if (main.isStencilEnabled()) sceneDepth.enableStencil();
            } else if (sceneDepth.width!=main.width || sceneDepth.height!=main.height)
                sceneDepth.resize(main.width,main.height,Minecraft.ON_OSX);
            sceneDepth.setFilterMode(GL11.GL_LINEAR);
            sceneDepth.copyDepthFrom(main);
            shader.setSampler("WorldDepth",sceneDepth.getDepthTextureId());
            shader.setSampler("WorldColor",sceneDepth.getColorTextureId());
        } finally {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,read);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,draw);
        }
    }

    private static void refract(ExplosionScene.Plane lens, Vec3 eye, float strength) {
        int read=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int draw=GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int w=sceneDepth.width, h=sceneDepth.height;
        try {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,draw);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,sceneDepth.frameBufferId);
            GL30.glBlitFramebuffer(0,0,w,h,0,0,w,h,GL11.GL_COLOR_BUFFER_BIT,GL11.GL_NEAREST);
        } finally {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,read);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,draw);
        }
        RenderSystem.disableDepthTest();
        vector("Center",lens.center().subtract(eye));
        shader.getUniform("Pass").set((float)lens.kind().ordinal(),(float)lens.clock(),
                (float)lens.progress(),(float)lens.seed());
        shader.getUniform("Alpha").set(strength*(float)lens.alpha());
        shader.apply();
        quad.draw();
    }

    @EventBusSubscriber(modid=CleaveTime.ID,value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
    public static final class Program {
        @SubscribeEvent public static void register(RegisterShadersEvent e) throws IOException {
            e.registerShader(new ShaderInstance(e.getResourceProvider(),CleaveTime.id("explosion_spell"),
                    DefaultVertexFormat.POSITION), s -> shader=s);
        }
    }
    private static void bind() {
        if (quad==null) {
            var b=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION);
            b.addVertex(-1,-1,0); b.addVertex(1,-1,0); b.addVertex(1,1,0); b.addVertex(-1,1,0);
            quad=new VertexBuffer(VertexBuffer.Usage.STATIC);
            quad.bind(); quad.upload(b.buildOrThrow());
        } else quad.bind();
    }
    private static void vector(String name, Vec3 v) { shader.getUniform(name).set((float)v.x,(float)v.y,(float)v.z); }
    @SubscribeEvent public static void render(RenderLevelStageEvent e) {
        if (shader==null || e.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var game=Minecraft.getInstance();
        if (game.level==null) return;
        var casts=ExplosionCast.visible(game.level);
        if (casts.isEmpty()) return;
        Vec3 eye=e.getCamera().getPosition();
        float partial=e.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now=game.level.getGameTime()+partial;
        var planes=new ArrayList<ExplosionScene.Plane>();
        double exposure=0;
        ExplosionScene.Plane lens=null;
        var look=e.getCamera().getLookVector();
        Vec3 direction=new Vec3(look.x,look.y,look.z);
        var projection=e.getProjectionMatrix().mul(e.getModelViewMatrix(),new Matrix4f());
        var clipToWorld=new Matrix4f(projection).invert();
        var held=game.player!=null && game.getCameraEntity()==game.player && game.options.getCameraType().isFirstPerson()
                ? ExplosionCast.get(game.level,game.player.getUUID()) : null;
        for (var cast:casts) {
            if (Math.min(eye.distanceToSqr(cast.feet()),eye.distanceToSqr(cast.target()))>180*180) continue;
            var actor=game.level.getPlayerByUUID(cast.owner());
            Vec3 feet=cast.stage()==ExplosionCast.Stage.CHANT && actor!=null ? actor.getPosition(partial) : cast.feet();
            Vec3 gaze=cast.stage()==ExplosionCast.Stage.CHANT && actor!=null ? actor.getViewVector(partial) : cast.forward();
            int hand=actor!=null && actor.getMainArm()==HumanoidArm.LEFT ? -1 : 1;
            Vec3 glow=null;
            if (cast==held && actor!=null && (cast.stage()!=ExplosionCast.Stage.RELEASE || now-cast.changed()<18)) {
                var pose=ExplosionCaster.pose(actor,partial);
                if (pose!=null && pose.material()>0) {
                    Vec3 tip=ProjectedRelic.relative(ExplosionCaster.inHand(pose,hand),ProjectedRelic.ORB);
                    double aspect=(double)game.getWindow().getWidth()/game.getWindow().getHeight();
                    glow=pose.glow(tip,eye,clipToWorld,aspect);
                }
            }
            planes.addAll(ExplosionScene.collect(cast,feet,eye,gaze,hand,now,glow));
            double tint=ExplosionScene.exposure(cast,feet,eye,now);
            if (Math.abs(tint)>Math.abs(exposure)) exposure=tint;
            var effect=ExplosionScene.lens(cast,eye,direction,now);
            if (effect!=null && (lens==null || effect.alpha()>lens.alpha())) lens=effect;
        }
        if (planes.isEmpty() && Math.abs(exposure)<.001) return;
        if (casts.size()>1) planes.sort(ExplosionScene.painterOrder(eye));
        boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST), cull=GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean blend=GL11.glIsEnabled(GL11.GL_BLEND), write=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int sr=GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), dr=GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int sa=GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), da=GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        try {
            copyDepth(game);
            RenderSystem.enableDepthTest(); RenderSystem.depthMask(false); RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA,GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA);
            bind();
            shader.setSampler("Inscription",game.getTextureManager().getTexture(ARRAY).getId());
            shader.setSampler("Turbulence",game.getTextureManager().getTexture(TURBULENCE).getId());
            shader.getUniform("WorldToClip").set(projection);
            shader.getUniform("ClipToWorld").set(clipToWorld);
            float effects=game.options.screenEffectScale().get().floatValue();
            if (Math.abs(exposure)>.001 && effects>0) {
                RenderSystem.disableDepthTest();
                shader.getUniform("Pass").set((float)ExplosionScene.Kind.EXPOSURE.ordinal(),(float)(now%24000),exposure<0?0f:1f,0f);
                shader.getUniform("Alpha").set((float)Math.abs(exposure)*effects);
                shader.apply(); quad.draw(); RenderSystem.enableDepthTest();
            }
            for (var p:planes) {
                boolean volume=p.kind()==ExplosionScene.Kind.GROUND || p.kind()==ExplosionScene.Kind.CLOUD;
                if (volume) RenderSystem.disableDepthTest();
                vector("Center",p.center().subtract(eye)); vector("Across",p.across()); vector("Up",p.up());
                shader.getUniform("Pass").set((float)p.kind().ordinal(),(float)p.clock(),(float)p.progress(),(float)p.seed());
                boolean flash=p.kind()==ExplosionScene.Kind.NEGATIVE || p.kind()==ExplosionScene.Kind.CROSS
                        || p.kind()==ExplosionScene.Kind.WAVE && p.seed()==0;
                shader.getUniform("Alpha").set((float)p.alpha()*(flash ? .10f+.90f*effects : 1f));
                shader.apply();
                if (p.kind()==ExplosionScene.Kind.FRAGMENTS)
                    GL31.glDrawArraysInstanced(GL11.GL_TRIANGLE_FAN,0,4,ExplosionScene.FRAGMENTS*4);
                else quad.draw();
                if (volume) RenderSystem.enableDepthTest();
            }
            if (lens!=null && effects>0) refract(lens,eye,effects);
        } finally {
            shader.clear(); VertexBuffer.unbind(); RenderSystem.depthMask(write);
            RenderSystem.blendFuncSeparate(sr,dr,sa,da);
            if (!blend) RenderSystem.disableBlend();
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            if (cull) RenderSystem.enableCull();
        }
    }
    @SubscribeEvent public static void whiteout(RenderGuiEvent.Pre e) {
        var game=Minecraft.getInstance();
        if (game.level==null || game.screen!=null) return;
        var camera=game.gameRenderer.getMainCamera();
        for (var c:ExplosionCast.visible(game.level)) {
            if (c.stage()!=ExplosionCast.Stage.RELEASE) continue;
            double frame=(game.level.getGameTime()+e.getPartialTick().getGameTimeDeltaPartialTick(false)-c.changed()-ExplosionCast.POINT)*1.5;
            if (frame<11 || frame>=13) continue;
            Vec3 toward=c.target().add(0,ExplosionScene.SPARK_HEIGHT,0).subtract(camera.getPosition()).normalize();
            var look=camera.getLookVector();
            double facing=toward.x*look.x+toward.y*look.y+toward.z*look.z;
            int alpha=(int)(102*ExplosionScene.ease((facing-.55)/.4)*game.options.screenEffectScale().get());
            if (alpha>0) e.getGuiGraphics().fill(0,0,e.getGuiGraphics().guiWidth(),e.getGuiGraphics().guiHeight(),alpha<<24|0xfffbff);
        }
    }
}
