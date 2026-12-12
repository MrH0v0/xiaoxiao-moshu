package dev.cleavetime.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

@EventBusSubscriber(modid="cleavetime",value=Dist.CLIENT)
public final class CasterImpact {
    private static final ResourceLocation EFFECT = ResourceLocation.fromNamespaceAndPath("cleavetime","shaders/post/impact.json");
    private static final int INK_MS = 76;
    private static final int SHAKE_MS = 150;
    private static ClientLevel owner;
    private static Vec3 start, end, contact;
    private static long presented = -1;
    private static int holdMillis;
    private static float ax, ay, bx, by;
    private static boolean contactSubmitted, revealSubmitted, revealed;
    private static boolean monochrome, shaken, sky;
    private static PostChain chain;
    private static RenderTarget target;
    private static RenderTarget heldInk;
    private static boolean unavailable;
    private static int width,height;

    private CasterImpact() {}

    static void strike(Vec3 a, Vec3 b, Vec3 hit, boolean finalCut) {
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null || mc.screen!=null || mc.getOverlay()!=null || !mc.isWindowActive())return;
        owner=mc.level;
        sky=finalCut;
        start=a;
        end=b;
        contact=hit;
        presented=-1;
        // In F5 the character is between the camera and the cut. Leave occlusion to world depth.
        boolean inBodyView=sky && !mc.options.getCameraType().isFirstPerson();
        holdMillis=unavailable || inBodyView?0:Math.round((sky?60:INK_MS)*mc.options.screenEffectScale().get().floatValue());
        heldInk=null;
        ax=ay=bx=by=0;
        contactSubmitted=revealSubmitted=revealed=false;
    }

    public static boolean renderedMonochromeFrame() { return monochrome; }
    public static boolean renderedShakeFrame() { return shaken; }

    static boolean waitingForReveal() { return owner!=null && !revealed; }

    static boolean awaitingColor(long now) {
        return owner!=null && !revealed && (presented<0 || now-presented<holdMillis);
    }

    static boolean isHoldingContact(Vec3 hit,long now) {
        return awaitingColor(now) && contact.equals(hit);
    }

    // AFTER_PARTICLES has flushed the actual blade tip. The hand is drawn next in this same frame.
    static void contactDrawn(Vec3 hit) {
        if(owner==null || contactSubmitted || !contact.equals(hit))return;
        contactSubmitted=true;
        StaffControls.onCleaveContact();
    }

    static void revealDrawn(Vec3 hit) {
        if(contactSubmitted && contact.equals(hit))revealSubmitted=true;
    }

    private static boolean active(Minecraft mc) {
        if(owner==null)return false;
        if(owner!=mc.level || mc.screen!=null || mc.getOverlay()!=null || !mc.isWindowActive()
                || (revealed && Util.getMillis()-presented>=(sky?520:holdMillis+SHAKE_MS))) {
            owner=null;
            heldInk=null;
            return false;
        }
        return true;
    }

    @SubscribeEvent public static void beginFrame(RenderFrameEvent.Pre event) {
        monochrome=false;
        shaken=false;
        active(Minecraft.getInstance());
    }

    @SubscribeEvent public static void project(RenderLevelStageEvent event) {
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_SKY || (!sky && presented>=0) || !active(Minecraft.getInstance()))return;
        if(sky)ax=ay=bx=by=0;
        Vec3 eye=event.getCamera().getPosition();
        Vector4f a=projectPoint(start.subtract(eye),event);
        Vector4f b=projectPoint(end.subtract(eye),event);
        // Clip in homogeneous coordinates: a stroke crossing the screen may have neither
        // endpoint on-screen, and an endpoint behind the camera cannot be divided by w.
        float[] interval={0,1};
        if(!clipPlane(a.w-0.001f,b.w-0.001f,interval)
                || !clipPlane(a.w+a.x,b.w+b.x,interval) || !clipPlane(a.w-a.x,b.w-b.x,interval)
                || !clipPlane(a.w+a.y,b.w+b.y,interval) || !clipPlane(a.w-a.y,b.w-b.y,interval))return;
        Vector4f clippedA=new Vector4f(a).lerp(b,interval[0]);
        Vector4f clippedB=new Vector4f(a).lerp(b,interval[1]);
        ax=.5f+.5f*clippedA.x/clippedA.w; ay=.5f+.5f*clippedA.y/clippedA.w;
        bx=.5f+.5f*clippedB.x/clippedB.w; by=.5f+.5f*clippedB.y/clippedB.w;
    }

    private static boolean clipPlane(float a,float b,float[] interval) {
        if(a<0 && b<0)return false;
        if(a<0)interval[0]=Math.max(interval[0],a/(a-b));
        else if(b<0)interval[1]=Math.min(interval[1],a/(a-b));
        return interval[0]<=interval[1];
    }

    private static Vector4f projectPoint(Vec3 position,RenderLevelStageEvent event) {
        Vector4f v=new Vector4f((float)position.x,(float)position.y,(float)position.z,1);
        event.getModelViewMatrix().transform(v);
        return event.getProjectionMatrix().transform(v);
    }

    static float recoil(double t,float power) {
        if(t<=0 || t>=1)return 0;
        return (float)(Math.sin(t*Math.PI*2)*(1-t)*(1-t))*power;
    }

    @SubscribeEvent public static void camera(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc=Minecraft.getInstance();
        if(!active(mc) || presented<0)return;
        double t=(Util.getMillis()-presented-holdMillis)/(double)SHAKE_MS;
        if(t<=0 || t>=1)return;
        float power=mc.options.damageTiltStrength().get().floatValue();
        if(power<=0)return;
        double dx=(bx-ax)*mc.getWindow().getWidth(),dy=(by-ay)*mc.getWindow().getHeight();
        double length=Math.max(1,Math.hypot(dx,dy));
        float kick=recoil(t,power)*(sky?1.65f:1f);
        event.setYaw(event.getYaw()+kick*(float)(dx/length)*2.4f);
        event.setPitch(event.getPitch()-kick*(float)(dy/length)*2.4f);
        event.setRoll(event.getRoll()+kick*(float)(dx/length)*1.5f);
        shaken=true;
    }

    // Invoked in GameRenderer after its world post chain and before the GUI projection is installed.
    public static void afterWorld(DeltaTracker timer) {
        Minecraft mc=Minecraft.getInstance();
        if(active(mc) && contactSubmitted) presentImpact(mc,timer);
        if(!monochrome && mc.screen==null && mc.getOverlay()==null && StaffControls.available(mc))
            StaffControls.onCleaveWorldFrame(waitingForReveal());
    }

    private static void presentImpact(Minecraft mc,DeltaTracker timer) {
        if(presented>=0 && Util.getMillis()-presented>=holdMillis) {
            // The deadline may fall between drawing the blade and this post pass.
            // End the filter on time, but wait for the outgoing edge before reporting the reveal.
            if(revealSubmitted && !revealed) {
                revealed=true;
                heldInk=null;
                StaffControls.onCleaveRevealed();
            }
            if(!sky || holdMillis==0 || unavailable)return;
        }
        float scale=mc.options.screenEffectScale().get().floatValue();
        if(holdMillis==0 || unavailable) {
            presented=Util.getMillis();
            return;
        }
        RenderTarget main=mc.getMainRenderTarget();
        boolean blend=GL11.glIsEnabled(GL11.GL_BLEND),depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        try {
            if(chain==null || target!=main) {
                releaseChain();
                chain=new PostChain(mc.getTextureManager(),mc.getResourceManager(),main,EFFECT);
                target=main;
            }
            if(width!=main.width || height!=main.height) {
                chain.resize(main.width,main.height);
                heldInk=null;
                width=main.width;
                height=main.height;
            }
            if(sky || heldInk==null) {
                float elapsed=presented<0?0:(Util.getMillis()-presented)*.001f;
                chain.setUniform("SkyTime",sky?elapsed:-1f);
                if(sky) {
                    chain.setUniform("CutAX",ax); chain.setUniform("CutAY",ay);
                    chain.setUniform("CutBX",bx); chain.setUniform("CutBY",by);
                }
                chain.setUniform("Strength",scale);
                RenderSystem.disableBlend();
                RenderSystem.disableDepthTest();
                chain.process(timer.getGameTimeDeltaTicks());
                heldInk=chain.getTempTarget("cleave_ink");
            }
            // Copy the same world-only color attachment on every ink frame. HUD and input stay live.
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,heldInk.frameBufferId);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,main.frameBufferId);
            GlStateManager._glBlitFrameBuffer(0,0,width,height,0,0,width,height,GL11.GL_COLOR_BUFFER_BIT,GL11.GL_NEAREST);
            monochrome=!sky || !revealed;
        } catch(Exception ex) {
            releaseChain();
            unavailable=true;
            holdMillis=0;
            LogUtils.getLogger().warn("Cannot render cleave impact post effect",ex);
        } finally {
            main.bindWrite(true);
            RenderSystem.defaultBlendFunc();
            if(blend)RenderSystem.enableBlend();else RenderSystem.disableBlend();
            if(depth)RenderSystem.enableDepthTest();else RenderSystem.disableDepthTest();
            if(presented<0)presented=Util.getMillis();
        }
    }

    private static void releaseChain() {
        heldInk=null;
        if(chain!=null)chain.close();
        chain=null;
        target=null;
        width=height=0;
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        owner=null;
        releaseChain();
        RewindExposure.reset();
    }

    @EventBusSubscriber(modid="cleavetime",value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
    public static final class Resources {
        @SubscribeEvent public static void reload(RegisterClientReloadListenersEvent event) {
            event.registerReloadListener((ResourceManagerReloadListener) manager->{
                releaseChain();
                RewindExposure.reset();
                unavailable=false;
                owner=null;
            });
        }
    }
}

