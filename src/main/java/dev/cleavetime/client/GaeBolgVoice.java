package dev.cleavetime.client;

import dev.cleavetime.gaebolg.GaeBolg;
import dev.cleavetime.gaebolg.GaeBolgCharge;
import dev.cleavetime.gaebolg.GaeBolgSignal;
import dev.cleavetime.gaebolg.GaeBolgSignal.Result;
import net.minecraft.world.phys.Vec3;

/** One accepted cast. Single strikes are edge-triggered, moving sources are refreshed once per client tick. */
abstract class GaeBolgVoice {
    enum Cue {
        DRAW, LOCK, HEART, RETURN, DRIVE, FOLD, MISS, REBUFF, DRAWN, WIRE, LIFT, STRAIN, CROWN,
        PLANT, LOOSE, HOWL, PRESS, BIND, PARRY, PIERCE, BLOW, ASH, SURGE, CHIP, RECALL, CATCH, VENT, SHATTER;

        boolean moving() { return this==RETURN || this==MISS || this==RECALL; }

        boolean held() { return this==DRAW || this==LIFT || this==STRAIN || this==CROWN; }
        boolean loop() { return this==DRAWN || this==WIRE || this==HOWL || this==BIND; }
    }

    private Result phase;
    private long age=-1, contact=-1, thrownAt;
    private int ticks, layers, refreshed;
    private boolean armed, launched, resumed, recallLost;
    private Vec3 release;
    private double drive;

    abstract void sound(Cue cue,Vec3 at,double volume,double pitch);

    private void draw(GaeBolgSignal s,long now,Vec3 hand,Vec3 body) {
        long held=Math.max(now,s.tick())-s.opened();
        if (held<0 || (!s.thrown() && held>=GaeBolg.END) || now-s.tick()>30) return;
        long before=age;
        age=Math.max(age,held);
        if (before<0 && age<5) sound(Cue.DRAW,hand,.63,1);
        // An observer entering an existing charge hears its current pressure only.
        if (before>=0 && before<GaeBolg.READY && age>=GaeBolg.READY && age<GaeBolg.READY+4)
            sound(Cue.LOCK,hand,.43,1);
        if (!s.thrown() || age<5) return;
        double d=GaeBolgCharge.drive(GaeBolgCharge.power(age));
        double swell=Math.min(1,(age-4)/14.);
        boolean full=age>=GaeBolgCharge.FULL;
        if (before>=0 && before<GaeBolgCharge.FULL && full && age<GaeBolgCharge.FULL+4)
            sound(Cue.CROWN,hand,.718,1);
        int set=GaeBolgCharge.FULL-31;
        if (before>=0 && before<set && age>=set && age<set+3) sound(Cue.STRAIN,hand,.56,1);
        double poise=full?1-.27*Math.min(1,(age-GaeBolgCharge.FULL)/12.):1;
        if (!full && age>GaeBolgCharge.FULL-6) poise=.34+.11*(GaeBolgCharge.FULL-age);
        sound(Cue.DRAWN,body,swell*poise*(.167+.386*d),.81+.27*d);
        if (d>.13) {
            double wire=Math.min(1,(d-.13)*1.8);
            sound(Cue.WIRE,hand,(.025+wire*(.091+.187*d))*poise,.68+.55*d);
        }
        // Hoist begins at tick 84. The shoulder crosses the shaft halfway through the lift.
        if (before>=0 && before<91 && age>=91 && age<95)
            sound(Cue.LIFT,hand,.54,1);
    }

    private void thrust(GaeBolgSignal s) {
        var at=s.point();
        switch (phase) {
            case SHATTER -> { if (ticks==0) sound(Cue.SHATTER,at,.92,1); }
            case HIT -> {
                if (ticks==0) sound(Cue.HEART,at,.94,1);
                if (ticks>=2 && ticks<8) {
                    double u=GaeBolgStance.trail(ticks*50.);
                    sound(Cue.RETURN,at.lerp(s.grip(),u),.81,1);
                }
                // The leading edge of this sound is the planted foot. Steel arrives 81 ms later.
                if (ticks==7) sound(Cue.DRIVE,s.grip(),.79,1);
            }
            case WARD -> { if (ticks==0) sound(Cue.REBUFF,at,.78,1.11); }
            case LUCK -> {
                if (ticks<8) sound(Cue.MISS,GaeBolgScar.glance(at,s.grip(),ticks*50.),.68,1.12-.027*ticks);
            }
            case RESIST -> { if (ticks==0) sound(Cue.REBUFF,at,.63,.69); }
            default -> { }
        }
    }

