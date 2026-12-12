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
    // Staff space is in blocks, with the middle of the closed fist at the origin.
    private static final double HEEL=-.74, CROWN=HEEL+1.50;
    static final Vec3 ORB=new Vec3(-.023,.486,0);
    static final double ORB_LIGHT=.090;
    private static final double STEP=.024;
    private static final ResourceLocation PIXEL=CleaveTime.id("textures/effect/projection_cell.png");
    private static final ResourceLocation GOLD=CleaveTime.id("textures/effect/excalibur_sword.png"),
            BLACK=CleaveTime.id("textures/effect/morgan_sword.png");
    private static final int[] SHADES={0xffffff,0x9d5033,0xffbc39,0xfff0da,0xee1230};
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
    private static Vertex tex(SwordRelic.Corner c) {
        return new Vertex(c.p(),c.u(),c.v());
    }
    private ProjectedRelic(boolean staff){
        this.staff=staff;
        if(staff)crook();
        else for(var f:SwordRelic.Mesh.SURFACE)
            face(tex(f.a()),tex(f.b()),tex(f.c()),tex(f.d()),0,f.tint());
        cells=List.copyOf(lattice.values());
        lattice.clear();
    }
    private double snap(Vec3 p,int material){
        if(staff){
            if(material==4)return .836+.04*(p.y-ORB.y)/.054;
            // Grow both ends from the palm. Leave the ruby suspended until the hook closes.
            return .23+.53*(p.y<0?p.y/HEEL:p.y/CROWN);
        }
        double y=Math.abs(p.y-.095);
        if(p.y<.33)y=.84*y+.54*Math.abs(p.x);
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
            int color=blend(0x241428,SHADES[material],.48+.52*highlight);
            if(material==3)color=blend(0x82748a,SHADES[3],.36+.64*highlight);
            if(material==4){
                Vec3 facet=prev[j].lerp(next[k],.5).subtract(ORB).normalize();
                // Keep the catchlight on the upper facets on both sides of the crystal.
                highlight=Math.max(0,.42*facet.x+.57*facet.y+.70*Math.abs(facet.z));
                color=blend(0x6d0829,0xff3620,.1+.90*highlight);
            }
            if(material==2 || material==4)color=blend(color,0xfff3da,Math.pow(highlight,18));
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
        // Bent heel, a long tapered shaft, then a flared neck turning into an open wooden arch.
        wood(1,new double[][]{
            {-.021,HEEL,.005,.009},{.011,-.683,.026,.018,.32},{0,-.625,.016,.015},
            {0,-.435,.013,.014},{0,.233,.015,.015},{-.003,.299,.020,.019},
            {-.001,.357,.036,.028,.27},{-.007,.395,.047,.032,.96},
            {-.063,.433,.035,.028,.97},{-.092,.463,.026,.024,.69},
            {-.112,.514,.017,.017,.10},{-.103,.579,.017,.018,-.38},
            {-.076,.626,.022,.021,-1.22},{-.042,.613,.017,.016,-2.06},
            {.021,.574,.015,.015,-2.18},{.041,.551,.010,.014,-2.47}});
        // Flat, obliquely cut crest. Its high corner is the top of the 1.50 block silhouette.
        double tilt=-.40, top=CROWN+.053*Math.cos(Math.PI/8)*Math.sin(tilt);
        wood(1,new double[][]{{.033,.553,.012,.012},{.032,.584,.023,.021,.10},
                {.046,.704,.053,.031,tilt},{.046,top,.053,.031,tilt}});
        // The two raised brass bindings run around the bend, clear of the exposed shaft.
        wood(2,new double[][]{{-.030,.409,.046,.034,.99},{-.034,.412,.047,.035,.99},
                {-.050,.423,.044,.034,.99},{-.053,.426,.040,.031,.99}});
        wood(2,new double[][]{{-.067,.436,.037,.030,.90},{-.070,.439,.039,.032,.90},
                {-.082,.452,.034,.029,.84},{-.085,.455,.031,.027,.84}});
        // Bias the cloth towards the heel. Raised overlaps remain visible on both sides of the fist.
        for(int i=0;i<15;i++){
            double y=-.399+.042*i;
            wood(3,new double[][]{{0,y,.016,.016,-.24},{0,y+.004,.019,.019,-.24},
                    {0,y+.042,.017,.017,-.24}});
        }
        Vec3[] prev=null;
        for(int j=0;j<=8;j++){
            double lat=Math.PI*(j/8.-.5),r=.054*Math.cos(lat);
            Vec3[] ring=new Vec3[12];
            for(int i=0;i<ring.length;i++){
                double lon=i*Math.PI/6;
                ring[i]=ORB.add(r*Math.cos(lon),.054*Math.sin(lat),r*Math.sin(lon));
            }
            if(prev!=null)section(4,prev,ring);
            prev=ring;
        }
    }
    private static Vec3 staffSeam(double progress){
        double y=CROWN*Math.clamp((progress-.23)/.53,0,1);
        double bend=smooth((y-.38)/.11)*(1-smooth((y-.56)/.08));
        Vec3 crest=new Vec3(-.107*bend+.046*smooth((y-.60)/.06),y,0);
        return crest.lerp(ORB,smooth((progress-.76)/.066));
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
        var basis=pose.basis(poses.last().pose());
        var solid=out.getBuffer(RenderType.entityCutoutNoCull(staff?PIXEL:dark?BLACK:GOLD));
        int lit=staff?LightTexture.FULL_BRIGHT:SwordRelic.lit(light,0);
        for(Face f:staff && progress>=1?mesh.complete:mesh.pieces){
            double age=progress-f.at;
            if(age<0)continue;
            int c=staff?blend(f.color,0xfff2c5,1-smooth(age/.08)):f.color;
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
            double y=.095+Math.max(0,(progress-.23)*2.12);
            Vec3 center=staff?staffSeam(progress):new Vec3(0,Math.min(y,1.48),0);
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
        if(staff && progress>.88)sparks.star(relative(pose,ORB),ORB_LIGHT*pose.units(),0xff6833,smooth((progress-.88)/.10));
    }
}
