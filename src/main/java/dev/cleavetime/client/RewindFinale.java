package dev.cleavetime.client;

import dev.cleavetime.net.SpellNet;
import net.minecraft.client.ParticleStatus;
import net.minecraft.world.phys.Vec3;

/** The two clock faces, vault and loose pieces close on the same point above the target. */
final class RewindFinale {
    static final int RUSH_TICK = 53, IMPACT_TICK = SpellNet.REWIND_IMPACT_TICK, DURATION = 74;
    static final double FOCUS_Y = 24;
    private static final double TAU = Math.PI*2;
    private static final int BRONZE=0xc38b49, GOLD=0xffcf7c, IVORY=0xfff3cc, ICE=0xb3edee, BLUE=0x5a9fae;

    enum Body {
        FLOOR(0,12,1.4,.35), VAULT(17,15,-1.7,.53), CROWN(49,22,1.1,-.63),
        SKY(78.5,17,-1.23,-.74), GLASS(RitualFrame.GLASS_HEIGHT,29,1.53,.88);
        final double height, start, turn, tilt;
        Body(double height,double start,double turn,double tilt) {
            this.height=height; this.start=start; this.turn=turn; this.tilt=tilt;
        }
    }

    private static double between(double age,double start,double end) {
        return RitualFrame.smooth((age-start)/(end-start));
    }

    static void place(RitualMesh m,RitualFrame frame,Body body) {
        double age=frame.releaseTicks();
        if (age <= body.start) { m.placeInWorld(); return; }
        double gather=between(age,body.start,48), rush=between(age,RUSH_TICK-1,IMPACT_TICK);
        double travel=.75*gather+(1-.75*gather)*rush;
        double radius=Math.max(.012,(1-.65*gather)*(1-rush));
        double height=Math.max(.012,(1-.35*gather)*(1-rush));
        double y=body.height+(FOCUS_Y-body.height)*travel;
        double tilt=body.tilt*Math.sin(gather*1.85)*(1-.74*rush);
        m.place(m.world(0,body.height,0),m.world(0,y,0),body.turn*(gather+1.35*rush),tilt,
                m.right().x,m.right().z,radius,height);
    }

    /** Each physical Roman chapter lifts from its own patch of terrain like a hinged leaf. */
    static void chapter(RitualMesh m,double age,int hour) {
        double start=7+(hour%6)*1.25;
        if (age<=start) { m.placeInWorld(); return; }
        double lift=between(age,start,34), gather=between(age,23,50);
        double rush=between(age,RUSH_TICK-1,IMPACT_TICK), s=Math.max(.012,(1-.54*gather)*(1-rush));
        double a=TAU*hour/12, r=(49+4*Math.sin(Math.PI*lift))*(1-.57*gather)*(1-rush);
        double turn=.96*gather+1.24*rush;
        double y=(8.6*lift+9.8*gather)*(1-rush)+FOCUS_Y*rush;
        Vec3 hinge=m.world(49*Math.sin(a),0,-49*Math.cos(a));
        Vec3 target=m.world(r*Math.sin(a+turn),y,-r*Math.cos(a+turn));
        m.place(hinge,target,-turn,-(.87*lift+.27*gather)*(1-.67*rush),
                Math.cos(a),Math.sin(a),s,s);
    }

    static Vec3 loosePiece(RitualMesh m,Vec3 from,double age,int index) {
        double start=5+(index%8)*1.4;
        if (age<=start) return from;
        double wind=between(age,start,49), rush=between(age,RUSH_TICK-1,IMPACT_TICK);
        double radius=(1-.78*wind)*(1-rush);
        double angle=(index%2==0 ? 1 : -1)*(1.3*wind+1.5*rush);
        Vec3 core=m.world(0,FOCUS_Y,0), d=from.subtract(core);
        double sin=Math.sin(angle), cos=Math.cos(angle);
        return core.add(radius*(d.x*cos-d.z*sin),d.y*radius+3.5*Math.sin(Math.PI*wind)*(1-rush),
                radius*(d.x*sin+d.z*cos));
    }

    static void draw(RitualMesh m,double age,ParticleStatus detail) {
        if (age>=7 && age<IMPACT_TICK) {
            int arms=detail==ParticleStatus.MINIMAL ? 2 : 4;
            for (int i=0;i<arms;i++) {
                ribbon(m,age,i,arms,true);
                ribbon(m,age,i,arms,false);
            }
            if (age>=24) glassShards(m,age,detail);
        }
        if (age>=31 && age<IMPACT_TICK) pupil(m,age);
        if (age>=IMPACT_TICK) RewindImpact.draw(m,age-IMPACT_TICK,detail);
    }

