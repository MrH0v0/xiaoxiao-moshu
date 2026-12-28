package dev.cleavetime.client;

import dev.cleavetime.flower.FlowerSignal.Stage;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import static dev.cleavetime.client.FlowerMotion.ease;
import static dev.cleavetime.client.FlowerMotion.pulse;

/** Folded blades, hinged lobes and braided stems. All offsets are in blocks. */
final class FlowerGeometry {
    interface Ink { void face(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int colour,int opacity); }
    interface Plant { void draw(Vec3 root,Vec3 axis,double width,double depth,double angle); }
    private static final Vec3 UP=new Vec3(0,1,0), FRONT=new Vec3(0,0,-1);
    private static final double TAU=2*Math.PI;
    // Throat, crease, lip, sunlight, disc, pollen and the main whorl.
    private record Palette(int root,int fold,int lip,int rim,int heart,int pollen,int count) {}
    private static final Palette[] COLOURS={
        new Palette(0xbf6119,0xf59b16,0xffd536,0xffef83,0xffb21e,0xffea72,15),
        new Palette(0x6a1d39,0xcf2638,0xf84a41,0xff8971,0x432235,0xd69957,6),
        new Palette(0x877353,0xb2a999,0xe4e0d3,0xfaf5e8,0xd98c19,0xffcf50,12),
        new Palette(0x363177,0x4759b6,0x769cf8,0xb5dbff,0x4a428b,0xbfc6ff,9)
    };

    // The same species in shade, in open light and on a thin sunlit edge.
    private static final Palette[][] TONES=new Palette[COLOURS.length][8];
    static {
        for (int k=0;k<COLOURS.length;k++) {
            var paint=COLOURS[k];
            for (int j=0;j<8;j++) {
                double sun=j/7.0;
                int lit=wash(paint.lip,paint.rim,sun*sun*.93);
                int crease=wash(paint.root,paint.fold,.34+.63*sun);
                // The unstained petals must keep a shaded face even at noon.
                // Reserve the brightest ivory for the upturned edge.
                int face=k==2?shade(lit,.61+.32*sun):shade(lit,.68+.41*sun);
                int rim=wash(paint.lip,paint.rim,.14+.86*sun);
                if (k==2) rim=shade(rim,.72+.27*sun);
                TONES[k][j]=new Palette(paint.root,crease,face,rim,paint.heart,paint.pollen,paint.count);
            }
        }
    }
    private static int wash(int a,int b,double ratio) {
        int out=0;
        for (int shift=0;shift<=16;shift+=8)
            out|=(int)FlowerMotion.mix(a>>shift&255,b>>shift&255,ratio)<<shift;
        return out;
    }
    private static Palette tone(int kind,double sun) { return TONES[kind][Math.clamp((int)(8*sun),0,7)]; }

    private final Ink ink;
    private final int lod;
    FlowerGeometry(Ink ink,int lod) { this.ink=ink; this.lod=lod; }

    static Vec3 flat(double angle) { return new Vec3(Math.cos(angle),0,Math.sin(angle)); }
    private static Vec3 across(Vec3 v) { return new Vec3(-v.z,0,v.x); }
    private static int shade(int c,double k) {
        return Math.min(255,(int)((c>>16&255)*k))<<16 | Math.min(255,(int)((c>>8&255)*k))<<8
                | Math.min(255,(int)((c&255)*k));
    }
    private void blade(Vec3 root,Vec3 reach,Vec3 side,Vec3 crease,int green,int light,int alpha) {
        Vec3 end=root.add(reach), ridge=root.add(reach.scale(.49)).add(crease);
        Vec3 rim=root.add(reach.scale(.41));
        if (lod>=2) {
            ink.face(root,rim.subtract(side),end,rim.add(side),green,alpha);
            return;
        }
        ink.face(root,rim.subtract(side),end,ridge,green,alpha);
        ink.face(root,ridge,end,rim.add(side),light,alpha);
    }
    private void cane(Vec3 a,Vec3 b,double r,Vec3 x,Vec3 z,int green,int alpha) {
        Vec3 left=x.scale(-r),right=x.scale(r),edge=z.scale(r);
        ink.face(a.add(left),a.add(edge),b.add(edge),b.add(left),green,alpha);
        ink.face(a.add(edge),a.add(right),b.add(right),b.add(edge),shade(green,1.23),alpha);
        if (lod==0) ink.face(a.add(right),a.add(left),b.add(left),b.add(right),shade(green,.69),alpha);
    }

