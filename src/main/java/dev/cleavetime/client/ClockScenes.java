package dev.cleavetime.client;

import java.util.List;
import net.minecraft.world.phys.Vec3;
import static dev.cleavetime.client.HourBrass.*;

/** Geometry shared by the live level renderer and the headless frame checks. Units are blocks and ticks. */
final class ClockScenes {
    private static final int ICE=0x83efff, TEAL=0x2ad7c6, IVORY=0xe3ffff, INK=0x193059, RUBY=0xff4255;
    private static final Vec3 EAST=new Vec3(1,0,0), NORTH=new Vec3(0,0,-1);
    private ClockScenes() {}

    static void arc(HourBrass c,double r,double z,double from,double span,int count,double width,int color,int alpha) {
        var a=c.rim(r,from,z);
        for(int i=1;i<=count;i++) {
            var b=c.rim(r,from+span*i/count,z);
            c.mesh.line(a,b,width,color,alpha);
            c.mesh.glow(a,b,width*6,color,alpha/2);
            a=b;
        }
    }

    private static void hands(HourBrass c,double r,double t,int color) {
        for(int i=0;i<2;i++) {
            double a=i==0?t:1.94+t/12;
            Vec3 tip=c.rim(r*(i==0?.92:.62),a,.015*r);
            Vec3 tail=c.rim(-r*.16,a,.015*r);
            Vec3 side=c.rim(.045*r,a+TAU/4,0).subtract(c.center);
            c.mesh.chased(tail,c.center.add(side),tip,c.center.subtract(side),BRASS,255);
            c.mesh.line(c.center,tip,.018*r,color,245);
            c.mesh.glow(tail,tip,.13*r,color,178);
        }
        c.jewel(c.center.add(c.front.scale(.03*r)),.102*r,color);
    }

    static void forecast(RitualMesh m,List<Vec3> path,Vec3 right,boolean safe,double age) {
        int hue=safe?TEAL:RUBY, core=safe?IVORY:0xffc574;
        Vec3 end=path.getLast();
        double scale=Math.clamp(end.length()*.026,1,2);
        for(int i=1;i<path.size();i++) {
            var a=path.get(i-1); var b=path.get(i);
            if(i==1 && a.length()<.46) a=a.lerp(b,.38);
            double w=Math.clamp(b.length()*.0018,.006,.065);
            m.glow(a,b,w*4,hue,149);
            m.line(a,a.lerp(b,.81),w,hue,240);
            var tip=a.lerp(b,(age*.096)%1);
            m.spark(tip,w*2.6,core,229);
            if(i%4==0) {
                var e=new HourBrass(m,b,right,UP);
                arc(e,w*6,0,age*.18,TAU*.67,10,w*.7,core,200);
            }
        }
        var dial=new HourBrass(m,end.add(0,.035,0),EAST,NORTH);
        arc(dial,.75*scale,0,0,TAU,48,.026*scale,hue,242);
        for(int i=0;i<12;i++) {
            double a=TAU*i/12-age*.04;
            arc(dial,.86*scale,0,a,.36,4,.048*scale,i%3==0?BRASS:hue,219);
            Vec3 pin=dial.rim(.63*scale,a,0);
            m.shaft(pin,pin.add(0,(.5+.5*Math.sin(age*.2+i))*1.6,0),.095,.01,hue,200,0);
        }
        var halo=new HourBrass(m,end.add(0,1.07,0),right,UP);
        for(int i=0;i<2;i++) {
            double a=i*Math.PI;
            arc(halo,1.17,0,a-.96,1.92,24,.022,hue,234);
            arc(halo,1.25,0,a-1.17,2.34,28,.015,core,218);
            for(int j=-4;j<=4;j++) {
                double tick=a+.24*j;
                m.line(halo.rim(1.16,tick,0),halo.rim(j%2==0?1.36:1.26,tick,0),.022,BRASS,235);
            }
            halo.jewel(halo.rim(1.17,a,0),.1,core);
            if(!safe) {
                Vec3 u=right.scale(i==0?.65:-.65).add(0,.65,0);
                m.line(halo.center.subtract(u),halo.center.add(u),.075,hue,253);
                m.glow(halo.center.subtract(u),halo.center.add(u),.25,RUBY,171);
            }
        }
        m.spark(end,.89,hue,190);
    }

