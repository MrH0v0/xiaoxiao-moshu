package dev.cleavetime.client;

import dev.cleavetime.gaebolg.GaeBolgMotion;
import dev.cleavetime.gaebolg.GaeBolgCharge;
import dev.cleavetime.gaebolg.GaeBolgSignal;
import dev.cleavetime.gaebolg.GaeBolgSignal.Result;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Model pixels. The ground is +Y, the right hand is -X, the victim is toward -Z. */
final class GaeBolgStance {
    private GaeBolgStance() {}
    static double ramp(double x,double a,double b) {
        double u=Math.clamp((x-a)/(b-a),0,1);
        return u*u*(3-2*u);
    }
    private static double hump(double x) { return 4*x*(1-x); }

    // One clock for legs, upper body, weapon, both views and the afterimage.
    static final int END=1145, CHECK=452;
    static double trail(double ms) {
        // Early fracture, then an accelerating spine whose last joint reaches the hand before extension.
        double u=Math.clamp((ms-106)/221,0,1);
        return .31*u+.69*u*u*(3-2*u);
    }

    record Frame(Result result,double age,double ms,GaeBolgMotion motion,double weight,double load,
                 double front,double rear,double rise,double heel,double hips,double ribs,double reach,
                 double brake,double recoil,double release,boolean throwing,boolean receiving) {
        double drive() { return reach; }

        // A vanilla arm is rigid. Move its socket first, then carry the elbow
        // forward while the wrist is still high, and turn the shaft last.
        boolean casting() { return throwing && !receiving && result!=Result.MISS; }
        double shoulder() { return casting()?ramp(ms,61,136)*(1-ramp(ms,255,487)):0; }
        double elbow() { return casting()?ramp(ms,79,142)*(1-ramp(ms,292,512)):0; }
        double snap() { return casting()?ramp(ms,109,LET_GO):0; }

        // Width is measured from each hip in a neutral stance. Keep the
        // trailing foot out in its own lane even when it passes the origin.
        double spread(boolean lead) {
            if(receiving)return 0;
            if(lead)return 1.44*Math.min(1,front/4.18);
            if(result==Result.MISS)return 1.44*(age<5.2?-rear/5.62:1-ramp(ms,214,440));
            return 1.44*ramp(age,.3,5.2)*(1-ramp(ms,402,549));
        }
        // Position of the supporting corner relative to the player's feet.
        Vec3 contact(boolean lead,int hand,float yaw,float scale) {
            double x=(lead?hand:-hand)*(spread(lead)-.1);
            double z=lead?2-front:-2-rear;
            return EaStance.feetOffset(new Vec3(x/16,1.501,z/16),yaw,scale);
        }

        double stored() {
            if(!throwing) return 0;
            return GaeBolgCharge.drive(GaeBolgCharge.power(age));
        }
        // Get the lance above the shoulder during the opening draw, including
        // a normal 32-tick cast. Only a very early release finishes the lift.
        double hoist() {
            double slow=ramp(age,3.5,18.5);
            return slow+(1-slow)*(result==Result.MISS?0:ramp(ms,0,82));
        }
        double brace() {
            double set=.53*ramp(age,17,30)+.47*ramp(age,124,178);
            double lock=hump(ramp(age,182,206));
            return (set+.19*lock)*(1-ramp(ms,22,140))*(1-release);
        }
        double strain() {
            double breath=.68+.19*Math.sin(age*.173)+.13*Math.sin(age*.362);
            return stored()*breath*(1-ramp(ms,28,124))*(1-release);
        }
        double lowered() { return load*(1-hoist())*(1-release); }
        double drawBack() {
            // One low sweep into the rear leg. A quick throw can interrupt it at any point.
            return hump(ramp(age,1,11))*lowered()*(1-ramp(ms,0,81));
        }
        double wind() {
            return load*(.25+.31*hoist()+.44*stored()+.15*drawBack())*(1-release);
        }
        double flourish() { return hump(ramp(age,.1,7.8))*(1-release); }
        double compression() {
            // Sink a final fraction under the loaded shaft. No elbow extension until the return spine arrives.
            double settle=result==Result.HIT?ramp(ms,35,235)*(1-ramp(ms,276,400)):0;
            return ramp(age,7,14)+.14*ramp(age,14,23)+.105*settle;
        }
        double extract() { return result==Result.HIT?hump(ramp(ms,658,1034)):0; }
        double extent() {
            if(receiving)return ramp(ms,GaeBolgRecall.TRAVEL-10,GaeBolgRecall.TRAVEL+42)*(1-ramp(ms,613,770));
            if (throwing && result!=Result.MISS)
                return ms>=LET_GO?0:ramp(age,.1,4.8);
            double fade=result==Result.HIT?ramp(ms,928,1112):ramp(ms,134,416);
            return ramp(age,.1,4.8)*(1-fade);
        }
        double flame() {
            if(receiving)return .26+.74*(1-ramp(ms,420,599));
            if(throwing)return .18+.17*load+.57*wind();
            if(result==Result.DRAW)return .30+.34*load;
            return result==Result.HIT?.52+.48*ramp(ms,221,333)-.91*ramp(ms,503,805):motion.shine();
        }
    }

