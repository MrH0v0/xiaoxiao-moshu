package dev.cleavetime.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.ea.EaCast;
import dev.cleavetime.ea.EaImpact;
import dev.cleavetime.ea.EaDischargeWind;
import dev.cleavetime.ea.EaSignal;
import dev.cleavetime.sword.SwordTremor;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** One held ignition drawing, then a local light response on the first struck surface. */
@EventBusSubscriber(modid=CleaveTime.ID,value=Dist.CLIENT)
public final class EaImpactBurst {
    private record Cue(Object event, float x, float y, float radius, boolean contact, float axisX, float axisY, float seconds, float faceOn) {}
    private static Cue cue;
    private static final java.util.Map<EaImpact,Double> shown=new java.util.IdentityHashMap<>();
    private static ClientLevel world;
    private static PostChain chain;
    private static RenderTarget target;
    private static int width,height;
    private static boolean unavailable;

    @SubscribeEvent public static void discharge(ViewportEvent.ComputeCameraAngles event) {
        var game = Minecraft.getInstance();
        if (game.level == null || event.getCamera().getEntity() == null) return;
        var releases = EaSignal.releases(game.level);
        double preference = game.options.damageTiltStrength().get();
        if (releases.isEmpty() || preference <= 0) return;
        float partial = (float)event.getPartialTick();
        double now = game.level.getGameTime() + (double)partial;
        Vec3 eye = event.getCamera().getPosition(), sum = Vec3.ZERO;
        for (var wave : releases) {
            sum = sum.add(EaDischargeWind.angles(now-wave.started()-EaCast.IGNITION_TICKS,
                    wave.source(game.level,partial),wave.target(),eye,wave.power(),wave.actor()));
        }
        var angles = SwordTremor.limit(sum,preference);
        event.setPitch(event.getPitch()+(float)angles.x);
        event.setYaw(event.getYaw()+(float)angles.y);
        event.setRoll(event.getRoll()+(float)angles.z);
    }