    // II. Glass, falling grains and the level of each pile share the same six-second clock.
    static void slow(RitualMesh m,Vec3 o,Vec3 right,Vec3 f,double age,double remaining,Vec3 heart) {
        double grow=ease(age/7), r=5*grow;
        var foot=new HourBrass(m,o.add(0,.055,0),right,f);
        var frame=new HourBrass(m,heart,right,UP);
        var base=new HourBrass(m,heart,right,f);
        double turn=age*.016, fraction=Math.clamp(remaining/120,0,1);
        arc(foot,r,0,0,TAU,80,.036,ICE,239);
        for(int i=0;i<48;i++) {
            double a=TAU*i/48, b=a+TAU/48;
            var low=foot.rim(r,a,-.32); var high=foot.rim(r,a,1.14);
            m.haze(low,foot.rim(r,b,-.32),foot.rim(r,b,1.14),high,0x3d97ec,63,0);
            if(i%4==0) {
                var p=low;
                for(int j=1;j<=12;j++) {
                    double v=j*Math.PI/24;
                    var q=foot.rim(r*Math.cos(v),a,r*Math.sin(v));
                    m.glow(p,q,.064,ICE,106);
                    if(j%3==0) m.spark(q,.085,IVORY,173);
                    p=q;
                }
            }
            m.line(foot.rim(r-.13,a,0),foot.rim(r+(i%4==0?.44:.06),a,.06),.044,i%4==0?BRASS:ICE,224);
            double u=(age*.009+i*.618)%1;
            var grain=foot.rim(r*(.72+.22*Math.cos(i*5)),a+turn,3.6*(1-u));
            m.line(grain,grain.add(0,.072,0),.046,WHITE,198);
        }
        for(int s=-1;s<=1;s+=2) {
            base.band(.54,.092,s*.77,0,TAU,BRASS);
            base.band(.49,.033,s*.84,0,TAU,COPPER);
            base.edge(.585,.014,s*.79,0,TAU);
            for(int i=0;i<20;i++) {
                double a=TAU*i/20+turn,b=a+TAU/20;
                var top=base.rim(.47,a,.714*s); var neck=base.rim(.043,a,0);
                m.veil(neck,base.rim(.043,b,0),base.rim(.47,b,.714*s),top,ICE,i%5==0?97:38);
                if(i%5==0) {
                    m.line(neck,top,.013,IVORY,193);
                    m.line(base.rim(.51,a,0),base.rim(.51,a,.77*s),.034,BRASS,247);
                    frame.jewel(base.rim(.51,a,.77*s),.066,ICE);
                }
                double fill=s==1?Math.cbrt(fraction):1-Math.cbrt(fraction);
                double h=s==1?.68*fill:-.69+.54*fill;
                double radius=s==1?.42*fill:.43;
                var edge=base.rim(radius,a,s==1?h:-.69);
                var other=base.rim(radius,b,s==1?h:-.69);
                var apex=heart.add(0,s==1?0:h,0);
                m.quad(apex,apex,edge,other,i%3==0?WHITE:HONEY,241);
                if(s==1) m.quad(heart.add(0,h,0),heart.add(0,h,0),other,edge,WHITE,243);
            }
            arc(frame,1.05,.01,s*1.57+turn,.94,19,.031,ICE,246);
        }
        for(int j=0;j<13;j++) {
            var grain=heart.add(Math.sin(j)*.028,-.64*((j*.61+age*.075)%1),Math.cos(j)*.028);
            m.spark(grain,.046,WHITE,222);
        }
        m.spark(heart,.41,ICE,163);
        arc(frame,1.21,0,Math.PI*.5,-TAU*fraction,57,.025,BRASS,210);
    }

    // III. The escapement walks down the actual row; the sound and item bursts are tied to smelts.
    static void forge(RitualMesh m,List<Vec3> line,Vec3 x,double age) {
        for(int i=0;i<line.size();i++) {
            var pt=line.get(i); double t=age-i*2;
            double k=ease(t/6)*ease((61-t)/12);
            if(k<.001) continue;
            var c=new HourBrass(m,pt.add(0,.54+.62*k,0),x,UP);
            double a=t*.16*(i%2==0?1:-1);
            c.gear(.493*k,a,12);
            c.edge(.322*k,.017,.029,a,4.95);
            c.jewel(c.at(0,0,.043),.114*k,0xff4824);
            m.spark(c.center,.42*k,0xff6116,192);
            m.shaft(pt.add(0,.45,0),c.center,.74*k,.18,0xff751e,190,47);
            var vent=new HourBrass(m,pt.add(0,.54,0),EAST,NORTH);
            arc(vent,.46*k,0,0,TAU,20,.022,HONEY,219);
            for(int n=0;n<12;n++) {
                double u=(t*.046+n*.618)%1;
                var ash=vent.rim(.48-.14*u,n*2.4+u*.71,u*1.76*k);
                m.glow(ash,ash.add(.022,.27,0),.041,0xff9626,(int)(214*(1-u)));
                m.spark(ash,.044*k,WHITE,224);
            }
            if(i>0 && line.get(i-1).distanceToSqr(pt)<1.01)
                m.glow(c.center,line.get(i-1).add(0,1.16,0),.08,HONEY,170);
        }
    }

