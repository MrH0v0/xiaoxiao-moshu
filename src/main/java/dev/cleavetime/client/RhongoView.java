package dev.cleavetime.client;

import dev.cleavetime.rhongo.LanceMove;
import dev.cleavetime.rhongo.RhongoSignal;
import dev.cleavetime.rhongo.Rhongomyniad;
import net.minecraft.world.phys.Vec3;

import static dev.cleavetime.client.RhongoStance.ease;

/** Camera-space choreography. All contacts use the move's server beats. */
final class RhongoView {
    // Wrist and point are slopes from the eye. Depth moves the fist along its own
    // ray, independently of how far the tip has turned. X is relative to the main hand.
    private record Key(double x,double y,double depth,double u,double v,double roll) {
        Key to(Key b,double f) {
            double t=ease(f);
            return new Key(x+(b.x-x)*t,y+(b.y-y)*t,depth+(b.depth-depth)*t,
                    u+(b.u-u)*t,v+(b.v-v)*t,roll+(b.roll-roll)*t);
        }
    }
    private static final Key BRACED=new Key(.823,-.557,.91,.11,-.013,-.20);
    record Pose(Vec3 grip,Vec3 axis,double roll,double tail,double fit) {}
    private final int hand;
    private final Key rest;
    private final LanceMove move;
    private final boolean hook,blocked,landed,manifested;
    private final double age,fit,carry,length;
    private final int last;

