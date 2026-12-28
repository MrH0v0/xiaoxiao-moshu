package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.sword.SwordForm;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** Dimensions in portrait texels. The two edge bevels, crossguard and grip have different cross sections. */
final class SwordRelic {
    private static final ResourceLocation GOLD = effect("excalibur_sword"), BLACK = effect("morgan_sword");
    private static final ResourceLocation GOLD_ICON = effect("excalibur_wheel"), BLACK_ICON = effect("morgan_wheel");
    private static final ResourceLocation WORDS = effect("sword_words");
    private static final int GUARD_Y = 798;
    record Pose(Vec3 grip, Vec3 axis, Vec3 cross, double units) {
        Pose(Vec3 grip, Vec3 axis, Vec3 cross) { this(grip,axis,cross,1); }
        static double bladeLengthAt(double y) { return .20 + (GUARD_Y-y)*.00148*1.105; }
        // Block-player proportions. The handle has room for two palms plus the guard and pommel.
        static double alongBlade(double textureY) {
            return .20 + (GUARD_Y - textureY) * (textureY <= GUARD_Y ? .00148 : .00222);
        }

        Pose {
            axis = axis.normalize();
            cross = cross.subtract(axis.scale(cross.dot(axis))).normalize();
        }
        Matrix4f basis(Matrix4f parent) {
            return new Matrix4f(parent).translate((float)grip.x,(float)grip.y,(float)grip.z)
                    .mul(new Matrix4f().setColumn(0,vector(cross)).setColumn(1,vector(axis))
                            .setColumn(2,vector(cross.cross(axis)))).scale((float)units);
        }
        private static Vector4f vector(Vec3 v) { return new Vector4f((float)v.x,(float)v.y,(float)v.z,0); }
        // The two identical bevels can be exchanged to avoid twisting the wrist on pickup.
        Pose fromCarry(Pose carry,double weight) {
            if(weight>=1)return this;
            if(carry.cross.cross(carry.axis).dot(cross.cross(axis))<0)
                carry=new Pose(carry.grip,carry.axis,carry.cross.reverse(),carry.units);
            return carry.blend(this,weight);
        }
        Pose blend(Pose end, double t) {
            if (t <= 0) return this;
            if (t >= 1) return end;
            var rotation = rotation().slerp(end.rotation(), t);
            var x = rotation.transform(new org.joml.Vector3d(1, 0, 0));
            var y = rotation.transform(new org.joml.Vector3d(0, 1, 0));
            return new Pose(grip.lerp(end.grip, t), new Vec3(y.x,y.y,y.z), new Vec3(x.x,x.y,x.z),units+(end.units-units)*t);
        }
        private org.joml.Quaterniond rotation() {
            Vec3 n = cross.cross(axis);
            return new org.joml.Quaterniond().setFromNormalized(new org.joml.Matrix3d(
                    cross.x, cross.y, cross.z, axis.x, axis.y, axis.z, n.x, n.y, n.z));
        }
        static final double UPPER=alongBlade(839);
        Vec3 upperGrip() { return grip.add(axis.scale(UPPER * units)); }
        Vec3 lowerGrip() { return grip.add(axis.scale(alongBlade(940) * units)); }
        Vec3 hand(boolean upper,Vec3 dominantSide) {
            Vec3 side=cross.cross(axis).normalize();
            if(side.dot(dominantSide)<0)side=side.scale(-1);
            return (upper?upperGrip():lowerGrip()).add(side.scale((upper?.055:-.055)*units));
        }
        Vec3 tip() { return grip.add(axis.scale(bladeLengthAt(12) * units)); }
        Vec3 pommel() { return grip.add(axis.scale(alongBlade(994) * units)); }
    }

    private SwordRelic() {}
    private static ResourceLocation effect(String name) { return CleaveTime.id("textures/effect/"+name+".png"); }

    // A single cached, grip-local surface is used before and after materialisation.
    // The outline is geometry. Only the two broad faces sample the painted portrait.
    record Corner(Vec3 p, float u, float v) {}
    record Facet(Corner a, Corner b, Corner c, Corner d, int tint, boolean blade) {}

