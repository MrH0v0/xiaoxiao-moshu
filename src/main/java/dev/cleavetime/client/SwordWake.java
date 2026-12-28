package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.cleavetime.CleaveTime;
import java.io.IOException;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;

/** Textured sheets for the release path, breaking water and detached pressure fronts. */
@EventBusSubscriber(modid=CleaveTime.ID,value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
public final class SwordWake {
    private static ShaderInstance shader;
    private static final RenderType BREAKERS=RenderType.create("cleavetime_sword_breakers",
            DefaultVertexFormat.POSITION_TEX_COLOR,VertexFormat.Mode.QUADS,32768,false,true,
            RenderType.CompositeState.builder()
                    .setShaderState(new RenderStateShard.ShaderStateShard(()->shader))
                    .setTextureState(new RenderStateShard.TextureStateShard(CleaveTime.id("textures/effect/sword_currents.png"),true,false))
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL).setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .createCompositeState(false));
    private static final MultiBufferSource.BufferSource buffer=MultiBufferSource.immediate(new ByteBufferBuilder(32768));
    private static boolean drawing;
    private SwordWake() {}

    @SubscribeEvent public static void register(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(),CleaveTime.id("sword_wake"),
                DefaultVertexFormat.POSITION_TEX_COLOR),s->shader=s);
    }
    static void sheet(Matrix4f pose,Vec3 a,Vec3 b,Vec3 crownB,Vec3 crownA,double uA,double uB,
                      boolean dark,double ageA,double ageB,int opacityA,int opacityB) {
        if(shader==null || Math.max(opacityA,opacityB)<2)return;
        VertexConsumer v=buffer.getBuffer(BREAKERS);
        // The flames use a continuous UV clock. Green only marks floor versus crown.
        vertex(v,pose,a,uA,ageA,dark,0,0,opacityA);
        vertex(v,pose,b,uB,ageB,dark,0,0,opacityB);
        vertex(v,pose,crownB,uB,ageB,dark,255,0,opacityB);
        vertex(v,pose,crownA,uA,ageA,dark,255,0,opacityA);
        drawing=true;
    }
    static boolean stream(Matrix4f pose,Vec3 a,Vec3 b,Vec3 side,double uA,double uB,boolean dark,int opacity) {
        return ribbon(pose,a.subtract(side),b.subtract(side),b.add(side),a.add(side),
                uA,uB,0,dark,24,opacity,opacity);
    }
    static boolean pressure(Matrix4f pose,Vec3 backA,Vec3 backB,Vec3 lipB,Vec3 lipA,double uA,double uB,
                            double phase,boolean dark,double lightA,double lightB) {
        return ribbon(pose,backA,backB,lipB,lipA,uA,uB,phase,dark,255,
                SwordLight.alpha(253*lightA),SwordLight.alpha(253*lightB));
    }
    static boolean foam(Matrix4f pose,Vec3 backA,Vec3 backB,Vec3 lipB,Vec3 lipA,double uA,double uB,
                        double phase,int opacity) {
        return ribbon(pose,backA,backB,lipB,lipA,uA,uB,phase,false,128,opacity,opacity);
    }
    static boolean edge(Matrix4f pose,Vec3 backA,Vec3 backB,Vec3 lipB,Vec3 lipA,double uA,double uB,
                        double phase,boolean dark,double a,double b) {
        return ribbon(pose,backA,backB,lipB,lipA,uA,uB,phase,dark,96,
                SwordLight.alpha(255*a),SwordLight.alpha(255*b));
    }
    static boolean waterFace(Matrix4f pose,Vec3 a,Vec3 b,Vec3 crestB,Vec3 crestA,double uA,double uB,
                             double phase,boolean dark,int opacity) {
        return ribbon(pose,a,b,crestB,crestA,uA,uB,phase,dark,180,opacity,opacity);
    }
    private static boolean ribbon(Matrix4f pose,Vec3 backA,Vec3 backB,Vec3 lipB,Vec3 lipA,double uA,double uB,
                                  double phase,boolean dark,int material,int a,int b) {
        if(shader==null)return false;
        VertexConsumer v=buffer.getBuffer(BREAKERS);
        int age=(int)(255*Math.clamp(phase,0,1));
        vertex(v,pose,backA,uA,0,dark,age,material,a);
        vertex(v,pose,backB,uB,0,dark,age,material,b);
        vertex(v,pose,lipB,uB,1,dark,age,material,b);
        vertex(v,pose,lipA,uA,1,dark,age,material,a);
        drawing=true;
        return true;
    }
    static boolean slash(Matrix4f pose, Vec3 pastRoot, Vec3 pastTip, Vec3 tip, Vec3 root,
                         double u0, double u1, double older, double newer, double phase, boolean dark, int alpha) {
        if (shader == null) return false;
        if (alpha < 2) return true;
        VertexConsumer v = buffer.getBuffer(BREAKERS);
        int time = (int)(Math.clamp(phase, 0, 1) * 255);
        vertex(v,pose,pastRoot,u0,older,dark,time,64,alpha);
        vertex(v,pose,pastTip,u1,older,dark,time,64,alpha);
        vertex(v,pose,tip,u1,newer,dark,time,64,alpha);
        vertex(v,pose,root,u0,newer,dark,time,64,alpha);
        drawing = true;
        return true;
    }
    private static void vertex(VertexConsumer v,Matrix4f pose,Vec3 p,double u,double y,boolean dark,int time,int material,int opacity) {
        v.addVertex(pose,(float)p.x,(float)p.y,(float)p.z).setUv((float)u,(float)y)
                .setColor(dark?255:0,time,material,opacity);
    }
    static void finish(){
        if(drawing){buffer.endBatch(BREAKERS);drawing=false;}
    }
}
