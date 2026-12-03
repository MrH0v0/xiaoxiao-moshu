package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.*;
import dev.cleavetime.cleave.SkyCut;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class SplitSky {
    private static final Vec3[] lines={Vec3.ZERO,Vec3.ZERO};
    private static final long[] began=new long[2];
    public static void receive(SkyCut.State state) {
        for(int i=0;i<2;i++) {
            Vec3 next=i==0?state.sun():state.moon();
            if(!state.animate())began[i]=Util.getMillis()-2000;
            else if(!lines[i].equals(next))began[i]=Util.getMillis();
            lines[i]=next;
        }
    }

    private record Point(double x,double y) {
        double distance(Vec3 line){return line.x*x+line.y*y-line.z;}
    }
    private static final List<Point> SQUARE=List.of(new Point(-1,-1),new Point(1,-1),new Point(1,1),new Point(-1,1));
    private static List<Point> half(Vec3 line,int side) {
        List<Point> points=new ArrayList<>(5);
        Point a=SQUARE.getLast();
        for(Point b:SQUARE) {
            double da=a.distance(line)*side,db=b.distance(line)*side;
            if(da*db<0) {
                double t=da/(da-db);
                points.add(new Point(a.x+(b.x-a.x)*t,a.y+(b.y-a.y)*t));
            }
            if(db>=0)points.add(b);
            a=b;
        }
        return points;
    }

    // Keep vanilla's transformed positions, active texture, moon tile and weather blend.
    public static MeshData split(MeshData original,int body) {
        Vec3 line=lines[body];
        var level=Minecraft.getInstance().level;
        if(line.lengthSqr()==0 || level==null || level.dimension()!=Level.OVERWORLD)return original;
        float[] quad=new float[20];
        original.vertexBuffer().duplicate().order(ByteOrder.nativeOrder()).asFloatBuffer().get(quad);
        original.close();
        double t=Math.clamp((Util.getMillis()-began[body]-90)/850.0,0,1);
        double snap=1-Math.pow(1-t,4);
        double gap=.055*snap+.052*Math.sin(Math.PI*t)*(1-t);
        double slip=.036*snap;
        var out=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_TEX);
        for(int side:new int[]{-1,1}) {
            var poly=half(line,side);
            double dx=side*(line.x*gap-line.y*slip),dy=side*(line.y*gap+line.x*slip);
            for(int i=1;i<poly.size()-1;i++) {
                vertex(out,quad,poly.getFirst(),dx,dy);
                vertex(out,quad,poly.get(i),dx,dy);
                vertex(out,quad,poly.get(i+1),dx,dy);
            }
        }
        return out.buildOrThrow();
    }
    private static float value(float[] q,int k,double x,double y) {
        return (float)(q[k]+(q[5+k]-q[k])*(x+1)*.5+(q[15+k]-q[k])*(y+1)*.5);
    }
    private static void vertex(BufferBuilder out,float[] q,Point p,double dx,double dy) {
        double x=p.x+dx,y=p.y+dy;
        out.addVertex(value(q,0,x,y),value(q,1,x,y),value(q,2,x,y))
            .setUv(value(q,3,p.x,p.y),value(q,4,p.x,p.y));
    }
}
