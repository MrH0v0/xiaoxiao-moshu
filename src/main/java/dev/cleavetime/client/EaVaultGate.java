package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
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

/** Thin luminous shell over the opaque, world-space palm, key and blade. */
@EventBusSubscriber(modid=CleaveTime.ID,value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
final class EaVaultGate {
    private static final int SIDES=48, ROWS=24;
    private static final Vec3[][] NORMALS=new Vec3[ROWS+1][SIDES+1];
    static {
        for(int j=0;j<=ROWS;j++) {
            double phi=Math.PI*(j/(double)ROWS-.5);
            for(int i=0;i<=SIDES;i++) {
                double theta=2*Math.PI*i/SIDES;
                NORMALS[j][i]=new Vec3(Math.cos(phi)*Math.cos(theta),Math.sin(phi),Math.cos(phi)*Math.sin(theta));
            }
        }
    }
    private static ShaderInstance surface,metal;
    private static final RenderType INTERIOR=RenderType.create("cleavetime_ea_gate_interior",DefaultVertexFormat.POSITION_TEX_COLOR,
            VertexFormat.Mode.QUADS,65536,false,false,RenderType.CompositeState.builder()
                    .setShaderState(new RenderStateShard.ShaderStateShard(()->surface)).createCompositeState(false));
    private static final RenderType HALO=RenderType.create("cleavetime_ea_gate_halo",DefaultVertexFormat.POSITION_TEX_COLOR,
            VertexFormat.Mode.QUADS,65536,false,false,RenderType.CompositeState.builder()
                    .setShaderState(new RenderStateShard.ShaderStateShard(()->surface))
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE).createCompositeState(false));
    static final RenderType KEY=RenderType.create("cleavetime_ea_key",DefaultVertexFormat.POSITION_TEX_COLOR,
            VertexFormat.Mode.QUADS,65536,false,false,RenderType.CompositeState.builder()
                    .setShaderState(new RenderStateShard.ShaderStateShard(()->metal)).setCullState(RenderStateShard.NO_CULL)
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY).createCompositeState(false));

    @SubscribeEvent public static void register(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(),CleaveTime.id("ea_gate"),
                DefaultVertexFormat.POSITION_TEX_COLOR),s->surface=s);
        event.registerShader(new ShaderInstance(event.getResourceProvider(),CleaveTime.id("ea_key"),
                DefaultVertexFormat.POSITION_TEX_COLOR),s->metal=s);
    }

    static double radius(double age) {
        return .234*ease((age-EaTreasury.KEY_RETREATS-10)/15)
                *(1-ease((age-EaTreasury.TIP_FREE+2)/(EaTreasury.GATE_END-EaTreasury.TIP_FREE+2)));
    }

    static void draw(PoseStack poses,MultiBufferSource buffers,Vec3 center,double radius,double age) {
        if(radius<.012 || surface==null) return;
        // Only the far hemisphere is solid. Its depth keeps the sky behind the portal,
        // while a hand inside the opening still silhouettes against the light.
        globe(poses,buffers.getBuffer(INTERIOR),center,radius*.90,age,2);
        var light=buffers.getBuffer(HALO);
        globe(poses,light,center,radius*1.25,age,1);
        globe(poses,light,center,radius,age,0);
    }

    private static void globe(PoseStack poses,VertexConsumer out,Vec3 c,double radius,double age,int layer) {
        poses.pushPose();
        poses.translate(c.x,c.y,c.z);poses.scale((float)radius,(float)radius,(float)radius);
        for(int j=0;j<ROWS;j++) for(int i=0;i<SIDES;i++) {
            boolean back=layer==2;
            vertex(poses,out,NORMALS[j][i],age,layer);
            vertex(poses,out,back?NORMALS[j][i+1]:NORMALS[j+1][i],age,layer);
            vertex(poses,out,NORMALS[j+1][i+1],age,layer);
            vertex(poses,out,back?NORMALS[j+1][i]:NORMALS[j][i+1],age,layer);
        }
        poses.popPose();
    }
    private static void vertex(PoseStack poses,VertexConsumer out,Vec3 n,double age,int layer) {
        out.addVertex(poses.last().pose(),(float)n.x,(float)n.y,(float)n.z)
                .setUv((float)age,layer).setColor((int)(127.5+127.5*n.x),(int)(127.5+127.5*n.y),(int)(127.5+127.5*n.z),255);
    }
    private static double ease(double x){ x=Math.clamp(x,0,1);return x*x*(3-2*x); }
    private EaVaultGate() {}
}
