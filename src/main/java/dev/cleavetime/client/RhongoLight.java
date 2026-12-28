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
import dev.cleavetime.rhongo.RhongoSignal;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

/** Scene light follows terrain depth. The shorter second exposure lights the
 * local player's actual hand, after its depth clear but before GUI lettering. */
@EventBusSubscriber(modid=CleaveTime.ID, value=Dist.CLIENT)
public final class RhongoLight {
    private static final ResourceLocation NOISE=CleaveTime.id("textures/effect/ea_cloud_noise.png");
    private static final ResourceLocation SKY=CleaveTime.id("textures/effect/rhongo_sky.png");
    private static ShaderInstance field;
    private static TextureTarget scene;
    private static RhongoExposure hand;
    // The flash stops owning the player after 100 ticks. A single residual
    // dust layer may settle for another 51 without extending the cooldown.
    private static RhongoSignal fallout;
    private static net.minecraft.world.level.Level ashLevel;
    private RhongoLight() {}

    // Vanilla FANCY clouds write depth before they draw colour. Open the same hole
    // in both passes, with the existing cloud material. Blocks, rain and the player's
    // cloud settings remain untouched. Earlier rift masks keep their own slots.
    static int cloudOpenings(net.minecraft.world.level.Level level,Vec3 eye,float partial,float[] slots,int count) {
        for (var s:RhongoSignal.active(level)) {
            if (count>=slots.length/4) break;
            boolean lock=s.phase()==RhongoSignal.Phase.LOCK && s.unsealed();
            if ((!s.noble() && !lock) || s.base()==null || s.height()<48) continue;
            Vec3 offset=Vec3.atBottomCenterOf(s.base().above()).subtract(eye);
            double distance=offset.length();
            if (distance>=640) continue;
            double t=s.effectAge((level.getGameTime()-s.started())+(double)partial);
            double cover=lock ? RhongoStance.ease((t+1)/7.) :
                    s.phase()==RhongoSignal.Phase.FLASH ? 1-RhongoStance.ease((t-34)/54.) : 1;
            cover*=1-RhongoStance.ease((distance-490)/150);
            if (cover<=.002) continue;
            // A negative weight selects the lance footprint in *only* the cloud
            // pass. Centre it on the storm, not the camera, so circling it cannot
            // drag a hole through the native deck. The rim shrinks under a roof.
            double deck=RhongoSignal.cloudBase(s.skyLimit());
            slots[4*count]=(float)offset.x;
            slots[4*count+1]=(float)Math.min(890,deck*2.17);
            slots[4*count+2]=(float)(offset.z-.193*deck);
            slots[4*count+3]=(float)-cover;
            count++;
        }
        return count;
    }

