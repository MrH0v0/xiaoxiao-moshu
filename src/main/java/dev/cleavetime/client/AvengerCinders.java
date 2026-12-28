package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.CleaveTime;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import static dev.cleavetime.client.AvengerMotion.*;
import static dev.cleavetime.client.AvengerFlame.*;

/** The moving boundary of the black flame. The four banks in the atlas are
 * sheared soot, a rolled knot, cooling smoke, and the luminous lip, each with
 * 16 phases. They ride curved sections in world space behind the actual fist. */
final class AvengerCinders {
    static final int JET=0,KNOT=1,SMOKE=2,LIP=3;
    private record Fold(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int argb,float u0,float v0,float u1,float v1) {}
    private final List<Fold> folds=new ArrayList<>();
    private final Vec3 eye;
    private final boolean wrist;
    AvengerCinders(Vec3 eye) { this(eye,false); }
    private AvengerCinders(Vec3 eye,boolean wrist) { this.eye=eye;this.wrist=wrist; }
    static AvengerCinders wrist() { return new AvengerCinders(Vec3.ZERO,true); }

    void peel(int bank,Vec3 start,Vec3 run,Vec3 curl,double radius,double phase,double power) {
        double len=run.length();
        if(radius<.025 || len<.042 || power<.03)return;
        Vec3 d=run.scale(1/len);
        Vec3 mid=start.add(run.scale(.5)).add(curl.scale(.22));
        Vec3 view=eye.subtract(mid),side=d.cross(view).normalize();
        if(side.lengthSqr()<.1)side=AvengerFurnace.lateral(d);
        Vec3 depth=side.cross(d);
        double nearest=start.add(d.scale(Math.clamp(eye.subtract(start).dot(d),0,len))).distanceTo(eye);
        if(wrist)power*=ramp(nearest,.14,.35);
        else {
            nearest=Math.min(nearest,Math.min(eye.distanceTo(mid),eye.distanceTo(start.add(run).add(curl))));
            power*=ramp(nearest,1.22,3.48);
            radius*=.59+.41*ramp(nearest,1.67,4.47);
        }
        int alpha=a(255*power);
        if(alpha<5)return;
        int frame=bank*16+Math.floorMod((int)Math.floor(phase*1.81),16);
        int argb=alpha<<24|0xffffff;
        float x=(frame%8+.007f)/8,y=(frame/8+.007f)/8,step=.986f/8;
        // Bend the outer skin over the positive and negative shoulders of the lobe.
        // When the eye looks down the thrust axis, the arch is still seen end-on.
        double twist=.36*Math.sin(phase*.68);
        Vec3 left=null,right=null,spine=null;
        int n=bank==SMOKE?2:3;
        for(int i=0;i<=n;i++) {
            double u=(double)i/n;
            Vec3 p=start.add(run.scale(u)).add(curl.scale(u*u));
            double r=radius*(.95+.19*Math.sin(u*Math.PI));
            double w=twist+u*.48-.22;
            Vec3 edge=side.scale(Math.cos(w)*r).add(depth.scale(Math.sin(w)*r));
            Vec3 l=p.subtract(edge),h=p.add(edge);
            Vec3 peak=p.add(depth.scale((.29+.28*Math.sin(u*Math.PI))*r));
            if(i>0) {
                float u0=x+step*(i-1)/n,u1=x+step*i/n;
                folds.add(new Fold(left,spine,peak,l,argb,u0,y,u1,y+step*.5f));
                folds.add(new Fold(spine,right,h,peak,argb,u0,y+step*.5f,u1,y+step));
            }
            left=l;right=h;spine=peak;
        }
    }

    static RenderType material() {
        return RenderType.entityTranslucentEmissive(CleaveTime.id("textures/effect/avenger_cinders.png"),false);
    }
    boolean empty() { return folds.isEmpty(); }
    void emit(Minecraft mc,Matrix4f pose) {
        if(folds.isEmpty())return;
        var type=material();
        var buffers=mc.renderBuffers().bufferSource();
        write(buffers.getBuffer(type),pose);
        buffers.endBatch(type);
    }
    void write(VertexConsumer ink,Matrix4f pose) {
        for(var f:folds) {
            vertex(ink,pose,f.a,f.argb,f.u0,f.v0);
            vertex(ink,pose,f.b,f.argb,f.u0,f.v1);
            vertex(ink,pose,f.c,f.argb,f.u1,f.v1);
            vertex(ink,pose,f.d,f.argb,f.u1,f.v0);
        }
    }
    private void vertex(VertexConsumer ink,Matrix4f pose,Vec3 p,int rgba,float u,float v) {
        ink.addVertex(pose,(float)(p.x-eye.x),(float)(p.y-eye.y),(float)(p.z-eye.z))
                .setColor(rgba).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(0,1,0);
    }
}