    // A petal bends first at the root, then relaxes at its lip. Closed lobes overlap at
    // their tips. Opening order follows a spiral, so petals on one side do not pop together.
    static double hinge(double progress,int i,int count) {
        return ease(.42*((i*7%count)/(double)count)+.036*(i&1),.91+.085*Math.sin(i*1.6),progress);
    }
    private void blossom(Vec3 at,Vec3 axis,double size,int kind,double phase,double progress,int alpha) {
        blossom(at,axis,size,kind,phase,progress,alpha,COLOURS[kind]);
    }
    private void blossom(Vec3 at,Vec3 axis,double size,int kind,double phase,double progress,int alpha,Palette pal) {
        if (size<.002 || alpha<4) return;
        Vec3 n=axis.normalize();
        var x=n.cross(Math.abs(n.z)>.84?UP:FRONT).normalize();
        var y=n.cross(x);
        int count=lod==0?pal.count:lod==1?Math.min(8,pal.count):5;
        for (int i=0;i<count;i++) {
            double a=phase+TAU*i/count;
            double open=hinge(progress,i,count);
            double length=size*(.91+.097*Math.cos(phase+i*3.88));
            Vec3 radial=x.scale(Math.cos(a)).add(y.scale(Math.sin(a))).scale(length);
            Vec3 side=n.cross(radial).scale((kind==1?4.1:3.0)/count*(.55+.45*open));
            double cup=(kind==1?.47:kind==3?.32:.20)+.135*Math.cos(i*2.68+phase);
            Vec3 rim=at.add(radial.scale(.13+.87*open)).add(n.scale(length*(.97+(cup-.97)*open)));
            Vec3 mid=at.add(radial.scale(.34+.32*open)).add(n.scale(length*(.55+(.53*cup-.55)*open)));
            Vec3 start=at.add(radial.scale(.095)).add(n.scale(.021*size));
            Vec3 ridge=mid.add(n.scale(length*(.09+.055*Math.sin(a))));
            if (lod==2) {
                ink.face(at,mid.subtract(side),rim,mid.add(side),(i&1)==0?pal.lip:pal.fold,alpha);
                continue;
            }
            double light=.93+.07*Math.sin(a+phase);
            Vec3 l=mid.subtract(side),r=mid.add(side);
            if (lod==0) {
                ink.face(start,l,ridge,start,pal.fold,alpha);
                ink.face(start,ridge,r,start,shade(pal.lip,.87*light),alpha);
                Vec3 notch=rim.subtract(radial.scale(kind==3?.17:.02)).add(n.scale(.032*size));
                ink.face(l,rim.subtract(side.scale(.56)),notch,ridge,shade(pal.lip,light),alpha);
                ink.face(ridge,notch,rim.add(side.scale(.67)),r,shade(pal.rim,light),alpha);
            } else {
                ink.face(start,l,rim,ridge,pal.fold,alpha);
                ink.face(start,ridge,rim,r,pal.lip,alpha);
            }
        }
        if (lod==0) {
            for (int i=0;i<5;i++) {
                double a=phase+i*TAU/5;
                Vec3 radial=x.scale(Math.cos(a)).add(y.scale(Math.sin(a))).scale(size);
                blade(at.subtract(n.scale(.14*size)),radial.scale(.39+.23*progress)
                        .add(n.scale(size*(.68-.69*progress))),n.cross(radial).scale(.163),
                        radial.scale(.106),0x40764c,0x91b750,alpha);
            }
        }
        // Faceted domed centre, with darker cup beneath the anthers.
        int slices=lod==0?8:4;
        double radius=size*(kind==1?.246:kind==2?.318:.28);
        Vec3 crown=at.add(n.scale(size*.27)), last=at.add(x.scale(radius)).add(n.scale(.13*size));
        for (int i=1;i<=slices;i++) {
            double a=i*TAU/slices;
            Vec3 v=x.scale(radius*Math.cos(a)).add(y.scale(radius*Math.sin(a)));
            Vec3 edge=at.add(v).add(n.scale(.13*size));
            if (lod==0) ink.face(at,last,edge,at,pal.root,alpha);
            ink.face(last,edge,crown,crown,shade(pal.heart,(i&1)==0?1.08:.90),alpha);
            if (lod==0 && progress>.34) {
                Vec3 dot=edge.add(n.scale(.099*size*ease(.34,.87,progress)));
                Vec3 side=n.cross(v).scale(.23);
                ink.face(edge,dot.add(side),dot.add(n.scale(.063*size)),dot.subtract(side),pal.pollen,alpha);
            }
            last=edge;
        }
    }

