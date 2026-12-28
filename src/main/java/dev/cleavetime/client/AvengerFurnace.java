package dev.cleavetime.client;

import net.minecraft.world.phys.Vec3;
import static dev.cleavetime.client.AvengerFlame.*;
import static dev.cleavetime.client.AvengerMotion.*;

/** Soot rolls over a hot face as it leaves a fist. These are short, irregular,
 * closed volumes; even a shot down the axis of the blow sees a burning edge. */
final class AvengerFurnace {
    private AvengerFurnace() {}
    static Vec3 lateral(Vec3 d) {
        Vec3 x=d.cross(Y);
        return x.lengthSqr()<.002?X:x.normalize();
    }

    static void roll(AvengerFire f,Vec3 origin,Vec3 thrust,Vec3 drift,double radius,
                     double phase,double flame,boolean torn) {
        if(radius<.023 || thrust.lengthSqr()<.002 || flame<.03)return;
        Vec3 d=thrust.normalize(),side=lateral(d),up=side.cross(d);
        double power=flame*ramp(origin.distanceTo(f.eye),.93,1.94);
        if(power<.02)return;
        // The opaque mass sits inside the moving skin; it must not read as a
        // closed black cap when a lunge is coming straight at the observer.
        f.fire.peel(AvengerCinders.JET,origin.subtract(thrust.scale(.23)),thrust.scale(1.57),drift,
                radius*2.36,phase,flame);
        if(torn) {
            f.fire.peel(AvengerCinders.KNOT,origin.subtract(d.scale(radius*.91)),d.scale(radius*2.37),
                    drift.scale(.46),radius*1.5,phase+5.32,.86*flame);
        }
        power*=.61;
        radius*=.69;
        Vec3 root=origin.subtract(thrust.scale(.13));
        Vec3 crest=origin.add(thrust.scale(.59)).add(drift.scale(.36));
        Vec3 tip=origin.add(thrust).add(drift);
        int n=f.low?5:torn?8:6;
        Vec3 lastBase=null,lastTop=null,lastRim=null;
        int body=a(250*power);
        for(int j=0;j<=n;j++) {
            int i=j%n;
            double theta=i*Math.PI*2/n+phase*.19;
            double wave=Math.sin(theta*3.0-phase),grain=seed(i*53+19);
            Vec3 axis=side.scale(Math.cos(theta)).add(up.scale(Math.sin(theta)));
            Vec3 twist=axis.scale(.87).add(axis.cross(d).scale(.49));
            Vec3 base=origin.add(axis.scale(radius*(.77+.13*wave+.16*grain)))
                    .add(thrust.scale(.12+.09*grain+.064*wave));
            Vec3 top=crest.add(twist.scale(radius*(.69+.17*wave-.21*grain)))
                    .add(thrust.scale(.19*wave+.17*grain));
            Vec3 rim=base.add(axis.scale(radius*(.08+.22*grain))).subtract(thrust.scale(.09));
            if(j>0) {
                double brightness=.5+.5*Math.sin(theta*2.0+phase*.59);
                int black=brightness>.66?0x0c2340:0x040818;
                f.out.face(root,root,lastBase,base,0x06101e,a(209*power),body);
                f.out.face(base,lastBase,lastTop,top,black,body,a(body*.92));
                f.out.face(top,lastTop,tip,tip,0x06091b,a(body*.98),a(body*.46));
                // The incandescent inner seam is interrupted by successive folds of soot.
                if(wave>-.66) {
                    int col=wave>.65?0x91ffdf:brightness>.47?0x13f7de:0x217dc0;
                    f.out.face(lastBase,base,rim,lastRim,col,a(body*.95),a(body*.23));
                    f.glow.face(lastBase,base,rim,lastRim,0x13e7f0,a(power*179),0);
                }
                if(torn && !f.low && (i%2==0 || wave>.32)) {
                    Vec3 hook=top.add(twist.scale(radius*(.41+.51*grain)))
                            .add(drift.scale(.41)).add(thrust.scale(.19+.36*grain));
                    Vec3 slit=top.lerp(hook,.78).add(twist.cross(d).scale(radius*.19));
                    f.out.face(lastBase,base,slit,hook,0x030616,body,a(151*power));
                    f.out.face(base,hook,hook.lerp(slit,.38),base.lerp(rim,.92),
                            wave<-.04?0x1782ae:0x29ffd9,a(221*power),a(83*power));
                    if(wave>.08)f.glint(hook.add(d.scale(.13)),thrust.scale(.14),.032*radius,power);
                }
            }
            lastBase=base;lastTop=top;lastRim=rim;
        }
        if(torn)f.heat(root,radius*1.87,power*.88);
    }

