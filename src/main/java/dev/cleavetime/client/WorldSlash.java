package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.cleave.CleaveEffects;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Hand-shaped cross sections in stroke coordinates. The x-axis connects the actual cut contacts. */
final class WorldSlash {
    static final int DURATION = 350;
    static final int REVEAL = 80;
    private static final int INK=0x111222, ICE=0xdceafa, VIOLET=0x9b87c9;
    // Adjacent samples share the same ridge so the fine edges follow every bend.
    private static final double[] RIDGE={0,.16,.12,-.10,-.06,.08,.02,0};

    private record Brush(VertexConsumer out, Matrix4f pose, Vec3 a, Vec3 span, Vec3 side, int alpha) {
        void vertex(double x,double y,int rgb) {
            out.addVertex(pose,(float)(a.x+span.x*x+side.x*y),
                    (float)(a.y+span.y*x+side.y*y),(float)(a.z+span.z*x+side.z*y))
                    .setColor(rgb>>16 & 255,rgb>>8 & 255,rgb & 255,alpha);
        }
        void strip(double x0,double lo0,double hi0,double x1,double lo1,double hi1,int low,int high) {
            vertex(x0,lo0,low); vertex(x1,lo1,low); vertex(x1,hi1,high); vertex(x0,hi0,high);
        }
        // Unequal shoulders leave pointed, asymmetric pieces of torn pressure behind the cut.
        void shard(double x0,double y0,double xm,double ym,double xm2,double ym2,double x1,double y1,int col) {
            vertex(x0,y0,col);vertex(xm,ym,col);vertex(x1,y1,col);vertex(xm2,ym2,col);
        }
    }

    static boolean draw(VertexConsumer out,Matrix4f pose,CleaveEffects.Blade blade,Vec3 camera,long age) {
        Vec3 hit=blade.contact().subtract(camera);
        double fade=Math.clamp((age-REVEAL)/(double)(DURATION-REVEAL),0,1);
        if (blade.disc()!=null && blade.disc().sky()) skyEdge(out,pose,blade.disc(),camera,fade);
        Vec3 incoming=blade.contact().subtract(blade.start()),outgoing=blade.end().subtract(blade.contact());
        if(incoming.lengthSqr()<1e-10)incoming=outgoing.normalize().scale(.20);
        boolean visible=section(out,pose,hit.subtract(incoming),incoming,hit,fade,false);
        // The outgoing half grows from the contact. Shared endpoints make consecutive stroke segments meet.
        double reach=age<REVEAL?0:Math.min(1,.35+(age-REVEAL)/74.0);
        if(reach>0)visible|=section(out,pose,hit,outgoing.scale(reach),hit,fade,blade.terrain());
        return visible || blade.disc()!=null;
    }

    // Only the seam and the ejected fragments live in the world. The seal stays in the hand.
    private static void skyEdge(VertexConsumer out,Matrix4f pose,CleaveEffects.Disc d,Vec3 camera,double fade) {
        Vec3 c=d.center().subtract(camera), normal=d.right().cross(d.inward());
        double r=d.radius(), kick=1-Math.pow(1-fade,4);
        int alpha=(int)(255*(1-fade*fade));
        // Give the edge real thickness so even the caster sees the black core.
        Brush edge=new Brush(out,pose,c.subtract(d.inward().scale(.025*r)),
            d.right().scale(r),normal.scale(r*(.55-.42*fade)),alpha);
        edge.shard(-1.04,0,0,.043,1.04,0,0,-.043,0x100b20);
        for(int sign:new int[]{-1,1}) {
            int color=sign>0?0xffd269:0x8defff;
            edge.strip(-1.04,0,0,0,sign*.043,sign*.059,0xffffff,color);
            edge.strip(0,sign*.043,sign*.059,1.04,0,0,0xffffff,color);
        }
        var random=new java.util.Random(731);
        for(int i=0;i<112;i++) {
            int sign=(i&1)==0?1:-1;
            double x=random.nextDouble()*2-1;
            Vec3 velocity=normal.scale(sign*(.08+.42*random.nextDouble()))
                .add(d.right().scale(.20*x)).subtract(d.inward().scale(.16*random.nextDouble()));
            Vec3 p=c.add(d.right().scale(x*r)).add(velocity.scale(r*(.08+kick)))
                .subtract(d.inward().scale(r*.09));
            double size=r*(.007+.015*random.nextDouble())*(1-.65*fade);
            Vec3 dir=velocity.normalize(), side=dir.cross(p.normalize()).normalize();
            Brush spark=new Brush(out,pose,p,dir.scale(size),side.scale(size),alpha);
            int color=i%3==0?0xffffff:sign>0?0xffb638:0x63eaff;
            spark.shard(-2-8*(1-kick),0,0,.65,2,0,0,-.65,color);
            if(i%7==0)spark.shard(0,-2,-.4,0,0,2,.4,0,0xffffff);
        }
    }

