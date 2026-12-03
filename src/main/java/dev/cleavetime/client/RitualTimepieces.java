package dev.cleavetime.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Free-standing clockwork inside the field and the twenty seconds of fragments at release. */
final class RitualTimepieces {
    private static final double TAU=2*Math.PI;
    private static final Vec3 UP=new Vec3(0,1,0);
    private static final int BRASS=0xca9048, GOLD=0xffcf77, ENAMEL=0x27334b, PORCELAIN=0xffeac2, BLUE=0x94dadd;

    // The silhouettes have thickness. Adjacent pixels of the same alloy share one cuboid.
    private record Strip(double x,double y,int width,int tint) {}
    private static List<Strip> casting(String... rows) {
        var strips=new ArrayList<Strip>();
        for(int y=0;y<rows.length;y++) {
            String row=rows[y];
            for(int x=0;x<row.length();) {
                int start=x;
                char color=row.charAt(x++);
                while(x<row.length() && row.charAt(x)==color) x++;
                if(color=='.') continue;
                int tint=switch(color) { case 'g' -> GOLD; case 'i' -> PORCELAIN; case 'b' -> BRASS; default -> ENAMEL; };
                strips.add(new Strip((start+x-row.length())*.5,(rows.length-1)*.5-y,x-start,tint));
            }
        }
        return List.copyOf(strips);
    }
    private static final List<Strip> WATCH=casting(
            "...bbb...","...b.b...","..ggggg..",".giiiibg.","giiniiiig","giniiinib",
            "giiiiiiib","giniiinib",".biiiing.","..bbgbb..");
    private static final List<Strip> GLASS=casting(
            "ggggggg","bb...bb",".i...i.",".gi.ig.","..iii..","...g...","..i.i..",".i...i.","bb...bb","ggggggg");
    private static final List<Strip> WHEEL=casting(
            "...gg....",".b.ggb.g.",".ggbbggb.","gbb..bbgg","ggb..bbbg",".gbbgbbg.",".b.ggb.b.","...bb....");
    private static final List<Strip> PENDULUM=casting("ggggggg","b..n..b","...g...");

    private record Mount(Vec3 at,Vec3 right,Vec3 normal,double unit) {
        Vec3 point(double x,double y,double z) {
            return at.add(right.scale(x*unit)).add(0,y*unit,0).add(normal.scale(z*unit));
        }
        void block(RitualMesh m,double x,double y,double z,double w,double h,double d,int tint,int alpha) {
            ClockVoxels.box(m,point(x,y,z),right.scale(w*unit*.5),UP.scale(h*unit*.5),normal.scale(d*unit*.5),tint,alpha);
        }
    }

    static void draw(RitualMesh m,RitualFrame s,ParticleStatus detail,Frustum frustum,Vec3 eye,boolean formation) {
        double ink=RitualFrame.smooth(s.progress()/.45);
        if(s.cancelled()) ink*=1-RitualFrame.smooth(s.end()/.76);
        if(ink<.015) return;
        // Move smoothly backwards over the spell's actual twenty-second time interval.
        double clock=s.released() ? s.elapsedTicks()-400*RitualFrame.smooth(s.end()/.81) : s.cancelled()?s.elapsedTicks():s.time();
        if(formation && s.releaseTicks()<RewindFinale.IMPACT_TICK) {
            // Near, middle and outer stations, with an underground gallery for casts in caves.
            for(int band=0;band<4;band++) for(int i=0;i<8;i++) {
                double bearing=(i+.36+band*.31)*TAU/8;
                double r=switch(band) {case 0 -> 24; case 1 -> 51; case 2 -> 69; default -> 48;};
                double h=switch(band) {case 0 -> 4.5+(i%3)*2.8; case 1 -> 14+(i%4)*8; case 2 -> 42+(i%3)*13; default -> -15-(i%4)*13;};
                Vec3 at=RitualSky.polar(m,r,bearing,h+Math.sin(clock*.034+i)*.40);
                station(m,s,at,bearing,(band*8+i),band==0?.39:.53,ink,clock,detail,frustum,eye);
            }
            for(int i=0;i<8;i++) {
                int x=(i&1)==0?-1:1, z=(i&2)==0?-1:1;
                Vec3 at=m.world(x*68,i<4?9:-64,z*68);
                station(m,s,at,Math.atan2(z,x),32+i,.66,ink,clock,detail,frustum,eye);
            }
        }
        if(s.released()) release(m,s,detail,frustum,eye);
    }

