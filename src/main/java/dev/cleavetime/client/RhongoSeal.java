package dev.cleavetime.client;

import dev.cleavetime.rhongo.RhongoSignal;
import dev.cleavetime.rhongo.RhongoSignal.Phase;
import dev.cleavetime.rhongo.Rhongomyniad;
import net.minecraft.world.phys.Vec3;
import static dev.cleavetime.client.RhongoStance.ease;

/** One owner at a time. This pass adds the contact light. RhongoRelic draws the same lance in both spaces. */
final class RhongoSeal {
    private static final double TAU=2*Math.PI;
    private RhongoSeal() {}

    static final int RECOVER=58;
    static boolean freeHand(RhongoSignal s,RhongoSignal motion,double now) {
        return s!=null && (s.onGround(now)
                || s.noble() && !s.hasFollowup() && s.phase()==Phase.FLASH && now-s.started()<RECOVER);
    }
    private static Vec3 at(Vec3 p,double y,double r,double a) {
        return p.add(r*Math.cos(a),y,r*Math.sin(a));
    }
    static double open(RhongoSignal s,double now) {
        double age=now-s.started();
        return switch(s.phase()) {
            case TAKE -> 1-ease(age/Rhongomyniad.CATCH);
            case MANIFEST -> ease((age-Rhongomyniad.STAMP-3.8)/11.6);
            case REPLANT -> ease((age-Rhongomyniad.STAMP)/6);
            default -> 1;
        };
    }
    static void draw(RitualMesh m,RhongoSignal s,Vec3 camera,double now) {
        if(!s.onGround(now)) return;
        Vec3 p=s.socket().subtract(camera);
        if(p.lengthSqr()>112*112) return;
        double since=now-s.started(), t=s.phase()==Phase.MANIFEST?since-Rhongomyniad.STAMP:999;
        double fade=s.phase()==Phase.FLASH?1-ease((since-1)/8):1;
        if(fade<.001) return;
        boolean near=p.lengthSqr()<33*33;
        double dawn=t-(Rhongomyniad.REVEAL-Rhongomyniad.STAMP);
        double gold=ease((dawn+2.5)/3.2);
        if (s.phase()==Phase.TAKE) fade*=1-ease((since-3)/3);
        double w=now*.098;
        int sun=ProjectedRelic.blend(0x28fce0,0xffad1e,gold);
        int hot=ProjectedRelic.blend(0xb9fff5,0xfff4b4,gold);
        // A live current clings to the buried tip, then peels back around the guard.
        // Independent head, drift, pulse and decay per strand, even while the metal rests.
        double fire=fade*(.46+.10*gold+.19*Math.sin(.14*now));
        double breakOut=RhongoStance.pulse(dawn,2.2,3.13,4.5,14.9);
        if(breakOut>.001) {
            // The light splits above the pommel while the buried end stays fixed.
            // A thick root, two separate forks and thin gold splinters drawn in world space.
            for(int i=0;i<9;i++) {
                double a=i*2.4+.18*Math.sin(i*.92+dawn*.19);
                double r=(i<3?2.14:3.77)+.95*Math.sin(i*18.6);
                double h=7.72+2.51*Math.cos(i*15.11);
                double open=ease((dawn+1.16-.137*i)/6.88);
                double flow=breakOut*(i<3?1:.56)*(.83+.17*Math.sin(i+dawn*.41));
                Vec3 v=p.add(0,1.17,0);
                for(int j=1;j<=12;j++) {
                    double u=open*j/12.;
                    double bend=Math.pow(u,1.82);
                    var next=at(p,1.17+h*u,r*bend+.081*u*Math.sin(11*u-i+dawn*.19),a+.21*Math.cos(u*11+i));
                    double width=(.112+.22*bend)*flow;
                    m.shaft(v,next,width*2.99,width*4.24,0xff4731,(int)(83*flow),(int)(61*flow));
                    m.shaft(v,next,width,width*1.11,0xffb549,(int)(211*flow),(int)(182*flow));
                    m.shaft(v,next,width*.374,width*.418,0xfffee5,(int)(240*flow),(int)(245*flow));
                    v=next;
                }
            }
        }
        int steps=near?34:15;
        for(int i=0;i<5;i++) {
            double sense=(i==4?-1:1), turn=sense*(w*(1+.079*i)+i*2.4);
            double t0=(now*(.0137+i*.00098)+i*.289)%1;
            Vec3 prior=null,priorEdge=null;
            for (int j=0;j<=steps;j++) {
                double u=j/(double)steps;
                double f=(u-t0+1)%1;
                double strength=fire*(.28+.72*ease(f/.52)*(1-ease((f-.74)/.26)))*Math.sin(Math.PI*u);
                double a=turn+sense*(u*5.4+.53*Math.sin(4.17*u+w+i));
                double r=.014+(.12+.119*Math.sin(Math.PI*u)+.038*Math.cos(3*turn+8*u))*ease(u*3.3);
                double y=u*(i==4?1.35:.72+.15*Math.sin(turn))+.091*Math.sin(7*u+turn)*u;
                Vec3 v=at(p,y,r,a);
                Vec3 edge=at(p,y-.069*strength,r+.026*strength,a+.124*strength);
                if (prior!=null) {
                    m.gleam(prior,v,edge,priorEdge,hot,(int)(196*strength),0);
                    m.shaft(prior,v,.046*strength,.049*strength,sun,(int)(137*strength),(int)(152*strength));
                    m.shaft(prior,v,.012*strength,.012*strength,hot,(int)(203*strength),(int)(229*strength));
                }
                prior=v;priorEdge=edge;
            }
        }
        double swell=fade*(1+.62*(1-ease(Math.abs(dawn)/7)));
        int count=near?64:24;
        Vec3 last=null,outer=null;
        for(int i=0;i<=count;i++) {
            double a=TAU*i/count;
            double r=swell*(.49+.072*Math.sin(5*a-w)+.036*Math.cos(2*a+w));
            var inner=at(p,.021,r*.37,a);
            var next=at(p,.021,r*2.1,a);
            if(i>0) {
                m.gleam(last,inner,next,outer,sun,(int)(74*fade),0);
                m.gleam(p,p,inner,last,hot,(int)(183*fade),(int)(51*fade));
            }
            last=inner; outer=next;
        }
        for(int i=0;i<(near?44:13);i++) {
            double f=(now*(.011+.0041*Math.cos(i))+i*.7393)%1;
            double r=(.096+.28*(1-f)+.21*Math.sin(i*.3)*f)*swell;
            double a=2.4*i+w*.63+f*5;
            var v=at(p, .035+f*f*(1.9+1.75*Math.sin(i*1.2)),r,a);
            double k=Math.sin(Math.PI*f)*fade;
            m.shaft(v,v.add(.018*Math.cos(a),.03+.087*f,0),.016*k,.001,hot,(int)(221*k),0);
            if(i%6==1) m.spark(v,.044*k,sun,(int)(155*k));
        }
    }
}
