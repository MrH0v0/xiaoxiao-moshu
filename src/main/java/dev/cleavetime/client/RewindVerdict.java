package dev.cleavetime.client;

import dev.cleavetime.net.SpellNet;
import dev.cleavetime.time.LocalTime;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** The struck waist, the four fixed survey faces, and the cells the server actually restored. */
final class RewindVerdict {
    private static final int INK=0x272642, AMBER=0xffa741, GOLD=0xffd477, IVORY=0xfff4c9, ICE=0xc4e8ff;
    private static final double TAU = 2*Math.PI;

    static void drawRelease(RitualMesh m,RitualFrame frame) {
        strike(m,frame.end());
        boundary(m,frame.end());
    }

    static void drawRestored(RitualMesh m,SpellNet.State committed,double t) {
        for (BlockPos block : committed.rewoundBlocks()) {
            Vec3 at = Vec3.atCenterOf(block).subtract(committed.anchor());
            imprint(m,m.world(at.x,at.y-.055,at.z),t);
        }
    }

    private static void strike(RitualMesh m,double t) {
        double hit = 1-RitualFrame.smooth((t-.085)/.43);
        if (hit < .002) return;
        double y = RitualFrame.GLASS_HEIGHT;
        Vec3 focus = m.p(0,y,0);
        m.spark(focus,8+8*hit,AMBER,(int)(184*hit));
        m.spark(focus,3.5+2*hit,IVORY,(int)(255*hit));
        // A six-sided hollow die falls from the neck to the anchor. Its vanishingly
        // narrow foot keeps the casting player's view clear inside the instrument.
        double down = RitualFrame.smooth(t/.23);
        double tipY = 2.1 + (y-10)*(1-down);
        for (int i=0;i<6;i++) {
            double a = i*TAU/6, b = (i+1)*TAU/6;
            Vec3 lip = m.p(5.1*Math.cos(a),y,5.1*Math.sin(a));
            Vec3 next = m.p(5.1*Math.cos(b),y,5.1*Math.sin(b));
            Vec3 heel = m.p(1.15*Math.cos(a+.18),tipY+5,1.15*Math.sin(a+.18));
            Vec3 other = m.p(1.15*Math.cos(b+.18),tipY+5,1.15*Math.sin(b+.18));
            Vec3 toe = m.p(0,tipY,0);
            m.haze(lip,next,other,heel,i%2==0?AMBER:IVORY,(int)(115*hit),(int)(65*hit));
            m.veil(heel,other,toe,toe,GOLD,(int)(85*hit));
            m.shaft(lip,heel,1.8,.45,GOLD,(int)(206*hit),(int)(170*hit));
            m.shaft(heel,toe,.7,.1,IVORY,(int)(202*hit),(int)(130*hit));
        }
        // The broken clock face is read from below as well as from across the terrain.
        for (int ray=0;ray<8;ray++) {
            double a=ray*TAU/8;
            double radius=(ray%2==0?30:18)*hit;
            Vec3 root=m.p(2.0*Math.cos(a),y,2.0*Math.sin(a));
            Vec3 end=m.p(radius*Math.cos(a),y+Math.sin(a)*6*hit,radius*Math.sin(a));
            m.shaft(root,end,2.4,.05,IVORY,(int)(245*hit),0);
        }
    }

    private static Vec3 face(RitualMesh m,int side,double along,double y) {
        double edge=LocalTime.HALF_SIZE;
        return switch (side) {
            case 0 -> m.survey(along,y,-edge);
            case 1 -> m.survey(edge,y,along);
            case 2 -> m.survey(-along,y,edge);
            default -> m.survey(-edge,y,-along);
        };
    }

    private static void boundary(RitualMesh m,double t) {
        double strength=1-RitualFrame.smooth((t-.57)/.43);
        if (strength <= .001) return;
        // Stations never move in X/Z. A luminous front runs down the upright face;
        // it crosses the skyline and the terrain even when the casting plane is buried.
        double fall=RitualFrame.smooth((t-.025)/.60);
        for (int side=0;side<4;side++) {
            for (int i=0;i<20;i++) {
                double x=-LocalTime.HALF_SIZE+i*(LocalTime.HALF_SIZE/10.0), z=x+LocalTime.HALF_SIZE/10.0;
                double h=45-100*fall+7*Math.abs(x/LocalTime.HALF_SIZE);
                double h2=45-100*fall+7*Math.abs(z/LocalTime.HALF_SIZE);
                Vec3 a=face(m,side,x,h), b=face(m,side,z,h2);
                double tail=9+19*Math.sin(Math.PI*Math.min(1,t/.72));
                m.haze(a,b,b.add(0,tail,0),a.add(0,tail,0),i%2==0?0xc79b65:0xe8be81,(int)(88*strength),0);
                m.haze(a,b,b.add(0,-5,0),a.add(0,-5,0),INK,(int)(106*strength),0);
                m.glow(a,b,1.6,AMBER,(int)(183*strength));
                m.line(a,b,.24,IVORY,(int)(246*strength));
                if (i%2==0) {
                    // One notch per original 16-block measure, with a stronger centre graduation.
                    Vec3 top=a.add(0,i==10?15:8,0), low=a.add(0,-5,0);
                    m.shaft(low,a,.12,.63,ICE,0,(int)(205*strength));
                    m.shaft(a,top,.65,.14,GOLD,(int)(236*strength),0);
                    m.spark(a,i%10==0?1.45:.70,IVORY,(int)(208*strength));
                }
            }
        }
    }

    private static void imprint(RitualMesh m,Vec3 center,double t) {
        double ink=1-RitualFrame.smooth((t-.63)/.37);
        double settle=1-RitualFrame.smooth(t/.42);
        double edge=.514+.19*settle;
        double reach=.12+.18*settle;
        // Short brackets leave the block face (or the newly empty hole) uncovered.
        for (int c=0;c<8;c++) {
            int x=(c&1)==0?-1:1, y=(c&2)==0?-1:1, z=(c&4)==0?-1:1;
            Vec3 p=center.add(x*edge,y*edge,z*edge);
            int color=y>0?0xfff7de:GOLD;
            int alpha=(int)(220*ink);
            m.glow(p,p.add(-x*reach,0,0),.093,color,alpha);
            m.glow(p,p.add(0,-y*reach,0),.093,color,alpha);
            m.glow(p,p.add(0,0,-z*reach),.093,color,alpha);
            if (y>0 && x==z && settle>.01) {
                Vec3 trail=p.add(.31*x*settle,1.55*settle,.31*z*settle);
                m.shaft(p,trail,.115,.025,ICE,(int)(230*settle),0);
            }
        }
    }

    private RewindVerdict() {}
}