    RhongoView(RhongoStance key, RhongoSignal signal, RhongoSignal motion, int hand,
               boolean mounted, double now, double viewport, double length) {
        double fit=Math.clamp(viewport,.55,1);
        this.hand=hand;
        this.fit=fit;
        this.length=length;
        manifested=signal!=null && signal.manifested();
        double lift=key.raise(), sway=Math.sin(now*.11);
        carry=fit+.36*(1-fit)*lift;
        // The weight hangs below the thumb. A long lever makes the tip breathe
        // just after the wrist, without drifting the collision / aiming ray on a hit.
        // The fist and pommel sit under the bottom rail. In guard the upper blade
        // leaves the top of the viewport. It comes back on axis on the attacking beat.
        Key guard=new Key(1.052+.008*Math.sin(now*.087),-.712+.011*sway,.982,
                .086+.18*(1-fit)+.012*Math.sin(now*.087-.64),.938+.017*Math.sin(now*.11-.72),-.159+.038*sway);
        if (mounted) {
            boolean low=signal!=null && signal.couched();
            guard=guard.to(BRACED,low?1:.71);
        }
        if (signal!=null && signal.noble() && !signal.hasFollowup() && motion==null) {
            // Lower the hand once the command leaves it. The sky and the target must both
            // stay in view while the open tines are at their widest.
            double t=now-signal.started();
            double clear=switch (signal.phase()) {
                case FALL -> ease((t-6)/9);
                case FLASH -> 1-ease((t-RhongoSeal.RECOVER)/17);
                default -> 0;
            };
            guard=guard.to(new Key(1.182,-1.063,.881,.811+.19*(1-fit),-.169,-.49),clear);
        }
        if (signal!=null && signal.phase()==RhongoSignal.Phase.PROJECT) {
            // A short diagonal catch. The crystal grows away from the fist along
            // its long axis. There is no vertical rod, floor impact or reverse grip.
            double t=now-signal.started();
            var empty=new Key(.98,-1.084,.82,-.43,-.36,-.74);
            var offer=new Key(.598,-.354,1.037,-.758,.122,-.617);
            var catchGrip=new Key(.793,-.381,.813,-.44,.436,-.323);
            guard=empty.to(offer,t/5.56).to(catchGrip,(t-7.14)/5.69).to(guard,(t-12.83)/5.17);
        } else if (key.vertical()>0) {
            double h=key.hoist(),vertical=key.vertical();
            boolean calling=signal!=null && signal.phase()==RhongoSignal.Phase.MANIFEST;
            double t=signal==null?0:signal.plantAge(now);
            double stamp=RhongoStance.pulse(t,Rhongomyniad.STAMP+.7,1.14,.16,2.48);
            double reveal=calling?RhongoStance.pulse(t,Rhongomyniad.REVEAL+1.45,1.45,.25,4.76):0;
            // Keep the planted shaft vertical in projection even in an ultrawide
            // viewport. Leave the sight line only after the true name is called.
            double settle=signal==null?0:switch (signal.phase()) {
                case AIM -> ease((t-33)/9);
                case LOCK, FALL -> 1;
                default -> 0;
            };
            double x=(.0498*viewport+.317*settle*fit)/carry;
            // The empty wrist withdraws to the chest and reaches out again
            // to catch the point. Keep the full-size squared sleeve clear of it.
            double empty=calling ? ease((t-16)/9)*(1-ease((t-29)/5)) : 0;
            double gather=calling ? ease((t-20)/12)*(1-ease((t-33)/2.8)) : 0;
            var planted=new Key(x,-.166+.374*h-.061*stamp+.036*reveal-.098*empty+.127*gather,
                    1.026-.36*h+.028*stamp-.102*reveal-.193*empty,x,-1.16+.47*h,.14+.28*h-.13*reveal);
            var swing=new Key(.608,-.404,.871,-1.17,-.223,-.65);
            guard=vertical<.5?guard.to(swing,vertical*2):swing.to(planted,vertical*2-1);
        } else if (signal!=null && motion==null && !signal.hasFollowup() && !signal.unsealed() && !signal.noble()
                && (signal.phase()==RhongoSignal.Phase.AIM || signal.phase()==RhongoSignal.Phase.LOCK
                || signal.phase()==RhongoSignal.Phase.FALL)) {
            var cross=new Key(.449,-.319,.908,-1.238,.051,-.89);
            var high=new Key(.396,-.491,.809,-.673,1.196,-.27);
            double t=now-signal.started();
            if (signal.phase()==RhongoSignal.Phase.AIM)
                guard=guard.to(cross,t/11).to(high,(t-15)/17);
            else guard=high;
        } else if (lift>0) {
            guard=guard.to(new Key(.752,-.556,.883,.104,.034,-.56),lift);
        }
        if (key.release()>0) {
            // Dispatch the falling spear from the side. The centre remains clear for the
            // distant point and the target instead of covering them with the player's lance.
            Key command=signal!=null && signal.noble()
                    ?new Key(.87,-.46,1.226,.351+.16*(1-fit),.072,-.73)
                    :new Key(.412,-.33,1.408,0,0,-.46);
            if (signal!=null && !signal.noble()) {
                double fire=signal.phase()==RhongoSignal.Phase.FLASH?Rhongomyniad.BEAM:now-signal.started();
                // Brace on centre for ignition. The wrist gives way beneath the
                // outgoing jet, exposing its shaft instead of masking it with the cage.
                command=command.to(new Key(.893,-.619,.949,.363,-.174,-.93),
                        (fire-Rhongomyniad.FIRE-.38)/3.91);
            }
            guard=guard.to(command,key.release());
        }
        if (motion==null && signal!=null && !signal.hasFollowup() && !signal.noble() && signal.phase()==RhongoSignal.Phase.FALL) {
            // Tuck at the shoulder, then let the jet kick back under the open palm.
            // The point stays on the sight line while the wrist absorbs the impulse.
            double t=now-signal.started()-Rhongomyniad.FIRE+4.94;
            guard=guard.to(new Key(.847,-.619,.697,.141,-.066,-.29),RhongoStance.pulse(t,2,2,.09,2.12));
            guard=guard.to(new Key(.839,-.484,.686,.184,.009,-.69),RhongoStance.pulse(t,6.84,1.82,.36,3.07));
        }
        rest=guard;
        move=motion==null?LanceMove.REST:motion.move();
        age=motion==null?0:now-motion.strikeAt();
        hook=move==LanceMove.LEFT || move==LanceMove.RIGHT;
        var contact=motion!=null && signal!=null && signal.sequence()==motion.sequence()?signal.contact():null;
        blocked=contact!=null && contact.blocked();
        last=contact!=null && (blocked || move==LanceMove.CHARGE)?move.tick(contact.beat()):move.last();
        landed=contact!=null && move.tick(contact.beat())==last && !blocked;
    }

    Pose pose() { return sample(age); }

    private Pose sample(double t) {
        Key k=at(t);
        // Dolly the wrist within an arm's reach, never scale the sleeve with travel.
        // The authored depth also drives the velocity of the pressure wake.
        double depth=.849+.51*(k.depth-.959);
        // Keep the upper end of a standard square sleeve below the near frustum.
        // At the top of a cut the shoulder tucks in, so advance the wrist along
        // its own eye ray rather than altering either the scale or the aim point.
        depth=Math.min(depth,.515/Math.max(.34,.701+k.y));
        var grip=new Vec3(hand*k.x*carry,k.y,-1).scale(depth);
        var ray=new Vec3(hand*k.u*carry,k.v,-1).normalize();
        double along=grip.dot(ray);
        // Solve the rigid length from the same point that anchors the vanilla fist.
        double z=along+Math.sqrt(length*length-grip.lengthSqr()+along*along);
        var axis=ray.scale(z).subtract(grip).normalize();
        double tail=hook?ease((t-.25)/1.45)*(1-ease((t-2.52)/1.45)):0;
        return new Pose(grip,axis,hand*k.roll,tail,fit);
    }