    // Keep mesh construction independent of client-only renderer classes.
    static final class Mesh {
        private static Corner corner(double x,double y,double z,double u,double v,boolean blade) {
            double along=blade?Pose.bladeLengthAt(y):Pose.alongBlade(y);
            return new Corner(new Vec3(x*.00169,along,z*.00192),(float)((u+.5)/256),(float)((v+.5)/1024));
        }

        // Each row has geometric height, half width and ridge depth, then the
        // matching row and safe half width inside the painted silhouette.
        private static final int[][] PROFILE = {
            {12,0,0,12,0}, {97,23,7,73,24}, {166,25,8,150,25},
            {476,28,9,425,28}, {609,30,9,578,30}, {738,32,10,756,32}, {778,32,10,756,32}
        };

        private static Corner facetPoint(int[] row,int face,int side,int index) {
            double x=switch(index){case 0->0;case 1->.77;case 2->.94;default->1;};
            double z=switch(index){case 0->1;case 1->.72;case 2->.25;default->0;};
            return corner(side*row[1]*x,row[0],face*row[2]*z,128+side*row[4]*x,row[3],true);
        }

        private static List<Facet> surface() {
            List<Facet> mesh=new ArrayList<>();
            for (int face : new int[]{1,-1}) for (int side : new int[]{-1,1}) {
                // Opposing planes carry different reflections. Give the outermost
                // strip a solid swatch so the edge cannot pick up transparent texels.
                boolean bright=face==side;
                for(int i=1;i<PROFILE.length;i++){
                    int[] a=PROFILE[i-1], b=PROFILE[i];
                    for(int k=0;k<3;k++){
                        int tint=switch(k) {
                            case 0->bright?0xfffdf8:0xc3d2e8;
                            case 1->bright?0x96a8c1:0xe7efff;
                            default->0xffffff;
                        };
                        quad(mesh,facetPoint(a,face,side,k),facetPoint(a,face,side,k+1),
                                facetPoint(b,face,side,k+1),facetPoint(b,face,side,k),tint,k==2?EDGE:null,true);
                    }
                }
            }
            for(int side:new int[]{-1,1}) wing(mesh,side);
            handle(mesh);
            return List.copyOf(mesh);
        }

        // Swatches common to the two portraits. Keep side faces on opaque pixels
        // even when the visible design or slope of the silhouette differs.
        private record Paint(int u,int v) {
            Corner paint(Corner c){return new Corner(c.p,(u+.5f)/256,(v+.5f)/1024);}
        }
        private static final Paint EDGE=new Paint(96,730), LIP=new Paint(48,744), METAL=new Paint(48,752),
                INLAY=new Paint(48,761), LEATHER=new Paint(125,869);
        private static void quad(List<Facet> out,Corner a,Corner b,Corner c,Corner d,int tint,Paint paint,boolean blade) {
            if(paint!=null){
                a=paint.paint(a);b=paint.paint(b);c=paint.paint(c);d=paint.paint(d);
            }
            out.add(new Facet(a,b,c,d,tint,blade));
        }

        private static void wing(List<Facet> out,int side) {
            // x, upper and lower contour, depth. A raised centre, two inclined
            // wings and a recessed line replace the flat extrusion of the icon.
            int[][] rows={{0,751,810,21},{16,754,805,19},{25,758,799,14},
                    {61,752,795,13},{109,735,776,11},{116,730,770,8}};
            double[] across={0,.14,.415,.475,.49,.55,.83,1};
            double[] seal={0,.10,.16,.26,.64,.74,.83,1};
            double[] depth={.48,1,1,.96,.96,.96,.96,.48};
            Paint[] paint={LIP,METAL,INLAY,METAL,INLAY,METAL,METAL};
            int[] shade={0xffffff,0xfffafa,0xffffff,0xfffbff,0xffffff,0xebd9c8,0x927c7c};
            Corner[][] previous=null;
            for(int i=0;i<rows.length;i++){
                int[] r=rows[i];
                Corner[][] rim=new Corner[2][across.length];
                for(int f=0;f<2;f++){
                    for(int k=0;k<across.length;k++){
                        rim[f][k]=corner(side*r[0],r[1]+(r[2]-r[1])*(i==0?seal[k]:across[k]),
                                (f==0?1:-1)*r[3]*depth[k],0,0,false);
                        if(previous!=null && k>0) {
                            boolean shoulder=i==2 || i==rows.length-1;
                            quad(out,previous[f][k-1],rim[f][k-1],rim[f][k],previous[f][k],
                                    shoulder && (k<3 || k>5)?0xc5b3a7:shade[k-1],
                                i>1 && k==4?INLAY:paint[k-1],false);
                        }
                    }
                }
                if(previous!=null)for(int k:new int[]{0,across.length-1})
                    quad(out,previous[0][k],previous[1][k],rim[1][k],rim[0][k],
                            k==0?0xfff3da:0x977875,k==0?LIP:METAL,false);
                previous=rim;
            }
            for(int k=1;k<across.length;k++)
                quad(out,previous[0][k-1],previous[0][k],previous[1][k],previous[1][k-1],0xc49777,METAL,false);
        }

