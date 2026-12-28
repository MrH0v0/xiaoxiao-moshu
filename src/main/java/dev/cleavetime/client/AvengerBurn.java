package dev.cleavetime.client;

import net.minecraft.world.phys.Vec3;
import static dev.cleavetime.client.AvengerMotion.*;
import static dev.cleavetime.client.AvengerFlame.*;

/** Heat left at a confirmed contact. The pressure rises out of the converging streams
 * and sheds soot as they cut off. This pass has no hit test or additional contact flash. */
final class AvengerBurn {
    private AvengerBurn() {}

    static void draw(AvengerFire f,AvengerSurface surface,Vec3 p,Vec3 heading,double t,
                     int key,double strength,boolean sparse) {
        if(t<3.07 || t>=40)return;
        Vec3 d=new Vec3(heading.x,0,heading.z).normalize();
        if(d.lengthSqr()<.01)d=Z;
        Vec3 side=d.cross(Y);
        double release=AvengerJet.HOLD;
        double ignition=ramp(t,3.07,6.1);
        double feed=ignition*(1-ramp(t,release+1.75,release+5.94));
        double coil=ramp(t,release-4.8,release+4.42);
        double lift=bell(t,release-2.16,release+5.81,release+12.47);
        double ash=bell(t,release+2.85,release+10.81,release+23.74);
        double flicker=.74+.17*Math.cos(.79*t+key)+.09*Math.sin(t*1.7-key);
        double heat=strength*(.46*feed*flicker+.77*lift);
        double near=ramp(f.eye.distanceTo(p),1.42,5.63);
        double size=(sparse?.77:1)*(.66+.34*near);
        surface.firelight(f,p,d,.76+1.11*lift+.24*flicker,heat*(.64+.36*lift),sparse);
        if(heat>.014) {
            // Open the front of the furnace. A victim stays visible between the
            // two lateral flames even at the highest point of the updraft.
            Vec3 down=p.add(0,-.42,0);
            Vec3 view=along(p,f.eye);
            Vec3 sight=new Vec3(view.x,0,view.z).normalize();
            f.heat(down,1.21+.68*lift,heat*(1.23+.68*near));
            int count=sparse?2:5;
            for(int j=0;j<count;j++) {
                int sign=(j&1)==0?1:-1;
                double h=seed(19*key+11*j);
                double phase=j*2.43+key*1.57+t*(.36+.23*h);
                // Heat may flicker, but a flame front never travels back down the
                // same path. Grow the tip once, then burn away the root along the arc.
                double tilt=Math.sin(j*2.43+key*1.57);
                double sweep=seed(73*j+39*key+9);
                double age=t-(j<2?0:1.91)-1.72*h;
                double fan=ramp(age,release-1.86,release+4.72);
                double shed=ramp(age,release+2.47,release+9.44);
                double vent=fan*(1-shed);
                double spread=.35+.45*h+.26*(1-fan);
                Vec3 foot=side.scale(sign*spread).add(d.scale(.22+.24*tilt+.24*coil));
                Vec3 root=down.add(foot);
                // Split along the incoming blow. The two long strokes go through
                // the contact while the shorter, delayed ones tear out to the sides.
                double height=.31+.29*h+.59*ignition+fan*(j<2?.82+1.23*h:.29+.81*h);
                double reach=j<2?1.31+1.12*sweep:.25+.68*sweep;
                double lateral=j<2?.51+.63*h:1.14+1.41*sweep;
                Vec3 stroke=side.scale(sign*(.32+lateral*fan)).add(0,height,0)
                        .add(d.scale(.49+reach*fan));
                Vec3 hook=side.scale(sign*(.21*tilt-.32*fan)).add(d.scale(.36*tilt-.26*fan))
                        .add(0,.47*fan*sweep,0);
                double cut=.88*shed,span=1-cut;
                Vec3 base=root.add(stroke.scale(cut*size)).add(hook.scale(cut*cut*size));
                Vec3 rise=stroke.add(hook.scale(2*cut)).scale(span);
                Vec3 curl=hook.scale(span*span);
                double r=(.25+.13*h+.05*fan)*size*(1-.72*shed)*(j<2?1:.71);
                double strengthHere=strength*(.46*feed+.93*vent)*(.76+.24*flicker);
                // A rising lobe between the eye and the victim should read as a
                // translucent foreground curl, not an opaque mask over the head.
                Vec3 over=base.subtract(down).add(rise.scale(.28*size));
                double cover=ramp(over.dot(sight),.11,.75)*(1-ramp(Math.abs(over.x*sight.z-over.z*sight.x),.45,1.38));
                strengthHere*=1-.74*cover;
                f.fire.peel(AvengerCinders.JET,base,rise.scale(size),curl.scale(size),
                        r,phase+.49*t,strengthHere);
                if(j<2) {
                    Vec3 tip=base.add(rise.scale(.6*size));
                    f.fire.peel(AvengerCinders.LIP,base.add(side.scale(sign*r*.51)),
                            rise.scale(.83*size),curl.scale(.59*size),r*.55,phase+.91*t,.78*strengthHere);
                    if(vent>.07)f.heat(tip,.31+.39*vent,heat*.64*vent*(1-.64*cover));
                    if(!sparse && vent>.16) {
                        f.lick(base,rise.scale(.64*size),curl.scale(.54*size),r*.42,phase,.68*vent*strength*(1-.6*cover),false);
                        // Break off a small coal instead of flashing the entire column again.
                        double peel=ramp(age,release+2.19,release+8.87);
                        Vec3 curlTip=tip.add(rise.scale(size*.21)).add(curl.scale(.47));
                        Vec3 flick=side.scale(sign*(.21+.39*h)).add(d.scale(.62+.42*tilt))
                                .add(0,.36+.45*h,0).scale(peel*size);
                        f.fire.peel(AvengerCinders.JET,curlTip.add(flick),flick.scale(.91),
                                curl.scale(.48),r*(.61-.27*peel),phase+.62*t,vent*strengthHere);
                        f.glint(curlTip.add(flick),rise.scale(.11*size),.021,heat*.45*(1-.68*cover));
                    }
                }
            }
        }
        if(ash>.007) {
            for(int j=0;j<(sparse?1:3);j++) {
                double drift=seed(17*j+53*key);
                double phase=t*.27+3.42*j;
                Vec3 root=p.add(side.scale((j-1)*(.61+.04*(t-release))))
                        .add(d.scale(.63*drift)).add(0,.35+.12*(t-release),0);
                Vec3 rise=side.scale(.52*Math.cos(3.42*j)).add(0,1.23+drift,0);
                f.fire.peel(AvengerCinders.SMOKE,root,rise,d.scale(.96),size*(1.08+.38*drift),
                        phase+.33*t,.59*ash*strength);
            }
        }
        if(t>release+4.7) {
            double age=(t-release-4.7)*.62;
            // Dry, cooling fragments shed from the vent. The bright impact spray has
            // already passed. Let the larger, darker flakes turn broadside as they fall.
            AvengerFurnace.ash(f,p,d,age,key+11,strength*(.71+.29*ramp(age,1.85,4.31)),sparse);
        }
    }
}