    // V. The dial is deliberately open in the middle. Individual catches get their own escapement.
    static void shield(RitualMesh m,Vec3 o,Vec3 x,Vec3 up,double age,boolean catchPoint) {
        var c=new HourBrass(m,o,x,up);
        double turn=age*.021;
        if(catchPoint) {
            c.gear(.236,-turn*4,9);
            arc(c,.285,.028,-turn*4,TAU*.83,21,.017,RUBY,254);
            m.spark(o,.39,0xf05219,180);
            return;
        }
        double r=1.27*ease((age+1)/5);
        for(int i=0;i<12;i++) {
            double a=i*TAU/12+turn;
            int hue=(i%3==0?BRASS:0xff4c24);
            double mid=a+.216;
            Vec3 tip=c.rim(.8*r,mid,.09);
            m.haze(tip,tip,c.rim(r,a+.42,0),c.rim(r,a,0),0xb81c25,13,151);
            c.band(.984*r,.029*r,0,a,.445,i%3==0?BRASS:COPPER);
            c.edge(.941*r,.006,.012,a,.445);
            c.jewel(c.rim(.903*r,mid,.045),.039*r,hue);
            for(int k=0;k<4;k++) {
                double t=a+.047+k*.114;
                m.line(c.rim(.98*r,t,0),c.rim(1.036*r,t,.02),.011,WHITE,243);
            }
            m.glow(c.rim(.82*r,a+.022,0),tip,.032,RUBY,198);
            m.glow(tip,c.rim(.82*r,a+.41,0),.032,RUBY,198);
            arc(c,.746*r,0,a-2*turn,.29,6,.012,hue,209);
        }
        for(int i=0;i<4;i++) {
            double a=i*TAU/4+.78;
            var v=c.rim(r*1.076,a,0);
            new HourBrass(m,v,x,up).gear(.192,-turn*4,14);
            m.spark(v,.27,0xf84c26,157);
        }
    }

    static Vec3 flight(int h,Vec3 a,Vec3 b,double u,int seed) {
        double k=u*u, wave=Math.sin(Math.PI*u);
        if(h==3) return a.add(0,1.2+1.18*u,0);
        if(h==7) {
            // Split a dense inventory into a fan, then bring all paths back to one hand.
            double angle=seed*2.39996, radius=(.65+.15*Math.floorMod(seed,9))*wave;
            var back=a.subtract(b).multiply(1,0,1).normalize();
            var across=new Vec3(-back.z,0,back.x);
            return a.lerp(b,k).add(across.scale(radius*1.53*Math.sin(angle)))
                    .add(0,wave*(.68+.61*Math.cos(angle)),0).add(back.scale(.42*wave));
        }
        return a.lerp(b,k).add(0,(h==9?1.27:.55)*wave,0);
    }

    static void carry(RitualMesh m,int h,Vec3 a,Vec3 b,double t,int seed) {
        int hue=h==3?HONEY:h==7?0x7effea:h==9?0xffdc76:0xfff6ab;
        Vec3 at=flight(h,a,b,t,seed), current=at;
        for(int i=1;i<=9;i++) {
            Vec3 last=flight(h,a,b,Math.max(0,t-i*.031),seed);
            m.shaft(current,last,.13*(10-i)/9,.13*(9-i)/9,hue,225-i*21,205-i*21);
            m.line(current,last,.023*(10-i)/9,WHITE,210-i*20);
            current=last;
        }
        m.spark(at,.28,hue,173);
        if(h==9) {
            // Keep the actual block visible through the temporary survey frame.
            double r=.514+.084*(1-t);
            for(int i=-1;i<=1;i+=2) for(int j=-1;j<=1;j+=2) {
                var corner=b.add(r*i,r*j,r);
                m.line(corner,b.add(r*i,r*j,-r),.027,hue,219);
                m.line(b.add(r*i,r,r*j),b.add(r*i,-r,r*j),.027,hue,229);
                m.line(b.add(r,r*i,r*j),b.add(-r,r*i,r*j),.027,WHITE,224);
            }
            var scan=b.add(0,t-.5,0);
            for(int s=-1;s<=1;s+=2) {
                m.glow(scan.add(-r,0,s*r),scan.add(r,0,s*r),.15,hue,231);
                m.glow(scan.add(s*r,0,-r),scan.add(s*r,0,r),.15,hue,231);
            }
        }
    }

