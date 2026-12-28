package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** One continuous item face, scored from inside, then separated along the scores.
 * UVs stay attached to each shard, including the resource pack's transparent pixels. */
final class GaeBolgTotem {
    static final int END=1140;
    private static final class Enamel {
        static final RenderType type=RenderType.entityTranslucentEmissive(
                ResourceLocation.withDefaultNamespace("textures/item/totem_of_undying.png"),false);
        static final MultiBufferSource.BufferSource batch=MultiBufferSource.immediate(new ByteBufferBuilder(65536));
    }

    private record Piece(Vec3 pivot,Vec3[] rim) {}
    private static final List<Piece> pieces=fracture();

    // Cut once in item coordinates. Adjacent plates share their entire boundary
    // until the impact, with small chips at the heart and larger surviving wings.
    private static List<Piece> fracture() {
        double[][] seeds={{-1.5,5.4},{1.8,4.4},{-2,2.2},{.3,1.1},{2.5,1.8},
                {-5.4,1.8},{5.7,1.2},{-3.7,-1},{-.9,-.3},{1.3,-1.2},{3.9,-2.3},
                {-1.9,-3.5},{.7,-4},{-1.1,-6.5},{2.1,-6.6}};
        var sites=new ArrayList<Vec3>();
        for (var xy:seeds) sites.add(new Vec3(xy[0],xy[1],0));
        var result=new ArrayList<Piece>();
        for (var a:sites) {
            List<Vec3> rim=List.of(new Vec3(-8,-8,0),new Vec3(8,-8,0),new Vec3(8,8,0),new Vec3(-8,8,0));
            for (var b:sites) {
                if (b==a) continue;
                var edge=b.subtract(a);
                double middle=edge.dot(a.lerp(b,.5));
                var clipped=new ArrayList<Vec3>();
                var p=rim.getLast();
                double start=edge.dot(p)-middle;
                for (var q:rim) {
                    double end=edge.dot(q)-middle;
                    if ((start<=0)!=(end<=0)) clipped.add(p.lerp(q,start/(start-end)));
                    if (end<=0) clipped.add(q);
                    p=q;
                    start=end;
                }
                rim=clipped;
            }
            result.add(new Piece(a,rim.toArray(Vec3[]::new)));
        }
        return List.copyOf(result);
    }

