package dev.cleavetime.client;

import dev.cleavetime.rhongo.RhongoSignal;
import dev.cleavetime.rhongo.Rhongomyniad;
import net.minecraft.world.phys.Vec3;

import static dev.cleavetime.client.RhongoEffects.*;
import static dev.cleavetime.client.RhongoStance.ease;

/** The true name. Every position is relative to the locked support, never to the caster's current aim. */
final class RhongoNoble {
    private static final double TAU=2*Math.PI, STEP=TAU/13;
    private static final int AMBER=0xff9515, PALE=0xffedaa, NIGHT=0x231c47;
    private final RitualMesh m;
    private final Vec3 base;
    private final double sky, height, scale, deck, rim;
    private final RhongoSky storm;
    private final boolean near;

    private RhongoNoble(RitualMesh mesh,Vec3 p,int limit,int physical,double clock) {
        m=mesh;
        base=p;
        sky=limit-.18;
        deck=RhongoSignal.cloudBase(limit);
        rim=Rhongomyniad.radius(13,physical);
        storm=new RhongoSky(m,base,limit,clock);
        height=Math.min(282,sky*.82);
        scale=Math.min(1,sky/10.5)*(.22+.78*Math.pow(rim/3,.766));
        // Even a player outside the footprint has to read ground contact.
        near=p.lengthSqr()<205*205;
    }

    static void draw(RitualMesh m,Vec3 base,RhongoSignal s,double age) {
        // Lock may last an arbitrary number of ticks. Phase changes must not restart the cloud rotation.
        double clock=(s.started()%720)+age;
        var cast=new RhongoNoble(m,base,s.skyLimit(),s.height(),clock);
        if (s.phase()==RhongoSignal.Phase.FLASH) cast.impact(age);
        else cast.summon(s.phase()==RhongoSignal.Phase.LOCK,age);
    }

    private static double seed(int i) {
        double x=Math.sin(i*41.277+17.615)*36212.81;
        return x-Math.floor(x);
    }
    private Vec3 at(double r,double angle,double y) {
        return base.add(r*Math.cos(angle),Math.clamp(y,.025,sky),r*Math.sin(angle));
    }
    private Vec3 axis(double y) { return at(0,0,y); }
    private void ring(double radius,double rise,double angle,int sides,double fraction,double width,int color,double power) {
        if (power<=.001 || radius<.01) return;
        for(int i=0;i<sides;i++) {
            double a=angle+i*TAU/sides;
            var x=at(radius,a,rise);
            var y=at(radius,a+fraction*TAU/sides,rise);
            m.glow(x,y,width*3.5,color,(int)(83*power));
            m.shaft(x,y,width,width,color,(int)(227*power),(int)(252*power));
        }
    }

    private void summon(boolean held,double age) {
        double form=held?.39+.61*ease((age+1)/8.):1;
        double t=held?0:Math.clamp(age/Rhongomyniad.DESCENT,0,1);
        double fall=RhongoSignal.descent(t), point=deck*(1-fall);
        double load=ease(t/.27), angle=.83*load+fall*1.66;
        warning(t,load,.54+.46*form,angle);
        if (t>0) updraft(t,fall);
        double emerge=ease((t-.125)/.161);
        storm.sky(t,form,0,()->storm.spire(point,emerge,0));
    }