    static void recall(RitualMesh m,Vec3 mouth,Vec3 x,Vec3 up,double age) {
        var c=new HourBrass(m,mouth,x,up);
        double r=ease(age/6)*ease((30-age)/10)*1.35;
        if(r<.006) return;
        for(int i=0;i<3;i++) {
            double t=i*TAU/3+age*.12;
            arc(c,r,0,t,1.85,28,.036,TEAL,220);
            arc(c,.84*r,0,-t,1.7,23,.024,WHITE,239);
            var v=c.rim(r,t,0);
            c.jewel(v,.11,ICE);
            m.spark(v,.42,TEAL,154);
            for(int n=0;n<5;n++)
                m.line(c.rim(r*.93,t+n*.36,0),c.rim(r*1.06,t+n*.36,0),.031,BRASS,210);
        }
        m.spark(mouth,r,0x1f9dd4,123);
    }

    static void miner(RitualMesh m,Vec3 foot,Vec3 f,double age) {
        var x=new Vec3(-f.z,0,f.x);
        var c=new HourBrass(m,foot.add(0,.04,0),x,f);
        arc(c,.47,.014,age*.628,5.6,24,.02,ICE,199);
        // A traveller following behind still sees the six-tick downstroke on the backplate.
        double stroke=ease((age-2)/3.8)-ease((age-6)/4);
        var back=new HourBrass(m,foot.add(0,1.09,0).subtract(f.scale(.204)),x,UP);
        back.gear(.23,.628*age,10);
        arc(back,.277,.043,-.83,4.78,26,.013,ICE,244);
        hands(back,.28,2.4-3.29*stroke,IVORY);
        m.spark(back.at(0,0,.045),.28,ICE,111);
        for(int s=-1;s<=1;s+=2) {
            var from=back.at(s*.183,-.205,0);
            var tail=from.subtract(f.scale(.43+.38*stroke)).add(x.scale(s*.22)).add(0,-.52,0);
            m.shaft(from,tail,.086,0,TEAL,230,0);
        }
        for(int j=0;j<8;j++) {
            double a=TAU*j/8;
            double k=(j*.62+age*.1)%1;
            Vec3 point=c.rim(.42,a,.1+1.56*k);
            m.shaft(point,point.add(0,-.38,0),.024,.016,ICE,143,0);
        }
        var track=new HourBrass(m,foot.add(0,1,0).add(f.scale(.618)),x,UP);
        double strike=ease((age-3)/3);
        for(int i=0;i<2;i++) {
            double h=i-.5;
            double r=.422;
            for(int s=-1;s<=1;s+=2)
                m.line(track.at(s*r,h+.39,0),track.at(s*r,h-.39,0),.034,TEAL,166);
            m.glow(track.at(-r,h+.38-strike*.76,.02),track.at(r,h+.38-strike*.76,.02),.108,ICE,215);
        }
        if(age>4) {
            double u=(age-4)/6;
            var hit=track.at(.29,.23,0);
            m.spark(hit,.55*(1-u),WHITE,220);
            for(int j=0;j<10;j++) {
                Vec3 end=hit.add(x.scale(u*Math.sin(j*4)*.46)).add(0,u*(Math.cos(j*3.2)-u),0).subtract(f.scale(.47*u));
                m.line(end,end.add(0,.058,0),.036,j%3==0?BRASS:ICE,224);
            }
        }
    }

