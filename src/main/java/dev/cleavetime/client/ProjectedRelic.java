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
    private static final int WOOD=1, BRASS=2, CLOTH=3, RUBY=4;
    private static final int[] SHADES={0xffffff,0x9f5532,0xffce67,0xffeed1,0xef1d35};
    private static final int SIDES=12;
    static final double GEM_FLARE=.115;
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
        double y=Math.abs(p.y-.095);
        if(staff) y=material==RUBY?1.32-.32*p.distanceTo(ORB):p.y<0?-p.y*.62:p.y+.34*Math.max(p.x,0);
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
    // Tints are baked once into the solid mesh and its projection strips. The darker
    // bevels keep the wood, polished bands and cloth separate even at full brightness.
    private static int shade(int material,Vec3 n,int side){
        double rim=Math.abs(n.z);
        double key=Math.clamp(.38-.29*n.x+.52*n.y+.38*rim,0,1);
        if(material==CLOTH)return blend(0x957e76,0xfff3da,key);
        if(material==BRASS){
            double reflection=Math.max(0,.73*rim-.62*n.x+.28*n.y);
            int gold=blend(0x773018,0xffbf34,key);
            return blend(gold,0xfff8c2,Math.pow(reflection,12));
        }
        double grain=switch(side){
            case 2,8 -> -.105;
            case 3,7 -> .075;
            default -> 0;
        };
        int bark=blend(0x49202a,0xbe6533,key+grain);
        return blend(bark,0xffb466,.52*Math.pow(Math.max(0,.56*rim-.65*n.x+.50*n.y),10));
    }
    private static int ruby(Vec3 facet){
        // The lower crescent refracts warm light. Keep facets on both sides of the sphere.
        double x=Math.abs(facet.x),z=Math.abs(facet.z),y=facet.y;
        double depth=.73*x+.68*z;
        int color=blend(0x84052c,0xf41623,Math.clamp(depth-.28*y,0,1));
        double crescent=Math.max(0,1-4*Math.abs(y+.69-.30*z));
        color=blend(color,0xff912d,.88*crescent*depth);
        double glint=Math.max(0,.56*x+.46*y+.69*z);
        return blend(color,0xfff6d8,Math.pow(glint,28));
    }
    // Divide selected longitudinal facets in place. The tapered grain follows the
    // changing cross-section through the crook without coplanar overlay geometry.
    private void grain(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int side,int color){
        double lo=Math.sin(18*a.y+side*5),hi=Math.sin(18*d.y+side*5);
        Vec3 p=a.lerp(b,.43+.22*lo),q=d.lerp(c,.43+.22*hi);
        Vec3 r=a.lerp(b,.55+.28*lo),s=d.lerp(c,.55+.28*hi);
        int line=side==5?blend(color,0xffc875,.32):blend(color,0x290f23,.38);
        face(plain(a),plain(p),plain(q),plain(d),WOOD,color);
        face(plain(p),plain(r),plain(s),plain(q),WOOD,line);
        face(plain(r),plain(b),plain(c),plain(s),WOOD,color);
    }
    private void section(int material,Vec3[] prev,Vec3[] next){
        for(int j=0;j<prev.length;j++){
            int k=(j+1)%prev.length;
            Vec3 a=prev[j],b=prev[k],c=next[k],d=next[j];
            Vec3 n=d.subtract(a).cross(c.subtract(a)).normalize();
            int color=material==RUBY?ruby(a.lerp(c,.5).subtract(ORB).normalize()):shade(material,n,j);
            if(material==WOOD && (j==2 || j==4 || j==5 || j==6 || j==8))grain(a,b,c,d,j,color);
            else face(plain(a),plain(b),plain(c),plain(d),material,color);
        }
    }
    // Local X points towards the target. Rows give the centre, half-width, half-depth
    // and angle of each cut through the shaft, including the bevel at either end.
    private void sweep(int material,double[][] rows){
        Vec3[] prev=null;
        for(var row:rows){
            double tilt=row.length>4?row[4]:0;
            Vec3[] ring=new Vec3[SIDES];
            for(int k=0;k<SIDES;k++){
                double a=(k+.5)*2*Math.PI/SIDES,r=Math.cos(a)*row[2];
                ring[k]=new Vec3(row[0]+r*Math.cos(tilt),row[1]+r*Math.sin(tilt),row[3]*Math.sin(a));
            }
            if(prev!=null)section(material,prev,ring);
            if(prev==null || row==rows[rows.length-1]){
                int cut=material==WOOD && prev!=null?0xcc7846:SHADES[material];
                for(int k=1;k<SIDES-1;k+=2)
                    face(plain(ring[0]),plain(ring[k]),plain(ring[k+1]),plain(ring[k+2]),material,cut);
            }
            prev=ring;
        }
    }
    private void band(double x,double y,double radius,double depth,double tilt,double half){
        double dx=Math.sin(tilt),dy=Math.cos(tilt);
        sweep(BRASS,new double[][]{
            {x+half*dx,y-half*dy,radius-.005,depth-.005,tilt},
            {x+(half-.004)*dx,y-(half-.004)*dy,radius,depth,tilt},
            {x-(half-.004)*dx,y+(half-.004)*dy,radius,depth,tilt},
            {x-half*dx,y+half*dy,radius-.005,depth-.005,tilt}});
    }
    private void crook(){
        // Preserve the length and lower grip. The bent neck narrows behind the jewel.
        sweep(WOOD,new double[][]{
            {.003,-.82,.005,.006},{-.012,-.765,.024,.019,-.14},{0,-.718,.025,.022},
            {0,-.48,.021,.020},{0,.27,.026,.026},{.002,.435,.031,.031},
            {0,.494,.035,.033},{.002,.532,.038,.035,.16},{.003,.558,.045,.040,.54},
            {-.014,.588,.047,.039,.81},{-.096,.665,.034,.031,.81},
            {-.114,.686,.031,.030,.57},{-.131,.749,.027,.028,.09},
            {-.132,.810,.026,.027,-.13},{-.121,.848,.029,.026,-.41},
            {-.087,.897,.035,.029,-.75},{-.058,.922,.033,.029,-1.36},
            {-.023,.922,.027,.026,-1.69},{.045,.909,.022,.024,-1.87},
            {.072,.892,.016,.018,-2.21},{.083,.879,.007,.010,-2.38}});
        // Flared crest with a flat cut and a thin chamfer catching the light.
        sweep(WOOD,new double[][]{{.076,.884,.012,.014},{.068,.915,.021,.022,.05},
            {.061,.947,.036,.028,.13},{.039,1.045,.060,.034,.34},
            {.034,1.062,.063,.033,.38},{.033,1.069,.0556,.027,.38}});
        band(0,-.22,.035,.034,0,.013);
        band(0,.245,.036,.036,0,.014);
        band(.001,.458,.0375,.037,0,.013);
        band(0,.507,.042,.040,0,.014);
        band(-.037,.610,.052,.044,.81,.014);
        band(-.079,.649,.045,.040,.81,.014);
        double[][] binding=new double[21][];
        for(int i=0;i<10;i++){
            double y=-.210+.044*i;
            binding[i*2]=new double[]{0,y,.028,.028,-.23};
            binding[i*2+1]=new double[]{0,y+.005,.032,.032,-.23};
        }
        binding[20]=new double[]{0,.230,.028,.028,-.23};
        sweep(CLOTH,binding);
        Vec3[] prev=null;
        for(int j=0;j<=12;j++){
            double lat=Math.PI*(j/12.-.5),r=.073*Math.cos(lat);
            Vec3[] ring=new Vec3[20];
            for(int i=0;i<ring.length;i++){
                double lon=i*2*Math.PI/ring.length;
                ring[i]=ORB.add(r*Math.cos(lon),.073*Math.sin(lat),r*Math.sin(lon));
            }
            if(prev!=null)section(RUBY,prev,ring);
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
                int highlight=cell.material==RUBY?0xff1942:glow;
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
                sparks.star(relative(pose,pos),.033*pose.units(),cell.material==RUBY?0xff3844:glow,Math.sin(Math.PI*t)*.98);
            }
        }
        if(staff && progress>.88)sparks.star(relative(pose,ORB),GEM_FLARE*pose.units(),0xff5424,.73*smooth((progress-.88)/.10));
    }
}