    static Frame sample(Result result,double age,double ms) {
        boolean hit=result==Result.HIT,draw=result==Result.DRAW;
        double t=draw?-1:Math.max(0,ms);
        double back=hit?ramp(t,904,END):ramp(t,133,CHECK);
        double weight=ramp(age,0,4.7)*(1-back);
        double load=ramp(age,2.7,11.8);
        // The rear leg accepts the load first. The support foot does not move until the other lands.
        double rear=ramp(age,.3,5.3),lead=ramp(age,5.4,10.4);
        double push=hit?ramp(t,247,365):0;
        double follow=hit?ramp(t,368,486):0;
        double returnRear=hit?ramp(t,695,873):ramp(t,219,425);
        double returnLead=hit?ramp(t,877,1120):ramp(t,37,213);
        double hips=hit?ramp(t,282,391)*(1-ramp(t,736,973)):0;
        double chest=hit?ramp(t,331,422)*(1-ramp(t,662,931)):0;
        double reach=hit?ramp(t,368,438)*(1-ramp(t,627,832)):0;
        double brake=hit?ramp(t,423,484)*(1-ramp(t,495,651)):0;
        double recoil=draw||hit?0:hump(ramp(t,0,result==Result.WARD?228:316));
        var m=draw?GaeBolgMotion.draw(age):GaeBolgMotion.resolve(t,hit);
        return new Frame(result,age,t,m,weight,load,
                (2.48*lead+8.18*push)*(1-returnLead),(-4.37*rear+1.45*follow)*(1-returnRear),
                1.72*hump(lead)+2.36*hump(push)+1.84*hump(returnLead),
                1.15*hump(rear)+1.22*hump(follow)+.83*hump(returnRear),
                hips,chest,reach,brake,recoil,back,false,false);
    }

