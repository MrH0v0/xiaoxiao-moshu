package dev.cleavetime.client;

import dev.cleavetime.vault.VaultTreasure;
import net.minecraft.world.phys.Vec3;

/** All coordinates in PlayerModel pixels. The floor is y=24. +z is behind the player. */
final class VaultMotion {
    enum Action { CARRY, DRAW, STOW, STRIKE, SWING }
    enum Family { EDGE, SHAFT, HEAD }

    static Family family(VaultTreasure w) {
        return switch (w) {
            case TIDEFORK, SUNSPIRE, CRIMSON_FORK, SUNFORK, DUSKSPIRE, GOLDEN_CRESCENT -> Family.SHAFT;
            case VAJRA, STAR_RING, SUN_LOTUS, JADE_RING, MOON_RING -> Family.HEAD;
            default -> Family.EDGE;
        };
    }

    // Grip family describes the motion. The hooked pole and ring sword also
    // have cutting edges, unlike a thrusting spear or a striking head.
    static boolean bladed(VaultTreasure w) {
        return family(w)==Family.EDGE || w==VaultTreasure.GOLDEN_CRESCENT || w==VaultTreasure.MOON_RING;
    }

    record Joint(Vec3 at, double pitch, double yaw, double roll) {
        // Rz Ry Rx in ModelPart. Don't use Vec3.xRot/yRot, which rotate the basis instead.
        Vec3 turn(double x,double y,double z) {
            double c=Math.cos(pitch),s=Math.sin(pitch), h=y*c-z*s, f=y*s+z*c;
            c=Math.cos(yaw); s=Math.sin(yaw);
            double w=c*x+s*f;
            return new Vec3(Math.cos(roll)*w-Math.sin(roll)*h,Math.sin(roll)*w+Math.cos(roll)*h,c*f-s*x);
        }
        Vec3 point(double x,double y,double z) { return at.add(turn(x,y,z)); }
        double sole() {
            return point(0,12,0).y+2*(Math.abs(turn(1,0,0).y)+Math.abs(turn(0,0,1).y));
        }
        Joint move(Vec3 pivot) { return new Joint(pivot,pitch,yaw,roll); }
    }

    record Frame(Joint front,Joint rear,Joint chest,Joint head,Joint arm,Joint free,Vec3 hips,
                 Vec3 palm,Vec3 grip,Vec3 tip,Vec3 edge,Vec3 gate,Vec3 outward,double opening,
                 double clasp,double support,double load,double drive,double wrist,double speed,
                 double ground,int side,double transferTick,double settle) {
        Vec3 axis() { return tip.subtract(grip).normalize(); }
    }
    static double ease(double t) { t=Math.clamp(t,0,1); return t*t*(3-2*t); }
    static double ramp(double t,double a,double b) { return ease((t-a)/(b-a)); }
    private static double arc(double t,double a,double b,double c,double d) {
        return ramp(t,a,b)*(1-ramp(t,c,d));
    }

    private static Joint leg(Vec3 hip,double x,double z,double lift,double toe) {
        double dx=x-hip.x,dz=z-hip.z;
        // Exact inverse with toe yaw. Holds the foot centre even through a lateral transfer.
        double a=Math.asin(Math.clamp(dz/(12*Math.cos(toe)),-.94,.94));
        double b=Math.atan2(Math.sin(toe)*Math.sin(a),Math.cos(a))
                -Math.asin(Math.clamp(dx/Math.sqrt(144-dz*dz),-.95,.95));
        var foot=new Joint(Vec3.ZERO,a,toe,b);
        return foot.move(new Vec3(x-foot.turn(0,12,0).x,24-lift-foot.sole(),z-foot.turn(0,12,0).z));
    }

