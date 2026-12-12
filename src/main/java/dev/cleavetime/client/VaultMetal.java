package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.vault.VaultPattern;
import dev.cleavetime.vault.VaultPattern.Shot;
import net.minecraft.world.phys.Vec3;

/** Solid projections. Longitudinal coordinates run from the tip (0) to the pommel (1). */
final class VaultMetal {
    // Material ids shared with vault.fsh. The profile changes before the first half is exposed.
    private static final int SILVER=0, GOLD=1, NIGHT=2, JADE=3, RUBY=4, GRIP=5;
    private record Station(double z, double x, double width, double height) {}
    private static final Station[][] BLADES = {
        {new Station(0,0,0,0), new Station(.126,0,.136,.046), new Station(.28,0,.128,.052),
         new Station(.348,0,.158,.052), new Station(.375,0,.117,.051), new Station(.71,0,.102,.046)},
        {new Station(0,0,0,0), new Station(.16,0,.098,.04), new Station(.252,0,.153,.049),
         new Station(.273,0,.082,.054), new Station(.35,0,.052,.042)},
        {new Station(0,0,0,0), new Station(.21,0,.167,.052), new Station(.34,0,.149,.057),
         new Station(.373,0,.111,.058), new Station(.41,0,.145,.058), new Station(.69,0,.133,.051)},
        {new Station(0,0,0,0), new Station(.135,-.081,.093,.034), new Station(.27,-.107,.104,.041),
         new Station(.48,-.068,.078,.043), new Station(.73,0,.094,.036)},
        {new Station(0,0,0,0), new Station(.112,0,.13,.045), new Station(.19,0,.156,.056),
         new Station(.234,0,.103,.052), new Station(.3,0,.132,.049), new Station(.365,0,.049,.039)}
    };
    private static final int[] FINISH = {SILVER, SILVER, NIGHT, SILVER, GOLD};
    private static final double[] WIDTH = {0,.16,.69,1};
    private static final double[] HEIGHT = {1,.71,.49,0};

    private final VertexConsumer out;
    private final Vec3 tip, axis, wide, ridge;
    private final double exposed, length, waterline;
    private final int shape, light;

    VaultMetal(VertexConsumer out, Shot s, Vec3 tip, double exposed, double roll,
               double waterline, double phase, double flight, double reveal) {
        this.out=out;
        this.tip=tip;
        this.length=s.length();
        this.axis=s.axis().scale(-length);
        this.exposed=exposed/length;
        this.waterline=waterline;
        shape=s.slot()%BLADES.length;
        var x=VaultPattern.tangent(s.axis());
        var y=s.axis().cross(x);
        double a=roll+4.8*VaultPattern.noise(s.slot()+2);
        wide=x.scale(Math.cos(a)).add(y.scale(Math.sin(a)));
        ridge=s.axis().cross(wide);
        double lift=Math.clamp(flight+.5,0,1)*Math.clamp(5-flight,0,1);
        // The low three red bits select the finish. The other five give the rear reflection strength.
        light=(int)(255*lift)<<24 | (int)Math.round(31*reveal)<<19 | (int)(255*phase)<<8;
    }

    void draw() {
        Station[] profile=BLADES[shape];
        // At long range the whole blade is only a couple of pixels across. Keep
        // the actual tip, taper and hilt, without drawing subpixel engraving.
        if (tip.lengthSqr()>26*26) {
            double root=profile[profile.length-1].z;
            double mid=Math.min(.18,root*.46);
            section(0,0,0,0,0,mid,0,0,.12,.047,GOLD);
            section(mid,0,0,.12,.047,root,0,0,.074,.043,shape%2==0?SILVER:GOLD);
            section(root-.04,0,0,.22,.055,root+.04,0,0,.086,.046,GOLD);
            section(root,0,0,.047,.047,1,0,0,.038,.038,NIGHT);
            return;
        }
        for (int i=1;i<profile.length && profile[i-1].z<exposed;i++) {
            Station a=profile[i-1], b=profile[i];
            if (b.z>exposed) {
                double t=(exposed-a.z)/(b.z-a.z);
                b=new Station(exposed,a.x+(b.x-a.x)*t,a.width+(b.width-a.width)*t,a.height+(b.height-a.height)*t);
            }
            blade(a,b);
        }
        double root=profile[profile.length-1].z;
        boolean pole=shape==1 || shape==4;
        int stone=(shape&1)==0 ? JADE : RUBY;
        if (exposed<root-.17) return;
        for (int side=-1;side<=1;side+=2) {
            double wing=side*(pole?.195:shape==2?.268:.33);
            if (shape==1 || shape==2) {
                // Split fins with a dark inner facet.
                section(root-.16,wing,0,0,0,root-.047,wing*.79,0,.045,.027,GOLD);
                section(root-.047,wing*.79,0,.045,.027,root+.032,0,0,.062,.039,GOLD);
                section(root-.118,wing*.89,0,.005,.006,root-.026,wing*.53,0,.024,.032,NIGHT);
            } else {
                section(root-.104,wing,0,0,0,root-.025,wing*.82,0,.053,.034,GOLD);
                section(root-.025,wing*.82,0,.053,.034,root+.021,0,0,.12,.048,GOLD);
                section(root-.02,wing*.72,0,.047,.024,root+.053,wing*.48,0,0,0,GOLD);
            }
            section(root-.11,0,side*.037,0,0,root,0,side*.052,.083,.042,GOLD);
            section(root,0,side*.052,.083,.042,root+.065,0,side*.03,0,0,GOLD);
            section(root-.073,0,side*.066,0,0,root,0,side*.087,.045,.027,stone);
            section(root,0,side*.087,.045,.027,root+.031,0,side*.066,0,0,stone);
        }
        section(root-.033,0,0,.106,.065,root+.053,0,0,.06,.056,GOLD);
        if (exposed<=root) return;
        section(root,0,0,.048,.047,.972,0,0,.037,.037,GRIP);
        int rings=pole?6:4;
        for (int n=0;n<rings;n++) {
            double z=root+.055+n*(.873-root)/(rings-1);
            section(z,0,0,.054,.052,z+.015,0,0,.051,.049,GOLD);
        }
        section(.942,0,0,.044,.043,.968,0,0,.079,.063,GOLD);
        section(.968,0,0,.079,.063,1,0,0,0,0,stone);
    }