    static Vec3 elbow(Vec3 grip,int side,double fit,boolean support,double vertical) {
        // Blend the hanging elbow into a forward brace. At the near edge of
        // the viewport the fixed-length sleeve must point down into the chest.
        Vec3 start=new Vec3(side*(support?.489:.441)*fit,-.744,-.008);
        double height=grip.y-.701*grip.z;
        double guide=ease((height-.193)/.265);
        double forward=support?.339:.46;
        Vec3 tight=grip.add(side*forward*fit,-.71,.574);
        // The summoning hand comes across the chest from the outside.
        // The same rigid sleeve projects through the lower right of the view.
        double high=ease((height-.357)/.108);
        Vec3 reach=grip.add(side*.657*fit,-.48-.225*high,.74);
        return start.lerp(tight,guide).lerp(reach,ease((vertical-.46)/.54));
    }

    private Key at(double t) {
        if (move==LanceMove.REST) return rest;
        // Starting a mounted strike clears the server's couched flag on that very tick.
        if (t<=0) return move==LanceMove.CHARGE?BRACED:rest;
        if (blocked && t>last) {
            // No second hit through a wall. Kick back away from the stopped shaft.
            var recoil=new Key(.98,-.42,.69,.37,.24,.72);
            if (t<last+1.72) return attack(last).to(recoil,(t-last)/1.72);
            return recoil.to(rest,(t-last-1.72)/5.5);
        }
        return attack(t);
    }

    private Key attack(double t) {
        if (hook) return hook(t);
        if (move==LanceMove.CHARGE) {
            var ram=new Key(.478,-.358,1.381,0,0,-.52);
            if (t<last) return BRACED.to(ram,t/move.tick(0));
            return recover(ram,t-last,1);
        }
        if (move==LanceMove.EXTRA) {
            int end=move.last();
            var cut=new RhongoFlourish(Math.min(t,end));
            var stroke=new Key(cut.x(),cut.y(),cut.depth(),hand*cut.tip(),cut.rise(),hand*cut.roll());
            if (t>end) return recover(stroke,t-end,1.58);
            if (t<1.75) {
                var start=new RhongoFlourish(0);
                double f=1-ease(t/1.75);
                return new Key(stroke.x+(rest.x-start.x())*f,stroke.y+(rest.y-start.y())*f,
                        stroke.depth+(rest.depth-start.depth())*f,stroke.u+(rest.u-hand*start.tip())*f,
                        stroke.v+(rest.v-start.rise())*f,stroke.roll+(rest.roll-hand*start.roll())*f);
            }
            return stroke;
        }
        if (move==LanceMove.CHASE) return flurry(t);
        boolean heavy=move==LanceMove.HEAVY;
        var chamber=heavy?new Key(1.05,-.443,.671,.18,-.093,1.04)
                          :new Key(1.035,-.449,.683,.24,-.046,.52);
        var hit=heavy?new Key(.432,-.347,1.525,0,0,-.65)
                     :new Key(.462,-.355,1.367,0,0,-.26);
        double wind=last-(heavy?1.35:1.15);
        if (t<=wind) return rest.to(chamber,t/wind);
        if (t<last) return chamber.to(hit,(t-wind)/(last-wind));
        return recover(hit,t-last,heavy?1.21:.94);
    }

    private Key flurry(double t) {
        Key previous=rest;
        double begin=0;
        for (int i=0;i<move.count();i++) {
            int beat=move.tick(i);
            boolean end=i==move.count()-1;
            double fan=-hand*Math.tan(Math.toRadians(move.yaw(i)));
            double lead=(i%2==0?1:-1);
            // Each return has its own low point. The short inside beat leads to
            // a longer outside draw, then the elbow straightens on the finisher.
            var back=new Key(.96+.048*lead,.087*lead-.533,end?.62:.72-.034*i,
                    .188-.055*lead,.103+.046*lead,.61*lead);
            var hit=end?new Key(.436,-.345,1.51,0,0,-.74)
                       :new Key(.488-.142*fan,-.382-.048*lead,1.18+.096*i,fan,0,-.42*lead);
            double launch=beat-.86;
            if (t<=launch) return previous.to(back,(t-begin)/(launch-begin));
            if (t<beat) return back.to(hit,(t-launch)/(beat-launch));
            if (end) return recover(hit,t-beat,1.12);
            begin=beat+.19;
            if (t<begin) return hit;
            previous=hit;
        }
        return rest;
    }

    private Key recover(Key hit,double t,double weight) {
        // Contact briefly arrests the point. On a miss the arm carries on through.
        double hold=landed?.78*weight:.16;
        if (t<hold) return hit;
        var settle=landed?new Key(hit.x+.077,hit.y-.054,hit.depth-.116,.023,.035,hit.roll+.19)
                          :new Key(hit.x-.036,hit.y-.038,hit.depth+.054,-.06,-.069,hit.roll-.14);
        if (t<hold+1.22) return hit.to(settle,(t-hold)/1.22);
        var draw=new Key(.861,-.59,.83,.141,.026,.22);
        double pull=hold+1.22, low=pull+2.82*weight;
        if (t<low) return settle.to(draw,(t-pull)/(low-pull));
        return draw.to(rest,(t-low)/3.86);
    }

