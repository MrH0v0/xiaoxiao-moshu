package dev.cleavetime.client;

import dev.cleavetime.vault.VaultPattern;
import dev.cleavetime.vault.VaultSignal.Horizon;
import net.minecraft.world.phys.Vec3;

import static dev.cleavetime.vault.VaultPattern.noise;

/** Each unobstructed volley lane opens into a bank of receding mouths. The decorative
 * projections dissolve high above the target. Only the lead relic produces a contact. */
final class VaultSky {
    private static final int MOUTHS=7;
    private static final Mouth[] FIELD=field();
    private static final int SEGMENTS=36;
    private final Horizon sky;
    private final Vec3 forward;
    private final boolean[] open=new boolean[VaultPattern.SKY_COUNT];
    private final double age,flight,opacity;
    private int count;

    VaultSky(Horizon sky,double age,double flight) {
        this(sky,age,flight,1);
    }

    VaultSky(Horizon sky,double age,double flight,double opacity) {
        this.opacity=opacity;
        this.sky=sky;
        this.forward=sky.forward();
        this.age=age;
        this.flight=flight;
    }

    void admit(int slot) {
        open[slot-VaultPattern.SKY_FIRST]=true;
        count++;
    }

    private record Mouth(double x,double y,double z,double radius,double start,double send,
                         double seed,double drift, double speed, double throwLength) {}

    private static Mouth[] field() {
        var field=new Mouth[VaultPattern.SKY_COUNT*MOUTHS];
        // Sample volumes rather than rings. Adjacent columns in the image have different
        // parallax, launch times and normals as the observer moves through the formation.
        for (int n=0;n<VaultPattern.SKY_COUNT;n++) {
            int slot=VaultPattern.SKY_FIRST+n;
            double lit=VaultPattern.opens(slot);
            for (int k=0;k<MOUTHS;k++) {
                int index=n*MOUTHS+k, i=index*41+583;
                double a=noise(i), b=noise(i+1), d=noise(i+2);
                double x,y,z,r,spread;
                int layer=index%32;
                if (layer<18) {
                    // Several deep ranks behind the caster, spilling beyond either shoulder.
                    z=-8-62*d;
                    double span=26-z;
                    x=(2*a-1)*span*(1.83+.48*noise(i+28));
                    double crown=1.05+.28*noise(i+19)+.18*Math.sin(6*a+4*d);
                    y=1.2+span*(crown*b+.063*Math.sin(5*a+2*d)+.015);
                    r=span*(.011+.025*noise(i+3));
                    spread=Math.hypot(x/span,y/span)*.61;
                } else if (layer<28) {
                    // The near lip rolls overhead and far downrange. Keep the reticle open.
                    z=12+53*d;
                    double lateral=(2*a-1)*1.47;
                    x=z*lateral;
                    y=z*(.045+.205*Math.exp(-lateral*lateral*5.6)+.83*b+.036*Math.cos(8*lateral+4*d));
                    r=z*(.011+.025*noise(i+3));
                    spread=.29+.46*d+.21*b;
                } else {
                    // The high ceiling and the two flanks join the front and rear banks.
                    double angle=Math.PI*(.023+.954*a), radius=13+57*b;
                    x=radius*Math.cos(angle);
                    y=radius*Math.sin(angle);
                    z=radius*(d*1.64-.56);
                    r=radius*(.011+.031*noise(i+3));
                    spread=.16+.65*b;
                }
                double start=Math.max(lit-.55,4+Math.min(1,spread)*30+noise(i+6)*4);
                double send=VaultPattern.skyDelay(slot)+noise(i+7)*3;
                field[index]=new Mouth(x,y,z,r,start,send,noise(i+8),noise(i+9),
                        3.1+noise(i+10)*2.55,.46+.38*noise(i+11));
            }
        }
        return field;
    }

    private static double fade(double x) {
        double t=Math.clamp(x,0,1);
        return t*t*(3-2*t);
    }

    // A world-space shell sits behind the gold. It cannot darken the HUD, player model,
    // terrain or a ceiling between the camera and the sky.
    void ambient(VaultEffects pass, Vec3 eye) {
        double strength=opacity*fade((age-5)/32)*fade(count/96.)*(1-fade((flight-41)/22));
        if (strength<.004) return;
        Vec3 center=sky.eye().subtract(eye);
        if (center.lengthSqr()>72*72) strength*=1-fade((center.length()-72)/48.);
        if (strength<.004) return;
        int color=VaultEffects.pack((age/168.)%1,0,0,.92*strength);
        for (int row=0;row<6;row++) {
            double a=(row-.18)*Math.PI/11.64, b=(row+1-.18)*Math.PI/11.64;
            for (int i=0;i<SEGMENTS;i++) {
                double u=2*Math.PI*i/SEGMENTS,v=2*Math.PI*(i+1)/SEGMENTS;
                dome(pass,center,u,a,color);
                dome(pass,center,v,a,color);
                dome(pass,center,v,b,color);
                dome(pass,center,u,b,color);
            }
        }
    }

