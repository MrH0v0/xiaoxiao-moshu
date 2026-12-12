package dev.cleavetime.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Vector3f;

/** The solid, toothed key shown in the palm before the relic appears. */
final class EaKey {
    private static final List<Face> FACES = mesh();
    private static final List<Face> CROWN = crown();
    private static final List<Face> BOLT = bolt();
    private static final List<Face> TEETH = teeth();

    private record Face(Vec3[] corners, Vec3 normal, int color) {}

    private EaKey() {}

    static void draw(PoseStack poses, MultiBufferSource buffers, EaRelic.Placement at,
                     boolean mirrored, double turn, double seat, double opacity, double erosion, double sheen) {
        poses.pushPose();
        at.apply(poses);
        if (mirrored) poses.scale(-1, 1, 1);
        var ink = buffers.getBuffer(EaVaultGate.KEY);
        int alpha = (int) (Math.clamp(opacity, 0, 1) * 255) << 24;
        double cut = -.30 + .57 * erosion;
        // The handle stays in the fist. Each ward retracts, turns on its own bearing and lands
        // against a shoulder before the next can move.
        poses.mulPose(Axis.YP.rotation((float)(-.32 + .20 * seat)));
        emit(FACES, poses.last(), ink, alpha,cut,sheen);
        for (int tier = 0; tier < 3; tier++) {
            double move = travel(turn * 3 - tier);
            poses.pushPose();
            double height=-.122 + .132 * tier + .040 * Math.sin(Math.PI * move);
            poses.translate(0,height,0);
            poses.mulPose(Axis.YP.rotation((float)(tier * .27 + (tier == 1 ? -1 : 1) * move * .75)));
            for (int arm = 0; arm < 4; arm++) {
                poses.pushPose();
                poses.mulPose(Axis.YP.rotationDegrees(arm * 90));
                poses.translate(.049 * Math.sin(Math.PI * move) - .019 * move, 0, 0);
                emit(BOLT, poses.last(), ink, alpha,cut-height,sheen);
                poses.popPose();
            }
            poses.popPose();
        }
        poses.mulPose(Axis.YP.rotation((float)(.27 * travel(turn * 3 - 2))));
        emit(CROWN, poses.last(), ink, alpha,cut,sheen);
        poses.translate(0,.233,0);
        poses.scale(1,(float)bitHeight(turn,erosion),1);
        emit(TEETH, poses.last(), ink, alpha,-1,sheen);
        poses.popPose();
    }

    private static double travel(double t) {
        double p = Math.clamp(t / .73, 0, 1);
        return p * p * (3 - 2 * p) - .03 * Math.sin(Math.PI * Math.clamp((t - .73) / .23, 0, 1));
    }

    private static double bitHeight(double turn,double erosion) {
        // The tall bit telescopes into the collar as the final ward seats.
        return (1-.82*travel(2*turn-.80))*(1-.97*erosion);
    }

    private static void emit(List<Face> faces, PoseStack.Pose pose, VertexConsumer ink,
                             int alpha, double cut, double sheen) {
        // The sky reflection travels across the machined shoulders as the gold spines open.
        // Transform the environment into each ward's own rotating normal frame, as on the drawn blade.
        Matrix3f eyes=RenderSystem.getModelViewMatrix().get3x3(new Matrix3f()).mul(pose.normal()).transpose();
        var key=eyes.transform(new Vector3f((float)(-.53+.86*sheen),.58f,.70f)).normalize();
        var sky=eyes.transform(new Vector3f(.55f,.79f,-.27f)).normalize();
        for (Face face : faces) {
            // The lock is made of horizontal tiers and extruded vertical faces. A horizontal
            // clipping plane truncates each of its two side edges exactly as the metal withdraws.
            int visible=0;
            for (Vec3 corner:face.corners) if(corner.y>=cut) visible++;
            if (visible==0) continue;
            Vec3 n=face.normal;
            double keyDot=Math.max(0,n.x*key.x+n.y*key.y+n.z*key.z);
            double skyDot=Math.max(0,n.x*sky.x+n.y*sky.y+n.z*sky.z);
            double spec=Math.pow(keyDot,14);
            double reflected = Math.max(0,1-Math.abs(skyDot-.65)*5.2);
            int metal=ProjectedRelic.blend(face.color,0x5a2909,.76*(1-keyDot));
            metal=ProjectedRelic.blend(metal,0xffbd32,.70*skyDot);
            metal=ProjectedRelic.blend(metal,0xffe6a0,.93*reflected*reflected);
            metal=ProjectedRelic.blend(metal,0xfff8d2,.97*spec);
            for (int i=0;i<4;i++) {
                Vec3 p=face.corners[i];
                if (p.y<cut) {
                    Vec3 next=face.corners[(i+1)%4], previous=face.corners[(i+3)%4];
                    Vec3 above=next.y>=cut ? next : previous;
                    if (above.y>p.y) p=p.lerp(above,(cut-p.y)/(above.y-p.y));
                }
                double edge=Math.clamp(1-(p.y-cut)/.016,0,1);
                int color=ProjectedRelic.blend(metal,0xffcf79,edge*.67);
                // A narrow travelling reflection crosses the individual facets of the bit.
                double stripe=Math.max(0,1-Math.abs(p.y-.36*p.x-(-.20+.71*sheen))/.055);
                color=ProjectedRelic.blend(color,0xffe6a8,stripe*stripe*(.16+.60*keyDot));
                // Continuous coordinates on each broad plate, including its machined bevel.
                double lateral=Math.abs(n.z)>Math.abs(n.x) ? p.x : p.z;
                float u=(float)(.25*Math.clamp(.5+lateral*2.1,.008,.992));
                float v=(float)Math.clamp(.54-(Math.abs(n.y)>.86 ? p.x+p.z : p.y)*1.5,.006,.994);
                ink.addVertex(pose.pose(),(float)p.x,(float)p.y,(float)p.z)
                        .setUv(u,v).setColor(alpha|color);
            }
        }
    }