    private void flake(Vec3 point,double angle,Vec3 dir,double scale,int kind,int alpha) {
        var across=across(dir);
        var reach=dir.scale(Math.cos(angle)).add(UP.scale(Math.sin(angle)));
        var width=across.scale(Math.cos(angle*.6)).add(reach.cross(across).scale(Math.sin(angle*.6)));
        Vec3 lobe=point.add(reach.scale(scale*.52));
        Vec3 tip=point.add(reach.scale(scale)).add(reach.cross(width).scale(scale*.29));
        Vec3 crease=point.add(reach.scale(scale*.54)).subtract(reach.cross(width).scale(scale*.1));
        var c=COLOURS[kind];
        ink.face(point,lobe.subtract(width.scale(.39*scale)),tip,crease,c.fold,alpha);
        ink.face(point,crease,tip,lobe.add(width.scale(.41*scale)),c.lip,alpha);
    }

    // The packet supplies both real banks. The arc carries only petals over the gap.
    void crossing(Vec3 from,Vec3 to,double t,int kind,double seed) {
        var d=to.subtract(from).multiply(1,0,1).normalize();
        for (int i=0;i<(lod==0?7:lod==1?6:3);i++) {
            double u=(t+13-i*.57)/12.55;
            if (u<0 || u>1) continue;
            double lift=Math.sin(Math.PI*u),spin=seed+i*2.4+u*6;
            var point=from.lerp(to,u).add(across(d).scale((.32*Math.sin(spin)+.059*i)*lift))
                    .add(0,.18+(.73+.07*i)*lift+.18*lift*Math.cos(spin),0);
            double size=(.196+.045*Math.sin(i+seed))*(lod==0?1:1.37);
            flake(point,spin*1.5,d,size,kind,(int)(249*pulse(0,.12,.91,1,u)));
            if (i==0 && lod<2) {
                // A loose, curved fan stays legible against the water at bank distance.
                for (int wing=-1;wing<=1;wing+=2) {
                    Vec3 edge=point.add(across(d).scale(wing*.081)).add(0,.037,0);
                    flake(edge,spin*1.5+wing*.74,d,size*.76,kind,(int)(238*pulse(0,.16,.81,1,u)));
                }
            }
        }
    }

    void preview(Vec3 base,int kind,double t,double seed) {
        double breath=.5+.5*Math.sin(.22*t+seed);
        Vec3 tip=base.add(0,.29+.045*breath,0);
        Vec3 d=flat(seed);
        cane(base,tip,.019,d,across(d),0xcf9138,226);
        for (int i=-1;i<=1;i+=2) {
            Vec3 offset=d.scale(.31*i).add(0,.17,0);
            blade(base,offset,across(d).scale(.072),new Vec3(0,-.049,0),0xda9030,0xffdf83,247);
            var a=base.add(0,.014,0).add(d.scale(.42*i));
            blade(a,d.scale(-.18*i),across(d).scale(.075),UP.scale(.022),0xffdb80,0xfff2bb,210);
        }
        blossom(tip,UP,.147+.024*breath,kind,seed,.08,243);
    }