    private static void dome(VaultEffects pass,Vec3 center,double angle,double elevation,int color) {
        double cos=Math.cos(elevation), sin=Math.sin(elevation);
        Vec3 at=center.add(126*cos*Math.cos(angle),126*sin,126*cos*Math.sin(angle));
        pass.vertex(at,(float)(20+sin),(float)(cos*Math.sin(angle)),color);
    }

    void draw(VaultEffects pass,Vec3 eye,Vec3 across,Vec3 up,Vec3 look) {
        if (count==0 || age<4 || flight>66) return;
        Vec3 base=sky.eye().subtract(eye), aim=sky.aim().subtract(eye);
        Vec3 right=sky.right();
        double reach=Math.min(1,eye.distanceTo(sky.eye())/110);
        int stride=reach>.87 ? 3 : reach>.69 ? 2 : 1;
        // Cull static mouths before computing normals, caustics or any vertices.
        // A launched streak can enter from outside the view, so keep its path.
        double tanX=pass.tanX(), tanY=pass.tanY();
        for (int n=0;n<open.length;n++) {
            if (!open[n]) continue;
            for (int k=n*MOUTHS;k<(n+1)*MOUTHS;k+=stride) {
                Mouth m=FIELD[k];
                double born=age-m.start, t=flight-m.send;
                if (born<=0 || t>32) continue;
                Vec3 p=base.add(m.x*right.x+m.z*forward.x,m.y,m.x*right.z+m.z*forward.z);
                double facing=p.dot(look);
                double margin=m.radius*3.2;
                boolean onScreen=facing>0 && Math.abs(p.dot(across))<facing*tanX+margin
                        && Math.abs(p.dot(up))<facing*tanY+margin;
                if (!onScreen && (t<=0 || m.seed<.21)) continue;
                double range=p.length();
                Vec3 delta=aim.subtract(p);
                double distance=delta.length();
                if (distance<2) continue;
                Vec3 axis=delta.scale(1/distance);
                double strength=opacity*fade((range-2.5)/6);
                double pulse=age*(.083+.031*m.seed)+m.drift*6.283;
                double rise=born/(7.2+2.2*m.drift);
                double open=fade(rise);
                double hot=Math.exp(-Math.abs(t)*1.48)+.46*Math.exp(-Math.abs(rise-.81)*5.2);
                double r=m.radius*open*(1+.42*hot);
                if (onScreen && t<9 && strength>.002) {
                    double alpha=strength*open*(1-fade((t-.5)/8.5));
                    Vec3 x=VaultPattern.tangent(axis),y=axis.cross(x);
                    // A thin luminous surface and its diffuse halo have different silhouettes.
                    double turn=(age/(47+13*m.seed)+m.seed)%1;
                    double brightness=.42+.33*m.drift+.117*m.seed+.14*Math.sin(pulse)+.064*Math.sin(2*pulse);
                    // Preserve depth in dense oblique views. Distant light mixes with the warm sky.
                    brightness*=1-.46*fade((range-32)/70);
                    pass.quad(p,x.scale(r),y.scale(r),16,turn,Math.min(1,hot),m.seed,alpha*brightness);
                    double haze=r*(1.35+.59*m.seed+.34*hot);
                    double halo=alpha*brightness*.69*(1-.48*fade((range-47)/55));
                    pass.quad(p,across.scale(haze),up.scale(haze),24,turn,Math.min(1,hot),m.drift,halo);
                }
                if (t<=0 || m.seed<.21) continue;
                // Fly on the same bearing. End the light in the air and leave the ground
                // impact and any close silhouettes to the server-confirmed projections.
                double extent=Math.min(distance*m.throwLength,92);
                double travel=t*m.speed;
                if (travel>extent+7) continue;
                double pos=Math.min(extent,travel);
                Vec3 head=p.add(axis.scale(pos));
                if (head.dot(look)<-1 && facing<0) continue;
                double intensity=fade(t/.83)*(1-fade((travel-extent*.71)/(.29*extent+7)))
                        *fade((head.length()-3)/6)*(.36+.56*m.drift);
                if (intensity<.003) continue;
                double len=Math.min(pos,5+23*m.drift);
                Vec3 side=axis.cross(head).normalize();
                Vec3 tail=head.subtract(axis.scale(len));
                double width=(.033+.109*m.seed)*Math.clamp(head.length()*.028,.59,1.63);
                pass.streak(head,tail,side,width,intensity,m.seed,t);
                if (m.drift>.59) pass.flare(head,width*3.7,intensity*.78,.24);
            }
        }
    }
}