    // Follow the blast at ground level too. Light and grit are drawn upwards
    // around the locked footprint even if the player never looks straight up.
    private void updraft(double t,double fall) {
        double draw=ease(t/.22);
        double lift=draw*(.25+.75*fall);
        double light=ease((t-.14)/.55);
        double shear=ease((t-.79)/.21);
        int strips=near?39:21;
        Vec3 center=axis(.061);
        double radius=rim*(.24+.76*fall);
        for(int j=0;j<strips;j++) {
            double a=j*TAU/strips,b=(j+1)*TAU/strips;
            Vec3 inner=at(radius*.16,a,.059),edge=at(radius,a,.064);
            Vec3 n=at(radius*.16,b,.059),end=at(radius,b,.064);
            int brightness=(int)((71*light+95*shear)*(.84+.16*Math.cos(a*5-t*9)));
            m.gleam(inner,n,end,edge,0xffac47,brightness,0);
            m.gleam(center,center,n,inner,0xffdf8a,brightness,brightness);
        }
        double twist=1.27*t+1.06*fall;
        // Sample the same streamline on both ends of the spark. The rising head
        // pulls the tail inward instead of leaving a rigid wedge facing the lens.
        double old=1.27*(t-.016)+1.06*RhongoSignal.descent(t-.016);
        double h=Math.min(height,rim*2.1);
        for(int j=0;j<(near?141:69);j++) {
            double key=seed(j+8);
            double speed=1.76+1.22*seed(j+31);
            double f=(key+t*speed)%1, past=Math.max(0,f-.016*speed);
            double r=(.53+.47*seed(234+j))*rim;
            double liftHeight=h*(.083+.62*key)*draw;
            Vec3 p=at(r*(1-.73*f),j*2.4-twist-1.61*f,.09+liftHeight*f*f);
            Vec3 q=at(r*(1-.73*past),j*2.4-old-1.61*past,.09+liftHeight*past*past);
            // These world vertices are already camera relative. Bound the angular
            // size at the nearest point on the entire streak, including fly-bys.
            Vec3 v=q.subtract(p);
            double d=p.add(v.scale(Math.clamp(-p.dot(v)/Math.max(.0001,v.lengthSqr()),0,1))).length();
            double power=Math.sin(f*Math.PI)*draw*ease((d-2.1)/8);
            if(power<.009) continue;
            double w=Math.min(.024*d,(.021+.084*key)*scale);
            int tint=j%4==0?WHITE:GOLD;
            double curl=(f+past)*.5;
            Vec3 mid=at(r*(1-.73*curl),j*2.4-(twist+old)*.5-1.61*curl,.09+liftHeight*curl*curl);
            m.shaft(q,mid,.018*w,.36*w,tint,0,(int)(116*power));
            m.shaft(mid,p,.36*w,.41*w,tint,(int)(116*power),(int)(193*power));
            m.spark(p,w*.68,tint,(int)(178*power));
            if (j%3==1) m.spark(p,w*.29,WHITE,(int)(213*power));
        }
        // Loose streamers follow the storm, then collapse into the brilliant core.
        double suck=lift*(1-shear);
        if (suck<.002) return;
        for(int j=0;j<9;j++) {
            double top=h*(.45+.37*seed(j+20))*suck;
            double phi=2.4*j-twist;
            Vec3 prev=null,tip=null;
            for(int k=0;k<=18;k++) {
                double f=k/18.,a=phi-f*1.98;
                double r=rim*(.59+.33*seed(j+6))*(1-.82*f);
                Vec3 p=at(r,a,.11+top*f*f);
                Vec3 edge=at(r+.29*scale,a+.19,.1+top*f*f+.47*scale*f);
                double span=Math.sin(Math.PI*f)*suck*.56;
                if(prev!=null) {
                    m.gleam(prev,p,edge,tip,AMBER,(int)(77*span),0);
                    m.shaft(prev,p,.12*scale,.09*scale,PALE,(int)(130*span),(int)(131*span));
                }
                prev=p;tip=edge;
            }
        }
    }

    private void warning(double t,double wind,double power,double angle) {
        ring(rim,.05,0,near?52:26,1,.061+.019*rim,GOLD,.97);
        double closing=rim*.89*(1-t)+.06;
        int count=near?39:13;
        for(int i=0;i<count;i++) {
            double a=i*TAU/count,b=(i+1)*TAU/count;
            m.haze(at(rim-.02,a,.038),at(rim-.02,b,.038),at(.27,b,.038),at(.27,a,.038),
                    NIGHT,(int)(127*power),15);
            m.glow(at(closing,a+angle,.061),at(closing,b+angle,.061),.074*scale,PALE,199);
        }
        for(int i=0;i<13;i++) {
            double a=i*STEP,fired=ease(t*15-i);
            var x=at(rim-.03,a,.073);
            var inward=at(rim*(.77-.15*fired),a,.074);
            var l=at(rim*.925,a-.057,.072); var v=at(rim*.925,a+.057,.072);
            m.quad(l,x,v,inward,0xffc14d,(int)(228*power));
            m.shaft(x,inward,.28*scale,.008,WHITE,238,148);
            double lift=(.35+.88*wind)*(1-.88*fired)*scale;
            m.shaft(x,at(rim-.03,a,lift+.095),.185*scale,.009,AMBER,228,67);
            if (near) {
                m.glow(l,x,.052*scale,ICE,175);
                m.glow(v,x,.052*scale,ICE,175);
                m.shaft(inward,at(.31,a+angle,.057),.157*scale,.017,AMBER,(int)(89*power),0);
            }
        }
    }

    private void impact(double age) {
        // The first rows split upwards while the rest of the turning spire is
        // still driving down. Never replace its inclined axis by a vertical stick.
        double peel=ease((age-2.26)/22.42);
        double energy=1-ease((age-8.)/14.1);
        double cover=1-ease((age-34)/54.);
        if (cover>.001) storm.sky(1,cover,peel,()->storm.spire(0,energy,.471*peel));
        new RhongoRuin(m,base,age,rim,sky).draw();
    }
}