    private static List<Face> crown() {
        var faces = new ArrayList<Face>();
        double[] y = {.176,.186,.197,.207,.215,.229,.237};
        double[] r = {.068,.113,.135,.118,.139,.129,.067};
        int[] gold = {0x784d29,0xbc8740,0xf1c77b,0x794626,0xd8a760,0xeabd77};
        for (int i = 0; i < 32; i++) {
            double a = i * Math.PI / 16, b = a + Math.PI / 16;
            for (int k = 0; k < gold.length; k++) {
                int metal = ProjectedRelic.blend(gold[k], 0xfff0bb, .53 * Math.pow(.5+.5*Math.cos(a-.35),8));
                face(faces,metal,polar(a,y[k],r[k]),polar(a,y[k+1],r[k+1]),polar(b,y[k+1],r[k+1]),polar(b,y[k],r[k]));
            }
            face(faces,0xb3854d,polar(a,.237,.067),polar(a,.231,.032),polar(b,.231,.032),polar(b,.237,.067));
        }
        return List.copyOf(faces);
    }

    private static List<Face> teeth() {
        var faces=new ArrayList<Face>();
        // The thick spine carries a low window and a separate, sloping crown eye.
        // Outside teeth have unequal pitches and a sloping underside at each cut.
        plate(faces,0xd3a45b,.030,-.077,-.012,.094,-.012,.102,.068,-.055,.111);
        plate(faces,0xd7aa61,.026,-.060,.056,.008,.061,.028,.486,-.040,.516);
        plate(faces,0xf1c97a,.021,.003,.068,.133,.055,.136,.092,.010,.111);
        plate(faces,0xb88947,.024,.098,.069,.136,.075,.110,.227,.073,.216);
        plate(faces,0xdeac59,.028,.008,.186,.134,.202,.114,.242,.009,.221);
        plate(faces,0xe5b962,.025,.011,.301,.101,.319,.091,.350,.011,.336);
        plate(faces,0xc18d43,.023,.078,.335,.109,.322,.066,.465,.040,.461);
        plate(faces,0xf0c87b,.026,.011,.443,.067,.447,.059,.475,.013,.486);
        plate(faces,0xe1b66e,.027,-.116,.130,-.051,.109,-.046,.161,-.117,.176);
        plate(faces,0xd09a51,.028,-.154,.256,-.049,.229,-.042,.292,-.151,.321);
        plate(faces,0xecc479,.030,-.129,.443,-.043,.415,-.040,.516,-.116,.528);
        return List.copyOf(faces);
    }

    static double turn(double age) {
        return Math.clamp((age-EaTreasury.TURN_START)/(EaTreasury.KEY_RETREATS-EaTreasury.TURN_START),0,1);
    }

    static double retreat(double age) {
        double t=Math.clamp((age-EaTreasury.KEY_RETREATS)/(EaTreasury.HILT_APPEARS-EaTreasury.KEY_RETREATS),0,1);
        return t*t*(3-2*t);
    }

    static Vec3 writingTip(EaRelic.Placement at, boolean left, double age) {
        // Once the vault starts writing all three wards have seated. This is a point
        // on the moving top tooth in the very same rotated and retracting model.
        double turn=turn(age), seat=Math.clamp(age/EaTreasury.KEY_SEATED,0,1);
        double angle=-.32+.20*travel(seat)+.27*travel(turn*3-2), x=-.106, z=.030;
        double across=(x*Math.cos(angle)+z*Math.sin(angle))*(left ? -1 : 1);
        double depth=z*Math.cos(angle)-x*Math.sin(angle);
        return at.along(.233+.508*bitHeight(turn,retreat(age)))
                .add(at.right().scale(at.scale()*across))
                .add(at.right().cross(at.axis()).scale(at.scale()*depth));
    }