    record Stance(Joint front,Joint rear,Joint chest,Joint head,Joint arm,Joint free,int side,double ground) {}
    static Stance volley(int side,double open,double pressure,double ground,double crouch,double pitch,double yaw) {
        double plant=ramp(open,.04,.78), k=pressure*open;
        double stance=plant*ground;
        var hip=new Vec3(side*(.86*stance-1.04*ground*k),12+1.95*crouch+.76*stance+.29*ground*k,
                1.1*crouch+(.76*stance-1.32*ground*k));
        Joint front=leg(hip.add(-1.9*side,0,0),-side*(1.9+1.28*stance),.1-3.1*stance,
                1.15*ground*Math.sin(plant*Math.PI),-.11*side*stance);
        Joint rear=leg(hip.add(1.9*side,0,0),side*1.9,.1,0,.21*side*stance);
        double twist=side*(.24*open-.49*k), lean=.36*crouch-.075*open+.19*k;
        var spine=new Joint(hip,lean,twist,-.064*side*open);
        var chest=spine.move(spine.point(0,-12,0));
        var head=new Joint(chest.at,-.32*lean,-.21*twist,.04*side*open);
        var push=new Joint(chest.point(-5*side,2,0),pitch-1.50-.16*k,yaw+side*(.17-.09*k),.06*side*k);
        var free=new Joint(chest.point(5*side,2,0),-.33*open+.54*k,-.25*side*k,-.23*side*open);
        return new Stance(front,rear,chest,head,push,free,side,ground);
    }

    static double gripFraction(VaultTreasure w) {
        return switch (family(w)) { case EDGE -> .846; case SHAFT -> .78; case HEAD -> .747; };
    }
    static double length(VaultTreasure w) {
        return switch (family(w)) { case EDGE -> 30; case SHAFT -> 38; case HEAD -> 25; };
    }

    private static Joint aim(Vec3 shoulder,Vec3 delta,int offset) {
        Vec3 d=delta.normalize().scale(Math.hypot(1,8.7));
        double pitch=-Math.acos(Math.clamp(d.y/8.7,-1,1));
        double yaw=Math.atan2(-d.x,-d.z)-Math.atan2(-offset,-8.7*Math.sin(pitch));
        return new Joint(shoulder,pitch,yaw,0);
    }

    // A confirmed attack reaches the target while the vanilla hurt tint is fresh.
    // Spend the saved wind-up on deceleration; the 12 tick recovery is unchanged.
    static double contact(VaultTreasure w) {
        return switch (family(w)) { case EDGE -> 1.52; case HEAD -> 1.93; case SHAFT -> 1.35; };
    }
    static double swingContact(VaultTreasure w) {
        return switch (family(w)) { case EDGE -> 3.52; case HEAD -> 4.86; case SHAFT -> 3.14; };
    }
    private static double swingTime(VaultTreasure w,double age) {
        double contact=contact(w),hit=swingContact(w);
        if (age<=contact) return age*hit/contact;
        double lead=hit-contact;
        return age+lead*Math.pow(1-ramp(age,contact,contact+2.6*lead),1.6);
    }

    static Frame sample(VaultTreasure w,Action action,double age,int side,double ground,double crouch,boolean spare) {
        return solve(w,action,age,side,ground,crouch,spare,false);
    }

    // Preserve the 16-tick gesture. Spread the actual extraction over six
    // ticks: a shorter head would otherwise leave the surface much too soon.
    private static double drawTime(Family family,double age) {
        double weight=switch (family) { case HEAD -> 5.15; case EDGE -> 3.5; case SHAFT -> 3.16; };
        double end=family==Family.HEAD?14.8:13.15;
        return age+.49*ramp(age,0,4.9)-weight*ramp(age,4.72,end)+(weight-.49)*ramp(age,12.3,16);
    }

