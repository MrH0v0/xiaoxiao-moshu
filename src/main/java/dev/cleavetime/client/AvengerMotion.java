package dev.cleavetime.client;

import dev.cleavetime.avenger.EmberCue;
import dev.cleavetime.avenger.EmberRelease;
import dev.cleavetime.avenger.EmberSignal.Move;
import net.minecraft.world.phys.Vec3;

/** All positions in player-model pixels (+Y down, -X right, -Z forward). No entity transforms. */
final class AvengerMotion {
    private AvengerMotion() {}
    static final Vec3 X=new Vec3(1,0,0),Y=new Vec3(0,1,0),Z=new Vec3(0,0,1);
    static final double UNIT=.9375/16;
    static double smooth(double x) { x=Math.clamp(x,0,1); return x*x*(3-2*x); }
    static double ramp(double t,double a,double b) { return smooth((t-a)/(b-a)); }
    static double bell(double t,double a,double b,double c) { return ramp(t,a,b)*(1-ramp(t,b,c)); }
    static Vec3 yaw(Vec3 a,double theta) {
        double c=Math.cos(theta),s=Math.sin(theta);
        return new Vec3(a.x*c+a.z*s,a.y,a.z*c-a.x*s);
    }
    static Vec3 world(Vec3 pixel,double yaw) {
        Vec3 v=yaw(pixel,yaw);
        return new Vec3(v.x,24-v.y,-v.z).scale(UNIT);
    }
    static Vec3 travel(EmberCue.Print s) {
        Vec3 d=s.to().subtract(s.from());
        return d.horizontalDistanceSqr()<1e-5?Z.scale(-1):
                yaw(new Vec3(d.x,0,-d.z).normalize(),-Math.toRadians(s.yaw()));
    }
    record Bone(Vec3 at,Vec3 x,Vec3 y,Vec3 z,double length) {
        Vec3 point(double i,double j,double k) { return at.add(x.scale(i)).add(y.scale(j)).add(z.scale(k)); }
        Vec3 end() { return at.add(y.scale(length)); }
        Bone move(Vec3 p) { return new Bone(p,x,y,z,length); }
        Bone turn(double angle) { return new Bone(yaw(at,angle),yaw(x,angle),yaw(y,angle),yaw(z,angle),length); }
        double bottom() { return end().y+2*(Math.abs(x.y)+Math.abs(z.y)); }
    }
    record Arm(Bone upper,Bone fore) {
        Vec3 hand() { return fore.end(); }
        Vec3 elbow() { return fore.at; }
        Arm turn(double angle) { return new Arm(upper.turn(angle),fore.turn(angle)); }
    }
    record Pose(Bone body,Bone head,Bone right,Bone left,Arm main,Arm guard,int hand,int lead,
                double strength,double load,double thrust,double recoil,double balance) {
        Vec3 hip() { return body.end(); }
        Bone foot(int s) { return s>0?right:left; }
        Arm arm(int s) { return s==hand?main:guard; }
        Pose turn(double r) {
            return new Pose(body.turn(r),head.turn(r),right.turn(r),left.turn(r),main.turn(r),guard.turn(r),
                    hand,lead,strength,load,thrust,recoil,balance);
        }
    }

    static Bone axis(Vec3 at,Vec3 down,Vec3 normal,double roll) {
        Vec3 y=down.normalize(),x=y.cross(normal).normalize();
        if(x.lengthSqr()<.1) x=y.cross(X).normalize();
        Vec3 z=x.cross(y);
        Vec3 u=x.scale(Math.cos(roll)).subtract(z.scale(Math.sin(roll)));
        return new Bone(at,u,y,u.cross(y),down.length());
    }
    private static Bone leg(Vec3 hip,Vec3 sole,double turn) {
        double drop=0;
        Bone b=null;
        // The lower corner of the square boot lands, not the centre of the sole.
        for(int i=0;i<6;i++) {
            b=axis(hip,sole.subtract(hip).add(0,-drop,0),Z,turn);
            drop=2*(Math.abs(b.x.y)+Math.abs(b.z.y));
        }
        return b;
    }
    private static Arm solve(Vec3 shoulder,Vec3 fist,int side,double flare,double roll) {
        Vec3 aim=fist.subtract(shoulder),dir=aim.normalize();
        double span=Math.clamp(aim.length(),3.6,11.66);
        Vec3 plane=new Vec3(-side*flare,1,.14);
        Vec3 bend=plane.subtract(dir.scale(plane.dot(dir))).normalize();
        Vec3 elbow=shoulder.add(dir.scale(span*.5)).add(bend.scale(Math.sqrt(34.1-span*span*.25)));
        var upper=axis(shoulder,elbow.subtract(shoulder),Z,0);
        var fore=axis(elbow,shoulder.add(dir.scale(span)).subtract(elbow),Y,roll);
        return new Arm(upper,fore);
    }

