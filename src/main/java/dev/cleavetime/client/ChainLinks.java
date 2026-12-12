package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.vault.VaultPattern;
import java.util.ArrayList;
import net.minecraft.world.phys.Vec3;

/** One continuous length of chain, from the liquid to the moving clasp. Control
 * points are in camera-relative world space. Link spacing is measured on the arc. */
final class ChainLinks {
    private static final int SIDES=14;
    private static final double[] COS=new double[SIDES], SIN=new double[SIDES];
    static {
        for (int j=0;j<SIDES;j++) {
            COS[j]=Math.cos(j*Math.PI*2/SIDES);
            SIN[j]=Math.sin(j*Math.PI*2/SIDES);
        }
    }
    private final ArrayList<Vec3> path=new ArrayList<>(64);
    private final ArrayList<Double> arc=new ArrayList<>(64);
    private final Vec3[] outer=new Vec3[SIDES], upper=new Vec3[SIDES], lower=new Vec3[SIDES], inner=new Vec3[SIDES];
    private final Vec3[] bevelTop=new Vec3[SIDES], bevelBottom=new Vec3[SIDES];
    private final double time, shock, slack, key;
    private final int seed;
    private double length;
    private VertexConsumer out;
    private int pigment;
    private Vec3 exit;
    private boolean atMouth;
    private float u=-8, v;

    ChainLinks(int seed,double time,double shock,double slack,double key) {
        this.time=time;
        this.seed=seed;
        this.shock=shock;
        this.slack=slack;
        this.key=key;
    }

    void add(Vec3 p) {
        if (!path.isEmpty()) {
            double d=path.getLast().distanceTo(p);
            if (d<.0001) return;
            length+=d;
        }
        path.add(p);
        arc.add(length);
    }

    Vec3 end() { return path.getLast(); }
    double length() { return length; }

    Vec3 at(double distance) {
        if (distance<=0) return path.getFirst();
        if (distance>=length) return end();
        int lo=0,hi=arc.size()-1;
        while (hi>lo+1) {
            int mid=(lo+hi)>>>1;
            if (arc.get(mid)<distance) lo=mid;
            else hi=mid;
        }
        return path.get(lo).lerp(path.get(hi),(distance-arc.get(lo))/(arc.get(hi)-arc.get(lo)));
    }

    void draw(VertexConsumer out) {
        if (length<.035) return;
        this.out=out;
        exit=at(.15).subtract(path.getFirst()).normalize();
        atMouth=length<key+.19;
        double head=Math.min(key,length);
        Vec3 axis=end().subtract(at(length-Math.max(.1,head))).normalize();
        Vec3 across=VaultPattern.tangent(axis);
        if (head>.038) clasp(end(),axis,across,head);
        double rest=length-head*.91;
        double step=.172;
        Vec3 prev=at(rest);
        for (int j=0;rest>.027;j++) {
            double d=Math.max(0,rest-step);
            Vec3 next=at(d);
            Vec3 dir=prev.subtract(next).normalize();
            // Transport the link plane along the curve to avoid an abrupt flip at a bend.
            across=across.subtract(dir.scale(dir.dot(across)));
            across=across.lengthSqr()<.0001?VaultPattern.tangent(dir):across.normalize();
            double angle=.33*seed+.28*Math.sin(d*.94+time*.073)+.65*slack*Math.sin(time*.43+seed)
                    +((j+seed)%2)*Math.PI*.5;
            Vec3 lateral=across.scale(Math.cos(angle)).add(dir.cross(across).scale(Math.sin(angle)));
            Vec3 center=prev.lerp(next,.5);
            if (center.lengthSqr()>.39 && prev.distanceToSqr(next)>.0005) {
                double glint=Math.pow(Math.max(0,Math.cos(time*.53-1.44*d+seed)),24);
                pigment=colour(1,d,.13*glint+.49*shock);
                v=(float)d;
                atMouth=d<.21;
                link(center,dir,lateral,prev.distanceTo(next)*.5);
            }
            prev=next;
            rest=d;
        }
    }

    private int colour(int material,double d,double shine) {
        double turn=(time*.024+.18*seed+.087*d)%1;
        return (int)(255*Math.clamp(shine,0,1))<<24 | material<<16 | (int)(255*turn)<<8 | 255;
    }

    // Racetrack-shaped eyes with flat sides, a polished bevel and a shadowed bore.
    private void link(Vec3 center,Vec3 axis,Vec3 across,double half) {
        u=-8;
        Vec3 face=axis.cross(across).scale(.023);
        for (int i=0;i<SIDES;i++) {
            double x=COS[i], y=SIN[i];
            double axial=Math.copySign(Math.max(.001,half-.013),x)+.061*x;
            Vec3 c=center.add(axis.scale(axial)).add(across.scale(y*.062));
            Vec3 edge=axis.scale(x*.023).add(across.scale(y*.024));
            Vec3 land=edge.scale(.51);
            outer[i]=c.add(edge);
            upper[i]=c.add(face).add(land);
            bevelTop[i]=c.add(face).subtract(land);
            inner[i]=c.subtract(edge);
            lower[i]=c.subtract(face).subtract(land);
            bevelBottom[i]=c.subtract(face).add(land);
        }
        for (int i=0;i<SIDES;i++) {
            int j=(i+1)%SIDES;
            land(outer,upper,i,j,.36f,.18f);
            land(upper,bevelTop,i,j,.18f,-.18f);
            land(bevelTop,inner,i,j,-.18f,-.36f);
            land(inner,lower,i,j,-.36f,-.18f);
            land(lower,bevelBottom,i,j,-.18f,.18f);
            land(bevelBottom,outer,i,j,.18f,.36f);
        }
    }