    void landed(Vec3 base,int kind,double t,double seed) {
        if (t<0 || t>12) return;
        double u=ease(0,12,t);
        for (int i=0;i<(lod==0?8:4);i++) {
            Vec3 d=flat(seed+TAU*i/8);
            Vec3 start=base.add(d.scale(.09+u*.29)).add(0,.04+.235*Math.sin(Math.PI*u),0);
            blade(start,d.scale(.115).add(0,.102-.132*u,0),across(d).scale(.04),UP.scale(.039),
                    i%2==0?0xb47d39:0xcc9639,i%2==0?0xffda72:COLOURS[kind].rim,(int)(254*(1-u)));
        }
    }
    // A pressure front runs just ahead of a bed, the flowers rise behind it.
    // Preserve the packet delay even on the cheapest setting. Secondary gusts
    // sweep through the open heads long after the initial impulse has passed.
    void field(Vec3 base,FlowerSpray bed,int kind,double t,boolean brief,Plant plants) {
        double fade=ease(brief?41:158,brief?56:176,t);
        if (fade>=1) return;
        double start=t-(brief?0:4.5);
        double crest=start-.63*bed.drift;
        double wing=Math.abs(bed.wing);
        // The second gust peels outwards from the middle after the first buds have opened.
        double sweep=crest-5.5*wing;
        double pressure=pulse(-6,0,1,7.5,crest);
        double second=pulse(17,26,28,44,sweep)+pulse(62,73,76,91,sweep)
                +pulse(107,119,121,140,sweep);
        double breath=.10*Math.sin(.19*crest+bed.drift*.39)+.05*Math.sin(.31*crest);
        double rebound=pulse(32,41,42,53,sweep)+pulse(81,89,91,102,sweep)
                +pulse(126,137,138,150,sweep);
        double bend=pressure*.96+second*.95-.38*rebound+breath;
        double liftOff=sweep<54?(sweep-26)/22:sweep<103?(sweep-73)/22:(sweep-119)/25;
        if (start< -6.5) return;
        boolean distant=lod==2 && !brief && base.lengthSqr()>164+33*bed.drift;
        if (lod<3) grass(base,bed,crest,pressure,second,fade,distant);
        if (lod<3 && pressure>.025) draft(base,bed,crest,pressure);
        int count=lod==3?Math.min(2,bed.shoots.length):bed.shoots.length;
        for (int i=0;i<count;i++) {
            var stem=bed.shoots[i];
            double age=start-stem.lag();
            if (age<=-1) continue;
            double phase=stem.phase(),lux=stem.sun();
            double drop=ease(.28*lux,.79+.21*lux,fade);
            if (drop>=1) continue;
            Vec3 foot=base.add(stem.root());
            double size=stem.size()*(1-drop);
            double seed=ease(-1,2.5,age),rise=ease(1.3,10.2,age);
            double bud=ease(4.6,8.8,age),unroll=age+.89*Math.sin(phase);
            double open=ease(8,15,unroll),follow=ease(10,17,unroll);
            double spring=pulse(7,10,10.6,14.7,age),settle=pulse(13,16,16.6,21,unroll);
            double height=size*(.108*seed+.892*rise+.082*spring-.036*settle)*(.99+.085*Math.sin(phase));
            double lean=(.45+.11*lux)*bend+.4*(1-rise)-.20*spring+.78*drop+.054*Math.sin(phase+.22*age);
            Vec3 axis=bed.wind.scale(height*lean)
                    .add(stem.radial().scale(height*(.09+.15*(1-open))))
                    .add(bed.side.scale(height*(.063*Math.sin(phase+.127*t)+.24*bed.wing*(second-rebound))))
                    .add(0,height*(1-.32*lean*lean),0);
            // Anchor the flower's centre at the moving tip. As it opens, its own
            // stem lengthens downwards to replace exactly the same length of shoot.
            Vec3 top=foot.add(axis.scale(kind==0?.42:kind==1?.55:.60));
            double growth=.24*bud+.38*(open+follow);
            Vec3 joint=lod==3 || growth>=1?foot:foot.lerp(top,1-growth);
            if (age<20 && lod<3) sprout(foot,top,joint,stem,age,size,seed,bud,open);
            if (growth<.012 || size<.02) continue;
            double spread=size*(1+.087*settle)*(1-.29*drop);
            double curl=.22*(open-follow);
            plants.draw(joint,axis.scale(growth),spread*(growth+curl),spread*(growth-curl),
                    phase+.43*(1-follow)+.10*settle);
            if (!brief && i==0 && (bed.source || stem.sun()>.46) && lod<3 && fade==0) {
                double u=sweep<55?(sweep-12)/27:(sweep-71)/26;
                if (u>0 && u<1) updraft(top,bed,kind,u,sweep<55?1:.73);
            }
            if (i<(fade>0?3:2) && lod<3) {
                double flying=fade>0?drop:age<26?(age-11)/15:liftOff-.093*i;
                if (flying>.01 && flying<.99) {
                    double loft=Math.sin(Math.PI*flying);
                    Vec3 p=top.add(bed.wind.scale((2.12+.44*i)*flying)).add(bed.side.scale(loft*(.38*Math.sin(phase+4*flying)+bed.wing*.68)))
                            .add(0,(.53+.46*lux)*loft-.36*flying*flying,0);
                    // Camera-relative world space only. Let loose petals pass
                    // through the near plane without filling the aiming area.
                    double air=ease(.24,1.12,p.lengthSqr());
                    flake(p,phase+7*flying,bed.wind,.146+.068*lux,kind,
                            (int)(236*air*pulse(0,.19,.70,1,flying)));
                }
            }
        }
    }