    static final int LET_GO=50*GaeBolgSignal.WINDUP, THROW_END=824;
    static final int PLANT=64, LAND=318;
    // An overhand throw leaves the fingers after three ticks. The unarmed follow-through
    // belongs to the original release, even if several shield contacts arrive in succession.
    static Frame overhand(Result result,double age,double ms) {
        boolean drop=result==Result.MISS;
        double t=result==Result.DRAW?-1:ms;
        double back=drop?ramp(t,105,CHECK):ramp(t,540,THROW_END);
        double foot=ramp(age,.3,5.2),probe=ramp(age,5.5,11.2),shift=ramp(age,13,19);
        // Complete the rear adjustment before the lead foot leaves the ground.
        double landing=shift>0 && shift<1?20:0;
        if(drop) {
            // A cancelled draw can also interrupt either opening footfall.
            if(foot>0 && foot<1)foot+=(1-foot)*ramp(t,0,25);
            if(probe>0 && probe<1)probe+=(1-probe)*ramp(t,0,25);
        }
        if(landing>0)shift+=(1-shift)*ramp(t,0,landing);
        double plant=drop?0:ramp(t,landing,PLANT);
        double turn=drop?0:ramp(t,14,96)*(1-ramp(t,492,735));
        double chest=drop?0:ramp(t,42,122)*(1-ramp(t,288,560));
        double hand=drop?0:ramp(t,94,LET_GO)*(1-ramp(t,305,537));
        // The back boot does not leave the ground until the weapon does. Catch
        // the weight with a real step, then gather the two feet one at a time.
        double step=drop?0:ramp(t,LET_GO,LAND);
        double retreat=drop?ramp(t,214,440):ramp(t,402,549);
        double close=drop?ramp(t,26,208):ramp(t,572,803);
        double trailing=-5.62*foot+1.43*shift;
        double drive=drop?0:ramp(t,LET_GO,241)*(1-ramp(t,266,443));
        return new Frame(result,age,t,GaeBolgMotion.draw(age),ramp(age,0,4.6)*(1-back),ramp(age,2,11),
                (4.18*probe+5.43*plant)*(1-close),(trailing+(1.14-trailing)*step)*(1-retreat),
                1.02*hump(probe)+1.33*hump(plant)+.93*hump(close)*probe,
                .80*hump(foot)+.61*hump(shift)+1.19*hump(step)+.75*hump(retreat)*foot,
                turn,chest,hand,drive,0,back,true,false);
    }

    static double ground(boolean free,double speed) {
        return free ? 1-ramp(speed,.023,.162) : 0;
    }

    static boolean pose(PlayerModel<?> m,LivingEntity p,float partial) {
        var f=GaeBolgEffects.pose(p,partial);
        if (f==null || p.isInvisible()) return false;
        boolean ride=p.isPassenger() || p.isSwimming() || p.isFallFlying();
        double speed=Math.max(p.getDeltaMovement().horizontalDistance(),p.position().subtract(p.getPosition(0)).horizontalDistance());
        SwordEffects.preserveStance(m);
        apply(m,f,p.getMainArm()==HumanoidArm.RIGHT?1:-1,ground(!ride && p.onGround(),speed),
                p.isCrouching(),ride,p.getOffhandItem().isEmpty());
        return true;
    }

    static void clothes(PlayerModel<?> m) {
        m.hat.copyFrom(m.head);
        m.jacket.copyFrom(m.body);
        m.rightPants.copyFrom(m.rightLeg);
        m.leftPants.copyFrom(m.leftLeg);
        m.rightSleeve.copyFrom(m.rightArm);
        m.leftSleeve.copyFrom(m.leftArm);
    }

    private static float mix(double a,double b,double w) { return (float)(a+(b-a)*w); }