    // A fluted, winged gold seal precedes the first link. Nested facets keep the
    // silhouette legible from below as well as across the face.
    private void clasp(Vec3 nose,Vec3 axis,Vec3 x,double length) {
        if (nose.lengthSqr()<.39) return;
        double turn=.96+.47*seed+.29*Math.sin(time*.19+seed);
        Vec3 side=x.scale(Math.cos(turn)).add(axis.cross(x).scale(Math.sin(turn)));
        Vec3 front=axis.cross(side);
        Vec3 back=axis.scale(-length);
        double size=Math.min(1,length/.73);
        Vec3 wide=side.scale(size), raised=front.scale(size);
        u=-7;
        profile(nose,back,wide,raised,1,0,0,0,.37,.102,.066);
        profile(nose,back,wide,raised,1,.37,.102,.066,.68,.054,.053);
        profile(nose,back,wide,raised,2,.68,.054,.053,.85,.046,.049);
        profile(nose,back,wide,raised,1,.83,.058,.063,.91,.07,.068);
        profile(nose,back,wide,raised,1,.91,.07,.068,1,.031,.031);
        for (int sign:new int[]{-1,1}) {
            Vec3 wing=wide.scale(sign);
            Vec3 root=nose.add(back.scale(.62)).add(wing.scale(.052));
            Vec3 mid=nose.add(back.scale(.51)).add(wing.scale(.146));
            Vec3 fin=nose.add(back.scale(.26)).add(wing.scale(.189));
            Vec3 elbow=nose.add(back.scale(.68)).add(wing.scale(.184));
            Vec3 rim=nose.add(back.scale(.85)).add(wing.scale(.098));
            gem(root,mid,fin,elbow,raised,.033,1);
            gem(root,elbow,rim,nose.add(back.scale(.71)),raised,.042,1);
            Vec3 face=raised.scale(sign);
            Vec3 setting=nose.add(back.scale(.43)).add(face.scale(.061));
            gem(setting.add(back.scale(-.25)),setting.add(wide.scale(.052)),
                    setting.add(back.scale(.26)),setting.subtract(wide.scale(.052)),face,.012,2);
            Vec3 jewel=setting.add(face.scale(.015));
            gem(jewel.add(back.scale(-.134)),jewel.add(wide.scale(.035)),
                    jewel.add(back.scale(.153)),jewel.subtract(wide.scale(.035)),face,.036,3);
        }
    }

    private void profile(Vec3 nose,Vec3 back,Vec3 x,Vec3 y,int material,
                         double a,double w,double h,double b,double w2,double h2) {
        pigment=colour(material,a,.32+.45*shock);
        v=(float)a;
        for (int i=0;i<8;i++) {
            double t=i*Math.PI/4;
            outer[i]=nose.add(back.scale(a)).add(x.scale(w*Math.cos(t))).add(y.scale(h*Math.sin(t)));
            inner[i]=nose.add(back.scale(b)).add(x.scale(w2*Math.cos(t))).add(y.scale(h2*Math.sin(t)));
        }
        for(int i=0;i<8;i++) strip(outer,inner,i,(i+1)%8);
    }

    private void gem(Vec3 a,Vec3 b,Vec3 c,Vec3 d,Vec3 normal,double depth,int material) {
        pigment=colour(material,.5,.27+.45*shock);
        Vec3 mid=a.add(b).add(c).add(d).scale(.25);
        for (int sign=-1;sign<=1;sign+=2) {
            Vec3 p=mid.add(normal.scale(depth*sign));
            triangle(a,b,p); triangle(b,c,p); triangle(c,d,p); triangle(d,a,p);
        }
    }

    private void triangle(Vec3 a,Vec3 b,Vec3 c) {
        vertex(a); vertex(b); vertex(c); vertex(c);
    }

    private void strip(Vec3[] a,Vec3[] b,int i,int j) {
        vertex(a[i]); vertex(a[j]); vertex(b[j]); vertex(b[i]);
    }

    private void land(Vec3[] a,Vec3[] b,int i,int j,float left,float right) {
        u=-8+left;
        vertex(a[i]); vertex(a[j]);
        u=-8+right;
        vertex(b[j]); vertex(b[i]);
    }

    private void vertex(Vec3 p) {
        int color=pigment;
        if (atMouth) {
            // The terminal link crosses the plane as it pays out. Clip just the buried part.
            double depth=p.subtract(path.getFirst()).dot(exit);
            color=(color&0xffffff00) | (int)Math.clamp(64+depth*1040,0,255);
        }
        out.addVertex((float)p.x,(float)p.y,(float)p.z).setUv(u,v).setColor(color);
    }
}