    private static boolean section(VertexConsumer out,Matrix4f pose,Vec3 origin,Vec3 span,Vec3 hit,double t,boolean chips){
        if(span.lengthSqr()<1e-10)return false;
        Vec3 side=span.cross(hit).normalize();
        if(side.lengthSqr()<.5) {
            Vec3 reference=Math.abs(span.normalize().y)<.9 ? new Vec3(0,1,0) : new Vec3(1,0,0);
            side=span.cross(reference).normalize();
        }
        double width=Math.min(span.length()*.06,Math.clamp(hit.length()*.008,.078,.48));
        
        Brush b=new Brush(out,pose,origin,span,side.scale(width),(int)(255*(1-t)));
        for(int i=0;i<RIDGE.length-1;i++){
            double x=i/(double)(RIDGE.length-1),next=(i+1)/(double)(RIDGE.length-1);
            double l=RIDGE[i],r=RIDGE[i+1];
            double w=.22+.78*Math.sin(Math.PI*x),v=.22+.78*Math.sin(Math.PI*next);
            b.strip(x,l-w,l+w,next,r-v,r+v,INK,INK);
            b.strip(x,l+w,l+w+.32,next,r+v,r+v+.32,ICE,ICE);
            if(i==2 || i==5)b.strip(x,l-w-.22,l-w,next,r-v-.22,r-v,VIOLET,VIOLET);
        }
        if(chips){
            for(int i=0;i<3;i++){
                double x=.14+.24*i+t*.09,y=(i%2==0?1:-1)*(1+t*(3+i));
                b.shard(x,y,x+.018,y+.8,x+.011,y-.3,x+.04,y+.1,i==1?0x77767d:0x525361);
            }
        }
        return true;
    }

    static void drawLips(VertexConsumer out,Matrix4f pose,CleaveEffects.Blade blade,Vec3 camera,long age) {
        var lips=blade.lips();
        for(int i=0;i<lips.size();i++) {
            // A few cool glints remain on verified exposed voxel edges.
            if(i!=0 && i!=lips.size()/3 && i!=lips.size()-1)continue;
            double heat=Math.clamp((age-55-i*2)/60.0,0,1)*Math.clamp((540-age-i*3)/210.0,0,1);
            if(heat<=0)continue;
            var lip=lips.get(i);
            Vec3 pos=lip.center().subtract(camera);
            Vec3 tangent=Vec3.atLowerCornerOf(lip.tangent().getNormal());
            double length=i==0?.44:i==lips.size()-1?.18:.29;
            Brush b=new Brush(out,pose,pos.subtract(tangent.scale(length)),tangent.scale(2*length),
                    tangent.cross(pos).normalize().scale(.05+.045*heat),(int)(225*heat));
            b.shard(0,0,.32,.95,.41,-.55,1,0,ICE);
        }
    }
}