    // One high, rolling petal in a sunlit clump. The small grains leaving its
    // fold inherit the colour of this species' own pollen and settle first.
    private void updraft(Vec3 top,FlowerSpray bed,int kind,double u,double strength) {
        double rise=Math.sin(Math.PI*u),roll=bed.phase+u*7.4;
        double curl=bed.wing*(1.34-.7*u)+.36*Math.sin(roll);
        Vec3 tip=top.add(bed.wind.scale(u*(2.9+.39*bed.drift)))
                .add(bed.side.scale(curl*rise)).add(0,(1.52+.35*Math.cos(bed.phase))*strength*rise-.23*u,0);
        double air=ease(.64,2.8,tip.lengthSqr())*pulse(0,.2,.68,1,u)*strength;
        if (air<.03) return;
        flake(tip,roll,bed.wind,.245*strength,kind,(int)(245*air));
        for (int j=0;j<(lod==2?1:3);j++) {
            double spin=roll+j*2.4,lag=.11+.12*j,turn=Math.cos(spin);
            Vec3 grain=tip.subtract(bed.wind.scale(lag*(1+u)))
                    .add(bed.side.scale(lag*turn)).add(0,lag*(Math.sin(spin)-1.6*u),0);
            double r=(.045-.006*j)*(.72+.28*turn)*rise;
            Vec3 left=bed.side.scale(r),high=UP.scale(r*1.58),back=bed.wind.scale(r);
            var colour=COLOURS[kind];
            ink.face(grain.add(high),grain.add(left),grain.subtract(high),grain.subtract(left),
                    colour.pollen,(int)(235*air));
            ink.face(grain.add(left),grain.add(back),grain.subtract(left),grain.subtract(back),
                    colour.heart,(int)(227*air));
        }
    }