    // X. The hands lock after the first beat. The shrinking outer arc still tells the caster when to release.
    static void court(RitualMesh m,Vec3 o,Vec3 x,Vec3 f,double age,double left,boolean broken) {
        double burst=broken?ease(age/18):0;
        double open=broken?1:ease(age/9);
        var floor=new HourBrass(m,o.add(0,.08,0),x,f);
        var center=o.add(f.scale(11.7)).add(0,4.82,0);
        var c=new HourBrass(m,center,x,UP);
        double r=3.69*open;
        double lock=1-ease(age/9);
        if(broken) {
            arc(floor,1+burst*15,.32,0,TAU,72,.11,IVORY,248);
            arc(c,r*(1+burst),burst,0,TAU,78,.071,ICE,230);
            for(int i=0;i<81;i++) {
                double a=TAU*i/81;
                double v=burst*(1+i%11*.21);
                Vec3 p=c.rim(r*(.75+.42*v),a,v*1.56).add(0,-2*v*v,0);
                Vec3 offset=x.scale(.15*Math.sin(a+age)).add(0,.28*Math.cos(a+age*.63),.08);
                m.veil(p,p.add(offset),p.add(offset.cross(x)).add(0,.12,0),p,ICE,223);
                m.glow(p,p.add(offset),.13,IVORY,210);
            }
            return;
        }
        for(int i=0;i<4;i++) {
            double a=(i+.5)*TAU/4;
            var hub=c.rim(r*1.03,a,-.17);
            new HourBrass(m,hub,x,UP).gear((i%2==0?.325:.235)*r,i+lock*2,18);
        }
        for(int i=0;i<60;i++) {
            double a=TAU*i/60,b=a+TAU/60;
            m.haze(center,center,c.rim(r,a,-.18),c.rim(r,b,-.18),INK,39,188);
            m.line(c.rim(.932*r,a,.019),c.rim((i%5==0?.784:.883)*r,a,.019),
                    i%5==0?.067:.028,i%5==0?WHITE:ICE,243);
            if(i%5==0) {
                c.jewel(c.rim(.996*r,a,.055),.169,ICE);
                m.shaft(c.rim(r,a,.05),c.rim(r*1.45,a,.054),.172,0,ICE,160,0);
                arc(c,r*.696,0,a+.064,.395,8,.034,ICE,186);
            }
        }
        c.band(.964*r,.036*r,0,0,TAU,BRASS);
        c.band(.746*r,.014*r,.02,0,TAU,COPPER);
        arc(c,1.075*r,0,TAU/4,TAU*left/160,88,.06,ICE,241);
        arc(c,.952*r,.025,0,TAU,84,.028,WHITE,238);
        hands(c,r,Math.PI*.5-lock*3.62,IVORY);
        arc(floor,16*open,.12,0,TAU,102,.086,ICE,215);
        for(int i=0;i<48;i++) {
            double a=TAU*i/48,b=a+TAU/48;
            m.haze(floor.rim(16*open,a,0),floor.rim(16*open,b,0),
                    floor.rim(16*open,b,5.4),floor.rim(16*open,a,5.4),0x5896ff,89,0);
            if(i%4==0) m.shaft(floor.rim(16*open,a,0),floor.rim(16*open,a,12),.12,0,ICE,210,0);
        }
        // Suspended rain remains world-anchored even while the camera moves.
        for(int i=0;i<246;i++) {
            double a=i*2.39996, d=2.1+13.6*((i*.5832)%1);
            Vec3 flake=floor.rim(d,a,(i*.1375%1)*8+.34+lock*.9);
            m.line(flake,flake.add(0,.065+.131*(i%3),0),.013,ICE,162);
            if(i%6==0) m.spark(flake,.083,IVORY,161);
        }
    }