    static void apply(PlayerModel<?> m,Frame f,int hand,double ground,boolean crouch,boolean ride,boolean free) {
        double w=f.weight,feet=w*ground,h=f.hips,b=f.ribs,d=f.reach,catching=f.brake;
        double core=w*(ride?.20:.57+.43*ground), weight=f.load;
        boolean throwing=f.throwing;
        double coil=throwing?0:f.compression(),high=f.flourish(),pull=f.extract();
        double rack=throwing?f.hoist()*weight*(1-f.release)*(1-ramp(f.ms,82,145)):0;
        double drawn=f.casting()?1-ramp(f.ms,LET_GO,302):1;
        double unweight=f.result==Result.HIT?ramp(f.ms,710,985):f.release;
        double chamber=1-unweight;
        double yaw=hand*(.20+.73*weight+.18*coil-1.91*b+.11*catching-.38*f.recoil-.34*pull);
        double pitch=.04+.22*weight+.10*coil+.21*b+.048*catching-.22*f.recoil-.25*pull;
        double roll=hand*(-.13*high+.216*coil-.44*h+.035*catching-.16*pull);
        double hips=hand*(.52*weight-.98*h);
        double withdraw=f.result==Result.HIT?ramp(f.ms,697,1065):0;
        double surge=f.result==Result.HIT?ramp(f.ms,282,391):0;
        double slide=(-3.10*weight-.52*coil)*chamber*(1-surge)
                +5.07*surge*(1-withdraw)+.28*catching-.28*f.recoil+.22*pull;
        if(throwing) {
            double low=f.lowered(),brace=f.brace();
            double rock=f.drawBack();
            // Drive from a compressed rear hip. The ribs counter-rotate while
            // the belt starts forwards. Never re-cock the torso during recovery.
            slide=(-2.48*weight-.78*brace+1.31*low+.86*rock)*(1-h)*drawn+3.96*h+.72*catching;
            pitch=.035+(-.20*weight+.91*low+.178*rock-.107*brace+.077*f.strain())*(1-b)*drawn
                    +.345*b+.18*catching;
            pitch-=(.81*b+.17*rack)*ramp(-m.head.xRot,.12,1.29);
            roll=hand*((-.14*weight-.11*low-.092*brace-.05*f.strain()+.27*rack)*(1-b)*drawn-.035*b+.112*catching);
            yaw=hand*((.18+.88*weight-.68*low+.22*brace)*(1-b)*drawn-.61*b-.135*catching);
            hips=hand*((.43*weight-.28*low+.14*brace)*(1-h)*drawn-.28*h+.38*catching);
        }
        if(f.receiving) {
            // Reach forward before contact, yield to its weight, then lower the point.
            // These are planted feet, including when the last ward was well out of reach.
            slide=1.34-1.91*catching;
            pitch=.114-.171*catching; roll=hand*(.112-.20*catching);
            yaw=hand*(-.31+.46*catching); hips=hand*(-.089+.176*catching);
        }
        float floor=crouch?24-2/.9375f:24;
        double sit=1.12*weight+.59*coil-.09*h+.39*catching+.15*f.recoil-.78*pull;
        float hipY=mix(m.leftLeg.y,floor-12+sit,feet);
        float hipZ=mix(m.leftLeg.z,-slide,feet);
        double lateral=throwing && !f.receiving?-1.28*weight*(1-h)*drawn+.75*h+.37*catching:-1.04*weight+2.29*h;
        float hipX=(float)(hand*lateral*feet);
        if(throwing && feet>0) {
            // The hip line turns before the shoulders. Limit its excursion
            // to the stance. The lead heel and rear toe remain planted.
            double wide=f.spread(true),back=f.spread(false);
            double twist=f.receiving?0:Math.min(hand*1.9*Math.sin(hips*feet),(f.front-f.rear)*.5);
            double advance=f.receiving?Math.max(0,slide*feet):Math.clamp(slide*feet,f.rear+twist,f.front-twist);
            double cross=hand*Math.clamp(hand*hipX,-back,wide);
            double socket=Math.sqrt(1.9*1.9-twist*twist);
            hipZ=mix(m.leftLeg.z,-advance,ground);
            var lead=hand>0?m.leftLeg:m.rightLeg;
            var rear=hand>0?m.rightLeg:m.leftLeg;
            rigid(lead,hand,cross+hand*socket,advance+twist,f.front,wide,f.receiving?-2:2,floor-f.rise,ground);
            rigid(rear,-hand,cross-hand*socket,advance-twist,f.rear,back,-2,floor-f.heel,ground);
            // Keep the waist seated between the two sockets instead of
            // shortening a leg to put a boot on the floor.
            hipY=(float)((lead.y+rear.y)*.5+(.20*rack+.25*b+.27*catching)*feet);
            hipX=(float)cross;
        } else if(feet>0) for (int i=0;i<2;i++) {
            int side=i==0?-1:1;
            boolean lead=side==hand;
            double stride=lead?f.front:f.rear;
            double lift=lead?f.rise:f.heel;
            var leg=side<0?m.rightLeg:m.leftLeg;
            float ax=(float)(hipX+side*1.9*Math.cos(hips*feet));
            float az=(float)(hipZ-side*1.9*Math.sin(hips*feet));
            // Fade the boot target in space before solving, never the planted boot angles.
            double tx=side*(1.9+Math.min(Math.abs(stride),4)*.392);
            plant(leg,ax,hipY,az,tx,floor-lift,-stride,ground);
        }
        float ry=mix(m.body.yRot,yaw+.75*m.head.yRot,core);
        float rx=mix(m.body.xRot,pitch+(crouch?.13:0),core);
        float rz=mix(m.body.zRot,roll,core);
        var rot=new Quaternionf().rotationZYX(rz,ry,rx);
        var neck=rot.transform(new Vector3f(0,-12,0)).add(hipX,hipY,hipZ);
        // A rider keeps the vanilla seat. Walking still allows a twist about the belt.
        float nx=mix(m.body.x,neck.x,core),ny=mix(m.body.y,neck.y,core),nz=mix(m.body.z,neck.z,core);
        m.body.setPos(nx,ny,nz); m.body.setRotation(rx,ry,rz);
        m.head.setPos(nx,ny+(crouch?(float)(1-core):0),nz);
        m.head.yRot-=(float)(yaw*.115*core);
        m.head.zRot-=(float)(roll*.38*core);
        m.head.xRot+=(float)((.16*weight-.285*b+.09*catching-.09*pull+.027*coil
                -(throwing?.26*f.lowered()+.068*rack:0))*core);
        for (int i=0;i<2;i++) {
            int side=i==0?-1:1;
            var arm=side<0?m.rightArm:m.leftArm;
            boolean active=side!=hand;
            double rollForward=active?f.shoulder():0;
            var shoulder=rot.transform(new Vector3f(5*side,(float)(2-.55*rollForward),(float)-rollForward)).add(nx,ny,nz);
            arm.setPos(mix(arm.x,shoulder.x,core),mix(arm.y,shoulder.y,core),mix(arm.z,shoulder.z,core));
            if (!active && !free) continue;
            // Keep both fists outside the chest. Lift the point only after the loaded shoulder opens.
            double x=active?-.65-.32*d-.12*f.recoil-.24*high-.47*hump(f.release):.49+.33*b;
            double y=active?.68-.22*coil-.33*d+.115*catching+.41*pull:.74-.72*weight+.74*b-.24*high;
            double z=active?-.33+1.24*weight+.32*coil-2.92*d-.18*catching+.24*f.recoil-.38*pull:
                    -.45-.74*weight+2.43*b+.37*pull;
            if (throwing) {
                double lift=f.hoist(),low=f.lowered(),brace=f.brace();
                double carry=lift*weight*(1-f.release)*drawn;
                if (active) {
                    double elbow=f.elbow(),sweep=ramp(f.ms,LET_GO,302)*(1-ramp(f.ms,355,558));
                    double relax=f.casting()?ramp(f.ms,322,580):0;
                    double lag=d*(1-ramp(f.ms,LET_GO,225));
                    x=-1.07-.08*low-.58*hump(lift)-.31*brace-.37*d+.07*lag+1.34*sweep-.13*f.drawBack()+.86*relax;
                    y=.68-2.18*carry-.59*rack-.82*hump(elbow)+.24*d+.235*lag+1.25*sweep-.22*brace+.11*f.strain()+.32*relax;
                    y-=ramp(-m.head.xRot,.25,.91)*d*(1-sweep);
                    z=.15+.98*low+.78*carry+.46*brace+.60*hump(elbow)-.65*elbow-1.49*d+.59*lag+.36*sweep+.49*f.drawBack()-.29*relax;
                } else {
                    x=.51-.29*low+.56*b; y=.60+.28*low-.76*carry+.38*rack+.89*b;
                    z=(-.56-.69*weight-.17*brace)*(1-b)*drawn+1.07*b;
                }
            }
            if(f.receiving) {
                double close=ramp(f.ms,487,687);
                x=active?-.852-.22*catching:.35;
                y=active?.084+.35*catching+.63*close:.94;
                z=active?-1.17+.44*catching+.61*close:-.12+.49*catching;
            }
            Vec3 dir=new Vec3(x*hand,y,z).normalize().yRot(f.receiving?ry:(float)(m.head.yRot*(active?.94:.60)));
            if(throwing && !f.receiving && active && w>.01) {
                // Measured across the turned face, not in world X. Constrain only the elbow
                // direction. Both ends of the arm remain attached even at a steep look angle.
                var out=new Vec3(-hand,0,0).yRot(m.head.yRot);
                double gap=out.x*(arm.x-m.head.x)+out.z*(arm.z-m.head.z);
                double upTurn=ramp(-m.head.xRot,.16,.74);
                double lane=8.24+1.56*ramp(f.ms,53,98)+.99*upTurn;
                double min=Math.clamp((lane-gap)/9.5,0,.97);
                double dot=dir.dot(out);
                if(dot<min) {
                    double blend=ramp(f.age,3,8)*(1-ramp(f.ms,107+43*upTurn,179+29*upTurn));
                    var tangent=dir.subtract(out.scale(dot)).normalize();
                    dir=dir.lerp(out.scale(min).add(tangent.scale(Math.sqrt(1-min*min))),blend).normalize();
                }
            }
            var q=new Quaternionf().rotationTo(0,1,0,(float)dir.x,(float)dir.y,(float)dir.z);
            q.rotateY((float)(hand*(active?.28-.62*d:.16-.34*b)));
            var base=new Quaternionf().rotationZYX(arm.zRot,arm.yRot,arm.xRot);
            var a=base.slerp(q,(float)w).getEulerAnglesZYX(new Vector3f());
            arm.setRotation(a.x,a.y,a.z);
        }
        clothes(m);
    }