    private record Plate(VertexConsumer ink,RitualMesh mesh,Vec3 pivot,Vec3 origin,Vec3 x,Vec3 y,Vec3 z) {
        Vec3 pos(Vec3 uv,double depth) {
            return origin.add(x.scale(uv.x-pivot.x)).add(y.scale(uv.y-pivot.y)).add(z.scale(depth));
        }
        void point(Vec3 uv,double depth,int color,int alpha) {
            Vec3 p=pos(uv,depth);
            ink.addVertex(mesh.transform(),(float)p.x,(float)p.y,(float)p.z)
                    .setColor(color>>16&255,color>>8&255,color&255,alpha)
                    .setUv((float)(8+uv.x)/16,(float)(8-uv.y)/16)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0,1,0);
        }
        void paint(Vec3[] rim,int alpha,double score,double gap,boolean low) {
            Vec3 a=rim[rim.length-1];
            for (var b:rim) {
                point(a,0,0xffffff,alpha); point(b,0,0xffffff,alpha);
                point(pivot,0,0xffffff,alpha); point(pivot,0,0xffffff,alpha);
                if (gap>0) {
                    int wall=b.y>a.y?0xffad42:0x8c4123;
                    point(b,0,wall,alpha); point(a,0,wall,alpha);
                    point(a,-.52*gap,wall,alpha); point(b,-.52*gap,wall,alpha);
                }
                Vec3 mid=a.lerp(b,.5);
                double cut=score*Math.clamp(1.65-mid.length()*.175,0,1);
                if (cut>.01) {
                    // Use the live alpha on the scored edges too, including the void between the wings.
                    int dark=(int)(alpha*cut);
                    double width=.097*cut;
                    point(a,.025,0x360316,dark); point(b,.025,0x360316,dark);
                    point(b.lerp(pivot,width),.025,0x360316,dark);
                    point(a.lerp(pivot,width),.025,0x360316,dark);
                    if (mid.lengthSqr()<9 && a.y<b.y) {
                        Vec3 start=pos(a,.052),end=pos(b,.052);
                        double w=x.length()*cut;
                        if (!low) mesh.shaft(start,end,w*.38,w*.18,0xf62528,dark/2,0);
                        mesh.shaft(start,end,w*.14,w*.035,0xffefb3,dark,dark/3);
                    }
                }
                a=b;
            }
        }
    }

    static void draw(RitualMesh mesh,Camera camera,boolean self,Vec3 at,long ms,boolean low) {
        if (ms<0 || ms>=END) return;
        Vec3 right=new Vec3(new Vector3f(1,0,0).rotate(camera.rotation()));
        Vec3 up=new Vec3(new Vector3f(0,1,0).rotate(camera.rotation()));
        Vec3 normal=right.cross(up);
        Vec3 center=self?normal.scale(-.345):at.add(0,.87,0).add(normal.scale(.37));
        if (!self && (center.dot(normal)>-.25 || center.lengthSqr()>48*48)) return;
        double snap=GaeBolgStance.ramp(ms,0,124), brace=GaeBolgStance.ramp(ms,110,294);
        double score=GaeBolgStance.ramp(ms,106,282)*(1-GaeBolgStance.ramp(ms,352,530));
        double split=GaeBolgStance.ramp(ms,282,367), flash=split*(1-GaeBolgStance.ramp(ms,366,497));
        double unit=(self?.0103:.050)*(.48+.6*snap-.1*brace+.045*flash);
        center=center.add(up.scale(unit*(-3.8*(1-snap)+.7*brace))).add(right.scale(unit*.14*score*Math.sin(ms*.104)));
        var ink=Enamel.batch.getBuffer(Enamel.type);
        // Settle the complete icon first. Rotating each cell around its own hinge
        // before the break would open hairline gaps in the undamaged face.
        double lift=1-snap,turn=-.165*lift+.045*brace;
        var sweep=right.scale(Math.cos(turn)).add(up.scale(Math.sin(turn)));
        var high=normal.cross(sweep);
        var east=sweep.scale(Math.cos(.45*lift)).subtract(normal.scale(Math.sin(.45*lift)));
        var north=high.scale(Math.cos(.14*lift)).add(east.cross(high).scale(Math.sin(.14*lift)));
        var facing=east.cross(north);
        int i=0;
        for (var piece:pieces) {
            var p=piece.pivot;
            double t=Math.max(0,ms-285-5*p.length())*.001;
            double kick=1-Math.exp(-10*t);
            double lean=Math.sin(++i*37.);
            double yaw=(i%2==0?1:-1)*(.75*kick+(2.2+lean)*t);
            double roll=lean*(.51*kick+4.1*t);
            double pitch=Math.cos(13.*i)*(.57*kick+2.5*t);
            double spread=1+.48*kick+.98*t;
            double x=p.x*spread+Math.signum(p.x)*((1.1+.57*lean)*kick+3.6*t);
            double y=p.y*spread+(2+1.7*Math.cos(12.*i))*kick+2.7*t-32*t*t;
            double z=(Math.sin(5.3*i)*3.8-.85)*kick-4*t;
            var root=center.add(east.scale(unit*x)).add(north.scale(unit*y)).add(facing.scale(unit*z));
            var across=east.scale(Math.cos(roll)).add(north.scale(Math.sin(roll)));
            var vertical=facing.cross(across);
            var u=across.scale(Math.cos(yaw)).add(facing.scale(Math.sin(yaw)));
            var v=vertical.scale(Math.cos(pitch)).add(u.cross(vertical).scale(Math.sin(pitch)));
            var plate=new Plate(ink,mesh,p,root,u.scale(unit),v.scale(unit),u.cross(v).scale(unit));
            int alpha=(int)(255*GaeBolgStance.ramp(ms,0,53)*(1-GaeBolgStance.ramp(ms,572+lean*125,1073+lean*65)));
            if (alpha>0) plate.paint(piece.rim,alpha,score,split,low);
            if (kick>0 && !low && alpha>0) {
                var ember=plate.pos(p,.44);
                var drift=right.scale(unit*x*.13).add(up.scale(unit*(y-p.y)*.17));
                double hot=Math.max(0,1-t*2.6);
                int tint=(i%4==0?0x87fbd0:0xffbf43);
                mesh.shaft(ember,ember.subtract(drift),unit*.31*hot,0,tint,(int)(hot*alpha),0);
                mesh.spark(ember,unit*(1.3+.68*lean),tint,(int)(alpha*.62*hot));
            }
        }
        Enamel.batch.endBatch(Enamel.type);
        // A single barb prises the tablet apart at its scored chest.
        double prick=GaeBolgStance.ramp(ms,167,314)*(1-GaeBolgStance.ramp(ms,336,464));
        if (prick<=0) return;
        var heart=center.add(normal.scale(unit*2)).add(up.scale(-.8*unit));
        var cut=right.scale(unit).add(up.scale(unit*.42));
        var knee=heart.subtract(cut.scale(1.17*prick));
        var tip=heart.add(cut.scale(3.65*prick)).add(up.scale(unit*.62*prick));
        GaeBolgScar.spine(mesh,knee,tip,normal,unit*.61*prick,0,prick,low);
        GaeBolgScar.spine(mesh,heart,heart.subtract(cut.scale(3.45*prick)),normal,unit*.42*prick,0,prick,low);
        GaeBolgScar.spine(mesh,knee,knee.add(up.scale(unit*2.17*prick)),normal,unit*.37*prick,0,prick,low);
        if (flash>0) {
            var core=heart.add(normal.scale(unit*.68));
            mesh.shaft(core.subtract(cut.scale(8)),core,0,unit*.31,0xff712c,0,(int)(225*flash));
            mesh.shaft(core,core.add(cut.scale(9)),unit*.29,0,0xffedb4,(int)(230*flash),0);
            mesh.spark(core,unit*3.3,0xffb437,(int)(210*flash));
        }
    }
}