    // XI. Hollow spun bell with a swinging clapper. Motion, waves and the two delayed sounds share a 16 tick beat.
    static void bell(RitualMesh m,Vec3 o,Vec3 right,Vec3 f,double age) {
        double open=ease(age/6), swing=Math.sin(age*Math.PI/8)*.17*ease((60-age)/19);
        var up=UP.scale(Math.cos(swing)).add(right.scale(Math.sin(swing)));
        var x=right.scale(Math.cos(swing)).subtract(UP.scale(Math.sin(swing)));
        Vec3 top=o.add(0,5.76+.43*(1-open),0);
        var c=new HourBrass(m,top,x,f);
        var halo=new HourBrass(m,top.add(f.scale(.28)).add(0,-1.02,0),right,UP);
        double[] radii={.24,.59,.82,.93,1.03,1.28,1.48,1.5,1.27,.91,.62};
        double[] depth={0,-.12,-.38,-.82,-1.44,-1.92,-2.05,-2.19,-2.19,-1.79,-.36};
        for(int n=0;n<32;n++) {
            double a=TAU*n/32,b=a+TAU/32;
            double sun=.5+.5*Math.cos(a+age*.052);
            int brass=sun>.89?0xffd673:sun>.64?0xe8a04b:sun>.37?0xb86a30:0x844226;
            for(int j=0;j<depth.length-1;j++) {
                int tint=j>=8?0x6d3124:j==6 || j==2?0xffcd66:n%4==0?0xffad4a:brass;
                m.chased(c.rim(radii[j],a,depth[j]),c.rim(radii[j],b,depth[j]),
                        c.rim(radii[j+1],b,depth[j+1]),c.rim(radii[j+1],a,depth[j+1]),tint,255);
            }
            if(n%2==0) {
                var mid=c.rim(1.03,a,-1.18);
                Vec3 tangent=c.rim(.138,a+TAU/4,0).subtract(top);
                m.quad(mid.add(up.scale(.31)),mid.add(tangent),mid.subtract(up.scale(.32)),mid.subtract(tangent),0x713927,243);
                m.line(mid.add(up.scale(.169)),mid.subtract(up.scale(.169)),.048,WHITE,255);
                m.spark(mid,.18,BRASS,161);
            }
        }
        c.edge(1.52,.054,-2.19,0,TAU);
        c.edge(1.29,.04,-1.9,0,TAU);
        c.edge(.944,.035,-.79,0,TAU);
        var clapper=top.subtract(up.scale(2.49)).add(right.scale(.72*Math.sin(age*.3927+1.06)));
        m.line(top,clapper,.14,COPPER,255);
        halo.jewel(clapper,.31,WHITE);
        m.spark(clapper,.77,HONEY,201);
        for(int side=-1;side<=1;side+=2) {
            for(int k=0;k<11;k++) {
                var link=new HourBrass(m,top.add(right.scale(side*(.17+k*.26))).add(0,.02+k*.28,0),
                        right.scale(k%2==0?.84:.35),UP);
                link.band(.246,.054,0,0,TAU,BRASS);
            }
        }
        for(int i=0;i<12;i++) {
            double a=TAU*i/12-age*.015;
            arc(halo,2.08,0,a,.459,8,.043,WHITE,229);
            halo.jewel(halo.rim(2.21,a,0),.127,HONEY);
            var at=halo.rim(2.21,a,0);
            m.shaft(at,halo.rim(3.52,a,0),.19,.017,BRASS,185,0);
        }
        var ground=new HourBrass(m,o.add(0,.11,0),right,f);
        for(int i=0;i<3;i++) {
            double tick=age-16*i;
            if(tick<0 || tick>=27) continue;
            double u=tick/27, r=1.12+17*u;
            int alpha=(int)(238*(1-u*u));
            arc(ground,r,2.94*(1-u)*(1-u),0,TAU,88,.029,WHITE,alpha*3/5);
            arc(ground,r*.96,2.88*(1-u)*(1-u),0,TAU,85,.019,HONEY,alpha/2);
        }
        for(int i=0;i<72;i++) {
            double v=(i*.618+age*.019)%1;
            var fleck=ground.rim(1.8+i%8*.55,i*2.4,5.8*v);
            m.spark(fleck,.043+.067*v,WHITE,208);
            m.shaft(fleck,fleck.add(0,-.48,0),.049,0,HONEY,175,0);
        }
    }

    static void scaffold(RitualMesh m,List<Vec3> cells,double age) {
        double r=.507*ease(age/5);
        for(var p:cells) {
            if(p.lengthSqr()<.75) continue;
            for(int i=-1;i<=1;i+=2) for(int j=-1;j<=1;j+=2) {
                var corner=p.add(r*i,-r,r*j);
                m.line(corner,p.add(r*i,r,r*j),.018,BRASS,102);
                m.line(p.add(r,i*r,j*r),p.add(-r,i*r,j*r),.018,WHITE,93);
                m.line(p.add(i*r,j*r,r),p.add(i*r,j*r,-r),.018,BRASS,91);
            }
        }
    }

    static void revive(RitualMesh m,Vec3 o,double age) {
        var c=new HourBrass(m,o.add(0,.059,0),EAST,NORTH);
        double u=ease(age/10)*ease((56-age)/16);
        m.shaft(o,o.add(0,7,0),1.56*u,.17,0xffca4f,172,0);
        for(int n=0;n<3;n++) {
            double k=(age*.025+n/3.)%1;
            arc(c,.57+.42*k,k*2.17,age*.072+n*2,5.4,26,.022,WHITE,(int)(201*(1-k)));
        }
        arc(c,.93*u,0,0,TAU,31,.051,BRASS,220);
        for(int j=0;j<9;j++) {
            Vec3 v=c.rim(.79,j*TAU/9,0);
            m.shaft(v,v.add(0,2.2+Math.sin(j),0),.064,0,WHITE,199,0);
        }
    }
}