        private static void handle(List<Facet> out){
            // y, radius, facet tint. Both end caps close on the centreline.
            int[][] rows={{797,0,0x916c54},{799,20,0xe8c792},{812,19,0xfff5ea},{819,15,0xac8059},
                    {828,15,0xffffff},{943,13,0xffffff},{959,14,0xc8c0d4},
                    {964,19,0xb69072},{974,21,0xfff6ee},{988,20,0xf1d5bf},{994,15,0xb08a79},{994,0,0xe7cda4}};
            int[] shade={0xe9f1ff,0xffffff,0xc4c1d7,0x9994ab,0xa9a6bd,0xe4dddc,0xfff8f2,0xb9bac6};
            Corner[] prev=null;
            for(int i=0;i<rows.length;i++) {
                int[] r=rows[i];
                Corner[] ring=new Corner[8];
                for(int k=0;k<ring.length;k++){
                    double a=(k+.5)*Math.PI/4;
                    ring[k]=corner(Math.cos(a)*r[1],r[0],Math.sin(a)*r[1]*.88,0,0,false);
                }
                if(prev!=null)for(int k=0;k<ring.length;k++) {
                    int next=(k+1)%ring.length;
                    Paint region=i>=4 && i<=6?LEATHER:i==2 || i==8?LIP:METAL;
                    quad(out,prev[k],prev[next],ring[next],ring[k],multiply(shade[k],r[2]),region,false);
                }
                prev=ring;
            }
        }

        private static int multiply(int a,int b){
            int r=(a>>16&255)*(b>>16&255)/255, g=(a>>8&255)*(b>>8&255)/255;
            return r<<16 | g<<8 | (a&255)*(b&255)/255;
        }

        static final List<Facet> SURFACE=surface();
    }

    static void draw(PoseStack poses,MultiBufferSource buffers,int light,SwordForm form,Pose pose,double charge,double time) {
        draw(poses,buffers,light,form,pose,charge,time,0);
    }
    static void draw(PoseStack poses,MultiBufferSource buffers,int light,SwordForm form,Pose pose,double charge,double time,double wind) {
        var ink=buffers.getBuffer(wind>0?RenderType.entityTranslucent(GOLD):RenderType.entityCutoutNoCull(form==SwordForm.MORGAN?BLACK:GOLD));
        var basis=pose.basis(poses.last().pose());
        double gild=form==SwordForm.EXCALIBUR?RitualFrame.smooth((charge-.35)/.58):0;
        int gold=0xff0000 | ((255-(int)(40*gild))<<8) | (255-(int)(181*gild));
        for(Facet face:Mesh.SURFACE){
            int tint=0xff000000 | (gild>0 && face.blade?Mesh.multiply(face.tint,gold):face.tint);
            if(wind>0 && face.blade)tint=((255-(int)(202*wind))<<24) | 0xc7edff;
            emit(ink,basis,face.a,light,tint);emit(ink,basis,face.b,light,tint);
            emit(ink,basis,face.c,light,tint);emit(ink,basis,face.d,light,tint);
        }
        if(charge>.25) aura(poses,buffers,pose,form,RitualFrame.smooth((charge-.25)/.75),time);
    }