    /** The same sample drives the player's joints, close-range silhouettes and matching cuff geometry. */
    static Pose sample(Move move,double t,Vec3 d,int hand,int index,double floor,double ground,double pitch) {
        boolean escape=move==Move.ESCAPE, sweep=move==Move.SWEEP, gather=move==Move.GATHER;
        boolean strike=sweep || gather, back=d.z>.5, lateral=Math.abs(d.x)>.72;
        double stride=move==Move.SHORT?.76:1;
        int lead=strike?-hand:escape?hand:lateral?(int)-Math.signum(d.x):back?hand:-hand;
        if(!strike && !escape && !lateral && index%2!=0) lead=-lead;
        double fade=1-ramp(t,escape?6.4:strike?5.5:4.1,escape?11.9:strike?9.9:8.8);
        double load=1-ramp(t,.42,strike?1.85:escape?2.1:1.65);
        double hip=ramp(t,strike?.65:.38,strike?2.29:escape?2.85:2.06);
        double chest=ramp(t,strike?1.08:.88,strike?2.55:escape?3.14:2.4);
        double shoulder=ramp(t,strike?1.97:1.08,strike?2.87:escape?3.3:2.73);
        double punch=ramp(t,strike?1.88:1.4,strike?3:escape?3.62:2.92);
        double catchWeight=bell(t,strike?2.77:2.25,strike?3.85:3.32,strike?6.0:5.56);
        double recoil=bell(t,3,3.52,5.7), drawBack=ramp(t,3.68,6.56);
        double spin=(sweep?1.45:gather?.92:escape?.64:.73)*chest;
        double turn=hand*((sweep?.81:gather?.49:escape?.27:.34)-spin+.31*drawBack-.11*recoil);
        if(!strike && !escape) turn=(back?-.8:1)*lead*(.32-.74*chest)+d.x*.42;
        Vec3 axis=strike||escape?Z.scale(-1):d;
        double plant=ramp(t,-.25,1.62);
        double lean=(strike?.12+.41*chest:escape?.47-.64*chest:.32+.49*load-.35*catchWeight)*-axis.z;
        if(back&&!strike) lean=.29-.75*hip+.37*catchWeight;
        double bank=axis.x*(.48*load+.19-.35*catchWeight)+(sweep?.25:escape?.09:.11)*hand*(1-2*chest);
        double push=strike?-1.54+3.7*hip+.56*catchWeight:escape?-.97+1.5*hip:-1.36+3.25*hip+.56*catchWeight;
        double balance=ground*fade;
        double width=escape?4.27:sweep?3.53:lateral?3.04:2.64;
        double sink=(strike?1.89:escape?2.17:1.79)+1.62*load+1.21*catchWeight-.82*bell(t,1.25,2.05,2.82);
        Vec3 pelvis=axis.scale(push*balance).add(hand*(sweep?.97:.48)*(1-2*hip)*balance,
                floor-12+sink*balance,0);
        double twist=hand*(.23-(sweep?.88:.49)*hip);
        Bone[] boots=new Bone[2];
        for(int i=0;i<2;i++) {
            int side=i==0?1:-1;
            boolean front=side==lead;
            double reach=escape? (front?1:-1.6) : front?(2.31+plant*(strike?4.32:5.04*stride)):-(4.13+ramp(t,1.71,3.61)*1.38);
            double lift=front?bell(t,-.25,.68,1.62)*(strike?1.07:1.76)
                    :bell(t,1.71,2.48,3.86)*(escape?.25:strike?.77:1.65);
            if(lateral&&!strike&&!escape) reach*=front?.77:.39;
            Vec3 sole=axis.scale(reach*balance).add(-side*(1.9+(width-1.9)*balance),
                    floor-lift*balance,0);
            Vec3 root=pelvis.add(yaw(new Vec3(-side*1.9,0,0),twist*balance));
            boots[i]=leg(root,sole,(side*.12-.31*d.x)*balance);
        }
        Vec3 down=new Vec3(-Math.sin(bank),Math.cos(bank)*Math.cos(lean),Math.sin(lean)*Math.cos(bank));
        var body=axis(pelvis,down.scale(12),Z,turn);
        Vec3 neck=pelvis.subtract(down.scale(12));
        body=body.move(neck);
        var head=axis(neck,new Vec3(.19*bank,1,.17*lean+pitch).normalize().scale(8),Z,-turn*.24);
        Arm[] arms=new Arm[2];
        for(int i=0;i<2;i++) {
            int s=i==0?hand:-hand;
            boolean hit=i==0;
            double extend=punch*(1-(escape?.34:.96)*drawBack);
            Vec3 pivot=body.point(-s*5.36,2,0);
            double x,y,z;
            if(escape) {
                x=s*(3.72-15.35*extend);
                y=1.15+1.5*i-2.86*extend+.86*recoil+5.93*drawBack;
                z=-6.8+3.2*extend;
            } else if (strike && hit) {
                double arc=sweep?Math.sin(Math.PI*extend):0;
                x=hand*((sweep?-10.5:-6.3)+(sweep?17.1:5.01)*extend);
                y=3.97-(sweep?3.7:2.35)*extend-1.75*arc+recoil*.55+pitch*7*extend;
                z=-3.74-(sweep?6.05:12.6)*extend-arc*5.6+1.8*recoil;
            } else if (strike) {
                x=-s*(3.41+1.07*extend); y=-.48+3.40*extend; z=-7.66+5.22*extend;
            } else {
                double runner=(s==lead?1:-1)*(1-2*shoulder);
                x=-s*(6.14+1.82*Math.abs(d.x))+.98*d.x*hip;
                y=3.29+2.74*runner-1.27*load;
                z=-1.8+runner*(back?-8.34:8.34)+d.z*.96;
            }
            Vec3 target=neck.add(x,y,z);
            if(strike && hit) pivot=pivot.add(0,-.61*shoulder,.52+1.52*bell(t,.91,1.78,2.78)-2.12*shoulder);
            arms[i]=solve(pivot,target,s,sweep&&hit?1.91:.72,hand*(.48-.95*extend));
        }
        return new Pose(body,head,boots[0],boots[1],arms[0],arms[1],hand,lead,fade,load,punch,recoil,balance);
    }