    private Key hook(double t) {
        // Butt across the body, drop the point under the target, then cut through
        // the sight line. The wrist is still rising after the point crosses it.
        int side=(move==LanceMove.LEFT?-1:1)*hand;
        double first=move.tick(0), second=move.tick(1);
        var butt=new Key(.475+.545*side,-.349,1.06,-.85*side,.13,-1.18*side);
        if (t<first) return rest.to(butt,t/first);
        if (t<first+.40) return butt;
        var low=new Key(.955+.044*side,-.563,.792,-.204*side,-.397,-.49*side);
        double bottom=second-1.21;
        if (t<bottom) return butt.to(low,(t-first-.40)/(bottom-first-.40));
        var hit=new Key(.478,-.417,1.277,0,0,.435*side);
        if (t<second) return low.to(hit,(t-bottom)/(second-bottom));
        var high=new Key(.462+.076*side,-.109,1.122,.344*side,.525,1.36*side);
        double hang=landed?.36:.08, through=t-second-hang;
        if (through<1.83) {
            double p=ease(through/1.83);
            var pass=hit.to(high,through/1.83);
            // The edge travels on a rising arc and the hand follows under it.
            return new Key(pass.x,pass.y-.23*p*(1-p),pass.depth,
                    pass.u+.48*side*p*(1-p),pass.v,pass.roll);
        }
        var catchGrip=new Key(.565,-.304,.923,.104*side,.416,.88*side);
        if (through<4.24) return high.to(catchGrip,(through-1.83)/2.41);
        return catchGrip.to(rest,(through-4.24)/4.73);
    }

    boolean moving() {
        return move!=LanceMove.REST && age>0 && age<last+(hook && !blocked?4:1.35);
    }

    /** Short exposure along the actual blade path. Sample the same clock at any frame rate. */
    void wake(HandLight ink,Pose current) {
        int color=manifested || move==LanceMove.HEAVY || move==LanceMove.EXTRA?0xffc256:0x61f8ea;
        boolean rising=hook && !blocked && age>last-.65;
        boolean slash=move==LanceMove.EXTRA && age<move.tick(3)+2.5 && Math.abs(age-move.tick(2))>1.52;
        double span=rising?1.95:slash?1.38:hook?1.25:.59;
        var next=current;
        for (int i=1;i<=8;i++) {
            double f=i/8.;
            var prev=sample(Math.max(0,age-span*f));
            double speed=hook || slash?next.axis.distanceTo(prev.axis)*9:(prev.grip.z-next.grip.z)*11;
            double a=Math.clamp(speed,0,1)*(1-f*f);
            if (slash) a*=.28+.72*Math.max(
                    RhongoStance.pulse(age,move.tick(0),1.7,.58,1.95),
                    Math.max(RhongoStance.pulse(age,move.tick(1),2.1,1.08,1.82),
                            RhongoStance.pulse(age,move.tick(3),1.6,.91,1.9)));
            if (a>.016) {
                for (int j=0;j<2;j++) {
                    double u=hook || slash?.98-.18*j:.39+.24*j;
                    Vec3 p=prev.grip.add(prev.axis.scale(length*u));
                    Vec3 q=next.grip.add(next.axis.scale(length*u));
                    double w=(j==0?.024:.012)*(1-.84*f);
                    if (slash && j==0) {
                        boolean risingCut=age>move.tick(0)+3.25 && age<move.tick(2);
                        int edge=risingCut?(manifested?0xffdc72:0x248cfd):0xff6719;
                        ink.stroke(p,q,w*5.7,w*5.9,edge,.46*a);
                        ink.stroke(p,q,w*1.56,w*1.79,0xfff8b2,.79*a);
                        Vec3 blade=q.subtract(p);
                        Vec3 head=q.add(next.axis.scale(w*11.6)).add(blade.scale(.38));
                        ink.stroke(q,head,w*1.07,0,edge,.53*a);
                        if(i%3==1) {
                            ink.star(head,w*3.34,0xfff8db,.77*a);
                            ink.stroke(head.subtract(blade.scale(.77)),head,w*.04,w*.81,0xfffadd,.87*a);
                        }
                    }
                    if (rising && j==0) ink.stroke(p,q,w*2.3,w*2.8,manifested?0xff8230:0x28acfa,.25*a);
                    ink.stroke(p,q,w*.88,w,j==0?color:0xe7fffc,.86*a);
                }
            }
            next=prev;
        }
    }
}
