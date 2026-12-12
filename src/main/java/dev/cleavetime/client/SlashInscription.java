package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.cleave.CleaveEffects;
import java.util.List;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

final class SlashInscription {
    interface Sink {
        void quad(String key, Vec3 tl, Vec3 tr, Vec3 br, Vec3 bl, int argb);
    }

    static final class Texture {
        static final RenderType TYPE = RenderType.entityTranslucentEmissive(
                CleaveTime.id("textures/effect/slash_marks.png"), false);
    }

    static Sink textured(VertexConsumer out, Matrix4f pose) {
        return (key, tl, tr, br, bl, color) -> {
            var mark = SlashMarks.get(key);
            vertex(out, pose, tl, mark.u0(), mark.v0(), color);
            vertex(out, pose, tr, mark.u1(), mark.v0(), color);
            vertex(out, pose, br, mark.u1(), mark.v1(), color);
            vertex(out, pose, bl, mark.u0(), mark.v1(), color);
        };
    }

    private static void vertex(VertexConsumer out, Matrix4f pose, Vec3 p, float u, float v, int color) {
        out.addVertex(pose,(float)p.x,(float)p.y,(float)p.z).setColor(color).setUv(u,v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0,1,0);
    }

    static void stamp(Sink sink, String key, Vec3 center, Vec3 right, Vec3 down, double height, int color) {
        Vec3 x = right.scale(height * SlashMarks.get(key).aspect() * .5);
        Vec3 y = down.scale(height * .5);
        sink.quad(key,center.subtract(x).subtract(y),center.add(x).subtract(y),
                center.add(x).add(y),center.subtract(x).add(y),color);
    }

    static void hud(List<SwipePath.Point> path, int width, int height, Sink sink) {
        if (path.size()<2) return;
        double total=0;
        for(int i=1;i<path.size();i++) total+=path.get(i).distance(path.get(i-1));
        if(total<4)return;
        double h=Math.clamp(height*.046,8,17);
        double heel=Math.min(total,h*.6+6);
        double nib=Math.max(0,total-h*.6);
        hudMark(path,width,height,"TRACE",heel,h,0xe7c8b1ef,sink);
        if(total>=Math.max(22,2.7*h))
            hudMark(path,width,height,"E_FIRST",nib,h,0xf4e1eeff,sink);

        // The flow radical records actual changes of direction along the sampled path.
        double travel=0, lastMark=heel;
        int turns=0;
        for(int i=1;i+1<path.size() && turns<2;i++) {
            var a=path.get(i-1); var b=path.get(i); var c=path.get(i+1);
            double incoming=a.distance(b), outgoing=b.distance(c);
            travel+=incoming;
            if(incoming<h || outgoing<h || travel-lastMark<2.6*h || nib-travel<2.6*h)continue;
            double cosine=((b.x()-a.x())*(c.x()-b.x())+(b.y()-a.y())*(c.y()-b.y()))/(incoming*outgoing);
            if(cosine>.66)continue;
            hudMark(path,width,height,"FLOW",travel,h*.73,0xc8b7c0e5,sink);
            lastMark=travel;
            turns++;
        }
    }

    private static void hudMark(List<SwipePath.Point> path,int width,int height,String key,
                                double target,double heightPx,int color,Sink sink) {
        double halfWidth=heightPx*SlashMarks.get(key).aspect()*.5;
        for(int i=1;i<path.size();i++) {
            var a=path.get(i-1);
            var b=path.get(i);
            double length=a.distance(b);
            if(target>length) { target-=length;continue; }
            if(length<.001)return;
            Vec3 along=new Vec3((b.x()-a.x())/length,(b.y()-a.y())/length,0);
            Vec3 right=along.x<0 || along.x==0 && along.y<0 ? along.reverse() : along;
            Vec3 down=new Vec3(-right.y,right.x,0);
            Vec3 anchor=new Vec3(a.x(),a.y(),2).add(along.scale(target));
            for(int side:new int[]{-1,1}) {
                double dx=Math.abs(right.x)*halfWidth+Math.abs(down.x)*heightPx*.5;
                double dy=Math.abs(right.y)*halfWidth+Math.abs(down.y)*heightPx*.5;
                if(2*dx+4>width || 2*dy+4>height)return;
                Vec3 ideal=anchor.add(down.scale(side*(heightPx*.5+8)));
                Vec3 c=new Vec3(Math.clamp(ideal.x,dx+2,width-dx-2),Math.clamp(ideal.y,dy+2,height-dy-2),ideal.z);
                if(c.subtract(anchor).dot(down)*side<heightPx*.5+2)continue;
                if(Math.abs(c.x-width*.5)<dx+4 && Math.abs(c.y-height*.5)<dy+4)continue;
                stamp(sink,key,c,right,down,heightPx,color);
                return;
            }
            return;
        }
    }