    private void fly(GaeBolgSignal s,Vec3 ear,Result last) {
        var kind=s.result();
        var at=s.point();
        if (kind==Result.HURL && last==Result.REND) {
            resumed=true;
            launched=true;
        }
        if (kind==Result.HURL && ticks==0 && !launched && !armed) {
            armed=true;
            thrownAt=s.tick();
            release=s.grip();
            sound(Cue.PLANT,release,.49+.18*drive,1);
        }
        // If the first sweep already hits, the verdict and release share one tick.
        // A resumed HURL behind a broken ward cannot throw the weapon a second time.
        if (armed && !launched && (kind!=Result.HURL || ticks>=GaeBolgSignal.WINDUP)) {
            if (kind==Result.FADE && s.tick()-thrownAt<GaeBolgSignal.WINDUP) return;
            launched=true;
            sound(Cue.LOOSE,release,.57+.153*drive,1.09-.13*drive);
        }
        switch (kind) {
            case HURL -> {
                if (!launched) return;
                var path=at.subtract(s.grip());
                double length=path.length();
                if (length<.01) return;
                int step=resumed?ticks:Math.max(1,ticks-GaeBolgSignal.WINDUP);
                double dist=step*GaeBolgSignal.SPEED;
                if (dist>length+GaeBolgSignal.SPEED) return;
                var dir=path.scale(1/length);
                Vec3 tip=s.grip().add(dir.scale(Math.min(dist,length)));
                var delta=ear.subtract(tip);
                double toward=delta.dot(dir)/Math.max(2,delta.length());
                sound(Cue.HOWL,tip,.24+.211*drive,1.04-.14*drive+.21*toward);
            }
            case REND -> {
                if (contact!=s.tick()) {
                    if (layers++==0) sound(Cue.PRESS,at,.54+.13*drive,1);
                    else sound(Cue.CHIP,at,.174+.103*drive,.76+.074*Math.min(layers,7));
                    contact=s.tick();
                    refreshed=ticks;
                }
                // Loss of the final packet must not leave the spear grinding against an empty space.
                if (ticks-refreshed<3) sound(Cue.BIND,at,.25+.20*drive,.76+.072*Math.min(layers,7));
            }
            case PARRY -> {
                if (ticks==0) sound(Cue.PARRY,at,.71+.11*drive,1.05-.10*drive);
                if (ticks==4) sound(Cue.VENT,at,.22+.449*drive,1.24-.24*drive);
            }
            case BURST -> {
                if (ticks==0) sound(Cue.PIERCE,at,.691,1.09-.12*drive);
                if (ticks==1) sound(Cue.BLOW,at,.282+.431*drive,1.35-.35*drive);
                if (ticks==2) sound(Cue.ASH,at,.162+.224*drive,1.23-.23*drive);
                if (ticks==6 && drive>.44) sound(Cue.SURGE,at,.83*(drive-.44),1);
            }
            default -> { }
        }
    }

    final void advance(GaeBolgSignal s,long now,Vec3 hand,Vec3 body,Vec3 ear,int sign) {
        Result last=phase;
        phase=s.result();
        ticks=last==phase?ticks+1:0;
        if (phase==Result.DRAW) {
            if (hand!=null) draw(s,now,hand,body);
        } else if (phase==Result.MISS) {
            if (ticks==0 && last==Result.DRAW) sound(Cue.FOLD,s.grip(),.48,1);
        } else if (s.thrown()) {
            drive=GaeBolgCharge.drive(s.power());
            fly(s,ear,last);
            if (GaeBolgRecall.terminal(phase) && ticks>=GaeBolgRecall.START && !recallLost) {
                if (hand==null) { recallLost=true; return; }
                int t=ticks-GaeBolgRecall.START;
                if (ticks<GaeBolgRecall.GRASP)
                    sound(Cue.RECALL,GaeBolgRecall.at(s,hand,t*50.,sign),.55+.12*drive,1);
                if (ticks==GaeBolgRecall.GRASP) sound(Cue.CATCH,hand,.63,1);
            }
        } else thrust(s);
    }
}
