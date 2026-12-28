package dev.cleavetime.client;

import dev.cleavetime.sword.SwordCut.Move;
import dev.cleavetime.sword.SwordCut.Stroke;
import net.minecraft.world.phys.Vec3;

/** The same hilt path drives both fists, the blade and its short exposure trail. */
final class SwordplayMotion {
    private SwordplayMotion() {}

    // Local coordinates in blocks, positive X toward the dominant hand. Angles are in degrees.
    private record Key(double x,double y,double z,double yaw,double pitch,double chest) {
        Key to(Key b,double t) {
            double u=1-t;
            return new Key(x*u+b.x*t,y*u+b.y*t,z*u+b.z*t,yaw*u+b.yaw*t,pitch*u+b.pitch*t,
                    chest*u+b.chest*t);
        }
    }
    private record Swing(Key load,Key contact,Key exit) {}

    private static final Swing CUT=new Swing(new Key(.36,1.37,.28, 57,44,25),
            new Key(.08,1.22,.84, 0,9,-5),new Key(-.31,.97,.52, -65,-22,-29));
    private static final Swing RISE=new Swing(new Key(.39,.82,.18, 76,-32,36),
            new Key(.04,1.12,.91, 4,3,-6),new Key(-.29,1.47,.46, -57,44,-32));
    private static final Swing DRAW=new Swing(new Key(-.31,1.01,.30, -73,-16,-24),
            new Key(-.06,1.15,.80, -4,9,5),new Key(.34,1.32,.36, 68,25,26));
    private static final Swing REVERSE=new Swing(new Key(-.32,1.41,.28, -76,31,-28),
            new Key(.02,1.12,.88, 3,5,8),new Key(.42,.87,.35, 83,-18,39));
    private static final Swing THRUST=new Swing(new Key(.31,1.04,.21, 19,16,24),
            new Key(.02,1.20,1.23, -1,10,-17),new Key(-.05,1.18,1.13, -6,13,-21));
    private static final Swing LUNGE=new Swing(new Key(.36,.92,.25, 38,-13,26),
            new Key(.09,1.07,1.06, -3,14,-9),new Key(-.13,1.38,.74, -27,35,-22));
    private static final Swing SPLIT=new Swing(new Key(.10,1.82,.16, 16,107,24),
            new Key(.01,1.13,1.18, 1,7,-7),new Key(-.11,.76,1.32, -6,-30,-23));
    private static final Swing DRIVE=new Swing(new Key(.34,1.04,.24, 43,-12,23),
            new Key(.04,1.09,1.00, 0,5,-8),new Key(-.27,1.19,.62, -55,25,-30));
    private static final Swing RETREAT=new Swing(new Key(.26,1.27,.45, 48,18,18),
            new Key(0,1.18,.56, -4,9,0),new Key(-.28,1.18,.31, -74,8,-22));
    private static final Swing GUARD=new Swing(new Key(.26,.97,.26, 11,53,15),
            new Key(.21,1.14,.44, -51,48,8),new Key(.20,1.15,.42, -49,51,9));
    private static final Swing COUNTER=new Swing(GUARD.exit,new Key(-.04,1.21,.98, -1,8,-5),
            new Key(.39,.89,.42, 74,-26,36));
    private static final Swing WIND=new Swing(new Key(.29,1.48,.20, 49,68,23),
            new Key(.03,1.15,.98, 2,7,-4),new Key(-.14,.96,.81, -19,-22,-22));
    private static final Swing HAMMER=new Swing(new Key(.37,.94,.09, 99,-22,37),
            new Key(.03,1.10,.98, 4,5,-8),new Key(-.36,1.28,.42, -94,19,-43));

    private static Swing path(boolean dark,Move move) {
        return switch(move) {
            case OPEN -> dark?RISE:CUT;
            case RETURN -> dark?REVERSE:DRAW;
            case FINISH -> dark?SPLIT:THRUST;
            case RUSH -> dark?DRIVE:LUNGE;
            case BACK -> dark?GUARD:RETREAT;
            case HEAVY -> dark?HAMMER:WIND;
            case RIPOSTE -> COUNTER;
        };
    }