    private static boolean visible(Vec3 at,double radius,Frustum frustum,Vec3 eye) {
        if(at.lengthSqr()<1) return false;
        Vec3 world=at.add(eye);
        return frustum.isVisible(AABB.ofSize(world,2*radius,2*radius,2*radius));
    }

    private static void station(RitualMesh m,RitualFrame s,Vec3 at,double angle,int index,double unit,
                                double ink,double clock,ParticleStatus detail,Frustum frustum,Vec3 eye) {
        if (s.released()) {
            double age=s.releaseTicks();
            Vec3 original=at;
            at=RewindFinale.loosePiece(m,original,age,index);
            if (detail!=ParticleStatus.MINIMAL && age>11 && visible(at,8,frustum,eye)) {
                Vec3 wake=RewindFinale.loosePiece(m,original,age-2.8,index);
                m.shaft(wake,at,.09,unit*1.7,(index&1)==0?GOLD:BLUE,0,185);
            }
            unit*=1-.96*RitualFrame.smooth((age-44)/(RewindFinale.IMPACT_TICK-44));
        }
        if(!visible(at,5,frustum,eye)) return;
        double appear=RitualFrame.smooth(s.progress()*3.7-(index%7)*.13);
        int alpha=(int)(244*ink*appear);
        if(alpha<3) return;
        // Face the radius of the instrument, not the viewer. These can be walked around.
        double turn=angle+Math.sin(clock*.018+index)*.24;
        Vec3 radial=m.right().scale(Math.cos(turn)).add(m.forward().scale(Math.sin(turn)));
        Vec3 along=UP.cross(radial);
        Mount seat=new Mount(at,along,radial,unit);
        int kind=index%3;
        if(kind==0) watch(m,seat,clock+index*7,alpha);
        else if(kind==1) hourglass(m,seat,clock+index*19,alpha);
        else pendulum(m,seat,clock+index*5,alpha);
        int count=detail==ParticleStatus.ALL?7:detail==ParticleStatus.DECREASED?3:0;
        for(int i=0;i<count;i++) {
            double t=fract(clock*.017+i*.618+index*.31);
            double a=t*TAU+index;
            Vec3 grain=seat.point(5.5*Math.cos(a),t*8-4,4.0*Math.sin(a));
            double half=(.065+.045*(i%3))*Math.sin(Math.PI*t);
            if(half>.012) cube(m,grain,half,i%3==0?BLUE:GOLD,alpha);
        }
    }

    private static void pattern(RitualMesh m,Mount mount,List<Strip> pattern,double rotation,int alpha) {
        double co=Math.cos(rotation), si=Math.sin(rotation);
        Vec3 across=mount.right.scale(co).add(UP.scale(si));
        Vec3 vert=UP.scale(co).subtract(mount.right.scale(si));
        Vec3 thickness=mount.normal.scale(mount.unit*.76);
        for(Strip row:pattern) {
            Vec3 at=mount.at.add(across.scale(row.x*mount.unit)).add(vert.scale(row.y*mount.unit));
            ClockVoxels.box(m,at,across.scale(row.width*mount.unit*.5),vert.scale(mount.unit*.5),thickness,row.tint,alpha);
        }
    }

    private static void watch(RitualMesh m,Mount g,double clock,int alpha) {
        pattern(m,g,WATCH,0,alpha);
        // Both sides have a working face, like an open hunter-case watch.
        for(int face=-1;face<=1;face+=2) {
            double a=-clock*.102, b=-clock*.021+.82;
            hand(m,g,a,3.0,face,ENAMEL,alpha);
            hand(m,g,b,1.85,face,0xA14D31,alpha);
        }
    }

