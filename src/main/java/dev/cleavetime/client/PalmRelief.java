package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.cleavetime.cleave.Cleave;
import java.util.List;
import java.util.function.BiFunction;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import static dev.cleavetime.client.RitualFrame.smooth;

/** One small relief per gesture. Points are in palm space, with positive z away from the caster. */
final class PalmRelief {
    private static final int STEPS=20;
    private static final double WIDTH=.88, HEIGHT=1.14;
    private final Vec3[] crest=new Vec3[STEPS+1], flank=new Vec3[STEPS+1], foot=new Vec3[STEPS+1];
    private List<SwipePath.Point> path=List.of();
    private Vec3[] trail=new Vec3[0];
    private Cut[] cuts=new Cut[0];
    private long contact=-1;

    private static Vec3 project(double u,double v,double depth) {
        return new Vec3((2*u-1)*WIDTH,(1-v)*HEIGHT+.095,depth);
    }

    // Use the same camera and reach as the outgoing gesture. The client only reads its own blocks.
    static PalmRelief sample(Minecraft mc,Vec3 eye,BiFunction<Double,Double,Vec3> ray) {
        var model=new PalmRelief();
        for(int i=0;i<=STEPS;i++) {
            double u=i/(double)STEPS;
            double v=0, distance=0;
            for(int row=0;row<=10;row++) {
                v=row*.1;
                distance=depth(mc,eye,ray.apply(u,v));
                if(distance>=0)break;
            }
            if(distance<0)continue;
            if(v>0) {
                for(double step:new double[]{.05,.025}) {
                    double test=depth(mc,eye,ray.apply(u,v-step));
                    if(test>=0){v-=step;distance=test;}
                }
            }
            model.crest[i]=project(u,v,.24+relief(distance));
            double middle=v+.54*(1-v);
            double slope=depth(mc,eye,ray.apply(u,middle));
            if(slope>=0)model.flank[i]=project(u,middle+.1*relief(slope),-.12+relief(slope));
            double base=depth(mc,eye,ray.apply(u,1.));
            if(base>=0)model.foot[i]=project(u,1,-.42+relief(base));
        }
        return model;
    }

    private static double depth(Minecraft mc,Vec3 eye,Vec3 ray) {
        var hit=mc.level.clip(new ClipContext(eye,eye.add(ray.scale(Cleave.range(true))),
                ClipContext.Block.COLLIDER,ClipContext.Fluid.ANY,mc.player));
        return hit.getType()==HitResult.Type.MISS?-1:eye.distanceTo(hit.getLocation());
    }
    private static double relief(double distance) {return Math.clamp((distance-44)*.012,-.32,.29);}

    void trace(List<SwipePath.Point> points,int w,int h) {
        if(points==path)return;
        path=points;
        trail=new Vec3[path.size()];
        cuts=new Cut[Math.max(0,trail.length-1)];
        for(int i=0;i<trail.length;i++) {
            var p=path.get(i);
            trail[i]=project(p.x()/w,p.y()/h,0);
            if(i==0)continue;
            Vec3 delta=trail[i].subtract(trail[i-1]),along=delta.normalize();
            cuts[i-1]=new Cut(trail[i-1],along,new Vec3(-along.y,along.x,0),delta.length());
        }
    }

    // Parametric interval on one wire. Clip against BOTH axes of each finite brush segment.
    private record Span(double lo,double hi) {
        static final Span FULL=new Span(0,1);
        Span within(double a,double b,double min,double max) {
            if(Math.max(a,b)<min || Math.min(a,b)>max)return null;
            if(a==b)return this;
            double u=(min-a)/(b-a),v=(max-a)/(b-a);
            double left=Math.max(lo,Math.min(u,v)),right=Math.min(hi,Math.max(u,v));
            return left<right?new Span(left,right):null;
        }
    }
    private record Cut(Vec3 start,Vec3 along,Vec3 normal,double length) {
        Span gap(Vec3 a,Vec3 b,double r) {
            if(length<1e-5)return null;
            Vec3 p=a.subtract(start),q=b.subtract(start);
            var band=Span.FULL.within(p.dot(normal),q.dot(normal),-r,r);
            return band==null?null:band.within(p.dot(along),q.dot(along),0,length);
        }
    }

    void contact(long now) {contact=now;}

    void draw(PoseStack mat,MultiBufferSource out,Vec3 origin,Vec3 right,Vec3 up,double alpha,boolean body,double scale) {
        double split=contact<0?0:smooth((Util.getMillis()-contact)/195.);
        var pen=new Pen(new HandLight(mat,out),origin,right,up,alpha,scale,split,body?2.35:1.);
        for(int i=0;i<=STEPS;i++) {
            if(i>0) {
                pen.edge(crest[i-1],crest[i],.013,0x46e3ff,1);
                pen.edge(flank[i-1],flank[i],.008,0x60caff,.76);
                pen.edge(foot[i-1],foot[i],.008,0x9b9aff,.74);
            }
            if(i%2==0) {
                pen.edge(crest[i],flank[i],.008,0x65d6ff,.64);
                pen.edge(flank[i],foot[i],.008,0x849bff,.55);
                if(i>0 && !body)pen.edge(crest[i-2],flank[i],.006,0x7acaff,.34);
            }
        }
        for(int i=1;i<trail.length;i++)
            pen.line(trail[i-1],trail[i],.016,0xff912e,(i==trail.length-1?1:.75)*(1-.85*split));
        if(trail.length>=2)pen.light.star(pen.at(trail[trail.length-1]),.18*scale,0xffda9c,alpha*(1-split));
    }

    private final class Pen {
        final HandLight light;
        final Vec3 center,x,y,z;
        final double scale,alpha,split,ink;
        Pen(HandLight light,Vec3 center,Vec3 right,Vec3 up,double alpha,double scale,double split,double ink) {
            this.light=light;this.center=center;this.scale=scale;this.alpha=alpha;this.split=split;
            this.ink=scale*ink;
            x=right.scale(scale);y=up.scale(scale);z=up.cross(right).scale(scale);
        }
        Vec3 at(Vec3 p){return center.add(x.scale(p.x)).add(y.scale(p.y)).add(z.scale(p.z));}
        void line(Vec3 a,Vec3 b,double width,int color,double power) {
            light.stroke(at(a),at(b),ink*width,ink*width,color,alpha*power);
        }
        void edge(Vec3 a,Vec3 b,double w,int color,double power) {
            if(a==null || b==null)return;
            if(split==0)line(a,b,w,color,power);
            else fragment(a,b,w,color,power,0);
        }
        // A folded stroke may cross the same wire twice. Only pass surviving pieces to later cuts.
        void fragment(Vec3 a,Vec3 b,double w,int color,double power,int from) {
            for(int i=from;i<cuts.length;i++){
                var slit=cuts[i].gap(a,b,.052*split);
                if(slit==null)continue;
                if(slit.lo>0) {
                    Vec3 end=a.lerp(b,slit.lo);
                    light.star(at(end),.064*scale,0xffcc78,alpha*split);
                    fragment(a,end,w,color,power,i+1);
                }
                if(slit.hi<1) {
                    Vec3 start=a.lerp(b,slit.hi);
                    light.star(at(start),.064*scale,0xffcc78,alpha*split);
                    fragment(start,b,w,color,power,i+1);
                }
                return;
            }
            line(a,b,w,color,power);
        }
    }
}