    private static List<Face> bolt() {
        var faces = new ArrayList<Face>();
        box(faces,.037,-.027,.149,.023,.044,0xa1723a);
        plate(faces,0xd8a866,.044,.098,-.048,.151,-.058,.179,.041,.111,.039);
        plate(faces,0xeac77f,.036,.124,.007,.205,.015,.188,.056,.130,.049);
        plate(faces,0xd2a052,.060,.087,-.061,.157,-.058,.153,.043,.091,.060);
        plate(faces,0xffdb89,.062,.092,.040,.151,.030,.154,.043,.090,.060);
        return List.copyOf(faces);
    }

    private static Vec3 polar(double angle, double y, double radius) {
        return new Vec3(radius * Math.cos(angle), y, radius * Math.sin(angle));
    }

    private static List<Face> mesh() {
        var faces = new ArrayList<Face>();
        // A full grip passes through the palm, with split longitudinal cheeks and
        // large negative spaces between the three independently moving rows of gold.
        box(faces,-.047,-.233,.047,.258,.047,0x9f6533);
        box(faces,-.052,-.214,-.037,.209,.051,0xffd591);
        box(faces,.035,-.214,.052,.209,.052,0xbb7338);
        box(faces,-.082,-.214,.082,-.174,.071,0x754323);
        box(faces,-.095,-.243,.095,-.215,.080,0xf3bc6a);
        box(faces,-.063,-.260,.063,-.243,.056,0xae6935);
        box(faces,.095,-.152,.134,.195,.036,0xe1aa64);
        box(faces,.100,-.142,.137,-.119,.043,0xffda96);
        box(faces,.101,.144,.140,.169,.043,0xf3ba75);
        return List.copyOf(faces);
    }

    private static void box(List<Face> mesh, double x0, double y0, double x1, double y1, double z, int color) {
        plate(mesh,color,z,x0,y0,x1,y0,x1,y1,x0,y1);
    }

    private static void plate(List<Face> mesh,int color,double z,double ax,double ay,double bx,double by,
                              double cx,double cy,double dx,double dy) {
        Vec3 a=new Vec3(ax,ay,z), b=new Vec3(bx,by,z), c=new Vec3(cx,cy,z), d=new Vec3(dx,dy,z);
        Vec3 e = a.multiply(1, 1, -1), f = b.multiply(1, 1, -1), g = c.multiply(1, 1, -1), h = d.multiply(1, 1, -1);
        // A narrow bevel on both struck faces gives a white-gold edge and a bronze recess
        // while retaining the original outside dimensions and openings between lock tongues.
        double bevel=Math.min(.0055,Math.min(a.distanceTo(b)*.19,a.distanceTo(d)*.15));
        Vec3[] front={a,b,c,d}, back={f,e,h,g};
        beveledFace(mesh,front,bevel,1,color);
        beveledFace(mesh,back,bevel,-1,color);
        face(mesh, 0x84502b, back[1], front[0], front[3], back[2]);
        face(mesh, 0x9e632e, front[1], back[0], back[3], front[2]);
        face(mesh, 0x754423, back[1], back[0], front[1], front[0]);
        face(mesh, 0xfed48b, front[3], front[2], back[3], back[2]);
    }

    private static void beveledFace(List<Face> mesh,Vec3[] rim,double bevel,int sign,int color) {
        Vec3 center=rim[0].lerp(rim[2],.5);
        Vec3[] inner=new Vec3[4];
        for (int i=0;i<4;i++) {
            Vec3 p=rim[i];
            inner[i]=p.add(Math.copySign(bevel,center.x-p.x),Math.copySign(bevel,center.y-p.y),0);
            rim[i]=p.add(0,0,-sign*bevel);
        }
        int bands=Math.max(1,(int)Math.ceil(Math.abs(inner[3].y-inner[0].y)/.033));
        for(int band=0;band<bands;band++) {
            double lo=(double)band/bands, hi=(double)(band+1)/bands;
            face(mesh,color,inner[0].lerp(inner[3],lo),inner[1].lerp(inner[2],lo),
                    inner[1].lerp(inner[2],hi),inner[0].lerp(inner[3],hi));
        }
        for(int i=0;i<4;i++) {
            int j=(i+1)%4;
            face(mesh,0xf1c67a,rim[i],rim[j],inner[j],inner[i]);
        }
    }

    private static void face(List<Face> mesh, int color, Vec3 a, Vec3 b, Vec3 c, Vec3 d) {
        mesh.add(new Face(new Vec3[]{a, b, c, d}, b.subtract(a).cross(c.subtract(a)).normalize(), color));
    }
}