    // Two opposing trains of bright enamel, with a broad head and an interrupted,
    // tapering tail. Their open centres leave the real mechanism visible between passes.
    private static void ribbon(RitualMesh m,double age,int arm,int count,boolean upper) {
        double t=(age-7-(arm%2)*1.8)/(IMPACT_TICK-7-(arm%2)*1.8);
        if (t<=0) return;
        double head=Math.min(1,t*1.12), tail=Math.max(0,t-.42);
        double strength=between(age,7,16)*(1-between(age,56,60));
        int metal=upper?ICE:GOLD;
        Vec3 last=ribbonPoint(m,arm,count,upper,tail,age);
        int sections=18;
        for(int j=1;j<=sections;j++) {
            double f=j/(double)sections, u=tail+(head-tail)*f;
            Vec3 next=ribbonPoint(m,arm,count,upper,u,age);
            double width=(.22+2.2*Math.sin(f*Math.PI*.74))*strength;
            Vec3 lateral=next.subtract(last).cross(new Vec3(0,1,0)).normalize().scale(width);
            if (j%5!=1) {
                m.quad(last,next,next.add(lateral),last.add(lateral.scale(.74)),upper?BLUE:BRONZE,(int)(198*strength*f));
                m.shaft(last,next,width*1.05,width*.65,metal,(int)(154*f*strength),(int)(207*f*strength));
                if (j%4==0) m.line(last.add(lateral),next.add(lateral),.30,IVORY,(int)(205*f*strength));
            }
            last=next;
        }
        m.spark(last,1.15+strength,metal,(int)(190*strength));
    }

    private static Vec3 ribbonPoint(RitualMesh m,int arm,int count,boolean upper,double u,double age) {
        double remaining=1-u, rush=1-between(age,49,60);
        double r=(upper?63:61)*Math.pow(remaining,.85)*(.40+.60*rush);
        double angle=TAU*arm/count+(upper?.38:0)+(upper?-1:1)*(2.95*u+.015*age);
        double y=FOCUS_Y+((upper?76:1)-FOCUS_Y)*remaining*(.55+.45*rush)
                +(upper?-1:1)*5*Math.sin(Math.PI*u);
        return RitualSky.polar(m,r,angle,y);
    }

    private static void glassShards(RitualMesh m,double age,ParticleStatus detail) {
        int count=detail==ParticleStatus.ALL?18:detail==ParticleStatus.DECREASED?12:6;
        double lift=between(age,24,39), roll=between(age,34,54), rush=between(age,52,60);
        for(int i=0;i<count;i++) {
            int sign=(i&1)==0?1:-1;
            double a=i*2.399963+sign*(1.6*roll+1.8*rush);
            double r=(8+8*lift+(i%3)*2.1)*(1-.47*roll)*(1-rush);
            double y=FOCUS_Y+(19*(1-roll)+sign*(5+i%4))*(1-rush);
            Vec3 at=RitualSky.polar(m,r,a,y);
            double size=(1.2+lift*2.5)*(1-.83*rush);
            Vec3 across=m.right().scale(-Math.sin(a)*size).add(m.forward().scale(Math.cos(a)*size));
            Vec3 top=at.add(0,size*(1.3+(i%3)*.27),0);
            Vec3 low=at.subtract(across.scale(.7)).add(0,-size*.83,0);
            Vec3 tip=at.add(across).add(0,-size*.15,0);
            m.veil(low,tip,top,top,i%3==0?GOLD:ICE,(int)(133*lift));
            m.line(low,tip,.30,IVORY,(int)(233*lift));
            m.glow(tip,top,.56,i%3==0?GOLD:ICE,(int)(191*lift));
        }
    }

    private static void pupil(RitualMesh m,double age) {
        double light=between(age,31,47), rush=between(age,RUSH_TICK-1,IMPACT_TICK);
        double radius=(1.2+4.6*light)*(1-.85*rush), length=radius*(1.13+2.2*rush);
        Vec3 core=m.p(0,FOCUS_Y,0), top=core.add(0,length,0), foot=core.add(0,-length,0);
        for(int i=0;i<8;i++) {
            double a=i*TAU/8+age*.075;
            Vec3 p=RitualSky.polar(m,radius,a,FOCUS_Y), q=RitualSky.polar(m,radius,a+TAU/8,FOCUS_Y);
            m.quad(p,q,top,top,i%2==0?IVORY:GOLD,(int)(255*light));
            m.quad(q,p,foot,foot,i%2==0?BRONZE:ICE,(int)(255*light));
        }
        m.spark(core,7.5*light*(1-.65*rush),GOLD,(int)(178*light));
    }

    private RewindFinale() {}
}