    // The material thrown off the blow folds outwards in broken, sloped fans.
    // Their axes are fixed in the hit frame; no screen-space rings or overlays.
    static void pressure(AvengerFire f,Vec3 p,Vec3 d,double age,int key,double amplitude,boolean sparse) {
        if(age<0 || age>=4.99)return;
        Vec3 side=lateral(d),up=side.cross(d);
        double pulse=amplitude*(1-ramp(age,.74,4.95));
        double spread=1-Math.pow(1-Math.clamp((age+.22)/4.82,0,1),3);
        double radius=.48+2.55*spread;
        int veins=sparse?2:5;
        for(int j=0;j<veins;j++) {
            double h=seed(key*9+j+8),start=j*2.398+.63*key;
            double r=radius*(.71+.52*h);
            double lag=age*.053*(j%2==0?1:-1);
            Vec3 base=p.add(d.scale(.33+(.31+1.18*h)*spread));
            Vec3 last=null,skin=null,wake=null;
            int n=sparse?4:8;
            for(int i=0;i<=n;i++) {
                double u=(double)i/n;
                double angle=start+lag+u*(.39+.61*h);
                Vec3 axis=side.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
                double mass=Math.sin(u*Math.PI)*(.48+.59*seed(i+8*j));
                Vec3 at=base.add(axis.scale(r*(.84+.23*u+.044*Math.sin(u*8+h))))
                        .add(d.scale((u-.5)*(.63+h))).add(0,r*.19,0);
                Vec3 lip=at.subtract(axis.scale((.04+.104*h)*mass));
                Vec3 haze=at.subtract(axis.scale((.29+.64*h)*mass)).subtract(d.scale(.28*mass));
                if(i>0) {
                    double fade=pulse*Math.sin((i-.5)*Math.PI/n)*(.56+.47*seed(7*i+j));
                    f.out.face(last,at,lip,skin,j%2==0?0x98fff1:0x18a8b0,a(212*fade),a(126*fade));
                    f.glow.face(last,at,haze,wake,j%2==0?0x34ecc4:0x147eca,a(146*fade),0);
                    if(!sparse && j%2==1)
                        f.out.face(skin,lip,haze,wake,0x081631,a(173*fade),0);
                }
                last=at;skin=lip;wake=haze;
            }
        }
    }

    /** The flash is short and local. A narrow split is visible on both sides of a
     * large target even if the centre of the confirmed hit is inside the mesh. */
    static void knuckle(AvengerFire f,Vec3 p,Vec3 d,double age,int key,double amplitude,boolean sparse) {
        double flash=amplitude*(1-ramp(age,.63,2.74));
        if(flash<.025)return;
        Vec3 side=lateral(d),up=side.cross(d);
        double span=ramp(age,-.43,1.39);
        f.heat(p,3.24,1.73*flash);
        for(int sign:new int[]{-1,1}) {
            Vec3 centre=p.add(d.scale(-.76)).add(side.scale(sign*.47));
            Vec3 offset=side.scale(sign*(1.49+span*.97)).add(up.scale(sign*.63));
            f.light(centre,offset.scale(1.08),up.scale(1.31),0x42ffe1,134*flash);
            f.heat(centre,1.34,1.83*flash);
            f.glint(centre.add(offset.scale(.37)),offset.scale(.88),.079*flash,flash);
        }
        for(int j=0;j<(sparse?4:11);j++) {
            double theta=j*2.399+.63*key;
            double q=seed(key+13*j),n=seed(key*17+j);
            Vec3 axis=side.scale(Math.cos(theta)).add(up.scale(Math.sin(theta))).add(d.scale(n-.51)).normalize();
            double length=(.52+1.14*q)*(.87+.46*span);
            Vec3 at=p.add(d.scale(-.59)).add(axis.scale(.45+span*(.52+q)));
            Vec3 blade=axis.scale(length*.71);
            Vec3 split=axis.cross(d).scale(.049+.085*n);
            if(j%2==0)shard(f.out,at,blade,split,0x061024,a(215*flash));
            if(!sparse && j%3==1)
                f.fire.peel(AvengerCinders.LIP,at.subtract(blade.scale(.74)),blade.scale(2.1),
                        split.scale(2.85),.22+.12*q,age*1.5+j,flash);
            f.glint(at.add(split.scale(.73)),blade,.017+.032*n,flash);
        }
    }

    static void ash(AvengerFire f,Vec3 p,Vec3 d,double age,int key,double power,boolean sparse) {
        Vec3 side=lateral(d);
        for(int j=0;j<(sparse?12:38);j++) {
            double k=seed(key+37*j),v=seed(key*19+j+3);
            double u=age-.17-1.83*k;
            if(u<0)continue;
            double fade=power*(1-ramp(u,5.14+2.65*v,9.91));
            if(fade<.025)continue;
            double travel=1-Math.exp(-.57*u);
            double sign=j%2==0?-1:1;
            Vec3 radial=d.scale((k-.31)*3.26).add(side.scale((.51+2.63*v)*sign));
            double jitter=u*(.47+.64*k)+2.3*j;
            Vec3 at=p.add(radial.scale(travel)).add(side.scale(Math.sin(jitter)*.27*travel))
                    .add(0,travel*(.19+3.08*k)+u*(.18*v-.058*u),0);
            if(at.y<p.y-1.26)continue;
            double size=(.36+.59*k)*fade;
            Vec3 edge=side.scale(.151*Math.cos(jitter)).add(0,.162*Math.sin(jitter),0).scale(size);
            Vec3 ridge=d.scale(.086*size).add(0,.053*size,0);
            shard(f.out,at,edge,ridge,j%3==0?0x132532:0x040616,a(244*fade));
            if(j%3!=2) {
                Vec3 slip=radial.scale(.23*(1-travel)).add(edge.scale(.67));
                // Cooling coals keep their blue edge without carrying the white flash.
                double light=fade*(.58+.26*(1-ramp(u,.17,1.53)))*(1-ramp(u,2.63,8.26));
                f.glint(at.add(ridge),slip,.034*size,light);
            }
        }
    }
}