    // Short-lived sepals, never a second mature flower. Lift one pair first,
    // split the tip, then let the leaves yield to the native model's own foliage.
    private void sprout(Vec3 root,Vec3 tip,Vec3 joint,FlowerSpray.Shoot stem,double age,double size,
                        double seed,double bud,double open) {
        double life=1-ease(12,20,age);
        int alpha=(int)(250*life*seed);
        if (alpha<3) return;
        Vec3 dir=stem.radial(),side=across(dir);
        double width=size*seed;
        if (root.distanceToSqr(joint)>.00001)
            cane(root,joint,.023*width,dir,side,0x3a7326,(int)(254*seed));
        for (int j=0;j<(lod<2?4:2);j++) {
            boolean upper=j>=2;
            int sign=(j&1)==0?1:-1;
            Vec3 along=(upper?side:dir).scale(sign),edge=across(along);
            double split=upper?ease(7+.53*j,13+.5*j,age):ease(.4+1.18*j,6.4+1.31*j,age);
            Vec3 hinge=root.lerp(tip,upper?.79:.37);
            double length=width*(upper?.155*bud:.162+.047*bud);
            if (length<.002) continue;
            Vec3 reach=along.scale(length*(.115+split)).add(0,length*(1.03-.92*split-.49*open),0);
            // A stepped leaf silhouette gives way to the pixels of the actual plant.
            Vec3 knee=hinge.add(reach.scale(.62)).add(0,length*.24*split,0);
            Vec3 end=hinge.add(reach);
            Vec3 wide=edge.scale(length*(upper?.32:.25)),slim=wide.scale(.53);
            ink.face(hinge.subtract(slim),knee.subtract(wide),knee.add(wide),hinge.add(slim),
                    upper?0x487827:0x325e23,alpha);
            ink.face(knee.subtract(slim),end.subtract(slim),end.add(slim),knee.add(slim),
                    upper?0x8ab442:0x589037,alpha);
        }
    }

    private void grass(Vec3 base,FlowerSpray bed,double age,double wind,double second,double fade,boolean distant) {
        int n=lod==0?8:lod==1?6:distant?3:4;
        double visibility=pulse(-6,-2,3,11,age);
        double amount=Math.max(visibility,.36*second*(1-fade));
        if (amount<.02) return;
        int alpha=(int)(249*amount);
        for (int i=0;i<n;i++) {
            var shoot=bed.shoots[i%bed.shoots.length];
            Vec3 normal=flat(shoot.phase()+i*2.399963);
            var root=base.add(shoot.root().scale(.62)).add(normal.scale(.17+.09*Math.sin(i)));
            if (i<(distant?1:5)) {
                Vec3 s=root.add(0,.002,0),tip=s.add(normal.scale(.16*amount));
                Vec3 q=across(normal).scale((distant?.26:.125)*amount);
                ink.face(s.subtract(normal.scale(.23*amount)),s.subtract(q),tip,s.add(q),0x25402f,alpha/4);
            }
            double press=Math.clamp(wind+.68*second+.135*Math.sin(i+.32*age+bed.drift),0,1);
            double length=(.19+.17*shoot.sun()+.052*Math.sin(i+shoot.phase()))*amount;
            Vec3 reach=bed.wind.scale(length*(.08+1.17*press)).add(normal.scale(.096))
                    .add(0,length*(1-.88*press),0);
            Vec3 rib=UP.scale(.038*amount).subtract(bed.wind.scale(.034*amount));
            blade(root,reach,bed.side.scale(.026+.008*Math.sin(i)),rib,
                    press>.53?0x679033:0x3b642b,press>.53?0x98b950:0x759b38,alpha);
            if (i==0 && shoot.sun()>.4) {
                Vec3 tip=root.add(reach);
                Vec3 awn=reach.scale(.29).add(normal.scale(.09*amount));
                blade(tip,awn,bed.side.scale(.021*amount),UP.scale(.016*amount),
                        press>.5?0xacb852:0x809640,0xc3cb68,alpha);
            }
        }
    }