    private static void emit(VertexConsumer ink,Matrix4f basis,Corner c,int light,int tint) {
        ink.addVertex(basis,(float)c.p.x,(float)c.p.y,(float)c.p.z).setColor(tint).setUv(c.u,c.v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0,1,0);
    }


    // The bloom hugs the bevels so the metal and guard stay visible at full charge.
    private static void aura(PoseStack poses, MultiBufferSource buffers, Pose p, SwordForm form, double strength,double time) {
        var ink = buffers.getBuffer(RenderType.lightning());
        boolean dark = form == SwordForm.MORGAN;
        int color = dark ? 0xdf2547 : 0xffcf55;
        Vec3 normal=p.cross.cross(p.axis);
        // Paint moving light on the actual held model, after Minecraft clears the world's hand-depth buffer.
        for(int ribbon=0;ribbon<2;ribbon++){
            Vec3 previous=null;
            for(int i=0;i<=24;i++){
                double u=i/24., turn=(dark?15.4:11.8)*u-time*(dark?.36:.24)+ribbon*Math.PI;
                double taper=Math.sin(Math.PI*u), width=(.015+.011*taper)*strength*p.units;
                double distance=Pose.bladeLengthAt(770)+(Pose.bladeLengthAt(15)-Pose.bladeLengthAt(770))*u;
                Vec3 edge=p.cross.scale(Math.cos(turn)).add(normal.scale(Math.sin(turn)));
                Vec3 current=p.grip.add(p.axis.scale(distance*p.units))
                        .add(edge.scale((.044+.043*taper)*(1-.62*u*u)*p.units));
                if(previous!=null){
                    int intensity=(int)((125+107*taper)*strength);
                    auraSection(ink,poses.last(),previous,current,edge,width*2.3,width*2.4,
                            dark?0xcc3064:0xffb53e,intensity/2);
                    auraSection(ink,poses.last(),previous,current,edge,width,width,
                            dark?0xffc7e6:0xffffc4,intensity);
                }
                previous=current;
            }
        }
        for (int side : new int[]{-1, 1}) {
            Vec3 across = p.cross.scale(side);
            Vec3 base = p.grip.add(p.axis.scale(Pose.bladeLengthAt(760) * p.units)).add(across.scale(.059));
            Vec3 mid = p.grip.add(p.axis.scale(Pose.bladeLengthAt(120) * p.units)).add(across.scale(.048));
            Vec3 end = p.tip().add(p.axis.scale(.055 * strength));
            double rim = (dark ? .043 : .055) * strength;
            auraSection(ink, poses.last(), base, mid, across, rim, rim * .68, color, (int)(91 * strength));
            auraSection(ink, poses.last(), mid, end, across, rim * .68, .002, color, (int)(104 * strength));
            Vec3 ridge = base;
            double extension = dark ? .12 : .075;
            for (int segment = 1; segment <= 9; segment++) {
                double u = segment / 9.;
                double taper = Math.sin(u * Math.PI);
                double length = Pose.bladeLengthAt(762) + u * (Pose.bladeLengthAt(12) - Pose.bladeLengthAt(762) + strength * extension);
                Vec3 next = p.grip.add(p.axis.scale(length * p.units)).add(across.scale((1-u)*.058
                        + taper * strength * (.052 + .020 * Math.sin(13*u + side))))
                        .add(normal.scale(taper * .022 * side));
                auraSection(ink, poses.last(), ridge, next, across, .012 * strength, .012 * strength,
                        dark ? (side < 0 ? 0xc36eff : 0xff3753) : 0xffeda1, (int)(153 * strength));
                ridge = next;
            }
        }
    }

    private static void auraSection(VertexConsumer ink,PoseStack.Pose mat,Vec3 a,Vec3 b,Vec3 across,
                                    double near,double far,int color,int alpha) {
        for(int sign:new int[]{1,-1}) {
            auraVertex(ink,mat,a,color,alpha); auraVertex(ink,mat,b,color,alpha);
            auraVertex(ink,mat,b.add(across.scale(sign*far)),color,0);
            auraVertex(ink,mat,a.add(across.scale(sign*near)),color,0);
        }
    }
    private static void auraVertex(VertexConsumer ink,PoseStack.Pose mat,Vec3 v,int rgb,int alpha) {
        ink.addVertex(mat.pose(),(float)v.x,(float)v.y,(float)v.z).setColor(rgb>>16&255,rgb>>8&255,rgb&255,alpha);
    }

