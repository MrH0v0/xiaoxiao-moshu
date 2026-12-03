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
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

/** Integrates light and smoke inside world-space bounds up to the first visible surface.
 * The full-resolution terrain/depth snapshot is shared by all swords in a frame. */
@EventBusSubscriber(modid=CleaveTime.ID, value=Dist.CLIENT)
public final class SwordAtmosphere {
    static final int BLADE=0, PATH=1, LANDING=2, GATHER=3, CUT=4, WAKE_LIGHT=5;
    private static final ResourceLocation FLOW=CleaveTime.id("textures/effect/sword_currents.png");
    private record Volume(int kind, boolean dark, Vec3 root, Vec3 axis, Vec3 across,
                          double length, double age, double clock, double power, double distance, double scale) {}
    private static final List<Volume> volumes=new ArrayList<>();
    private record Flare(Vec3 source,double age,double strength) {}
    private static final List<Flare> flares=new ArrayList<>();
    private static final float[] CLEAR={0,0,0,0};
    private static ShaderInstance material, print, glare, strikePrint;
    private record Stroke(Vec3 source,Vec3 axis,Vec3 caster,double tick,float strength,boolean dark,boolean eyes) {}
    private record ScreenStroke(Stroke strike,float x,float y,float depth,float dx,float dy,org.joml.Vector4f caster) {}
    private static Stroke stroke;
    private static ScreenStroke afterHand;
    private static TextureTarget scene, light;
    private static ClientLevel frameLevel;
    private static double blackBeat, whiteBeat;
    private static boolean breakthrough;
    private static Vec3 beatSource=Vec3.ZERO;
    private static double beatIntensity;
    private SwordAtmosphere() {}