    private void draft(Vec3 base,FlowerSpray bed,double age,double pressure) {
        // Tapered down caught in the moving air. It travels low through the grass.
        for (int i=0;i<(bed.source?5:1);i++) {
            var stem=bed.shoots[i%bed.shoots.length];
            double f=(age+5.5-1.7*Math.sin(stem.phase()))/11;
            if (f<=0 || f>=1) continue;
            var centre=base.add(stem.root()).add(bed.wind.scale(f*1.57-.51))
                    .add(0,.09+.14*stem.sun()+.11*Math.sin(f*Math.PI),0);
            var stroke=bed.wind.scale(.33+.28*stem.sun()).add(bed.side.scale(.16*Math.cos(f*5+bed.phase)));
            Vec3 prev=centre.subtract(stroke.scale(.68)),outer=prev;
            for (int j=1;j<=5;j++) {
                double u=j*.2,bow=Math.sin(Math.PI*u);
                Vec3 lead=centre.add(stroke.scale(u-.68)).add(0,.042*bow-.106*u,0);
                Vec3 edge=lead.add(0,.024*bow,0).add(bed.side.scale(.017*bow));
                ink.face(prev,lead,edge,outer,0xf1f0c7,(int)(97*pressure*pulse(0,.3,.77,1,f)));
                prev=lead;outer=edge;
            }
        }
    }

    // View space points up, player-model space points down. Both use the actual wrist.
    void palm(Vec3 wrist,FlowerMotion.Pose a,double held,int kind,boolean eyes) {
        int sign=eyes?1:-1;
        Vec3 up=UP.scale(sign),ahead=new Vec3(a.hand()*sign*(.96*a.turn()-.34),0,-.94).normalize();
        double t=a.age();
        boolean longCast=a.stage()==Stage.HAND || a.stage()==Stage.PREVIEW || a.stage()==Stage.FIELD;
        boolean release=a.stage()==Stage.FIELD;
        double drift=release?ease(2,11,t):0;
        double close=longCast?ease(13,23,held):0;
        double reserve=eyes && longCast?ease(15,23,held):0;
        boolean study=a.stage()==Stage.STUDY;
        double lift=study?ease(3,13,t):ease(1,10,held);
        double size=a.weight()*(1-drift)*(study?ease(1,7,t):1);
        if (size<.01) return;
        int alpha=(int)(252*size);
        Vec3 root=wrist.add(up.scale(.106)).add(ahead.scale(.042));
        double scent=longCast && !eyes?pulse(1,10,13,22,held):0;
        Vec3 bud=root.add(up.scale(.067+.054*lift+.032*scent)).add(ahead.scale(.071-.196*scent));
        Vec3 p=bud.lerp(root,close*.88-reserve*.21);
        Vec3 d=across(ahead);
        cane(root,p,.011*size,d,ahead,0x96c867,alpha);
        for (int i=-1;i<=1;i+=2) {
            blade(root,d.scale(i*.106*size*(1-close*.71)).add(up.scale(.068)).add(ahead.scale(.06)),
                    ahead.scale(.043),up.scale(.041),0x699853,0xc5e77a,alpha);
        }
        // STOP has no palette guarantee. Let the leaves fold without opening the
        // fallback daisy used on the wire for a player who has never seen a flower.
        if (a.stage()==Stage.WIND || a.stage()==Stage.SETTLE) return;
        double open=study?lift:a.stage()==Stage.SHORT?ease(0,6,t):ease(1,10,held)*(1-close);
        blossom(p,up.add(0,0,eyes?.49:-.37),(.077+.056*lift)*size*(1-.92*close+.52*reserve),
                kind,.12*lift,open+.18*reserve,alpha);
        if (release && drift>0) {
            for (int i=0;i<(lod==0?6:3);i++) {
                if (eyes) {
                    // The pressure front leaves the knuckles, passes below the
                    // aiming point and falls into the grass ahead of the player.
                    double u=ease(2+.38*i,8.5+.35*i,t);
                    Vec3 fan=new Vec3(a.hand()*(.066*i-.34),0,-.92-.057*i);
                    Vec3 loose=p.add(fan.scale(u)).add(0,.052*Math.sin(Math.PI*u)-.39*u*u-.156*u,0);
                    flake(loose,1.7*i+t*.5,fan.normalize(),.094+.018*Math.cos(i),kind,
                            (int)(239*pulse(0,.14,.74,1,u)));
                    continue;
                }
                double u=ease(1+i*.52,10+i*.35,t);
                Vec3 loose=root.add(d.scale((i-2.5)*.113*u)).add(ahead.scale((.45+.066*i)*u))
                        .add(up.scale(.057*Math.sin(Math.PI*u)-.81*u*u));
                flake(loose,1.7*i+t*.5,ahead,.098+.024*Math.cos(i),kind,(int)(236*pulse(0,.19,.72,1,u)));
            }
        }
    }