    @SubscribeEvent public static void locate(RenderLevelStageEvent event) {
        if (event.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        Minecraft mc=Minecraft.getInstance();
        cue=null;
        if (world!=mc.level) { reset(); world=mc.level; }
        if (world==null || unavailable || mc.options.screenEffectScale().get()<=0 || mc.screen!=null) return;
        float partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now=world.getGameTime()+(double)partial;
        if (chain==null && mc.player!=null) {
            var hold=EaSignal.held(world,mc.player.getId());
            if (hold!=null && now-hold.started()>=hold.readyTicks()-26) prepare(mc);
        }
        for (var wave:EaSignal.releases(world)) {
            double age=now-wave.started()-EaCast.IGNITION_TICKS;
            if (age<0 && age>=-EaCast.IGNITION_TICKS && chain==null) prepare(mc);
            if (age<0 || age>7.2) continue;
            select(event,wave,EaColumn.mouth(wave,world,partial).add(wave.direction().scale(.55)),wave.direction(),false,age);
        }
        var impacts=EaSignal.impacts(world);
        shown.keySet().retainAll(impacts);
        for(var hit:impacts) {
            double age=now-hit.started();
            if (hit.firstContact() && !hit.airBurst() && age>=0 && age<=14.
                    && (!shown.containsKey(hit) ? age<=8. : now-shown.get(hit)<=6.4))
                select(event,hit,Vec3.atCenterOf(hit.source()).add(0,.62,0),
                        new Vec3(Math.cos(hit.heading()),0,Math.sin(hit.heading())),true,age);
        }
    }

    private static void select(RenderLevelStageEvent event,Object key,Vec3 p,Vec3 direction,boolean contact,double age) {
        Vec3 eye=event.getCamera().getPosition(), delta=p.subtract(eye);
        double distance=delta.length();
        double gain=key instanceof EaImpact hit ? EaCast.overdrive(hit.power())
                : key instanceof EaSignal wave ? EaCast.overdrive(wave.power()) : 0;
        if (distance>165+140*gain) return;
        var clip=new Vector4f((float)delta.x,(float)delta.y,(float)delta.z,1);
        event.getModelViewMatrix().transform(clip);
        event.getProjectionMatrix().transform(clip);
        if(clip.w<=.02 || Math.abs(clip.x)>clip.w*1.03 || Math.abs(clip.y)>clip.w*1.03) return;
        if(distance>2) {
            var obstruction=world.clip(new ClipContext(eye,p,ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,event.getCamera().getEntity()));
            if(obstruction.getType()!=HitResult.Type.MISS && eye.distanceTo(obstruction.getLocation())<distance-1.7) return;
        }
        float radius=(float)Math.clamp((contact?13.+16*gain:15.+15*gain)/Math.max(3,distance),.075,contact?.58:1.08);
        // Ignition owns the first drawing. The impact gets its own local exposure
        // on the first drawable frame, never backdated to a late network tick.
        if(cue!=null && (contact && !cue.contact || radius<cue.radius)) return;
        // Differential of the perspective divide. This also works if the near end
        // of a downward shot is just behind the camera.
        var tangent=new Vector4f((float)direction.x,(float)direction.y,(float)direction.z,0);
        event.getModelViewMatrix().transform(tangent);
        event.getProjectionMatrix().transform(tangent);
        float aspect=Math.abs(event.getProjectionMatrix().m11()/event.getProjectionMatrix().m00());
        float x=(tangent.x*clip.w-clip.x*tangent.w)*aspect, y=tangent.y*clip.w-clip.y*tangent.w;
        float norm=(float)Math.hypot(x,y);
        // Only an observer looking into the spinning end sees its full iris.
        // A distant or oblique view reads the ignition in the lit jet itself.
        float faceOn=0;
        if (key instanceof EaSignal wave) {
            var camera=event.getCamera();
            boolean caster=camera.getEntity()!=null && camera.getEntity().getId()==wave.actor()
                    && !camera.isDetached() && distance<5;
            double facing=Math.abs(direction.dot(delta.normalize()));
            faceOn=caster ? 1 : (float)(EaCasterClouds.smooth((facing-.81)/.168)
                    *(1-EaCasterClouds.smooth((distance-7)/23.)));
        }
        cue=new Cue(key,.5f+.5f*clip.x/clip.w,.5f+.5f*clip.y/clip.w,radius,contact,
                norm>.008f*clip.w ? x/norm : 1, norm>.008f*clip.w ? y/norm : 0,(float)(age*.05),faceOn);
    }

    static void alignMuzzle(EaSignal wave,Vec3 topOriginScreen) {
        if(cue!=null && cue.event==wave)
            cue=new Cue(wave,(float)topOriginScreen.x,(float)(1-topOriginScreen.y),cue.radius,false,cue.axisX,cue.axisY,cue.seconds,cue.faceOn);
    }

    public static void afterHand(DeltaTracker timer) {
        if(cue==null) return;
        Minecraft mc=Minecraft.getInstance();
        if(world!=mc.level || mc.screen!=null || mc.getOverlay()!=null || unavailable) return;
        float strength=mc.options.screenEffectScale().get().floatValue();
        if(strength<=0) return;
        RenderTarget main=mc.getMainRenderTarget();
        boolean blend=GL11.glIsEnabled(GL11.GL_BLEND), depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        try {
            if(!prepare(mc)) return;
            chain.setUniform("StrikeX",cue.x);chain.setUniform("StrikeY",cue.y);
            chain.setUniform("FaceOn",cue.faceOn);
            chain.setUniform("Radius",cue.radius);chain.setUniform("Contact",cue.contact?1f:0f);
            chain.setUniform("AxisX",cue.axisX);chain.setUniform("AxisY",cue.axisY);
            float seconds=cue.seconds;
            if (cue.event instanceof EaImpact hit) {
                double now=world.getGameTime()+timer.getGameTimeDeltaPartialTick(false);
                seconds=(float)(Math.max(0,now-shown.computeIfAbsent(hit,k->now))*.05);
            }
            chain.setUniform("Age",seconds);chain.setUniform("Strength",strength);
            RenderSystem.disableDepthTest();RenderSystem.disableBlend();
            chain.process(timer.getGameTimeDeltaTicks());
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,chain.getTempTarget("ea_ink").frameBufferId);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,main.frameBufferId);
            GlStateManager._glBlitFrameBuffer(0,0,width,height,0,0,width,height,GL11.GL_COLOR_BUFFER_BIT,GL11.GL_NEAREST);
        } catch(Exception e) {
            failed(e);
        } finally {
            main.bindWrite(true);
            if(depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            if(blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
        }
    }

    private static boolean prepare(Minecraft mc) {
        if(unavailable) return false;
        RenderTarget main=mc.getMainRenderTarget();
        try {
            if(chain==null || target!=main) {
                if(chain!=null) chain.close();
                chain=new PostChain(mc.getTextureManager(),mc.getResourceManager(),main,CleaveTime.id("shaders/post/ea_burst.json"));
                target=main; width=height=0;
            }
            if(width!=main.width || height!=main.height) {
                width=main.width; height=main.height; chain.resize(width,height);
            }
            return true;
        } catch(Exception e) {
            failed(e);
            return false;
        } finally {
            main.bindWrite(true);
        }
    }

    private static void failed(Exception e) {
        if(chain!=null) chain.close();
        chain=null;target=null;cue=null;unavailable=true;
        LogUtils.getLogger().warn("EA impact frames unavailable",e);
    }

    private static void reset() {
        if(chain!=null) chain.close();
        chain=null;target=null;world=null;cue=null;unavailable=false;shown.clear();
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { reset(); }
    @EventBusSubscriber(modid=CleaveTime.ID,value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
    public static final class Resources {
        @SubscribeEvent public static void reload(RegisterClientReloadListenersEvent event) {
            event.registerReloadListener((ResourceManagerReloadListener) manager->reset());
        }
    }
}
