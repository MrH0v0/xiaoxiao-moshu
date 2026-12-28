package dev.cleavetime.client;

import dev.cleavetime.rhongo.LanceMove;
import dev.cleavetime.rhongo.RhongoSignal;
import dev.cleavetime.rhongo.Rhongomyniad;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Fixed game-tick keys. A planted step changes the rendered skeleton only, never reach or movement. */
record RhongoStance(double drive, double transfer, double plant, double lift, double side, double yaw, double tilt,
                    double form, double raise, double release, double flare, int rings, double stepSide, double sweep,
                    double vertical, double hoist, double brace, double turnLead, double plane) {
    static double ease(double t) {
        t=Math.clamp(t,0,1);
        return t*t*(3-2*t);
    }
    static double pulse(double age,double beat,double in,double hold,double out) {
        return ease((age-beat+in)/in)*(1-ease((age-beat-hold)/out));
    }
    double power() { return Math.max(Math.max(raise,release),Math.max(1-form,Math.max(0,drive))); }

    // Invocation and manifestation are independent presses. The first turns the
    // projection into a real lance. The second points the storm at a target.
    static double ritual(double age) {
        if (age<=14) return age*8.32/14;
        if (age<=30) return 8.32+(age-14)*9.18/16;
        return 17.5+(age-30)*6.5/(Rhongomyniad.AIM-30);
    }

    static double birth(double age) {
        double t=age-Rhongomyniad.REVEAL;
        return 4.18+t*(t<0?.279:t<20?.241:.241+.002*(t-20));
    }

    static RhongoStance read(LivingEntity p,float partial) {
        var level=p.level();
        var s=RhongoSignal.get(level,p.getId());
        var motion=RhongoSignal.motion(level,p.getId());
        double now=level.getGameTime()+(double)partial;
        boolean mounted=p.getVehicle()!=null;
        int hand=p.getMainArm()==HumanoidArm.RIGHT?1:-1;
        double drive=0,transfer=0,plant=0,lift=0,side=0,raise=0,release=0,form=1,flare=0;
        int rings=s==null ? 0 : s.rings();
        double stepSide=0,sweep=0,vertical=0,hoist=0,brace=0,turnLead=0,plane=0;
        double idle=mounted && s!=null && s.couched()?-.16:.48+.025*Math.sin(now*.11);
        double tilt=idle, yaw=.16*hand;
        if (motion!=null) {
            var m=motion.move();
            double age=now-motion.strikeAt();
            boolean tail=m==LanceMove.LEFT || m==LanceMove.RIGHT;
            boolean charge=m==LanceMove.CHARGE;
            boolean jab=m==LanceMove.CHASE;
            int last=m.last();
            if (s!=null && s.contact()!=null && s.sequence()==motion.sequence()
                    && (s.contact().blocked() || charge)) last=m.tick(s.contact().beat());
            if (m==LanceMove.EXTRA) {
                boolean stopped=last<m.last() || s!=null && s.contact()!=null && s.contact().blocked();
                // Follow the first arc with the boot, pivot out of the rising cut, then load the rear leg.
                double t=stopped?Math.min(age,last):age;
                double settle=stopped?ease((age-last-.45)/6):ease((age-last-5)/7);
                double weight=1-settle;
                var cut=new RhongoFlourish(t);
                double check=stopped?pulse(age,last+1.65,1.65,.15,3.6):0;
                // Draw back onto one foot, settle, then plant before the final thrust.
                double gather=ease((t-m.tick(3)-2.6)/3.7);
                double launch=ease((t-m.tick(4)+2.85)/2.32);
                double step=ease((t-.22)/(m.tick(0)-.64));
                double cross=ease((t-m.tick(0)-1.36)/3.73);
                double jabStep=ease((t-m.tick(1)-1.86)/2.42);
                double pivot=ease((t-m.tick(2)-1.1)/4.1);
                plant=step*(.77-.29*cross+.49*jabStep-.21*pivot-.43*gather+.67*launch)*weight;
                lift=(Math.sin(Math.PI*step)+.98*Math.sin(Math.PI*cross)+.72*Math.sin(Math.PI*jabStep)
                        +1.08*Math.sin(Math.PI*pivot)+.89*Math.sin(Math.PI*gather)+.97*Math.sin(Math.PI*launch))
                        *weight+.77*Math.sin(Math.PI*settle);
                stepSide=(.48*step-1.03*cross+.54*jabStep-.41*pivot+.42*gather)*weight;
                drive=cut.force()*weight-1.12*check;
                var lead=new RhongoFlourish(Math.min(t+.49,stopped?last:last+11));
                transfer=lead.force()*weight-.72*check;
                turnLead=cut.shoulder();
                plane=cut.plane();
                side=cut.side()*weight;
                sweep=weight*ease(t/1.67)*(1-ease((t-m.tick(3)-3.1)/3.85));
                double orient=weight*ease(t/1.7)*(1-ease((t-last-5)/6));
                tilt=idle+(cut.elevation()-idle)*orient+.28*check;
                yaw=.16*hand+(cut.yaw()-.16*hand)*orient;
            } else {
                double recover=ease((age-last-1.1)/7.5);
                double set=ease(age/(m.tick(0)*.78));
                double step=ease((age-.24)/(m.tick(0)-.62));
                double retreat=ease((age-last-3)/6);
                plant=step*(1-retreat);
                lift=Math.sin(Math.PI*step)+.76*Math.sin(Math.PI*retreat);
                if (tail) lift+=.50*pulse(age,3.93,1.04,0,.97);
                double coil=pulse(age,m.tick(0)*.49,m.tick(0)*.49,.13,m.tick(0)*.44);
                double impact=0, turn=0;
                for (int i=0;i<m.count() && m.tick(i)<=last;i++) {
                    boolean flurry=jab && m.tick(i)<last;
                    double hit=pulse(age,m.tick(i),flurry?1.14:1.58,flurry?.13:.87,flurry?.98:4.85);
                    double force=flurry?.54:m==LanceMove.HEAVY?1.12:.93;
                    if (tail && i==0) {
                        hit=pulse(age,2,1.76,.35,1.89);
                        force=.19;
                    }
                    impact=Math.max(impact,force*hit);
                    // Hips lead the hand. The same wind-up cannot instantly swing the shoulders and the boot.
                    transfer=Math.max(transfer,force*pulse(age+.34,m.tick(i),flurry?1.27:1.85,
                            flurry?.13:1.25,flurry?1.08:5.20));
                    turn+=Math.toRadians(m.yaw(i))*(tail && i==0?1.49:-1)*hit;
                    if (flurry) coil+=.38*pulse(age,m.tick(i)+1.04,.83,0,.90);
                }
                if (charge) impact=ease(age)*(1-recover);
                drive=impact-coil*.9;
                transfer=charge?drive:transfer-.76*coil;
                if (s!=null && s.contact()!=null && s.contact().blocked()) {
                    double bounce=pulse(age,last+1.6,1.6,.18,3.4);
                    drive-=.86*bounce;
                    transfer-=.55*bounce;
                }
                side=tail?(m==LanceMove.LEFT?-1:1)*pulse(age,2,2,.88,2.24):0;
                double active=set*(1-recover);
                tilt=idle+((mounted?-.14:.02)-idle)*active+.19*coil-.14*Math.abs(side);
                if (tail) tilt+=.23*pulse(age,5.9,1.1,.28,2.6);
                yaw=hand*(.16-.24*active+.22*coil)+turn;
                stepSide=side;
            }
        }
        if (s!=null) {
            double age=now-s.started();
            switch(s.phase()) {
                case PROJECT -> {
                    double offer=pulse(age,5,5,4.6,8.4);
                    double take=pulse(age,13.1,3.47,.18,4.72);
                    form=.014+.986*ease((age-4.5)/8.4);
                    tilt=idle*(1-offer)+.092*offer+.058*take;
                    yaw=hand*(.16-.775*offer+.164*take);
                    drive=.456*offer-.36*take;
                    transfer=.42*offer-.27*take;
                    plant=.37*pulse(age,6.4,6.4,4.1,7.5);
                    lift=.32*Math.sin(Math.PI*ease(age/6.2));
                }
                case MANIFEST, REPLANT, TAKE -> {
                    age=s.plantAge(now);
                    double stamp=age-Rhongomyniad.STAMP, dawn=age-Rhongomyniad.REVEAL;
                    double pound=ease((stamp+2.9)/2.9);
                    double relax=ease((dawn+5)/12);
                    double wake=pulse(dawn,1.5,1.5,.19,5.21);
                    double braceHit=pulse(stamp,.41,.89,.11,2.81);
                    vertical=ease(age/9.7)*(1-relax);
                    hoist=.38*(1-pound)-.061*braceHit-.037*wake;
                    // At STAMP the server transfers the entire lance to a fixed world socket.
                    // The right fist uncurls and falls away. No second lift on target selection.
                    drive=vertical*(-.28+.49*pound+.18*braceHit-.34*wake);
                    transfer=vertical*(-.36+.54*pound-.35*wake);
                    plant=.91*ease((age-3.1)/8.3)*(1-relax);
                    lift=Math.sin(Math.PI*ease((age-3.1)/8.3));
                    tilt=idle*(1-vertical);
                }
                case AIM, LOCK -> {
                    raise=s.phase()==RhongoSignal.Phase.LOCK?1:ease(age/Rhongomyniad.AIM);
                    plant=.75*raise;
                    drive=-.56*raise;
                    transfer=-.65*raise;
                    tilt=idle+(.14-idle)*raise;
                    yaw=hand*(.16-.11*raise);
                    if (s.unsealed()) {
                        drive=.17*raise;
                        transfer=-.13*raise;
                        plant=.38*raise;
                        tilt=idle;
                        yaw=hand*.16;
                    } else {
                        // Low cross guard, luminous point across the body, then raise the
                        // whole lance and the two wrists into the centre of the spiral.
                        double u=s.phase()==RhongoSignal.Phase.LOCK?Rhongomyniad.AIM:age;
                        double low=ease(u/11), high=ease((u-15)/17);
                        raise=high;
                        plant=.9*low;
                        brace=low;
                        drive=-.19*low-.48*high;
                        transfer=-.22*low-.55*high;
                        tilt=idle+(.173-idle)*low+1.307*high;
                        yaw=hand*(.16-1.402*low+1.287*high);
                    }
                }
                case FALL -> {
                    // Released effects travel independently. A newly accepted stroke owns the body.
                    if (motion!=null || s.hasFollowup()) break;
                    rings=s.spent();
                    double drop=ease((age-1.5)/(Rhongomyniad.PIVOT-1.5));
                    double fire=ease((age-Rhongomyniad.FIRE+2.1)/2.1);
                    double recoil=pulse(age,Rhongomyniad.FIRE+1.4,1.43,.3,5.1);
                    raise=1-drop;
                    release=drop;
                    plant=.9+.1*drop;
                    lift=.65*Math.sin(Math.PI*drop);
                    tilt=1.48-1.54*drop+.12*recoil;
                    yaw=hand*(.045-.065*drop);
                    drive=-.67+.91*drop+.76*fire-.4*recoil;
                    transfer=-.77+1.23*drop+.54*fire;
                    brace=1-ease((age-12)/7);
                    if (s.noble()) {
                        raise=brace=vertical=hoist=lift=0;
                        release=pulse(age,5.5,5.5,1.5,9);
                        plant=.38*(1-ease(age/13));
                        drive=.37*release;
                        transfer=.38*release;
                        yaw=hand*.16;
                        tilt=idle;
                    }
                }
                case FLASH -> {
                    if (s.noble() && !s.hasFollowup() && motion==null)
                        form=.017+.983*ease((age-RhongoSeal.RECOVER)/13.);
                    if (!s.noble() && !s.hasFollowup() && motion==null && s.launchOffset()!=null && age<9) {
                        release=1-ease((age-.88)/7.26);
                        plant=1-ease((age-1.17)/7.48);
                        lift=.62*Math.sin(Math.PI*plant);
                        transfer=1-ease((age-.62)/6.36);
                        drive=release-.29*pulse(age,3.62,2.04,0,4.57);
                        yaw=hand*(.16-.18*release);
                        tilt=idle-(idle+.06)*release;
                    }
                }
                default -> { }
            }
            // A manual release takes payment at commit. Carry the gold to impact, then bleed it into the pillar.
            if (s.unsealed()) {
                // At 13 the catches turn gold and the core stays visible.
                // Both the recovered lance and the anchored one retain the full braid.
                flare=s.manifested() ? 1 : .294;
                if (s.phase()==RhongoSignal.Phase.MANIFEST)
                    flare+=.706*ease((age-Rhongomyniad.REVEAL+.16)/.42);
                if (s.phase()==RhongoSignal.Phase.PROJECT) flare*=form;
            }
            else if (s.noble() && !s.hasFollowup()) {
                if (s.phase()==RhongoSignal.Phase.FALL) flare=1;
                else flare=1-ease(age/5);
            }
        }
        // Until the arm hands the shaft back, the blade must turn around
        // the same shoulder as the fist even with left-handed controls.
        if (vertical>0 && p.getOffhandItem().isEmpty()) yaw=Math.abs(yaw);
        return new RhongoStance(drive,transfer,plant,lift,side,yaw,tilt,form,raise,release,flare,rings,stepSide,sweep,vertical,hoist,brace,turnLead,plane);
    }

    // The ceremonial gesture uses the right hand. Leave a genuinely occupied offhand alone.
    HumanoidArm castArm(LivingEntity p) {
        return vertical>0 && p.getOffhandItem().isEmpty()?HumanoidArm.RIGHT:p.getMainArm();
    }

    /** Rotate about the waist, then carry the shoulders and the neck with the chest. */
    void apply(PlayerModel<?> m,LivingEntity p,float partial) {
        int hand=castArm(p)==HumanoidArm.RIGHT?1:-1;
        boolean riding=p.getVehicle()!=null;
        boolean clasping=!p.isVisuallySwimming() && !p.isSleeping() && (vertical>0 || brace>0);
        boolean upright=!p.isCrouching() && !p.isVisuallySwimming() && !p.isSleeping();
        if (clasping || release>0 && !p.isVisuallySwimming() && !p.isSleeping()) {
            // Lift the chin clear of the raised guard. Only the model moves; the camera,
            // server aim and committed shot continue to follow the player's own ray.
            double bend=ease(vertical/.24);
            double guard=ease(brace/.54);
            m.head.xRot+=(-.066-m.head.xRot)*bend;
            m.head.yRot*=1-.88*bend;
            m.head.xRot+=(-.036-.149*raise-m.head.xRot)*guard;
            m.head.yRot*=1-.89*guard;
            // The player may already be looking elsewhere after committing the
            // strike. Keep the jaw inside the shoulder line through the recoil.
            double recoil=ease(release/.37);
            m.head.xRot+=(-.04-m.head.xRot)*recoil;
            m.head.yRot*=1-.96*recoil;
            m.hat.copyFrom(m.head);
        }
        double forward=Math.max(0,drive), back=Math.max(0,-drive);
        double weight=Math.max(plant,Math.max(lift,Math.max(raise,Math.abs(drive))));
        if (upright) {
            double turn=hand*(.22+.60*back-.97*forward-.28*raise)+side*.69-yaw*.32;
            // Chase the arc with the shoulder. A thrust's counter-rotation would pull the haft through the cheek.
            turn+=sweep*(turnLead-.12*hand*forward-turn);
            double pitch=(riding?.18:.04)+(riding?.49:.38)*forward-.18*back-.26*raise;
            pitch+=sweep*(.10-.26*plane+.09*forward);
            double hipZ=riding?0:-2.85*Math.max(0,transfer)+1.85*Math.max(0,-transfer)+.48*raise;
            double hipX=riding?0:-2.25*side;
            if (vertical>0) {
                turn+=(-hand*(.305-.68*hoist)-turn)*vertical;
                pitch+=(.174-.76*hoist-pitch)*vertical;
                hipZ+=((riding?0:-.12+4.5*hoist)-hipZ)*vertical;
            }
            if (brace>0) {
                // Square the shoulders under the rising guard. Turning the rear
                // shoulder a full radian here folds the cage through the face.
                turn+=(hand*(.27-.395*raise+.19*release)-turn)*brace;
                pitch+=(-.156-pitch)*brace;
            }
            double hipY=12;
            if (!riding && p.onGround()) {
                double gait=Math.clamp(p.walkAnimation.speed(partial),0,1);
                double stance=plant*(1-.42*gait);
                // Keep the trailing boot fixed while the lead boot steps into the sweep.
                double cross=stepSide*hand;
                double right=leg(m.rightLeg,1,hand,hipX,hipZ,stance,lift,stepSide,cross,gait,weight);
                double left=leg(m.leftLeg,-1,hand,hipX,hipZ,stance,lift,stepSide,cross,gait,weight);
                hipY=(right+left)*.5;
                m.rightPants.copyFrom(m.rightLeg);
                m.leftPants.copyFrom(m.leftLeg);
            }
            double sin=Math.sin(turn),cos=Math.cos(turn),drop=Math.sin(pitch);
            m.body.xRot=(float)pitch;
            m.body.yRot=(float)turn;
            m.body.x=(float)(hipX-12*drop*sin);
            m.body.y=(float)(hipY-12*Math.cos(pitch));
            m.body.z=(float)(hipZ-12*drop*cos);
            m.head.x=m.body.x;
            m.head.y=m.body.y;
            m.head.z=m.body.z;
            m.head.zRot+=(float)(side*.13-hand*.095*forward);
            m.hat.copyFrom(m.head);
            m.jacket.copyFrom(m.body);
            shoulder(m.rightArm,m.body,sin,cos,drop);
            shoulder(m.leftArm,m.body,sin,cos,drop);
        }
        var arm=hand>0?m.rightArm:m.leftArm;
        double hook=side*side;
        arm.xRot=(float)(m.head.xRot*.68-1.06-.53*forward+.68*back-.49*raise-.035*release-.69*hook+.23*sweep);
        arm.yRot=(float)(m.head.yRot*.77+hand*(.12+.31*forward+.16*back+.24*raise)+yaw*.56+side*1.69);
        arm.xRot+=(float)(sweep*(m.head.xRot*.62-1.19-.66*plane-.24*forward+.27*back-arm.xRot));
        arm.yRot+=(float)(sweep*(m.head.yRot*.77+hand*.405+.94*yaw-.31*side-arm.yRot));
        arm.zRot=(float)(hand*(.13+.44*back+.16*raise)-.05*side);
        if (p.getOffhandItem().isEmpty() && upright) {
            var free=hand>0?m.leftArm:m.rightArm;
            free.xRot=(float)((riding?-1.05:-.47)+.97*forward-.86*back-.44*raise);
            free.yRot=(float)(hand*(.44*back+.23*raise)-.45*side);
            free.zRot=(float)(-hand*(.18+.66*forward+.33*raise)+side*.36);
            free.xRot+=sweep*(.62*plane-.43*hand*turnLead);
            free.zRot-=sweep*hand*(.32+.31*Math.abs(plane));
        }
        // The opened cage sweeps a wider arc. Let the shoulder take the
        // weight on a high cross-body look instead of folding across the jaw.
        double highGuard=ease((-m.head.xRot-.21)/.39)*ease((Math.abs(m.head.yRot)-.28)/.4)
                *(1-ease((Math.abs(drive)+brace+sweep+release)/.51))*ease(flare/.26);
        arm.yRot-=(float)(m.head.yRot*.84*highGuard);
        arm.xRot+=(float)(.31*highGuard);
        if (clasping) {
            var free=hand>0?m.leftArm:m.rightArm;
            boolean empty=p.getOffhandItem().isEmpty();
            if (vertical>0) {
                // The spear is point-down. The other arm hangs free, even at the instant of contact.
                // Crouching leaves the vanilla neck forward. Raise the fist less and carry
                // the broad base of the blade a little farther out so the cheek stays clear.
                boolean low=p.isCrouching();
                arm.z-=(low?4.28:2.98)*vertical;
                Vec3 shoulder=shoulderOf(arm);
                double palm=low?0:ease(vertical/.48)*(1-ease((form-.014)/.52));
                double y=.048-hoist*(low?.49:1);
                y+=(.16-y)*palm;
                double drop=y-shoulder.y;
                double reach=Math.sqrt(Math.max(.001,WRIST*WRIST-drop*drop));
                // Carry the hilt around the outside shoulder on the turn, then pull
                // the fist back into line to drive the point through the floor.
                double line=(low?.44:.292)+.36*Math.sin(vertical*Math.PI);
                if(!low)line-=.199*ease((vertical-.847)/.153)*(1-ease((hoist-.103)/.19));
                line+=(.061-line)*palm;
                double dx=Math.clamp(-hand*line-shoulder.x,-.84*reach,.84*reach);
                double reachIn=vertical+(1-vertical)*palm;
                point(arm,shoulder,shoulder.add(dx,drop,-Math.sqrt(reach*reach-dx*dx)),reachIn);
                if (empty) {
                    free.xRot+=(-.042+.24*hoist-free.xRot)*reachIn;
                    free.yRot*=1-reachIn;
                    free.zRot+=(-hand*(.083+.093*hoist)-free.zRot)*reachIn;
                }
            } else brace(m,arm,free,empty);
        }
        var signal=RhongoSignal.get(p.level(),p.getId());
        if (RhongoSeal.freeHand(signal,RhongoSignal.motion(p.level(),p.getId()),p.level().getGameTime()+partial)) {
            var fist=m.rightArm;
            if (p.getMainArm()==HumanoidArm.LEFT && !p.getOffhandItem().isEmpty()) fist=m.leftArm;
            var off=fist==m.rightArm?m.leftArm:m.rightArm;
            // Directly solve for the fixed contact during the short hand-over.
            // Looking around afterwards neither rotates the socket nor drags the arm.
            double open=RhongoSeal.open(signal,p.level().getGameTime()+partial);
            double command=signal.phase()==RhongoSignal.Phase.AIM || signal.phase()==RhongoSignal.Phase.LOCK
                    ? raise : release;
            fist.xRot=(float)(-.073-command*1.23);
            fist.yRot=(float)(.14*command);
            fist.zRot=(float)(.103+.25*command);
            if(open<1) {
                float yawBody=(float)Math.toRadians(net.minecraft.util.Mth.rotLerp(partial,p.yBodyRotO,p.yBodyRot));
                var v=signal.socket().subtract(p.getPosition(partial)).yRot(yawBody).scale(1/(.9375*p.getScale()));
                point(fist,shoulderOf(fist),new Vec3(v.x,1.5-Rhongomyniad.HANDLE/.9375-v.y,-v.z),1-open);
            }
            if(p.getOffhandItem().isEmpty()) {
                off.xRot=-.042f; off.yRot=0; off.zRot=-.083f;
            }
        }
        m.rightSleeve.copyFrom(m.rightArm);
        m.leftSleeve.copyFrom(m.leftArm);
    }

    private static final double WRIST=9.5/16.;
    private static Vec3 shoulderOf(ModelPart arm) {
        return new Vec3(arm.x,arm.y,arm.z).scale(.0625);
    }

    // Only the low, forward discharge is held in both hands.
    private void brace(PlayerModel<?> model,ModelPart main,ModelPart free,boolean empty) {
        // Both wrists reach forward before the guard crosses the chin.
        // Protract the shoulder pivots together, keeping the arm length fixed.
        double high=ease(raise/.49);
        float extend=(float)((1.18*high+Math.max(0,-model.head.z))*brace);
        main.z-=extend;
        if(empty) free.z-=extend;
        // Solve against the same grip line with a shield equipped. Its real
        // arm remains free and never inherits the support pose.
        Vec3 a=shoulderOf(main),b=shoulderOf(free).add(0,0,empty?0:-extend/16.);
        Vec3 mid=a.lerp(b,.5);
        Vec3 f=new Vec3(0,0,-1).xRot(-model.head.xRot).yRot(model.head.yRot);
        Vec3 right=new Vec3(-1,0,0).yRot(model.head.yRot);
        Vec3 space=axis(right,right.cross(f),f).scale(.307);
        Vec3 normal=b.subtract(a).subtract(space), perpendicular=normal.normalize();
        Vec3 reach=f.lerp(new Vec3(0,0,-1),high).add(0,.61-1.19*ease((tilt-.05)/1.25),0);
        reach=reach.subtract(perpendicular.scale(perpendicular.dot(reach))).normalize();
        Vec3 grip=mid.add(reach.scale(Math.sqrt(Math.max(.012,WRIST*WRIST-normal.lengthSqr()*.25))))
                .subtract(space.scale(.5));
        point(main,a,grip,brace);
        if (empty) point(free,b,grip.add(space),brace);
    }

    private static void point(ModelPart arm,Vec3 from,Vec3 to,double weight) {
        Vec3 d=to.subtract(from).normalize();
        double turn=Math.atan2(-d.x,-d.z)-arm.yRot;
        arm.xRot+=(float)((-Math.acos(Math.clamp(d.y,-1,1))-arm.xRot)*weight);
        arm.yRot+=(float)(Math.atan2(Math.sin(turn),Math.cos(turn))*weight);
        arm.zRot*=(float)(1-weight);
    }

    Vec3 axis(Vec3 right,Vec3 up,Vec3 forward) {
        var ray=forward.scale(Math.cos(yaw)).add(right.scale(Math.sin(yaw)))
                .scale(Math.cos(tilt)).add(up.scale(Math.sin(tilt)));
        // Raising the direct lance is a world-vertical action even when targeting the ground.
        // Both the supporting wrist and the weapon use this basis before the forward pivot.
        return brace>0 && raise>0 ? ray.lerp(new Vec3(0,-1,0),brace*raise).normalize() : ray;
    }

    private static void shoulder(ModelPart arm,ModelPart chest,double sin,double cos,double drop) {
        double x=arm.x;
        arm.x=(float)(chest.x+x*cos+2*drop*sin);
        arm.y=(float)(chest.y+2*Math.cos(chest.xRot));
        arm.z=(float)(chest.z-x*sin+2*drop*cos);
    }

    private static final double REAR_Z=3.64, SPREAD=.76;

    /** Same rear boot centre as leg(), rotated by the torso's world basis rather than the view. */
    static Vec3 pushOff(LivingEntity p,float partial) {
        if (p.getVehicle()!=null || !p.onGround() || p.isCrouching() || p.isVisuallySwimming()) return null;
        double guard=1-Math.clamp(p.walkAnimation.speed(partial),0,1);
        int hand=p.getMainArm()==HumanoidArm.RIGHT?1:-1;
        float yaw=(float)Math.toRadians(net.minecraft.util.Mth.rotLerp(partial,p.yBodyRotO,p.yBodyRot));
        var offset=new Vec3(hand*(1.9+SPREAD*guard),0,-REAR_Z*guard).yRot(-yaw);
        return p.getPosition(partial).add(offset.scale(p.getScale()*.9375/16.));
    }

    private static double leg(ModelPart leg,int foot,int hand,double x,double z,double stride,
                              double lift,double side,double cross,double gait,double weight) {
        boolean front=foot==hand;
        double guard=1-gait;
        double step=front?guard*1.64+stride*6.25:-guard*REAR_Z;
        double dx=-foot*(guard*SPREAD+(front?.55*stride:0))-x-(front?side*4.45*stride:0);
        double dz=-step-z+(front?1:0)*cross*1.35;
        double rise=front?2.05*lift:0;
        double length=Math.sqrt(Math.max(1,144-dx*dx-dz*dz));
        // Keep the lower corner of each rigid boot on the floor, including at maximum extension.
        double roll=-Math.atan2(dx,length),slope=Math.asin(dz/12);
        double hip=24-length-rise-2*(Math.abs(Math.sin(roll))+Math.abs(Math.cos(roll)*Math.sin(slope)));
        leg.x+=x;
        leg.y=(float)hip;
        leg.z+=z;
        leg.xRot=(float)(leg.xRot*(1-weight*(1-.44*gait))+slope);
        leg.zRot=(float)roll;
        return hip;
    }
}