    // A retained stride settles on both corners of the boots. Only the hip, torso
    // and arms keep winding up. A follow-up packet releases them together.
    static Pose coil(Pose launch,Vec3 d,double breath) {
        return coil(launch,d,breath,0);
    }
    static Pose coil(Pose launch,Vec3 d,double breath,double charge) {
        int hand=launch.hand,lead=launch.lead;
        Vec3 hip=d.scale(.86+1.43*breath).add(-lead*(.68+.93*breath),15.89+.74*breath,0);
        Bone[] soles=new Bone[2];
        for(int i=0;i<2;i++) {
            int side=i==0?1:-1;
            boolean forward=side==lead;
            Vec3 sole=d.scale(forward?5.36:-5.82).add(-side*(4.49-2.84*Math.abs(d.x)),24,0);
            soles[i]=leg(hip.add(-side*1.9,0,0),sole,side*.21-.33*d.x);
        }
        Vec3 spine=d.scale(-.56-.19*breath).add(-hand*(.21-.14*breath),.81,0).normalize();
        Vec3 neck=hip.subtract(spine.scale(12));
        Bone body=axis(neck,spine.scale(12),Z,hand*(.73+.19*breath));
        Bone head=axis(neck,new Vec3(.067*hand,1,.17+.09*breath).normalize().scale(8),Z,-.31*hand);
        Vec3 pull=body.point(-hand*5.36,2,0);
        Vec3 reach=body.point(hand*5.36,2,0);
        // Lift the elbow and roll the wrist as the pair draws breath.
        Vec3 fist=pull.add(-hand*(3.06+1.16*charge),2.86+1.15*breath-4.13*charge,
                4.21+1.37*breath-1.62*charge);
        Arm main=solve(pull,fist,hand,1.76-.12*charge,(.59-.93*charge)*hand);
        Arm guard=solve(reach,reach.add(d.scale(6.86-1.21*breath)).add(hand*1.27,5.07+1.33*breath,0),-hand,.8,-.26*hand);
        return new Pose(body,head,soles[0],soles[1],main,guard,hand,lead,1,1,0,0,1);
    }