    static double enter(Stroke s) {
        if(s.move()==Move.RIPOSTE && s.previous()==null)return 1;
        return RitualFrame.smooth(s.age()/switch(s.move()) {
            case HEAVY, FINISH -> 1.85;
            case RUSH -> 1.15;
            default -> .85;
        });
    }
    static double weight(Stroke s) {
        double u=enter(s);
        if(s.previous()!=null && u<1)u+=(1-u)*weight(s.previous());
        return u*RitualFrame.smooth((s.move().length-s.age())/(s.move().length>=15?5:3.6));
    }
    static double blend(Stroke s) {
        return s.previous()==null ? 1 : enter(s)/Math.max(1e-8,weight(s));
    }
    static double glow(boolean dark,Stroke s) {
        double t=s.age()-s.move().impact;
        double peak=s.move()==Move.HEAVY || s.move()==Move.FINISH || s.move()==Move.RIPOSTE ? .92 : dark?.62:.39;
        if(dark && s.move()==Move.BACK)peak=.32;
        return peak*weight(s)*RitualFrame.smooth(1-Math.abs(t-.28)/3.1);
    }
    private static Key sample(boolean dark,Stroke s) {
        var path=path(dark,s.move());
        double t=s.age()-s.move().impact;
        boolean slam=dark && (s.move()==Move.FINISH || s.move()==Move.HEAVY);
        if(t<0) {
            // Suspend the high guard while the front boot comes down. Accelerate late.
            double u=Math.max(0,1+t/(slam ? 2.35 : s.move().impact*.77));
            return path.load.to(path.contact,u*u);
        }
        double u=Math.clamp((t-(slam?.62:dark?.36:.08))/(slam?1.86:dark?2.35:1.9),0,1);
        var out=path.contact.to(path.exit,u*(2-u));
        // Draw the hands back into the next guard, never pop to the vanilla idle in a chain.
        double reset=RitualFrame.smooth((t-3.2)/6.2);
        if(s.move()==Move.OPEN)return out.to((dark?REVERSE:DRAW).load,reset);
        if(s.move()==Move.RETURN)return out.to(dark?new Key(.30,1.23,.34,38,34,24):THRUST.load,reset);
        if(path==SPLIT)return out.to(new Key(-.18,.95,.82,-21,-18,-16),reset);
        if(path==THRUST)return out.to(new Key(.24,1.07,.62,13,17,10),reset);
        return out;
    }
    static double turn(boolean dark,Stroke s) {
        return Math.toRadians(sample(dark,s.at(s.age()+.53)).chest);
    }

    record Basis(Vec3 origin,Vec3 side,Vec3 up,Vec3 forward,double scale,boolean eyes) {
        Vec3 vector(double x,double y,double z) {
            return side.scale(x).add(up.scale(y)).add(forward.scale(z));
        }
        private Vec3 grip(Key k) {
            // Different eye and body projections, one rigid blade. Leave room for the upper
            // palm in front of the pivot, within the fixed-length block player's sleeve.
            if(!eyes)return vector(.80*k.x,.205+.82*k.y,.16+.47*k.z);
            // Take the crossed forearm out of the sight line in the high return guard.
            // Apply it in key space so the edge tangent and trail see the same parallax.
            double across=RitualFrame.smooth((-k.x-.04)/.24)*RitualFrame.smooth((k.y-1.16)/.23);
            double raised=RitualFrame.smooth((k.y-1.5)/.32);
            return vector(.08+k.x*.81-.17*across+.10*raised,-.30+(k.y-1.18)*.50-.14*across,
                    .38+k.z*.48+.08*across);
        }
        private Vec3 axis(Key k) {
            double y=Math.toRadians(k.yaw*(eyes?.78:1));
            double p=Math.toRadians(eyes ? (k.pitch-9)*.72+8 : k.pitch);
            return vector(Math.cos(p)*Math.sin(y),Math.sin(p),Math.cos(p)*Math.cos(y));
        }
        private Vec3 tip(Key k) {
            return grip(k).add(axis(k).scale(SwordRelic.Pose.bladeLengthAt(12)));
        }
        private Vec3 tangent(Key k,Key start,Key end,Vec3 blade) {
            // Differentiate the path in key space. The blade still has an edge at a hit stop,
            // when successive frames of world time would give a zero velocity.
            Vec3 delta=tip(k.to(end,.005)).subtract(tip(k.to(start,.005)));
            return delta.subtract(blade.scale(delta.dot(blade))).normalize();
        }
        private Vec3 edge(Swing swing,Stroke stroke,Key k,Vec3 blade,boolean dark) {
            // Mesh X runs from one cutting edge to the other. The broad face is X cross Y.
            if(swing==THRUST || swing==LUNGE || swing==SPLIT)
                return forward.scale(blade.dot(up)).subtract(up.scale(blade.dot(forward)));
            if(swing==GUARD)return forward;
            double t=stroke.age()-stroke.move().impact;
            double turn=RitualFrame.smooth((t+.16)/(dark?.68:.40));
            Vec3 edge;
            if(turn==1)edge=tangent(k,swing.contact,swing.exit,blade);
            else {
                edge=tangent(k,swing.load,swing.contact,blade);
                if(turn>0)edge=edge.lerp(tangent(k,swing.contact,swing.exit,blade),turn);
            }
            if(swing==COUNTER && stroke.age()<1)
                return forward.subtract(blade.scale(blade.dot(forward))).normalize()
                        .lerp(edge,RitualFrame.smooth(stroke.age()));
            return edge;
        }
        SwordRelic.Pose pose(boolean dark,Stroke stroke) {
            var k=sample(dark,stroke);
            var blade=axis(k);
            var current=new SwordRelic.Pose(origin.add(grip(k).scale(scale)),blade,
                    edge(path(dark,stroke.move()),stroke,k,blade,dark),scale);
            double u=blend(stroke);
            return u>=1 ? current : current.fromCarry(pose(dark,stroke.previous()),u);
        }
    }
}
