package dev.cleavetime.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.ward.WardFrame;
import dev.cleavetime.ward.WardGeometry;
import dev.cleavetime.ward.WardSurface;
import dev.cleavetime.ward.WardPose;
import java.io.IOException;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.CameraType;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

@EventBusSubscriber(modid=CleaveTime.ID, value=Dist.CLIENT)
public final class RhoAiasEffects {
    private static ShaderInstance shader;
    private static VertexBuffer grid;

    @EventBusSubscriber(modid=CleaveTime.ID, value=Dist.CLIENT, bus=EventBusSubscriber.Bus.MOD)
    public static final class Programs {
        @SubscribeEvent public static void register(RegisterShadersEvent event) throws IOException {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), CleaveTime.id("rho_aias"),
                    DefaultVertexFormat.POSITION), program -> shader = program);
        }
    }
    private static void bindGrid() {
        if (grid == null) {
            final int n=48;
            var b=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
            for (int j=0; j<n; j++) for (int i=0; i<n; i++) {
                float x=(i*2f/n-1)*1.16f, y=(j*2f/n-1)*1.16f, d=2.32f/n;
                b.addVertex(x,y,WardGeometry.gridEdge(x,y));
                b.addVertex(x+d,y,WardGeometry.gridEdge(x+d,y));
                b.addVertex(x+d,y+d,WardGeometry.gridEdge(x+d,y+d));
                b.addVertex(x,y+d,WardGeometry.gridEdge(x,y+d));
            }
            grid=new VertexBuffer(VertexBuffer.Usage.STATIC);
            grid.bind(); grid.upload(b.buildOrThrow());
        } else grid.bind();
    }
    private static void vec(String name, Vec3 v) { shader.getUniform(name).set((float)v.x,(float)v.y,(float)v.z); }

    @SubscribeEvent public static void draw(RenderLevelStageEvent e) {
        if (e.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES || shader==null) return;
        var world=Minecraft.getInstance().level;
        if (world==null) return;
        var fields=WardFrame.visible(world);
        if (fields.isEmpty()) return;
        float partial=e.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 eye=e.getCamera().getPosition();
        var surfaces=new ArrayList<WardSurface>();
        for (var field : fields) {
            if (eye.distanceToSqr(field.origin())>112*112) continue;
            var player=world.getPlayerByUUID(field.owner());
            Vec3 base=field.origin(), n=field.normal();
            if (player!=null && !field.released() && field.mask()!=0) {
                n=player.getViewVector(partial).normalize();
                base=player.getEyePosition(partial).add(WardGeometry.across(n).cross(n).scale(.14));
            }
            var game=Minecraft.getInstance();
            boolean first=player!=null && player==game.getCameraEntity() && game.options.getCameraType().isFirstPerson();
            WardSurface.collect(surfaces,field,base,n,player!=null && player.getMainArm()==HumanoidArm.LEFT ? -1 : 1,
                    eye,world.getGameTime()+partial,first);
        }
        if (surfaces.isEmpty()) return;
        surfaces.sort(WardSurface.PAINTER_ORDER);
        boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST), cull=GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean blend=GL11.glIsEnabled(GL11.GL_BLEND), write=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int sr=GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), dr=GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int sa=GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), da=GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        try {
            RenderSystem.enableDepthTest(); RenderSystem.depthMask(false); RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA,GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA);
            bindGrid();
            shader.setSampler("Corolla",Minecraft.getInstance().getTextureManager().getTexture(COROLLA).getId());
            shader.getUniform("WorldToClip").set(e.getProjectionMatrix().mul(e.getModelViewMatrix(),new Matrix4f()));
            for (var s : surfaces) {
                vec("Center",s.center()); vec("Across",s.across()); vec("Up",s.up()); vec("Facing",s.normal());
                shader.getUniform("Surface").set(s.radius(),s.bow(),(float)s.layer(),s.cosine());
                shader.getUniform("Motion").set(s.clock(),s.rupture(),s.strike(),s.opacity());
                shader.getUniform("Contact").set(s.hitX(),s.hitY(),s.hitStrength());
                shader.getUniform("Bloom").set(s.age(),s.open(),s.firstPerson());
                shader.apply(); grid.draw();
            }
        } finally {
            shader.clear(); VertexBuffer.unbind(); RenderSystem.depthMask(write);
            RenderSystem.blendFuncSeparate(sr,dr,sa,da);
            if (!blend) RenderSystem.disableBlend();
            if (!depth) RenderSystem.disableDepthTest();
            if (cull) RenderSystem.enableCull();
        }
    }
    private static final net.minecraft.resources.ResourceLocation COROLLA=CleaveTime.id("textures/effect/rho_aias_corolla.png");
    public static WardPose stance(LivingEntity actor, float partial) {
        if(actor==null) return null;
        var f=WardFrame.get(actor.level(),actor.getUUID()); double now=actor.level().getGameTime()+partial;
        if(f==null || now-f.sampled()>40) return null;
        var pose=WardPose.at(f,now);
        return pose.brace()>.001 ? pose : null;
    }
    public static void poseArms(PlayerModel<?> model, LivingEntity actor, float partial) {
        WardPose stance=stance(actor,partial);
        if(stance==null) return;
        float b=(float)stance.brace(), press=(float)stance.pressure();
        boolean left=actor.getMainArm()==HumanoidArm.RIGHT;
        var arm=left ? model.leftArm : model.rightArm;
        arm.xRot+=(-1.62f+model.head.xRot-arm.xRot)*b+.20f*press;
        arm.yRot+=(model.head.yRot+(left ? -.15f : .15f)-arm.yRot)*b;
        arm.zRot+=(left ? -.16f : .16f)*b;
        model.body.xRot+=.08f*b-.09f*press;
        model.jacket.copyFrom(model.body);
        model.leftLeg.zRot-=.13f*b;
        model.rightLeg.zRot+=.13f*b;
        model.leftPants.copyFrom(model.leftLeg);
        model.rightPants.copyFrom(model.rightLeg);
        (left ? model.leftSleeve : model.rightSleeve).copyFrom(arm);
    }
    @SubscribeEvent public static void hand(RenderHandEvent e) {
        var player=Minecraft.getInstance().player;
        if (e.getHand()!=InteractionHand.MAIN_HAND || player==null || !player.getOffhandItem().isEmpty()) return;
        WardPose pose=stance(player,e.getPartialTick());
        if(pose==null) return;
        int hand=player.getMainArm()==HumanoidArm.RIGHT ? 1 : -1;
        SwordRelic.arm(e.getPoseStack(),e.getMultiBufferSource(),SwordRelic.lit(e.getPackedLight(),.85*pose.brace()),
                player,player.getMainArm().getOpposite(),pose.elbow(hand),pose.palm(hand));
    }
    @SubscribeEvent public static void fov(ViewportEvent.ComputeFov e) {
        var game=Minecraft.getInstance();
        if(!e.usedConfiguredFov() || game.player==null || game.getCameraEntity()!=game.player
                || game.options.getCameraType()==CameraType.THIRD_PERSON_FRONT) return;
        var pose=stance(game.player,(float)e.getPartialTick());
        if(pose!=null) e.setFOV(pose.fov(e.getFOV(),game.options.getCameraType().isFirstPerson(),game.options.screenEffectScale().get()));
    }
    @SubscribeEvent public static void pressure(ViewportEvent.ComputeCameraAngles e) {
        var game=Minecraft.getInstance();
        if(game.player==null || game.getCameraEntity()!=game.player || !game.options.getCameraType().isFirstPerson()) return;
        var pose=stance(game.player,(float)e.getPartialTick());
        if(pose==null) return;
        float kick=(float)(pose.pressure()*game.options.damageTiltStrength().get());
        e.setPitch(e.getPitch()-1.35f*kick); e.setRoll(e.getRoll()+.90f*kick*(game.player.getMainArm()==HumanoidArm.RIGHT ? 1 : -1));
    }
}