    private static void disc(CleaveEffects.Disc d,Vec3 camera,long age,Sink sink) {
        Vec3 c=WorldSlash.discCenter(d,camera,age);
        double r=d.radius(), fade=Math.clamp((age-80)/270.0,0,1);
        int color=((int)(255*(1-fade*fade))<<24)|(d.sky()?0xffe8a1:0xf2dcff);
        stamp(sink,"FOLLOW",c,d.right(),d.inward().reverse(),.46*r,color);
        // Repeat the original TRACE PATH / THEN CUT inscription around the rim.
        for (int i=0;i<16;i++) {
            double angle=(i+.5)*Math.PI/8;
            Vec3 radial=WorldSlash.radial(d,angle), tangent=WorldSlash.radial(d,angle+Math.PI/2);
            stamp(sink,i%2==0?"E_FIRST":"E_SECOND",c.add(radial.scale(.822*r)),
                tangent,radial,.14*r,color);
        }
        for (int i=0;i<8;i++) {
            double angle=i*Math.PI/4;
            Vec3 radial=WorldSlash.radial(d,angle), tangent=WorldSlash.radial(d,angle+Math.PI/2);
            Vec3 at=c.add(radial.scale(.50*r));
            if(i%2==1) stamp(sink,"FLOW",at,tangent,radial,.29*r,color);
            else {
                Vec3 gap=tangent.scale(r*(.008+.038*fade));
                stamp(sink,"WEDGE_A",at.subtract(gap),tangent,radial,.29*r,color);
                stamp(sink,"WEDGE_B",at.add(gap),tangent,radial,.29*r,color);
            }
        }
    }

    static void world(CleaveEffects.Blade blade, Vec3 camera, long age, boolean fullMarks, Sink sink) {
        if(age<0 || age>=WorldSlash.DURATION)return;
        if (blade.disc()!=null) {
            if (blade.disc().sky()) disc(blade.disc(),camera,age,sink);
            return;
        }
        Vec3 hit=blade.contact().subtract(camera);
        Vec3 view=hit.normalize();
        if(view.lengthSqr()<.5)return;
        Vec3 across=view.cross(new Vec3(0,1,0)).normalize();
        if(across.lengthSqr()<.5)across=new Vec3(1,0,0);
        Vec3 up=across.cross(view).normalize();
        Vec3 span=blade.end().subtract(blade.start());
        Vec3 right=span.subtract(view.scale(span.dot(view))).normalize();
        if(right.lengthSqr()<.5)right=across;
        double horizontal=right.dot(across);
        if(horizontal < -1e-7 || Math.abs(horizontal)<=1e-7 && right.dot(up)>0)right=right.reverse();
        Vec3 down=view.cross(right).normalize();
        double progress=Math.clamp((age-WorldSlash.REVEAL)/(double)(WorldSlash.DURATION-WorldSlash.REVEAL),0,1);
        // About eleven pixels high at 480p / 70° FOV, even on a far wall.
        double h=Math.clamp(hit.length()*.032,.06,8.2)*(blade.casterImpact()?1:.66);
        int alpha=(int)((blade.casterImpact()?250:166)*(1-progress));
        Vec3 center=hit.subtract(view.scale(h*.65)).subtract(down.scale(h*(1.15+progress)));
        if(blade.casterImpact()) {
            double gap=h*(.04+.8*progress);
            stamp(sink,"E_FIRST",center.subtract(right.scale(gap+h*SlashMarks.get("E_FIRST").aspect()*.5)),
                    right,down,h,alpha<<24|0xe0eaff);
            // The two original strokes of the severing wedge share a die at contact.
            // On the first color frames they peel apart across the real cutting plane.
            if(fullMarks && progress<.66) {
                double pulse=progress/.66;
                double separate=1-Math.pow(1-pulse,3);
                Vec3 offset=right.scale(h*(.14+.85*separate)).subtract(down.scale(h*1.6*separate));
                double size=h*(2.45-.74*separate);
                int edgeAlpha=(int)(210*(1-pulse)*(1-pulse));
                Vec3 die=hit.subtract(view.scale(h*.92));
                stamp(sink,"WEDGE_A",die.subtract(offset),right,down,size,edgeAlpha<<24|0xa091db);
                stamp(sink,"WEDGE_B",die.add(offset),right,down,size,edgeAlpha<<24|0xf2ebff);
            }
            stamp(sink,"E_SECOND",center.add(right.scale(gap+h*SlashMarks.get("E_SECOND").aspect()*.5)),
                    right,down,h,alpha<<24|0xe0eaff);
        }
        stamp(sink,"FOLLOW",hit.subtract(view.scale(h*.65)).add(down.scale(h*(.95+progress))),
                right,down,h*1.15,alpha<<24|0xe3cdff);
    }
}