    @EventBusSubscriber(modid=CleaveTime.ID, value=Dist.CLIENT, bus=EventBusSubscriber.Bus.MOD)
    public static final class Programs {
        @SubscribeEvent public static void register(RegisterShadersEvent event) throws IOException {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),CleaveTime.id("sword_volume"),
                    DefaultVertexFormat.POSITION),p->material=p);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),CleaveTime.id("sword_print"),
                    DefaultVertexFormat.POSITION),p->print=p);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),CleaveTime.id("sword_glare"),
                    DefaultVertexFormat.POSITION),p->glare=p);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),CleaveTime.id("sword_strike"),
                    DefaultVertexFormat.POSITION),p->strikePrint=p);
        }
    }
    static boolean available() { return material!=null && print!=null; }
    static void begin(ClientLevel level) {
        frameLevel=level;volumes.clear();flares.clear();blackBeat=whiteBeat=beatIntensity=0;
        stroke=null;afterHand=null;
    }
    static void stroke(Vec3 source,Vec3 axis,Vec3 caster,double tick,boolean dark,boolean eyes) {
        double distance=source.length();
        double visibility=eyes?1:1-RitualFrame.smooth((distance-16)/(dark?37:64));
        if(visibility<.005)return;
        var camera=Minecraft.getInstance().gameRenderer.getMainCamera();
        if(!eyes && source.dot(new Vec3(camera.getLookVector()))<=0)return;
        if(stroke==null || eyes || (!stroke.eyes && visibility>stroke.strength))
            stroke=new Stroke(source,axis,caster,tick,(float)visibility,dark,eyes);
    }
    static boolean flare(Vec3 source,double age,double strength) {
        if(!available() || glare==null)return false;
        flares.add(new Flare(source,age,strength));
        return true;
    }
    static void add(int kind, boolean dark, Vec3 origin, Vec3 axis, Vec3 across, double length,
                    double age, double clock, double power, double distance, double scale) {
        if(available() && power>.001 && origin.lengthSqr()<640*640)
            volumes.add(new Volume(kind,dark,origin,axis,across,length,age,clock,power,distance,scale));
    }
    static void impact(Vec3 source, double elapsed, boolean dark, boolean breach) {
        if(elapsed < -1.1 || elapsed>2.3)return;
        var camera=Minecraft.getInstance().gameRenderer.getMainCamera();
        double distance=source.length();
        double facing=source.dot(new Vec3(camera.getLookVector()))/Math.max(.001,distance);
        double view=distance<5?1:RitualFrame.smooth((facing-.36)/.42)*(1-RitualFrame.smooth((distance-70)/95));
        double darken=RitualFrame.smooth((elapsed+1.05)/.47)*(1-RitualFrame.smooth((elapsed+.23)/.28));
        double lightUp=RitualFrame.smooth((elapsed+.03)/.27)*(1-RitualFrame.smooth((elapsed-.46)/1.55));
        double strength=view*(dark?1:.89);
        double peak=strength*Math.max(darken,lightUp);
        if(peak>beatIntensity){
            beatIntensity=peak;
            beatSource=source;
            breakthrough=breach;
            blackBeat=strength*darken;
            whiteBeat=strength*lightUp;
        }
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e) {
        begin(null);
        if(scene!=null){scene.destroyBuffers();scene=null;}
        if(light!=null){light.destroyBuffers();light=null;}
    }
    private static void targets(RenderTarget main) {
        if(scene==null || scene.isStencilEnabled()!=main.isStencilEnabled()){
            if(scene!=null)scene.destroyBuffers();
            scene=new TextureTarget(main.width,main.height,true,Minecraft.ON_OSX);
            if(main.isStencilEnabled())scene.enableStencil();
        } else if(scene.width!=main.width || scene.height!=main.height)scene.resize(main.width,main.height,Minecraft.ON_OSX);
        int width=Math.max(1,(main.width+1)/2),height=Math.max(1,(main.height+1)/2);
        if(light==null || light.width!=width || light.height!=height) {
            if(light!=null)light.destroyBuffers();
            light=new TextureTarget(width,height,false,Minecraft.ON_OSX);
            light.setFilterMode(GL11.GL_LINEAR);
        }
    }
    @SubscribeEvent public static void draw(RenderLevelStageEvent e) {
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL || !available() || (volumes.isEmpty() && flares.isEmpty() && stroke==null)
                || Minecraft.getInstance().level!=frameLevel)return;
        var game=Minecraft.getInstance();
        var main=game.getMainRenderTarget();
        boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST),mask=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        boolean blend=GL11.glIsEnabled(GL11.GL_BLEND),cull=GL11.glIsEnabled(GL11.GL_CULL_FACE);
        int sr=GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB),dr=GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int sa=GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA),da=GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        int tex0=RenderSystem.getShaderTexture(0),tex1=RenderSystem.getShaderTexture(1);
        var previous=RenderSystem.getShader();
        try {
            targets(main);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,main.frameBufferId);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,scene.frameBufferId);
            GL30.glBlitFramebuffer(0,0,main.width,main.height,0,0,main.width,main.height,
                    GL11.GL_COLOR_BUFFER_BIT|GL11.GL_DEPTH_BUFFER_BIT,GL11.GL_NEAREST);
            light.bindWrite(true);
            GL30.glClearBufferfv(GL11.GL_COLOR,0,CLEAR);
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.disableCull();RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA,GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA);
            RenderSystem.setShader(()->material);
            RenderSystem.setShaderTexture(0,scene.getDepthTextureId());RenderSystem.setShaderTexture(1,FLOW);
            Matrix4f clip=e.getProjectionMatrix().mul(e.getModelViewMatrix(),new Matrix4f());
            material.getUniform("ClipToWorld").set(clip.invert(new Matrix4f()));
            for(var v:volumes) {
                material.getUniform("Kind").set(v.kind);
                vec("Origin",v.root);vec("Axis",v.axis);vec("Across",v.across);
                material.getUniform("Params").set((float)v.length,(float)v.age,(float)(v.clock%6144),(float)v.power);
                material.getUniform("Style").set(v.dark?1f:0f,(float)v.distance,(float)v.scale);
                quad();
            }
            main.bindWrite(true);RenderSystem.disableBlend();
            RenderSystem.setShader(()->print);
            RenderSystem.setShaderTexture(0,scene.getColorTextureId());RenderSystem.setShaderTexture(1,light.getColorTextureId());
            int previousDepth=RenderSystem.getShaderTexture(2);
            RenderSystem.setShaderTexture(2,scene.getDepthTextureId());
            print.getUniform("Pixel").set(1f/light.width,1f/light.height);
            float strength=game.options.screenEffectScale().get().floatValue();
            var focus=clip.transform(new org.joml.Vector4f((float)beatSource.x,(float)beatSource.y,(float)beatSource.z,1));
            float x=.5f,y=.51f;
            if(beatSource.lengthSqr()>16 && focus.w>.001f) {
                x=.5f+.5f*focus.x/focus.w;
                y=.5f+.5f*focus.y/focus.w;
            }
            print.getUniform("Focus").set(x,y);
            print.getUniform("Breach").set(breakthrough && beatIntensity>0 && focus.w>0?focus.w:0f);
            print.getUniform("Impact").set((float)blackBeat*strength,(float)whiteBeat*strength);
            try { quad(); }
            finally { RenderSystem.setShaderTexture(2,previousDepth); }
            if(!flares.isEmpty()) {
                // Sample the silhouette at native resolution, after the volume's half-resolution bloom.
                RenderSystem.enableBlend();
                RenderSystem.blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA,GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA);
                RenderSystem.setShader(()->glare);
                RenderSystem.setShaderTexture(0,scene.getDepthTextureId());
                RenderSystem.setShaderTexture(1,FLOW);
                glare.getUniform("Viewport").set((float)main.width,(float)main.height);
                for(Flare f:flares) {
                    Vec3 origin=f.source;
                    var projected=clip.transform(new org.joml.Vector4f((float)origin.x,(float)origin.y,(float)origin.z,1));
                    if(projected.w<=0 || Math.abs(projected.x)>projected.w || Math.abs(projected.y)>projected.w)continue;
                    float emitterDepth=.5f+.5f*projected.z/projected.w;
                    glare.getUniform("Emitter").set(.5f+.5f*projected.x/projected.w,.5f+.5f*projected.y/projected.w,emitterDepth);
                    glare.getUniform("Flash").set((float)f.age,(float)f.strength,(float)origin.length());
                    quad();
                }
            }
            if(stroke!=null && strikePrint!=null && strength>.001f){
                var contact=project(clip,stroke.source);
                if(contact.w>.001f){
                    float sx=contact.x/contact.w,sy=contact.y/contact.w;
                    var tip=project(clip,stroke.source.add(stroke.axis.scale(6.)));
                    float dx=tip.w>.001f?(tip.x/tip.w-sx)*main.width/main.height:0;
                    float dy=tip.w>.001f?tip.y/tip.w-sy:0;
                    var torso=stroke.caster==null?null:project(clip,stroke.caster);
                    var cut=new ScreenStroke(stroke,.5f+.5f*sx,.5f+.5f*sy,.5f+.5f*contact.z/contact.w,dx,dy,torso);
                    if(stroke.eyes && !game.options.hideGui && game.screen==null)afterHand=cut;
                    else drawStroke(main,cut,strength);
                }
            }
        } finally {
            main.bindWrite(true);RenderSystem.setShaderTexture(0,tex0);RenderSystem.setShaderTexture(1,tex1);
            RenderSystem.setShader(()->previous);RenderSystem.depthMask(mask);
            if(depth)RenderSystem.enableDepthTest();else RenderSystem.disableDepthTest();
            if(cull)RenderSystem.enableCull();else RenderSystem.disableCull();
            RenderSystem.blendFuncSeparate(sr,dr,sa,da);
            if(blend)RenderSystem.enableBlend();else RenderSystem.disableBlend();
            volumes.clear();flares.clear();
        }
    }
    private static org.joml.Vector4f project(Matrix4f clip,Vec3 point) {
        return clip.transform(new org.joml.Vector4f((float)point.x,(float)point.y,(float)point.z,1));
    }
    @SubscribeEvent public static void exposeHand(RenderGuiEvent.Pre event) {
        var game=Minecraft.getInstance();
        var cut=afterHand;afterHand=null;
        if(cut!=null && game.level==frameLevel && game.getCameraEntity()==game.player && game.options.getCameraType().isFirstPerson())
            drawStroke(game.getMainRenderTarget(),cut,game.options.screenEffectScale().get().floatValue());
    }
    private static void drawStroke(RenderTarget main,ScreenStroke cut,float scale) {
        if(scale<=.001f)return;
        // In the owner's view this copy includes both hands. Use the world depth saved before
        // the viewmodel depth clear to test visibility when looking on from the bank.
        var previous=RenderSystem.getShader();
        int col=RenderSystem.getShaderTexture(0),dep=RenderSystem.getShaderTexture(1),grain=RenderSystem.getShaderTexture(2);
        boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST),blend=GL11.glIsEnabled(GL11.GL_BLEND);
        boolean cull=GL11.glIsEnabled(GL11.GL_CULL_FACE),mask=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        try {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,main.frameBufferId);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,scene.frameBufferId);
            GL30.glBlitFramebuffer(0,0,main.width,main.height,0,0,main.width,main.height,GL11.GL_COLOR_BUFFER_BIT,GL11.GL_NEAREST);
            main.bindWrite(true);
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.disableCull();RenderSystem.disableBlend();
            RenderSystem.setShader(()->strikePrint);
            RenderSystem.setShaderTexture(0,scene.getColorTextureId());RenderSystem.setShaderTexture(1,scene.getDepthTextureId());
            RenderSystem.setShaderTexture(2,FLOW);
            var s=cut.strike;
            var actor=cut.caster;
            if(actor==null || actor.w<.15f)strikePrint.getUniform("Torso").set(0f,0f,0f,0f);
            else strikePrint.getUniform("Torso").set(.5f+.5f*actor.x/actor.w,.5f+.5f*actor.y/actor.w,
                    .5f+.5f*actor.z/actor.w,actor.w);
            strikePrint.getUniform("Viewport").set((float)main.width,(float)main.height);
            strikePrint.getUniform("Contact").set(cut.x,cut.y,cut.depth,(float)s.source.length());
            strikePrint.getUniform("Direction").set(cut.dx,cut.dy);
            strikePrint.getUniform("Exposure").set((float)s.tick,s.strength*scale,s.eyes?1f:0f,s.dark?1f:0f);
            quad();
        } finally {
            main.bindWrite(true);RenderSystem.setShaderTexture(0,col);RenderSystem.setShaderTexture(1,dep);
            RenderSystem.setShaderTexture(2,grain);
            RenderSystem.setShader(()->previous);RenderSystem.depthMask(mask);
            if(depth)RenderSystem.enableDepthTest();else RenderSystem.disableDepthTest();
            if(blend)RenderSystem.enableBlend();else RenderSystem.disableBlend();
            if(cull)RenderSystem.enableCull();else RenderSystem.disableCull();
        }
    }
    private static void vec(String name,Vec3 p){material.getUniform(name).set((float)p.x,(float)p.y,(float)p.z);}
    private static void quad() {
        var b=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION);
        b.addVertex(-1,-1,0);b.addVertex(1,-1,0);b.addVertex(1,1,0);b.addVertex(-1,1,0);
        BufferUploader.drawWithShader(b.buildOrThrow());
    }
}
