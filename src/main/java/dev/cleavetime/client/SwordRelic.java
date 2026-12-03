package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.sword.SwordForm;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.phys.Vec3;

/** Dimensions in portrait texels. The two edge bevels, crossguard and grip have different cross sections. */
final class SwordRelic {
    private static final ResourceLocation GOLD = effect("excalibur_sword"), BLACK = effect("morgan_sword");
    private static final ResourceLocation GOLD_ICON = effect("excalibur_wheel"), BLACK_ICON = effect("morgan_wheel");
    private static final ResourceLocation WORDS = effect("sword_words");
    private static final int[][] BLADE = {{12,0,0},{37,15,3},{60,24,5},{91,26,7},{460,30,8},{762,33,9},{787,33,9}};
    private static final int[][] HILT = {{795,16,12},{814,17,13},{820,15,12},{948,11,10},{970,11,10},{974,14,12},{984,15,13},{994,12,11}};
    private static final int[][] GUARD = {{10,731,732},{20,735,771},{48,744,781},{86,756,796},
        {111,761,801},{128,762,803},{145,761,801},{170,756,796},{208,744,781},{236,735,771},{246,731,732}};
    private static final double WIDTH_PER_TEXEL = .00188;
    private static final double DEPTH_PER_TEXEL = .00218;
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
        Vec3 point(double x, double y, double z, boolean blade) {
            return grip.add(cross.scale((x - 128) * WIDTH_PER_TEXEL * units)).add(axis.scale((blade ? bladeLengthAt(y) : alongBlade(y)) * units))
                    .add(cross.cross(axis).scale(z * DEPTH_PER_TEXEL * units));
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
        Vec3 upperGrip() { return grip.add(axis.scale(alongBlade(839) * units)); }
        Vec3 lowerGrip() { return grip.add(axis.scale(alongBlade(940) * units)); }
        Vec3 tip() { return grip.add(axis.scale(bladeLengthAt(12) * units)); }
        Vec3 pommel() { return grip.add(axis.scale(alongBlade(994) * units)); }
    }

    private SwordRelic() {}
    private static ResourceLocation effect(String name) { return CleaveTime.id("textures/effect/"+name+".png"); }

    static void draw(PoseStack poses, MultiBufferSource buffers, int light, SwordForm form, Pose pose,double charge,double time) {
        var ink = buffers.getBuffer(RenderType.entityCutoutNoCull(form == SwordForm.MORGAN ? BLACK : GOLD));
        var matrix = poses.last();
        double gild=form==SwordForm.EXCALIBUR ? RitualFrame.smooth((charge-.35)/.58) : 0;
        int bladeTint=0xffff0000 | ((255-(int)(40*gild))<<8) | (255-(int)(181*gild));
        shape((blade,x1,y1,z1,x2,y2,z2,x3,y3,z3,x4,y4,z4) ->
            quad(ink,matrix,light,pose,blade,blade?bladeTint:-1,x1,y1,z1,x2,y2,z2,x3,y3,z3,x4,y4,z4));
        if(charge>.25) aura(poses,buffers,pose,form,RitualFrame.smooth((charge-.25)/.75),time);
    }

    @FunctionalInterface interface Faces {
        void quad(boolean blade,double ax,double ay,double az,double bx,double by,double bz,
                  double cx,double cy,double cz,double dx,double dy,double dz);
    }

    // The assembling and solid states share the same bevels, UVs and grip dimensions.
    static void shape(Faces faces) {
        for (int side : new int[]{1,-1}) {
            for (int i=1; i<BLADE.length; i++) {
                int[] a=BLADE[i-1], b=BLADE[i];
                for (int edge : new int[]{-1,1}) {
                    faces.quad(true,128,a[0],side*a[2],128+edge*a[1],a[0],0,
                        128+edge*b[1],b[0],0,128,b[0],side*b[2]);
                }
            }
            for (int i=1;i<HILT.length;i++) {
                int[] a=HILT[i-1], b=HILT[i];
                for (int j=0;j<6;j++) {
                    double p=Math.PI*j/6, q=Math.PI*(j+1)/6;
                    faces.quad(false,128+a[1]*Math.cos(p),a[0],side*a[2]*Math.sin(p),
                        128+a[1]*Math.cos(q),a[0],side*a[2]*Math.sin(q),128+b[1]*Math.cos(q),b[0],side*b[2]*Math.sin(q),
                        128+b[1]*Math.cos(p),b[0],side*b[2]*Math.sin(p));
                }
            }
            for (int i=1;i<GUARD.length;i++) {
                int[] a=GUARD[i-1], b=GUARD[i];
                faces.quad(false,a[0],a[1],side*11,b[0],b[1],side*11,b[0],b[2],side*11,a[0],a[2],side*11);
                int k=side==1 ? 1 : 2;
                faces.quad(false,a[0],a[k],-11,b[0],b[k],-11,b[0],b[k],11,a[0],a[k],11);
            }
        }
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

    private static void quad(VertexConsumer ink, PoseStack.Pose matrix, int light, Pose pose,boolean blade,int tint,
            double ax,double ay,double az,double bx,double by,double bz,double cx,double cy,double cz,double dx,double dy,double dz) {
        Vec3 a=pose.point(ax,ay,az,blade), b=pose.point(bx,by,bz,blade), c=pose.point(cx,cy,cz,blade), d=pose.point(dx,dy,dz,blade);
        // The hand-painted edge light is stable when aiming into darkness and when viewed from the reverse.
        vertex(ink,matrix,a,ax/256,ay/1024,light,tint); vertex(ink,matrix,b,bx/256,by/1024,light,tint);
        vertex(ink,matrix,c,cx/256,cy/1024,light,tint); vertex(ink,matrix,d,dx/256,dy/1024,light,tint);
    }
    private static void vertex(VertexConsumer ink, PoseStack.Pose p, Vec3 v,double u,double t,int light) {
        vertex(ink,p,v,u,t,light,-1);
    }
    private static void vertex(VertexConsumer ink,PoseStack.Pose p,Vec3 v,double u,double t,int light,int tint) {
        ink.addVertex(p.pose(),(float)v.x,(float)v.y,(float)v.z).setColor(tint).setUv((float)u,(float)t)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0,1,0);
    }
    static int lit(int packed, double charge) {
        return LightTexture.pack(Math.max(LightTexture.block(packed),(int)(8+7*charge)),LightTexture.sky(packed));
    }
    static void icon(GuiGraphics gui,int x,int y,boolean dark) {
        gui.blit(dark ? BLACK_ICON : GOLD_ICON,x-13,y-14,27,29,0,0,48,70,48,70);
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