    private static void hand(RitualMesh m,Mount g,double a,double length,int side,int color,int alpha) {
        for(int p=0;p<=4;p++) {
            double r=length*p/4;
            g.block(m,Math.rint(Math.sin(a)*r*2)*.5,-.65+Math.rint(Math.cos(a)*r*2)*.5,
                    side*.88,.72,.72,.30,color,alpha);
        }
    }

    private static void hourglass(RitualMesh m,Mount g,double clock,int alpha) {
        pattern(m,g,GLASS,0,alpha);
        double t=fract(clock/48);
        g.block(m,0,2.35,0,3.7*(1-t)+.2,.72,1.1,GOLD,alpha);
        g.block(m,0,-3.25,0,.35+3.6*t,.69,1.25,BRASS,alpha);
        for(int i=0;i<3;i++) g.block(m,0,1.8-4.8*fract(t*3+i/3.0),.12,.39,.47,.52,PORCELAIN,alpha);
    }

    private static void pendulum(RitualMesh m,Mount g,double clock,int alpha) {
        Mount top=new Mount(g.at.add(0,g.unit*2.7,0),g.right,g.normal,g.unit);
        pattern(m,top,PENDULUM,0,alpha);
        double swing=.56*Math.sin(clock*Math.PI/10);
        for(int i=1;i<=5;i++)
            top.block(m,Math.sin(swing)*i,-Math.cos(swing)*i,0,.47,1.0,.63,BRASS,alpha);
        Mount bob=new Mount(top.point(Math.sin(swing)*6,-Math.cos(swing)*6,0),g.right,g.normal,g.unit*.45);
        pattern(m,bob,WHEEL,clock*.07,alpha);
    }

    private static void release(RitualMesh m,RitualFrame s,ParticleStatus detail,Frustum frustum,Vec3 eye) {
        double t=s.end();
        double power=1-RitualFrame.smooth((t-.62)/.38);
        if(power<.01) return;
        int groups=detail==ParticleStatus.ALL?40:detail==ParticleStatus.DECREASED?24:12;
        int grains=detail==ParticleStatus.ALL?8:detail==ParticleStatus.DECREASED?4:1;
        for(int i=0;i<groups;i++) {
            double seed=fract(i*.6180339887+.04);
            double travel=RitualFrame.smooth((t+.09-seed*.18)/.91);
            // Repeat a few near trails in every quadrant, then thread the rest through the full volume.
            double r=(i%3==0?13+seed*13:37+seed*37)*(1-travel)+3.4*travel;
            double bearing=i*2.399963-1.53*travel;
            double level=i%8==7?-46:i%4==0?3.4:7+fract(i*.418+.16)*49;
            double y=level*(1-travel)+(RewindFinale.FOCUS_Y+(seed-.5)*2.3)*travel+4.5*Math.sin(Math.PI*travel);
            Vec3 at=RitualSky.polar(m,r,bearing,y);
            if(!visible(at,6,frustum,eye)) continue;
            int alpha=(int)(247*power);
            double unit=(.27+.17*seed)*(1-.44*travel);
            Vec3 horizontal=m.right().scale(Math.cos(bearing+.9)).add(m.forward().scale(Math.sin(bearing+.9)));
            Mount piece=new Mount(at,horizontal,UP.cross(horizontal),unit);
            if(i%3==0) pattern(m,piece,WHEEL,i-t*8,alpha);
            else if(i%3==1) hourglass(m,piece,(1-t)*79+i,alpha);
            else watch(m,piece,-t*180+i,alpha);
            for(int j=0;j<grains;j++) {
                double tail=(j+1.0)/grains;
                Vec3 past=RitualSky.polar(m,r+4.8*tail,bearing+tail*(.06+.26*travel),y+tail*(1.2+travel*3.9));
                cube(m,past,unit*(1.15-.77*tail),j%3==0?BLUE:GOLD,(int)(alpha*(1-.71*tail)));
            }
        }
    }

    private static void cube(RitualMesh m,Vec3 center,double half,int rgb,int alpha) {
        ClockVoxels.box(m,center,new Vec3(half,0,0),new Vec3(0,half,0),new Vec3(0,0,half),rgb,alpha);
    }
    private static double fract(double x) { return x-Math.floor(x); }
    private RitualTimepieces() {}
}