    // The contact is the inside corner of a 4 x 12 x 4 rigid leg. In model
    // order, rotate (-side*2,12,edge) about X, then Z. Solve the two arcs
    // against the fixed contact, leaving the vertical component for the hip.
    private static void rigid(ModelPart leg,int side,double x,double forward,double stride,
                              double spread,double edge,double floor,double ground) {
        double dz=stride-edge-forward;
        double dx=side*(spread-.1)-x;
        double vertical=Math.sqrt(148-dz*dz);
        double height=Math.sqrt(152-dz*dz-dx*dx);
        double pitch=-Math.atan2(dz,vertical)-Math.atan2(edge,12);
        double roll=Math.atan2(-2*side,vertical)-Math.atan2(dx,height);
        leg.setPos(mix(leg.x,x,ground),mix(leg.y,floor-height,ground),mix(leg.z,-forward,ground));
        leg.setRotation(mix(leg.xRot,pitch,ground),mix(leg.yRot,0,ground),mix(leg.zRot,roll,ground));
        leg.yScale=1;
    }

    // Solve against the lowest boot corner, including both pitch and lateral lean.
    private static void plant(ModelPart leg,float x,float y,float z,double tx,double floor,double tz,double w) {
        double dx=tx-x,dz=tz-z,dy=floor-y;
        for (int i=0;i<6;i++) {
            double reach=Math.sqrt(dx*dx+dy*dy+dz*dz),roll=Math.atan2(-dx,dy);
            dy=floor-y-2*(Math.abs(Math.sin(roll))+Math.cos(roll)*Math.abs(dz)/reach);
        }
        double reach=Math.sqrt(dx*dx+dy*dy+dz*dz);
        leg.setPos(x,y,z);
        leg.xRot=mix(leg.xRot,Math.asin(dz/reach),w);
        leg.yRot=mix(leg.yRot,0,w);
        leg.zRot=mix(leg.zRot,Math.atan2(-dx,dy),w);
        leg.yScale=mix(leg.yScale,reach/12,w);
    }
}
