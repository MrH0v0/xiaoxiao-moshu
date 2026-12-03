package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.sword.SwordForm;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Random;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static dev.cleavetime.client.RitualFrame.smooth;

/** Cached surface samples in grip coordinates. Only cells near the advancing seam are animated. */
final class ProjectedRelic {
    static final Vec3 ORB=new Vec3(.05,.752,0);
    private static final double STEP=.024;
    private static final ResourceLocation PIXEL=CleaveTime.id("textures/effect/projection_cell.png");
    private static final ResourceLocation GOLD=CleaveTime.id("textures/effect/excalibur_sword.png"),
            BLACK=CleaveTime.id("textures/effect/morgan_sword.png");
    private static final int[] SHADES={0xffffff,0xa35227,0xffcd56,0xffeed1,0xee1230};
    private static final class Shapes {
        static final ProjectedRelic SWORD=new ProjectedRelic(false), STAFF=new ProjectedRelic(true);
    }
    private record Vertex(Vec3 p,double u,double v) {
        Vertex mix(Vertex b,double t){return new Vertex(p.lerp(b.p,t),u+(b.u-u)*t,v+(b.v-v)*t);}
    }
    private record Face(Vertex a,Vertex b,Vertex c,Vertex d,double at,int color) {}
    private record Cell(Vec3 destination,Vec3 drift,double at,double twist,double seed,int material) {}
    private final boolean staff;
    private final List<Face> complete=new ArrayList<>(),pieces=new ArrayList<>();
    private final List<Cell> cells;
    private final HashMap<Integer,Cell> lattice=new HashMap<>();
    private static final SwordRelic.Pose LOCAL=new SwordRelic.Pose(Vec3.ZERO,new Vec3(0,1,0),new Vec3(1,0,0));
    private static Vertex tex(boolean blade,double x,double y,double z){
        return new Vertex(LOCAL.point(x,y,z,blade),x/256,y/1024);
    }
    private ProjectedRelic(boolean staff){
        this.staff=staff;
        if(staff)crook();
        else SwordRelic.shape((blade,x,y,z,i,j,k,l,m,n,s,t,u) ->
            face(tex(blade,x,y,z),tex(blade,i,j,k),tex(blade,l,m,n),tex(blade,s,t,u),0,0xffffff));
        cells=List.copyOf(lattice.values());
        lattice.clear();
    }
    private double snap(Vec3 p,int material){
        double y=Math.abs(p.y-.095);
        if(staff) y=material==4?1.32-.32*p.distanceTo(ORB):p.y<0?-p.y*.62:p.y+.34*Math.max(p.x,0);
        else if(p.y<.33)y=.84*y+.54*Math.abs(p.x);
        return .23+.66*Math.clamp(y/1.4,0,1);
    }
    private void sample(Vec3 p,int material){
        int x=(int)Math.round(p.x/STEP),y=(int)Math.round(p.y/STEP),z=(int)Math.round(p.z/STEP);
        int id=(y*64+x)*64+z;
        if(lattice.containsKey(id))return;
        Vec3 center=new Vec3(x*STEP,y*STEP,z*STEP);
        Random r=new Random(4739191L*id);
        double angle=r.nextDouble()*Math.PI*2, spread=.04+.18*Math.pow(r.nextDouble(),2);
        Vec3 drift=new Vec3(Math.sin(angle),.62*(r.nextDouble()-.35),Math.cos(angle)).scale(spread);
        lattice.put(id,new Cell(center,drift,snap(center,material)+.063*r.nextDouble(),r.nextDouble()*2-1,r.nextDouble(),material));
    }
    private void face(Vertex a,Vertex b,Vertex c,Vertex d,int material,int color){
        if(staff)complete.add(new Face(a,b,c,d,0,color));
        // Split along the longer direction, preserving UVs along the original bevel.
        if(a.p.distanceTo(b.p)>a.p.distanceTo(d.p)){
            Vertex old=a;a=b;b=c;c=d;d=old;
        }
        int rows=Math.max(1,(int)Math.ceil(Math.max(a.p.distanceTo(d.p),b.p.distanceTo(c.p))/STEP));
        Vertex left=a,right=b;
        for(int i=1;i<=rows;i++){
            Vertex l=a.mix(d,i/(double)rows),r=b.mix(c,i/(double)rows);
            pieces.add(new Face(left,right,r,l,snap(left.p.lerp(r.p,.5),material)+.021,color));
            for(int k=0;k<=2;k++){
                Vec3 first=left.p.lerp(l.p,k*.5),end=right.p.lerp(r.p,k*.5);
                int n=Math.max(1,(int)Math.ceil(first.distanceTo(end)*2/STEP));
                for(int j=0;j<=n;j++)sample(first.lerp(end,j/(double)n),material);
            }
            left=l;right=r;
        }
    }
    private static Vertex plain(Vec3 p){return new Vertex(p,.016,.016);}
    private void section(int material,Vec3[] prev,Vec3[] next){
        for(int j=0;j<prev.length;j++){
            int k=(j+1)%prev.length;
            Vec3 n=prev[j].subtract(next[j]).cross(next[k].subtract(prev[j])).normalize();
            double highlight=Math.abs(n.dot(new Vec3(.46,.43,.76)));
            int color=blend(0x180e21,SHADES[material],.57+.43*highlight);
            if(material==4)color=blend(0x870f42,0xff563b,.18+.76*highlight);
            if(material==2 || material==4)color=blend(color,0xffeedb,Math.pow(highlight,16)*.78);
            face(plain(prev[j]),plain(prev[k]),plain(next[k]),plain(next[j]),material,color);
        }
    }
    // Rows describe center, half-width, half-depth and tilt of an octagonal wood section.
    private void wood(int material,double[][] rows){
        Vec3[] prev=null;
        for(var row:rows){
            double tilt=row.length>4?row[4]:0;
            Vec3[] ring=new Vec3[8];
            for(int k=0;k<8;k++){
                double a=(k+.5)*Math.PI/4,r=Math.cos(a)*row[2];
                ring[k]=new Vec3(row[0]+r*Math.cos(tilt),row[1]+r*Math.sin(tilt),row[3]*Math.sin(a));
            }
            if(prev!=null)section(material,prev,ring);
            if(prev==null || row==rows[rows.length-1])
                for(int k=1;k<7;k++)face(plain(ring[0]),plain(ring[k]),plain(ring[k+1]),plain(ring[0]),material,SHADES[material]);
            prev=ring;
        }
    }
    private void crook(){
        wood(1,new double[][]{{0,-.82,.005,.005},{0,-.73,.026,.023},{0,-.48,.021,.02},{0,.28,.027,.027},
            {0,.47,.034,.034},{.005,.57,.056,.042,.27},{-.13,.68,.045,.042,.72},{-.152,.84,.037,.036,-.10},
            {-.092,.92,.042,.034,-.85},{.082,.925,.03,.031,-1.42}});
        wood(1,new double[][]{{.07,.885,.012,.016},{.08,.939,.046,.033,.04},{.036,1.067,.064,.025,.38},{.007,1.085,.006,.012,.38}});
        for(double y:new double[]{-.22,.245,.458,.507}){
            double r=y>.5?.047:y>.4?.039:.035;
            wood(2,new double[][]{{0,y-.013,r-.003,r-.003},{0,y-.009,r,r},{0,y+.009,r,r},{0,y+.013,r-.003,r-.003}});
        }
        for(double t:new double[]{.45,.73}){
            double x=.005-.135*t,y=.57+.11*t;
            wood(2,new double[][]{{x+.009,y-.008,.056,.046,.65},{x-.009,y+.008,.056,.046,.65}});
        }
        for(int i=0;i<10;i++){
            double y=-.21+.044*i;
            wood(3,new double[][]{{0,y,.030,.030,-.17},{0,y+.044,.028,.028,-.17}});
        }
        Vec3[] prev=null;
        for(int j=0;j<=6;j++){
            double lat=Math.PI*(j/6.-.5),r=.072*Math.cos(lat);
            Vec3[] ring=new Vec3[10];
            for(int i=0;i<10;i++){
                double lon=(i+(j%2)*.5)*Math.PI/5;
                ring[i]=ORB.add(r*Math.cos(lon),.073*Math.sin(lat),r*Math.sin(lon));
            }
            if(prev!=null)section(4,prev,ring);
            prev=ring;
        }
    }
    static int blend(int a,int b,double mix){
        int w=(int)(Math.clamp(mix,0,1)*256),v=256-w;
        return (((a&0xff00ff)*v+(b&0xff00ff)*w)>>>8&0xff00ff)|(((a&0xff00)*v+(b&0xff00)*w)>>>8&0xff00);
    }
    private static void emit(VertexConsumer ink,Matrix4f mat,Vertex v,int tint,int light){
        ink.addVertex(mat,(float)v.p.x,(float)v.p.y,(float)v.p.z).setColor(0xff000000|tint)
            .setUv((float)v.u,(float)v.v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0,1,0);
    }
    private static final int[][] FACES={{0,1,3,2},{4,6,7,5},{0,4,5,1},{2,3,7,6},{0,2,6,4},{1,5,7,3}};
    private static void cube(VertexConsumer ink,Matrix4f mat,int color,double gleam){
        for(int i=0;i<6;i++){
            int shade=blend(0x211533,color,Math.min(1,.74+i%3*.13+gleam*.31));
            for(int j=0;j<4;j++){
                int corner=FACES[i][j];
                ink.addVertex(mat,(corner&1)-.5f,((corner>>1)&1)-.5f,(corner>>2)-.5f)
                        .setColor(0xff000000|shade).setUv(j==1||j==2?1:0,j>=2?1:0)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0,1,0);
            }
        }
    }
    static Vec3 relative(SwordRelic.Pose p,Vec3 v){
        return p.grip().add(p.cross().scale(v.x*p.units())).add(p.axis().scale(v.y*p.units()))
                .add(p.cross().cross(p.axis()).scale(v.z*p.units()));
    }
    static void draw(PoseStack poses,MultiBufferSource out,int light,SwordForm form,SwordRelic.Pose pose,double progress){
        if(progress<=0)return;
        boolean staff=form==null,dark=form==SwordForm.MORGAN;
        var mesh=staff?Shapes.STAFF:Shapes.SWORD;
        var basis=new Matrix4f(poses.last().pose()).translate((float)pose.grip().x,(float)pose.grip().y,(float)pose.grip().z)
            .mul(new Matrix4f().setColumn(0,vector(pose.cross())).setColumn(1,vector(pose.axis()))
                .setColumn(2,vector(pose.cross().cross(pose.axis())))).scale((float)pose.units());
        var solid=out.getBuffer(RenderType.entityCutoutNoCull(staff?PIXEL:dark?BLACK:GOLD));
        int lit=staff?LightTexture.FULL_BRIGHT:SwordRelic.lit(light,0);
        for(Face f:staff && progress>=1?mesh.complete:mesh.pieces){
            double age=progress-f.at;
            if(age<0)continue;
            int c=staff?blend(f.color,0xfff2c5,1-smooth(age/.08)):0xffffff;
            int brightness=age<.083?LightTexture.FULL_BRIGHT:lit;
            emit(solid,basis,f.a,c,brightness);emit(solid,basis,f.b,c,brightness);
            emit(solid,basis,f.c,c,brightness);emit(solid,basis,f.d,c,brightness);
        }
        int glow=staff?0xff952c:dark?0xff224d:0xffda74;
        if(progress<1){
            var ink=out.getBuffer(RenderType.entityCutoutNoCull(PIXEL));
            Matrix4f m=new Matrix4f();
            for(Cell cell:mesh.cells){
                double age=progress-cell.at,life=.165+.06*cell.seed;
                if(age<=-life || age>=.045)continue;
                double t=1+age/life, travel=1-smooth((t-.21)/.79);
                Vec3 pos=cell.destination.add(cell.drift.yRot((float)(.39*travel)).scale(travel));
                float size=(float)(STEP*smooth(t/.2)*(.45+.56*smooth((t-.14)/.74))*(1-smooth(age/.045)));
                m.set(basis).translate((float)pos.x,(float)pos.y,(float)pos.z)
                        .rotateZ((float)(cell.twist*travel)).rotateX((float)((cell.seed-.5)*2*travel)).scale(size);
                int highlight=cell.material==4?0xff1942:glow;
                int color=staff?SHADES[cell.material]:dark?0x501032:0xfff5d5;
                double gleam=smooth((age+.038)/.043);
                color=blend(color,cell.seed<.14 && t<.42?0x69cfff:highlight,.43+.34*cell.seed);
                cube(ink,m,blend(color,blend(highlight,0xffffff,.68),gleam),gleam);
            }
        }
        var sparks=new HandLight(poses,out);
        if(progress<1){
            double y=(staff?0:.095)+Math.max(0,(progress-.23)*2.12);
            Vec3 center=staff && progress>.81?ORB:new Vec3(staff && y>.62 && y<.93?-.11:0,Math.min(y,staff?1.07:1.48),0);
            double strength=smooth(progress/.23)*(1-smooth((progress-.96)/.04));
            double end=smooth((progress-.87)/.09);
            sparks.star(relative(pose,center),(.17+.024*Math.sin(progress*45)+.065*end)*pose.units(),glow,strength);
            // Brief glints follow individual near-field blocks as they settle. No persistent outline.
            for(Cell cell:mesh.cells){
                if(cell.seed<.93)continue;
                double t=1+(progress-cell.at)/(.165+.06*cell.seed);
                if(t<0 || t>1)continue;
                double travel=1-smooth((t-.21)/.79);
                Vec3 pos=cell.destination.add(cell.drift.yRot((float)(.39*travel)).scale(travel));
                sparks.star(relative(pose,pos),.033*pose.units(),cell.material==4?0xff3844:glow,Math.sin(Math.PI*t)*.98);
            }
        }
        if(staff && progress>.88)sparks.star(relative(pose,ORB),.145*pose.units(),0xff6833,smooth((progress-.88)/.10));
    }
    private static org.joml.Vector4f vector(Vec3 v){return new org.joml.Vector4f((float)v.x,(float)v.y,(float)v.z,0);}
}