    private static void vertex(VertexConsumer ink, PoseStack.Pose p, Vec3 v,double u,double t,int light) {
        ink.addVertex(p.pose(),(float)v.x,(float)v.y,(float)v.z).setColor(-1).setUv((float)u,(float)t)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0,1,0);
    }
    static int lit(int packed, double charge) {
        return LightTexture.pack(Math.max(LightTexture.block(packed),(int)(8+7*charge)),LightTexture.sky(packed));
    }
    static void icon(GuiGraphics gui,int x,int y,boolean dark) {
        gui.blit(dark ? BLACK_ICON : GOLD_ICON,x-13,y-14,27,29,0,0,48,70,48,70);
    }
    static void heldHint(GuiGraphics gui, Font font, Component text, HumanoidArm arm, int cx, int y, int color) {
        int margin=SwordStance.hintMargin(gui.guiWidth(),gui.guiHeight());
        int side=arm==HumanoidArm.RIGHT ? -1 : 1;
        // Only move a label that crosses the guard. Wrap long translations before
        // reaching the opposite edge and keep the last line at the normal height.
        var lines=font.split(text,cx+margin-6);
        int width=0;
        for(var line:lines)width=Math.max(width,font.width(line));
        int x=cx+side*Math.max(0,(width+1)/2-margin);
        int step = font.lineHeight + 2;
        y-=(lines.size()-1)*step;
        for(var line:lines) {
            RelicText.hint(gui, font, line, x, y, color);
            y+=step;
        }
    }

    static void covenant(GuiGraphics gui,int x,int y,int row) {
        gui.blit(WORDS,x-40,y,80,10,0,row*64,512,64,512,256);
    }

    static void arm(PoseStack mat,MultiBufferSource buffers,int light,LocalPlayer player,HumanoidArm arm,Vec3 elbow,Vec3 palm) {
        Vec3 along=palm.subtract(elbow).normalize(), side=along.cross(new Vec3(0,1,0)).normalize();
        if(side.lengthSqr()<.01) side=new Vec3(1,0,0);
        Vec3 back=side.cross(along).normalize();
        boolean left=arm==HumanoidArm.LEFT;
        boolean slim=player.getSkin().model()==net.minecraft.client.resources.PlayerSkin.Model.SLIM;
        int width=slim ? 3 : 4;
        var ink=buffers.getBuffer(RenderType.entityCutoutNoCull(player.getSkin().texture()));
        boolean sleeve=player.isModelPartShown(left ? PlayerModelPart.LEFT_SLEEVE : PlayerModelPart.RIGHT_SLEEVE);
        for(int pass=0;pass<(sleeve ? 2 : 1);pass++) {
            int u=left ? (pass==0 ? 32 : 48) : 40, v=left ? 48 : (pass==0 ? 16 : 32);
            Vec3 wide=side.scale(width*.0175+pass*.004), deep=back.scale(.070+pass*.004);
            Vec3[] offs={wide.add(deep),wide.subtract(deep),wide.add(deep).scale(-1),deep.subtract(wide)};
            int[] uv={u,u+4,u+4+width,u+8+width,u+8+2*width};
            for(int j=0;j<4;j++) {
                Vec3 l=offs[j], r=offs[(j+1)%4];
                vertex(ink,mat.last(),elbow.add(l),uv[j]/64.,(v+6)/64.,light);
                vertex(ink,mat.last(),elbow.add(r),uv[j+1]/64.,(v+6)/64.,light);
                vertex(ink,mat.last(),palm.add(r),uv[j+1]/64.,(v+16)/64.,light);
                vertex(ink,mat.last(),palm.add(l),uv[j]/64.,(v+16)/64.,light);
            }
            for(int j=0;j<4;j++) vertex(ink,mat.last(),palm.add(offs[j]),(u+4+width+(j<2?width:0))/64.,
                    (v+(j==1||j==2?4:0))/64.,light);
        }
    }
}