    @EventBusSubscriber(modid=CleaveTime.ID, value=Dist.CLIENT, bus=EventBusSubscriber.Bus.MOD)
    public static final class Programs {
        @SubscribeEvent public static void register(RegisterShadersEvent event) throws IOException {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),CleaveTime.id("rhongo_radiance"),
                    DefaultVertexFormat.POSITION),p->field=p);
        }
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        RhongoGrit.clear();
        fallout=null; ashLevel=null;
        RhongoRemesh.clear();
        hand=null;
        RhongoExposure.takeHand();
        if (scene!=null) { scene.destroyBuffers(); scene=null; }
    }

    @SubscribeEvent public static void dust(ClientTickEvent.Post event) {
        var game=Minecraft.getInstance();
        RhongoGrit.tick(game);
        RhongoRemesh.update(game);
        if (!skyRequested && game.level!=null) prepareSky(game);
    }

    private static boolean skyRequested;
    private static void prepareSky(Minecraft game) {
        // Decode the 4K sheet while the lance is still in hand. The manager
        // owns both the upload and subsequent resource reloads.
        for (var s:RhongoSignal.active(game.level)) {
            boolean early=s.phase()==RhongoSignal.Phase.MANIFEST && game.level.getGameTime()-s.started()<8;
            if (!early && s.phase()!=RhongoSignal.Phase.PROJECT && s.phase()!=RhongoSignal.Phase.IDLE) continue;
            skyRequested=true;
            game.getTextureManager().preload(SKY,net.minecraft.Util.backgroundExecutor());
            break;
        }
    }

    @SubscribeEvent public static void draw(RenderLevelStageEvent e) {
        // Use the camera matrix installed by the entity pass and write depth before weather. The
        // later radiance pass then samples the same rocks as the player's eye.
        if (e.getStage()==RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            RhongoRemesh.draw(Minecraft.getInstance(),e.getPoseStack().last().pose(),
                    e.getCamera().getPosition(),e.getFrustum());
            return;
        }
        if (e.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        RhongoRemesh.frameEnd();
        RhongoExposure.takeHand();
        RhongoExposure.worldToHand=Math.abs(e.getProjectionMatrix().m11())*Math.tan(Math.toRadians(35));
        hand=null;
        var game=Minecraft.getInstance();
        if (game.level==null || game.player==null || field==null || game.options.screenEffectScale().get()<=.001) return;
        float partial=e.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 eye=e.getCamera().getPosition();
        double now=game.level.getGameTime()+(double)partial;
        boolean local=game.getCameraEntity()==game.player && game.options.getCameraType().isFirstPerson();
        if(ashLevel!=game.level) { fallout=null; ashLevel=game.level; }
        if(fallout!=null && now-fallout.started()>=(fallout.noble()?166:54)) fallout=null;
        RhongoExposure active=null;
        double best=0;
        for (var s:RhongoSignal.active(game.level)) {
            if (s.phase()==RhongoSignal.Phase.IDLE && s.contact()==null) continue;
            boolean owner=local && s.actor()==game.player.getId();
            var target=s.base()==null?null:Vec3.atBottomCenterOf(s.base().above()).subtract(eye);
            var actor=game.level.getEntity(s.actor()) instanceof LivingEntity caster ? caster : null;
            var swing=s.phase()==RhongoSignal.Phase.IDLE?RhongoSignal.motion(game.level,s.actor()):null;
            var f=RhongoExposure.sample(s,swing,now-s.started(),actor,eye,target,partial,owner);
            if (f==null) continue;
            if (f.handLight()) hand=f;
            if (s.phase()==RhongoSignal.Phase.FLASH && f.radius()>8
                    && (fallout==null || s.started()>=fallout.started())) fallout=s;
            // Never multiply fullscreen passes by the number of simultaneous casts.
            double score=owner?2:f.weight()/(1+.016*f.source().length());
            if (f.kind()>=RhongoExposure.HIT) score*=.26;
            if(score>best){ active=f; best=score; }
        }
        // A new cast or a contact effect takes priority. No new packets,
        // chunk request, forced chunk rebuild or second fullscreen pass.
        if (active==null && fallout!=null) {
            var p=Vec3.atBottomCenterOf(fallout.base().above()).subtract(eye);
            active=RhongoExposure.sample(fallout,null,now-fallout.started(),null,eye,p,partial,false);
        }
        if (active==null) return;
        var clip=e.getProjectionMatrix().mul(e.getModelViewMatrix(),new Matrix4f());
        shade(game,active,clip,null);
    }

    @SubscribeEvent public static void exposeHand(RenderGuiEvent.Pre event) {
        var game=Minecraft.getInstance();
        var current=hand;
        var grip=RhongoExposure.takeHand();
        hand=null;
        if (current==null || grip==null || game.level==null || game.player==null || field==null
                || game.getCameraEntity()!=game.player || !game.options.getCameraType().isFirstPerson()) return;
        shade(game,current,new Matrix4f(),grip);
    }

    private static void ensure(RenderTarget main) {
        if (scene == null || scene.isStencilEnabled() != main.isStencilEnabled()) {
            if(scene!=null) scene.destroyBuffers();
            scene = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
            if (main.isStencilEnabled()) scene.enableStencil();
            scene.setFilterMode(GL11.GL_LINEAR);
        } else if (scene.width!=main.width || scene.height!=main.height) {
            scene.resize(main.width,main.height,Minecraft.ON_OSX);
            scene.setFilterMode(GL11.GL_LINEAR);
        }
    }

    private static boolean attached(int slot,int id) {
        return id>0 && GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER,slot,
                GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE)==GL11.GL_TEXTURE
                && GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER,slot,
                GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME)==id;
    }

    private static void shade(Minecraft game,RhongoExposure f,Matrix4f clip,RhongoExposure.Hand grip) {
        var main=game.getMainRenderTarget();
        double factor=game.options.screenEffectScale().get()*f.weight();
        if (factor<=.001 || main.width<2 || main.height<2 || main.frameBufferId<=0
                || GL11.glIsEnabled(GL11.GL_SCISSOR_TEST) || GL11.glGetInteger(GL13.GL_SAMPLE_BUFFERS)!=0
                || GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)!=main.frameBufferId
                || !attached(GL30.GL_COLOR_ATTACHMENT0,main.getColorTextureId())
                || !attached(GL30.GL_DEPTH_ATTACHMENT,main.getDepthTextureId())) return;
        boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST), mask=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        boolean blend=GL11.glIsEnabled(GL11.GL_BLEND),cull=GL11.glIsEnabled(GL11.GL_CULL_FACE);
        int col=RenderSystem.getShaderTexture(0),dep=RenderSystem.getShaderTexture(1),grain=RenderSystem.getShaderTexture(2);
        int read=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        var previous=RenderSystem.getShader();
        try {
            ensure(main);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,main.frameBufferId);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,scene.frameBufferId);
            GL30.glBlitFramebuffer(0,0,main.width,main.height,0,0,main.width,main.height,
                    grip==null ? GL11.GL_COLOR_BUFFER_BIT|GL11.GL_DEPTH_BUFFER_BIT : GL11.GL_COLOR_BUFFER_BIT,GL11.GL_NEAREST);
            main.bindWrite(true);
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.disableBlend();RenderSystem.disableCull();
            RenderSystem.setShader(()->field);
            RenderSystem.setShaderTexture(0,scene.getColorTextureId());
            RenderSystem.setShaderTexture(1,scene.getDepthTextureId());
            RenderSystem.setShaderTexture(2,NOISE);
            field.getUniform("ClipToWorld").set(clip.invert(new Matrix4f()));
            field.getUniform("WorldToClip").set(clip);
            field.getUniform("Kind").set(f.kind());
            field.getUniform("Dimensions").set((float)f.radius(),(float)f.width(),(float)f.clock(),0f);
            field.getUniform("Motion").set((float)f.time(),(float)f.scale(),(float)factor,grip!=null?2f:f.owner()?1f:0f);
            Vec3 p=grip==null?f.source():grip.grip();
            Vec3 q=grip==null?f.end():grip.tip();
            field.getUniform("Origin").set((float)p.x,(float)p.y,(float)p.z);
            field.getUniform("End").set((float)q.x,(float)q.y,(float)q.z);
            var b=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION);
            b.addVertex(-1,-1,0);b.addVertex(1,-1,0);b.addVertex(1,1,0);b.addVertex(-1,1,0);
            BufferUploader.drawWithShader(b.buildOrThrow());
        } finally {
            main.bindWrite(true);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,read);
            RenderSystem.setShaderTexture(0,col);RenderSystem.setShaderTexture(1,dep);RenderSystem.setShaderTexture(2,grain);
            RenderSystem.setShader(()->previous);RenderSystem.depthMask(mask);
            if(depth)RenderSystem.enableDepthTest();else RenderSystem.disableDepthTest();
            if(cull)RenderSystem.enableCull();else RenderSystem.disableCull();
            if(blend)RenderSystem.enableBlend();else RenderSystem.disableBlend();
        }
    }
}
