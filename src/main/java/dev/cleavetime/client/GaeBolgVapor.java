package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.cleavetime.CleaveTime;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;

import static dev.cleavetime.client.SwordLight.alpha;

/** Sorted, depth-tested sheets of vapour. A single private batch for all visible lances. */
final class GaeBolgVapor {
    private GaeBolgVapor() {}

    private static final RenderType VAPOR = RenderType.create("cleavetime_gae_bolg_vapor", DefaultVertexFormat.POSITION_TEX_COLOR,
            VertexFormat.Mode.QUADS, 65536, false, true, RenderType.CompositeState.builder()
                    .setShaderState(new RenderStateShard.ShaderStateShard(GameRenderer::getPositionTexColorShader))
                    .setTextureState(new RenderStateShard.TextureStateShard(CleaveTime.id("textures/effect/gae_bolg_cinder.png"),true,false))
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL).setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .createCompositeState(false));
    private static final MultiBufferSource.BufferSource smoke = MultiBufferSource.immediate(new ByteBufferBuilder(65536));

    private static VertexConsumer ink() { return smoke.getBuffer(VAPOR); }
    static void finish() { smoke.endBatch(VAPOR); }

    private static void vertex(RitualMesh m,VertexConsumer out,Vec3 p,double u,double v,int color,double a) {
        out.addVertex(m.transform(),(float)p.x,(float)p.y,(float)p.z).setUv((float)u,(float)v)
                .setColor(color>>16&255,color>>8&255,color&255,alpha(a));
    }

    // Rows one and two share a horizontal progression but have different cross sections:
    // a scarlet shear running along the lance, then a hot foot with a ragged upper edge.
    static void fold(RitualMesh m,Vec3 a,Vec3 b,Vec3 c,Vec3 d,double from,double to,
                     int foot,int lip,double start,double end) {
        if(Math.max(start,end)<1)return;
        var out=ink();
        vertex(m,out,a,from,.002,foot,start);
        vertex(m,out,b,to,.002,foot,end);
        vertex(m,out,c,to,.248,lip,end);
        vertex(m,out,d,from,.248,lip,start);
    }

    static void wall(RitualMesh m,Vec3 a,Vec3 b,Vec3 c,Vec3 d,double u0,double u1,
                     double v0,double v1,int base,int top,double bl,double br,double tr,double tl) {
        if(Math.max(Math.max(bl,br),Math.max(tr,tl))<1)return;
        var out=ink();
        double bottom=.252+.246*v0,crest=.252+.246*v1;
        vertex(m,out,a,u0,bottom,base,bl);
        vertex(m,out,b,u1,bottom,base,br);
        vertex(m,out,c,u1,crest,top,tr);
        vertex(m,out,d,u0,crest,top,tl);
    }

    // The leading dust curls down onto the terrain. The texture passes continuously
    // over the bend and loses its opacity along the floor instead of cutting through it.
    static void bank(RitualMesh m,Vec3 floor,Vec3 radial,Vec3 width,double height,double curl,double fade) {
        // End-on, both folds collapse to an angular sliver. Fade before they
        // become tangent to the viewer. A view from above still sees the foot.
        double face=Math.hypot(radial.dot(floor),.61*floor.y)/Math.max(.01,floor.length());
        fade*=GaeBolgStance.ramp(face,.115,.53);
        if(fade<1 || height<.012)return;
        var out=ink();
        Vec3 toe=floor.add(radial.scale(height*.83));
        Vec3 knee=floor.add(radial.scale(.23*height)).add(0,.32*height,0);
        Vec3 top=floor.add(radial.scale(curl*height)).add(0,1.47*height,0);
        var sweep=radial.scale(-.14*width.length());
        for(int sign=-1;sign<=1;sign+=2) {
            var edge=width.scale(sign).add(sweep);
            double u=.25+.248*sign;
            vertex(m,out,toe,.25,.558,0x6f382f,0);
            vertex(m,out,toe.add(edge),u,.558,0x6f382f,0);
            vertex(m,out,knee.add(edge),u,.709,0x764641,fade);
            vertex(m,out,knee,.25,.709,0x764641,fade);
            vertex(m,out,knee,.25,.709,0x764641,fade);
            vertex(m,out,knee.add(edge),u,.709,0x764641,fade);
            vertex(m,out,top.add(edge),u,.998,0xf1a967,fade);
            vertex(m,out,top,.25,.998,0xf1a967,fade);
        }
    }

    // These lobes are embedded in the displaced wall of gas. Their tangent and rolled
    // upper edge follow that wall, rather than rotating a column of particles at the eye.
    static void roll(RitualMesh m,Vec3 p,Vec3 tangent,Vec3 rise,boolean flame,int foot,int top,double fade) {
        if(fade<1 || tangent.lengthSqr()<.00001 || rise.lengthSqr()<.00001 || p.lengthSqr()<.35)return;
        // Extinguish grazing sheets before they turn into dark slivers. Keep
        // the actual 3D orientation, including when the camera is above the dust.
        Vec3 normal=tangent.cross(rise);
        double view=Math.abs(normal.dot(p))/Math.sqrt(Math.max(1e-12,normal.lengthSqr()*p.lengthSqr()));
        fade*=GaeBolgStance.ramp(view,.026,.397);
        if(fade<1)return;
        var out=ink();
        double u=flame?.5:0;
        Vec3 l=p.subtract(tangent),r=p.add(tangent);
        vertex(m,out,l.subtract(rise),u+.002,.502,foot,fade);
        vertex(m,out,r.subtract(rise),u+.498,.502,foot,fade);
        vertex(m,out,r.add(rise),u+.498,.998,top,fade);
        vertex(m,out,l.add(rise),u+.002,.998,top,fade);
    }
}