    private static Frame solve(VaultTreasure w,Action action,double age,int side,double ground,double crouch,
                               boolean spare,boolean atCatch) {
        Family f=family(w);
        boolean pole=f==Family.SHAFT, heavy=f==Family.HEAD;
        boolean returning=action==Action.STOW, transfer=returning || action==Action.DRAW;
        boolean strike=action==Action.STRIKE || action==Action.SWING;
        double power=action==Action.SWING?.50:1;
        // Reverse the route on return. The second hand takes the weight before the fist opens.
        double t=returning?16-age:action==Action.STRIKE?swingTime(w,age):
                action==Action.DRAW && !atCatch?drawTime(f,age):age;
        double reach=transfer?arc(t,0,4.8,6,11):0, pull=transfer?arc(t,5,9.4,10.2,16):0;
        double load=strike?arc(t,0,heavy?2.6:1.9,heavy?2.6:1.9,heavy?4.4:3.5)*power:0;
        double d=heavy?.85:pole?-.32:0;
        double hip=strike?arc(t,.46+d,2.78+d,5+d,10.8)*power:0;
        double turn=strike?arc(t,1.52+d,3.77+d,5.35+d,11.1)*power:0;
        double drive=strike?arc(t,2.07+d,4.33+d,5.7+d,11.45)*power:0;
        double snap=strike?arc(t,2.82+d,4.95+d,5.98+d,12)*power:0;
        double brake=strike?arc(t,4.6+d,6.3+d,6.55+d,10.7)*power:0;
        double step=transfer?arc(t,5.1,8.55,12,16):strike?arc(t,.48,2.8+d,7.05+d,11.7):0;
        double lift=transfer?arc(t,5,6.7,6.7,8.55)+.64*arc(t,12,13.7,13.7,16):
                strike?arc(t,.48,1.47,1.47,2.8+d)+.69*arc(t,7.05+d,8.9,8.9,11.7):0;
        double base=transfer?ramp(t,.1,4.6):1;
        double stride=ground*step*power;
        double shift=ground*(1.48*load+1.45*reach-.84*hip-1.42*pull);
        double advance=ground*(load*1.08+reach*1.82-pull*2.25-(pole?3.15:1.73)*hip);
        double coil=ground*(.12*base+.76*load+.64*reach+.91*pull+(heavy?1.46:.95)*hip);
        // Wind the rear shoulder behind the pole. With squared shoulders the
        // two-hand reach spheres intersect inside the torso.
        double guideHand=spare && pole?(transfer?ramp(t,12.4,16):1-(strike?ramp(t,1.18,2.73)*(1-ramp(t,8.53,12)):0)):0;
        double pelvisYaw=side*(.06*base+.26*load+.36*reach-.23*hip-.36*pull+.29*guideHand)*ground;
        var hips=new Vec3(side*shift,12+coil+1.95*crouch,advance+1.1*crouch);
        var legBase=new Joint(hips,0,pelvisYaw,0);
        Joint front=leg(legBase.point(-1.9*side,0,0),-side*(1.9+1.36*ground*base+
                stride*(transfer?2.48:1.2)),.1-1.22*ground*base-stride*(transfer?1.6:pole?5:3.25),
                1.42*ground*lift*power,-.135*side*ground*base);
        Joint rear=leg(legBase.point(1.9*side,0,0),side*(1.9+1.12*ground*base),.1+1.55*ground*base,0,.22*side*ground*base);
        // During a return the free hand comes around with the shoulder girdle.
        // Turning both shoulders clears the flank before the blade slides behind it.
        double brace=spare && returning?arc(t,5.16,6.97,8.55,12.4):0;
        double yaw=side*(.16*base+.51*load+.61*reach-.73*pull-(pole?.64:.89)*turn+.21*brake+brace*(1.22-.39*reach)+.89*guideHand);
        double tilt=side*(-.04*base-.105*load-.08*reach+.09*pull+(heavy?.16:.08)*turn);
        double lean=.36*crouch+.055*base-.115*load-.075*reach+.125*pull+(heavy?.43:pole?.24:.18)*turn-.11*brake;
        Joint spine=new Joint(hips,lean,yaw,tilt);
        Joint chest=spine.move(spine.point(0,-12,0));
        Joint head=new Joint(chest.at,-lean*.27,-yaw*.18,-tilt*.46);
        Vec3 shoulder=chest.point(-side*5,2,0);
        // Carry the mass out from the ribs. At contact the forearm straightens
        // behind the edge; the butt of a long haft stays below the elbow.
        double guard=base*(1-Math.max(load,drive));
        double elbow=(-.37-(pole?.42:heavy?.13:0))*base-.17*guard;
        double sweep=.12*base+.17*guard;
        if (heavy) {
            elbow-=2.13*load+1.04*drive-.66*snap-.29*brake;
            sweep+=.36*load-.39*drive;
        } else if (pole) {
            elbow+=.55*load-.86*drive+.3*brake;
            sweep+=.74*load-.50*drive;
        } else {
            elbow-=1.40*load+1.19*drive-.46*snap-.34*brake;
            sweep+=1.06*load-.91*drive-.39*snap;
        }
        // Open the shoulder to the rear, then let the foot and hip lead the hand.
        // The elbow clears the outside of the torso before the wrist turns the steel.
        double drag=transfer?arc(t,.12,4.94,5.54,10.48):0;
        double stop=transfer?arc(t,7.25,10.82,11.18,15.88):0;
        if (transfer) {
            elbow+=(-1.52-elbow)*drag;
            elbow+=(-1.34-elbow)*stop;
            sweep+=2.34*drag+.21*stop;
        }
        Joint arm=new Joint(shoulder,elbow,side*sweep,.055*side*base);
        Vec3 palm=arm.point(-side,8.7,0);
        double clasp=transfer?ramp(t,3.9,5.05):1;
        double angle=pole?-.19:heavy?-.08:-.15;
        double resting=pole?.21:heavy?.83:.61, raise=pole?.18:heavy?.12:.25;
        double elevation=resting+.29*pull-.4*reach+raise*guard;
        double azimuth=(pole?.07:heavy?.19:.34)*(1-guard)+angle*guard;
        if (heavy) {
            elevation+=1.65*load+.92*drive-2.14*snap-.17*brake;
            azimuth+=.45*load-.59*snap;
        } else if (pole) {
            elevation+=.41*load-.21*snap-.09*drive+.03*brake;
            azimuth+=.49*load-.30*snap;
        } else {
            elevation+=.58*load+.39*drive-1.35*snap+.26*brake-(strike?.32*arc(t,2.6,3.42,3.71,4.76)*power:0);
            azimuth+=1.08*load+.49*drive-2.28*snap-.22*brake;
        }
        if (transfer) {
            // Roll out in real time. Accelerating the half-turn together with
            // the final foot recovery would whip the tip across the screen.
            double clear=returning?ramp(t,9.66,14.64):ramp(age,12.3,16);
            azimuth=Math.PI+.36-.41*ramp(t,6.7,9.82);
            if (returning) azimuth-=.26*brace;
            azimuth+=(angle-azimuth)*clear-.27*arc(t,12.6,14.22,14.3,16);
            elevation=-.02+(elevation+.02)*clear+.25*arc(t,10.3,12.64,12.89,15.56)
                    +.16*arc(t,5.25,7.75,8.1,10.5);
        }
        Vec3 axis=new Vec3(-side*Math.sin(azimuth)*Math.cos(elevation),-Math.sin(elevation),
                -Math.cos(azimuth)*Math.cos(elevation));
        Vec3 lock=new Vec3(side*Math.sin(.36),.02,Math.cos(.36)).normalize();
        Vec3 other=chest.point(side*5,2,0);
        // A shaft rests on the forward hand until the rear hand drives it
        // through. Release the guide before reaching the limit of both arms.
        double support=Math.max(brace,guideHand);
        Vec3 rest=guideHand>0?axis.scale(7.25):axis.scale(-3.05).add(0,1.55,0);
        if (support>0) {
            // Intersection of the fists' reach spheres, offset by the two contact points
            // on the same handle. Both upper arms keep their actual Minecraft length.
            Vec3 line=other.subtract(rest).subtract(shoulder);
            Vec3 bisect=shoulder.add(line.scale(.5));
            Vec3 guide=guideHand>0?chest.turn(-.47*side,.84,-.57):chest.turn(-.38*side,.26,-1);
            Vec3 radial=guide.subtract(line.scale(guide.dot(line)/line.lengthSqr())).normalize();
            double radius=Math.sqrt(Math.max(0,8.7*8.7+1-line.lengthSqr()*.25));
            var target=bisect.add(radial.scale(radius));
            arm=aim(shoulder,palm.lerp(target,support).subtract(shoulder),-side);
            palm=arm.point(-side,8.7,0);
        }
        // Meet the butt of a long shaft at the lip. The shaft feeds through
        // the fist as it emerges, so it never extends back through the elbow.
        double hold=gripFraction(w)+(transfer && pole?.131*(1-ramp(t,6.5,10.6)):0);
        Vec3 grip=palm, gate=Vec3.ZERO,out=axis.reverse();
        double opening=transfer?arc(t,0,3.1,10.74,13.36):0;
        if (transfer && t<13.36) {
            // Anchor the plane to the catch pose, not to the moving point of the sword.
            // Push the palm through first. The pommel comes to meet it under the water.
            Vec3 catchPoint=atCatch?palm:solve(w,action,returning?10.95:5.05,side,ground,crouch,spare,true).palm;
            Vec3 anchor=catchPoint.subtract(lock.scale(1.55));
            if(t<5.05) grip=anchor.add(lock.scale(1.55+((1-hold)*length(w)+.7)
                    *(1-ramp(t,1.65,5.05)))).lerp(palm,clasp);
            double recoil=ramp(t,7.05,11.25);
            gate=anchor.add(lock.scale((pole?6.6:3.65)*recoil));
            out=lock.reverse();
        }
        Vec3 tip=grip.add(axis.scale(length(w)*hold));
        Vec3 cross=new Vec3(-side*Math.cos(azimuth),0,Math.sin(azimuth));
        cross=cross.subtract(axis.scale(axis.dot(cross))).normalize();
        double bank=(pole?.47:heavy?.69:.84)+.26*pull+.13*reach+.76*snap+.17*brake;
        if (bladed(w)) {
            // Local X joins the two bevels. Put -X (knuckle side) towards
            // the target, projecting forward across the shaft at rest.
            double guardRoll=Math.atan2(-Math.sin(resting+raise)*Math.cos(angle),Math.sin(angle));
            // Roll before contact so the edge, not the flat, leads the cut.
            double cutRoll=heavy?-1.28:pole?-.36:-.45;
            double cutting=strike?arc(t,.45+d,3.18+d,5.32+d,10.6+d):0;
            bank=guardRoll+(cutRoll-guardRoll)*cutting;
        }
        Vec3 edge=cross.scale(Math.cos(bank)).add(axis.cross(cross).scale(side*Math.sin(bank)));
        Joint free=new Joint(other,-.15*base-.96*load+.41*drive-.49*reach,.35*side*drive,
                -side*(.10*base+.36*pull+.46*drive));
        if (support>0) {
            Vec3 dir=free.turn(side,8.7,0).lerp(grip.add(rest).subtract(other),support);
            free=aim(other,dir,side);
        }
        double speed=strike?arc(t,2.4+d,4.5+d,4.5+d,7.5+d)*power:transfer?.79*arc(t,5.4,10.2,12.4,14.75):0;
        return new Frame(front,rear,chest,head,arm,free,hips,palm,grip,tip,edge,gate,out,opening,clasp,support,
                load,drive,snap,speed,ground,side,transfer?t:-1,
                returning?ramp(t,9.72,15.85):action==Action.DRAW?ramp(age,12.3,16):0);
    }
}
