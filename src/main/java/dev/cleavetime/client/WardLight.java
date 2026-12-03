package dev.cleavetime.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.ward.*;
import java.io.IOException;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import org.joml.Matrix4f;
import org.lwjgl.opengl.*;

@EventBusSubscriber(modid=CleaveTime.ID,value=Dist.CLIENT)
public final class WardLight {
    private record Chip(WardChip shape,Vec3 floor,BlockState block){}
    private record Ground(long opened,List<Chip> chips){}
    private static final Map<UUID,Ground> ground=new HashMap<>();
    private static ClientLevel current;
    private static TextureTarget depth;
    private static ShaderInstance lamp;
    private static final MultiBufferSource.BufferSource pieces=MultiBufferSource.immediate(new ByteBufferBuilder(32768));
    @EventBusSubscriber(modid=CleaveTime.ID,value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
    public static final class Programs {
        @SubscribeEvent public static void register(RegisterShadersEvent e)throws IOException{
            e.registerShader(new ShaderInstance(e.getResourceProvider(),CleaveTime.id("rho_aias_light"),
                    DefaultVertexFormat.POSITION),s->lamp=s);
        }
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e){
        ground.clear();current=null;
        if(depth!=null){depth.destroyBuffers();depth=null;}
    }
    private static Ground sample(ClientLevel level,WardFrame field){
        List<Chip> chips=new ArrayList<>();
        for(var shape:WardChip.PIECES){
            Vec3 site=shape.site(field.origin(),field.normal());
            BlockPos start=BlockPos.containing(site);
            for(int dy=0;dy<=5;dy++){
                BlockPos pos=start.below(dy);
                var state=level.getBlockState(pos);
                if(state.getRenderShape()!=RenderShape.MODEL) continue;
                var solid=state.getCollisionShape(level,pos);
                if(solid.isEmpty()) continue;
                var floor=new Vec3(site.x,pos.getY()+solid.max(net.minecraft.core.Direction.Axis.Y),site.z);
                chips.add(new Chip(shape,floor,state));break;
            }
        }
        return new Ground(field.opened(),chips);
    }
    @SubscribeEvent public static void draw(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || lamp==null)return;
        var game=Minecraft.getInstance();var world=game.level;
        if(current!=world){ground.clear();current=world;}
        if(world==null)return;
        var fields=WardFrame.visible(world);
        if(fields.isEmpty()){ground.clear();return;}
        double now=world.getGameTime()+e.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 eye=e.getCamera().getPosition();var live=new HashSet<UUID>();
        var lamps=new ArrayList<WardFrame>();
        for(var field:fields){
            if(eye.distanceToSqr(field.origin())>72*72)continue;
            var pose=WardPose.at(field,now);if(pose.brace()<.002)continue;
            live.add(field.owner());lamps.add(field);
            Ground shards=ground.compute(field.owner(),(id,old)->old!=null && old.opened==field.opened() ? old : sample(world,field));
            for(var chip:shards.chips){
                double age=now-field.opened(),lift=chip.shape.lift(age,pose.brace());
                if(lift<.025 || field.origin().distanceToSqr(chip.floor)>36)continue;
                var stack=e.getPoseStack();stack.pushPose();
                double scale=chip.shape.size()*WardGeometry.ease(lift,0,.25);
                Vec3 place=chip.floor.subtract(eye).add(0,lift,0);
                stack.translate(place.x,place.y,place.z);
                stack.mulPose(Axis.YP.rotation((float)chip.shape.yaw(age)));
                stack.mulPose(Axis.ZP.rotation((float)chip.shape.tilt(age)));
                stack.scale((float)(scale*1.4),(float)(scale*.67),(float)scale);stack.translate(-.5,-.5,-.5);
                game.getBlockRenderer().renderSingleBlock(chip.block,stack,pieces,LightTexture.pack(13,11),OverlayTexture.NO_OVERLAY);
                stack.popPose();
            }
        }
        ground.keySet().retainAll(live);
        if(lamps.isEmpty())return;
        pieces.endBatch();
        double fx=game.options.screenEffectScale().get();if(fx<=.001)return;
        var main=game.getMainRenderTarget();
        int read=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING),draw=GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int sr=GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB),dr=GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int sa=GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA),da=GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        boolean blend=GL11.glIsEnabled(GL11.GL_BLEND),test=GL11.glIsEnabled(GL11.GL_DEPTH_TEST),write=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        var previous=RenderSystem.getShader();
        try {
            if(depth==null || depth.isStencilEnabled()!=main.isStencilEnabled()){
                if(depth!=null)depth.destroyBuffers();
                depth=new TextureTarget(main.width,main.height,true,Minecraft.ON_OSX);
                if(main.isStencilEnabled())depth.enableStencil();
            }else if(depth.width!=main.width || depth.height!=main.height)depth.resize(main.width,main.height,Minecraft.ON_OSX);
            depth.copyDepthFrom(main);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,draw);
            lamp.setSampler("WorldDepth",depth.getDepthTextureId());
            lamp.getUniform("ClipToWorld").set(e.getProjectionMatrix().mul(e.getModelViewMatrix(),new Matrix4f()).invert());
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE,GL11.GL_ZERO,GL11.GL_ONE);
            RenderSystem.setShader(()->lamp);
            for(var f:lamps){
                var pose=WardPose.at(f,now);Vec3 n=f.normal(),pos=f.origin().add(n.scale(1.65)).subtract(eye);
                lamp.getUniform("Lamp").set((float)pos.x,(float)pos.y,(float)pos.z);
                lamp.getUniform("Facing").set((float)n.x,(float)n.y,(float)n.z);
                lamp.getUniform("Energy").set((float)(pose.brace()*fx), (float)pose.flash());
                var b=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION);
                b.addVertex(-1,-1,0);b.addVertex(1,-1,0);b.addVertex(1,1,0);b.addVertex(-1,1,0);
                BufferUploader.drawWithShader(b.buildOrThrow());
            }
        } finally {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,read);GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,draw);
            RenderSystem.setShader(()->previous);RenderSystem.depthMask(write);RenderSystem.blendFuncSeparate(sr,dr,sa,da);
            if(test)RenderSystem.enableDepthTest();if(!blend)RenderSystem.disableBlend();
        }
    }
}
