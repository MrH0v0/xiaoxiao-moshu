package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Tapered additive strokes with a bright ridge and a soft falloff on either side. */
final class HandLight {
    private final VertexConsumer ink;
    private final Matrix4f matrix;
    private final Vec3 right,up,near,eye;
    HandLight(PoseStack poses,MultiBufferSource out){
        this(poses,out.getBuffer(RenderType.lightning()));
    }
    HandLight(PoseStack poses,VertexConsumer ink){
        matrix=poses.last().pose();
        this.ink=ink;
        right=new Vec3(matrix.m00(),matrix.m10(),matrix.m20()).normalize();
        up=new Vec3(matrix.m01(),matrix.m11(),matrix.m21()).normalize();
        near=right.cross(up).normalize();
        eye=new Vec3(new Matrix4f(matrix).invert().transformPosition(new org.joml.Vector3f()));
    }
    private void v(Vec3 p,int c,double alpha){
        ink.addVertex(matrix,(float)p.x,(float)p.y,(float)p.z).setColor(c|(int)(Math.clamp(alpha,0,1)*255)<<24);
    }
    void stroke(Vec3 a,Vec3 b,double wa,double wb,int color,double alpha){
        Vec3 tangent=b.subtract(a).cross(near).normalize();
        int hot=ProjectedRelic.blend(color,0xffffff,.65);
        for(int sign=-1;sign<=1;sign+=2){
            Vec3 da=tangent.scale(wa*sign),db=tangent.scale(wb*sign);
            Vec3 x=a.add(da),y=b.add(db);
            v(a,hot,alpha);v(b,hot,alpha);v(y,color,.62*alpha);v(x,color,.62*alpha);
            v(x,color,.33*alpha);v(y,color,.33*alpha);v(b.add(db.scale(5)),color,0);v(a.add(da.scale(5)),color,0);
        }
    }
    void star(Vec3 p,double radius,int color,double alpha){
        if(alpha<.006)return;
        // Move towards the eye on the same sightline so a highlight stays on the gem in perspective.
        Vec3 middle=p.add(eye.subtract(p).normalize().scale(radius*.85));
        Vec3 x=right.add(up.scale(.18)).scale(radius),y=up.add(right.scale(-.18)).scale(radius);
        for(int i=0;i<16;i++){
            double a=i*Math.PI/8,b=(i+1)*Math.PI/8;
            v(middle,color,.53*alpha);
            v(middle.add(x.scale(Math.cos(a))).add(y.scale(Math.sin(a))),color,0);
            v(middle.add(x.scale(Math.cos(b))).add(y.scale(Math.sin(b))),color,0);
            v(middle,color,.53*alpha);
        }
        for(int sign=-1;sign<=1;sign+=2){
            stroke(middle,middle.add(x.scale(sign)),radius*.035,0,color,alpha);
            stroke(middle,middle.add(y.scale(.53*sign)),radius*.029,0,color,alpha);
        }
    }
}