    private void blade(Station a, Station b) {
        Vec3 start=point(a.z,a.x,0), end=point(b.z,b.x,0);
        int ca=colour(FINISH[shape],a.z), cb=colour(FINISH[shape],b.z);
        for (int face=-1;face<=1;face+=2) {
            for (int side=-1;side<=1;side+=2) {
                Vec3 v=start.add(ridge.scale(face*a.height)), w=end.add(ridge.scale(face*b.height));
                for (int j=1;j<WIDTH.length;j++) {
                    double x=WIDTH[j]*side, y=HEIGHT[j]*face;
                    Vec3 vn=start.add(wide.scale(x*a.width)).add(ridge.scale(y*a.height));
                    Vec3 wn=end.add(wide.scale(x*b.width)).add(ridge.scale(y*b.height));
                    vertex(v,WIDTH[j-1]*side-4,a.z,ca);
                    vertex(vn,x-4,a.z,ca);
                    vertex(wn,x-4,b.z,cb);
                    vertex(w,WIDTH[j-1]*side-4,b.z,cb);
                    v=vn;
                    w=wn;
                }
            }
        }
    }

    private Vec3 point(double z,double x,double y) {
        return tip.add(axis.scale(z)).add(wide.scale(x)).add(ridge.scale(y));
    }

    // All sections, including swept guards, advance in z so none cross back through the waterline.
    private void section(double z,double x,double y,double w,double h,
                         double end,double dx,double dy,double dw,double dh,int material) {
        if (z>=exposed) return;
        if (end>exposed) {
            double t=(exposed-z)/(end-z);
            dx=x+(dx-x)*t; dy=y+(dy-y)*t;
            dw=w+(dw-w)*t; dh=h+(dh-h)*t;
            end=exposed;
        }
        Vec3 a=point(z,x,y), b=point(end,dx,dy);
        Vec3 u=wide.scale(w), v=ridge.scale(h), du=wide.scale(dw), dv=ridge.scale(dh);
        Vec3 right=a.add(u), left=a.subtract(u), top=a.add(v), bottom=a.subtract(v);
        Vec3 r=b.add(du), l=b.subtract(du), t=b.add(dv), low=b.subtract(dv);
        int ca=colour(material,z), cb=colour(material,end);
        quad(right,top,t,r,z,end,ca,cb);
        quad(top,left,l,t,z,end,ca,cb);
        quad(left,bottom,low,l,z,end,ca,cb);
        quad(bottom,right,r,low,z,end,ca,cb);
    }

    private void quad(Vec3 a,Vec3 b,Vec3 c,Vec3 d,double z,double end,int ca,int cb) {
        vertex(a,-7,z,ca); vertex(b,-7,z,ca);
        vertex(c,-7,end,cb); vertex(d,-7,end,cb);
    }

    // POSITION_TEX_COLOR carries material, glint phase, distance from the pool, and launch light.
    private int colour(int material,double z) {
        return light | material<<16 | (int)(255*Math.clamp((waterline-z*length)/1.25,0,1));
    }

    private void vertex(Vec3 p,double u,double v,int rgba) {
        out.addVertex((float)p.x,(float)p.y,(float)p.z).setUv((float)u,(float)v).setColor(rgba);
    }
}
