package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.net.SpellNet;
import java.io.IOException;
import java.util.List;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

import static dev.cleavetime.client.RitualFrame.smooth;

/** A small, camera-facing eclipse at the wrist. Its slit uses the submitted stroke in GUI space. */
@EventBusSubscriber(modid=CleaveTime.ID,value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
public final class PalmEclipse {
    private static ShaderInstance shader;
    private static final RenderType SUN=RenderType.create("cleavetime_palm_eclipse",
            DefaultVertexFormat.POSITION_TEX_COLOR,VertexFormat.Mode.QUADS,512,false,true,
            RenderType.CompositeState.builder()
                    .setShaderState(new RenderStateShard.ShaderStateShard(()->shader))
                    .setTextureState(new RenderStateShard.TextureStateShard(CleaveTime.id("textures/effect/slash_marks.png"),true,false))
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL).setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .createCompositeState(false));

    @SubscribeEvent public static void register(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(),CleaveTime.id("palm_eclipse"),
                DefaultVertexFormat.POSITION_TEX_COLOR),program->{
            String[] names={"TRACE","E_FIRST","FOLLOW","E_SECOND"};
            float[] atlas=new float[4*names.length];
            for(int i=0;i<names.length;i++){
                var m=SlashMarks.get(names[i]);
                atlas[4*i]=m.u0();atlas[4*i+1]=m.v0();
                atlas[4*i+2]=m.u1();atlas[4*i+3]=m.v1();
            }
            program.getUniform("Marks").set(atlas);
            shader=program;
        });
    }

    private final float[] path=new float[2*SpellNet.MAX_STROKE_POINTS];
    private List<SwipePath.Point> stroke=List.of();

    void trace(List<SwipePath.Point> points,int height){
        if(stroke==points)return;
        stroke=points;
        if(points.size()<2)return;
        double left=Double.POSITIVE_INFINITY,top=left,right=-left,bottom=-top;
        for(var p:points){
            left=Math.min(left,p.x());right=Math.max(right,p.x());
            top=Math.min(top,p.y());bottom=Math.max(bottom,p.y());
        }
        // Fit both axes with one scale. Short strokes grow from the centre and folds stay connected.
        double scale=2.12/Math.max(height*.32,Math.hypot(right-left,bottom-top));
        int i=0;
        for(var p:points){
            path[i++]=(float)((p.x()-(left+right)*.5)*scale);
            path[i++]=(float)(((top+bottom)*.5-p.y())*scale);
        }
    }

    void draw(PoseStack pose,MultiBufferSource out,Vec3 origin,double size,double opacity,double age){
        if(shader==null)return;
        double end=StaffControls.eclipseEnd();
        double split=smooth((end+.25)/2.2),collapse=smooth((end-2.3)/6);
        float radius=(float)(size*(.48+.52*opacity)*(1-.08*split-.63*collapse));
        float lift=(float)(size*.045*Math.sin(age*.22));
        shader.getUniform("Stroke").set(path);
        shader.getUniform("Count").set(stroke.size());
        shader.getUniform("Time").set((float)(age*.05));
        shader.getUniform("Radius").set(radius);
        var buffer=out.getBuffer(SUN);
        // The vertex shader expands this single model-space anchor after camera rotation.
        for(int i=0;i<4;i++){
            float x=i==0||i==3?-2.32f:2.32f,y=i<2?-2.32f:2.32f;
            buffer.addVertex(pose.last().pose(),(float)origin.x,(float)origin.y+lift,(float)origin.z)
                    .setUv(x,y).setColor((int)(split*255),(int)(collapse*255),0,(int)(opacity*255));
        }
    }
}