    // A wreath starts at the knot between both hands. Blend every local vertex to
    // its head-bone transform so the last stitch and the worn crown are continuous.
    void wear(Vec3 hands,Matrix4f head,int kind,double age) {
        double lift=ease(15,24,age);
        var at=hands.add(0,-.142-.055*Math.sin(Math.PI*lift),-.067);
        var target=new Matrix4f(head).translate(0,-.403f,0).scale(1,-1,1);
        var start=new Matrix4f().translation((float)at.x,(float)at.y,(float)at.z).rotateX(.19f).scale(.67f,-.67f,.67f);
        start.lerp(target,(float)lift);
        mapped(start).garland(kind,age);
    }

    void weave(Vec3 hands,int kind,double age) {
        if (age>=25) return;
        var local=new Matrix4f().translation((float)hands.x,(float)hands.y+.075f,(float)hands.z)
                .rotateX(.21f).scale(.64f);
        mapped(local).garland(kind,age);
    }

    private FlowerGeometry mapped(Matrix4f m) {
        return new FlowerGeometry((a,b,c,d,color,alpha)->
                ink.face(transform(m,a),transform(m,b),transform(m,c),transform(m,d),color,alpha),lod);
    }
    private static Vec3 transform(Matrix4f m,Vec3 v) {
        return new Vec3(m.transformPosition(new Vector3f((float)v.x,(float)v.y,(float)v.z)));
    }

    private Vec3 vine(double a,int strand) {
        Vec3 radial=flat(a);
        // Superellipse clears the square hat layer and the corners of the helmet.
        double radius=.351/Math.pow(Math.pow(radial.x,6)+Math.pow(radial.z,6),1.0/6);
        return radial.scale(radius+.012*strand*Math.cos(7*a)).add(0,.026*Math.sin(2*a)+.012*strand*Math.sin(7*a),0);
    }
    private void garland(int kind,double age) {
        double knot=ease(2,18,age);
        int alpha=(int)(253*ease(1,4,age)*(1-ease(380,400,age)));
        if (knot<=0 || alpha<2) return;
        int steps=lod==0?28:14;
        for (int side=-1;side<=1;side+=2) {
            for (int strand=-1;strand<=1;strand+=2) {
                Vec3 p=vine(-TAU/4,strand);
                for (int j=1;j<=steps && (j-1.0)/steps<knot;j++) {
                    double a=-TAU/4+side*Math.PI*Math.min(knot,j/(double)steps);
                    Vec3 next=vine(a,strand);
                    cane(p,next,.013,UP,flat(a),strand<0?0x457244:0x8bbb51,alpha);
                    p=next;
                }
            }
            for (int i=side<0?1:0;i<=(side<0?4:5);i++) {
                double u=i*.2;
                if (u>knot) break;
                double a=-TAU/4+side*u*Math.PI;
                double reach=ease(u-.02,u+.17,knot)+ease(18,21,age)*(1-ease(u-.02,u+.17,knot));
                Vec3 root=vine(a,0),normal=flat(a),tangent=across(normal);
                blade(root,tangent.scale(.14*side*reach).add(0,.079*reach,0).add(normal.scale(.051)),
                        UP.scale(.036),normal.scale(.04),0x427747,0xb1cc62,alpha);
                Vec3 axis=normal.add(0,.43+.17*Math.sin(3*a),0).add(tangent.scale(.23*Math.sin(a*5.3)));
                Vec3 cup=root.add(normal.scale(.027)).add(0,.019*Math.cos(3*a+.43),0);
                blossom(cup,axis,(i==0?.109:i%2==0?.092:.069)*reach,kind,
                        a,Math.min(1,reach*ease(5,19,age)),alpha,tone(kind,.68+.28*Math.cos(a*4.35)));
            }
        }
    }
}