    /** Short wind-up from the held runner into the punch. Points move before the wrists turn. */
    private static Bone between(Bone a,Bone b,double mix) {
        Vec3 down=a.y.lerp(b.y,mix);
        Vec3 normal=a.z.lerp(b.z,mix);
        if (down.lengthSqr()<.001 || down.cross(normal).lengthSqr()<.001) return mix<.5?a:b;
        return axis(a.at.lerp(b.at,mix),down.normalize().scale(a.length*(1-mix)+b.length*mix),normal,0);
    }
    private static Arm between(Arm a,Arm b,double mix) {
        var upper=between(a.upper,b.upper,mix);
        return new Arm(upper,between(a.fore,b.fore,mix).move(upper.end()));
    }
    static Pose blend(Pose a,Pose b,double t) {
        if (t==0 || t==1) return t==0?a:b;
        return new Pose(between(a.body,b.body,t),between(a.head,b.head,t),between(a.right,b.right,t),between(a.left,b.left,t),
                between(a.main,b.main,t),between(a.guard,b.guard,t),a.hand,b.lead,1,b.load,b.thrust,b.recoil,1);
    }

    // After the pulse the braced pose is held. Retract the fist to the lower ribs
    // before returning the hips and feet to vanilla. Never scrub back through a hit.
    private static Pose releaseGuard(Pose p,double elapsed) {
        if(elapsed<=0)return p;
        double fold=ramp(elapsed,0,3.91);
        double weight=1-ramp(elapsed,1.91,8.26);
        int hand=p.hand;
        var shoulder=p.main.upper.at;
        var target=p.body.at.add(-hand*4.76,5.68,-5.82);
        Vec3 fist=p.main.hand().lerp(target,fold);
        Arm arm=solve(shoulder,fist,hand,.72+.41*fold,hand*(-.47+.72*fold));
        return new Pose(p.body,p.head,p.right,p.left,arm,p.guard,hand,p.lead,
                weight,0,1-fold,p.recoil*(1-fold),weight*p.balance);
    }

    static Pose user(EmberCue v,double time,int hand,double bodyYaw,double floor,double ground) {
        var s=v.prints().getLast();
        double age=time-v.start();
        double pitch=Math.toRadians(Math.clamp(v.pitch(),-32,32));
        Pose pose;
        if(v.move()==Move.RELEASE) {
            double lock=EmberRelease.LOCK_ON,hit=EmberRelease.IMPACT;
            var uncross=sample(Move.ESCAPE,Math.min(4,age*.96),travel(s),hand,0,floor,ground,pitch);
            // Sink and release a little weight as each pair leaves. Keep the shoulder loaded
            // while the field forms, then drive the hips and wrist through the actual hit.
            double launch=0;
            for(int i=0;i<EmberRelease.COUNT;i+=2) {
                double depart=AvengerWake.departure(i);
                launch+=bell(age,depart-1.67,depart+.46,depart+2.71);
            }
            double settle=bell(age,17.24,24.39,lock);
            double strike=.31+.95*launch+.86*settle;
            if(age>=lock) {
                strike=.31+2.69*ramp(age,lock,hit);
                // One compression, then a planted hold. Gas moving down the jets
                // must not pump the elbow, hips or first-person wrist a second time.
                if(age>hit)strike=3+.46*ramp(age,hit,hit+1.54);
            }
            var drive=sample(Move.GATHER,strike,travel(s),hand,0,floor,ground,pitch);
            double cut=hit+(v.contacts().isEmpty()?0:AvengerJet.HOLD);
            pose=age<cut?blend(uncross,drive,ramp(age,4.27,9.53)):releaseGuard(drive,age-cut);
        } else pose=sample(v.move(),age,travel(s),hand,v.prints().size()-1,floor,ground,pitch);
        return pose.turn(Math.IEEEremainder(Math.toRadians(v.yaw())-bodyYaw,2*Math.PI));
    }
}
