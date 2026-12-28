package dev.cleavetime.client;

import dev.cleavetime.sword.SwordCut;
import dev.cleavetime.sword.SwordForm;
import java.util.List;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Matrix4f;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class SwordMotionTests {
    @GameTest(template="arena", batch="cleavetime_swords")
    public static void surgeFollowsStrikeAndDetaches(GameTestHelper test) {
        Vec3 aim=new Vec3(0,0,1),side=new Vec3(-1,0,0);
        var split=SwordSurge.wave(true,SwordCut.Move.FINISH);
        var sweep=SwordSurge.wave(true,SwordCut.Move.HEAVY);
        test.assertTrue(split.span(side,aim).y>.99 && sweep.span(side,aim).dot(side)>.96,"Cut planes swapped");
        test.assertTrue(SwordSurge.wave(true,SwordCut.Move.BACK)==null,"Guard fired a wave");
        for(boolean dark:new boolean[]{true,false})for(var move:SwordCut.Move.values()) {
            var wave=SwordSurge.wave(dark,move);
            if(wave==null)continue;
            Vec3 span=wave.span(side,aim);
            test.assertTrue(wave.power(-.01)==0 && wave.power(0)==1 && wave.power(wave.life())==0,"Bad release window");
            test.assertTrue(wave.ray(aim,span,0).distanceTo(aim)<1e-6 &&
                    wave.ray(aim,span,1).dot(span)>0 && wave.ray(aim,span,-1).dot(span)<0,"Wave crossed itself");
            for(double age=0;age<wave.life();age+=.125)
                test.assertTrue(wave.radius(age)<=wave.radius(age+.125) && wave.radius(age)<=wave.reach(),"Wave reversed");
            test.assertTrue(wave.radius(1)>wave.radius(0)+1 && wave.radius(wave.life())==wave.reach(),"Release stuck");
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void plantBeforeImpactAndFollowThrough(GameTestHelper test) {
        var heavy=new SwordCut.Stroke(SwordCut.Move.FINISH,4);
        var raised=SwordFootwork.sample(true,heavy.at(1.8));
        var strike=SwordFootwork.sample(true,heavy);
        var down=SwordFootwork.sample(true,heavy.at(6));
        test.assertTrue(raised.lift()>1.6 && raised.hip()<0 && raised.lean()<0,"Missing rear load");
        test.assertTrue(strike.lift()==0 && strike.lead()>7 && strike.hip()>1.5,"Missing driving step");
        test.assertTrue(down.lead()==strike.lead() && down.rear()==strike.rear()
                && down.lean()>strike.lean() && down.drop()>strike.drop(),"Feet slid during follow-through");
        test.assertTrue(SwordFootwork.sample(false,heavy).hip()>strike.hip(),"Thrust lost its reach");
        var sweep=new SwordCut.Stroke(SwordCut.Move.HEAVY,5);
        test.assertTrue(SwordFootwork.sample(true,sweep.at(2)).twist()>.5
                && SwordFootwork.sample(true,sweep.at(7)).twist()<-.5,"No counter-rotation in crouch");
        var basis=new SwordplayMotion.Basis(Vec3.ZERO,new Vec3(1,0,0),new Vec3(0,1,0),new Vec3(0,0,1),1,false);
        var contact=basis.pose(true,heavy);
        test.assertTrue(contact.tip().distanceTo(basis.pose(true,heavy.at(4.5)).tip())<.001
                && basis.pose(true,heavy.at(6.5)).tip().y<.28,"Sword did not check then drive down");
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void returnGuardKeepsTheReticleClear(GameTestHelper test) {
        Vec3 up=new Vec3(0,1,0),forward=new Vec3(0,0,1);
        for(int sign:new int[]{-1,1}) {
            var side=new Vec3(sign,0,0);
            var eyes=new SwordplayMotion.Basis(Vec3.ZERO,side,up,forward,1,true);
            for(double t=5;t<=17;t+=.25) {
                var pose=eyes.pose(true,new SwordCut.Stroke(SwordCut.Move.OPEN,t));
                for(boolean upper:List.of(false,true)) {
                    var center=pose.hand(upper,side).add(side.scale((upper?1:-1)*SwordArms.INNER_FACE));
                    test.assertTrue(Math.hypot(center.x,center.y)>.25,"Forearm obscures reticle at "+t);
                }
            }
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void chainInheritsLastGuard(GameTestHelper test) {
        for(boolean eyes:List.of(false,true))for(boolean dark:List.of(false,true)) {
            var basis=new SwordplayMotion.Basis(Vec3.ZERO,new Vec3(1,0,0),new Vec3(0,1,0),new Vec3(0,0,1),1,eyes);
            for(var prior:List.of(SwordCut.Move.OPEN,SwordCut.Move.RETURN)) {
                var next=prior==SwordCut.Move.OPEN?SwordCut.Move.RETURN:SwordCut.Move.FINISH;
                for(int tick:new int[]{prior.recovery,16,20}) {
                    var prev=new SwordCut.Stroke(prior,tick);
                    var start=new SwordCut.Stroke(next,0,prev);
                    if(tick<=16)test.assertTrue(SwordplayMotion.weight(prev)==1,"Dropped to idle before link");
                    test.assertTrue(SwordplayMotion.weight(start)==SwordplayMotion.weight(prev)
                            && basis.pose(dark,start).tip().distanceTo(basis.pose(dark,prev).tip())<1e-5
                            && SwordFootwork.sample(dark,start).equals(SwordFootwork.sample(dark,prev)),
                            "Discontinuity at "+next+" tick "+tick);
                    test.assertTrue(SwordplayMotion.weight(start.at(next.impact))==1,"Link lost contact");
                }
            }
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void edgeLeadsTheCutAndReturnsUpright(GameTestHelper test) {
        Vec3 up=new Vec3(0,1,0),forward=new Vec3(0,0,1);
        for(boolean eyes:List.of(false,true))for(int sign:new int[]{-1,1}) {
            var side=new Vec3(sign,0,0);
            var basis=new SwordplayMotion.Basis(Vec3.ZERO,side,up,forward,1,eyes);
            // Mirrored handheld.json rotations after applying the item's arm transform.
            var matrix=new Matrix4f();
            if(!eyes)matrix.rotateX((float)-Math.PI/2).rotateY((float)Math.PI);
            matrix.rotateY((float)-Math.PI/2).rotateZ((float)Math.toRadians(eyes?25:55));
            var carry=SwordStance.fromItemMatrix(matrix,eyes,16./9);
            test.assertTrue(Math.abs(carry.cross().cross(carry.axis()).dot(side))>.9999,
                    "The resting sword shows its edge to the side");
            for(boolean dark:List.of(false,true))for(var move:SwordCut.Move.values()) {
                if(!dark && move==SwordCut.Move.RIPOSTE)continue;
                var end=new SwordCut.Stroke(move,move.length);
                var recovered=basis.pose(dark,end).fromCarry(carry,SwordplayMotion.weight(end));
                test.assertTrue(Math.abs(recovered.cross().dot(carry.cross()))>.9999,"Flat recovery "+move);
                for(double dt:new double[]{-.55,-.27,.72,1.15}) {
                    double t=move.impact+dt;
                    var p=basis.pose(dark,new SwordCut.Stroke(move,t));
                    if(move==SwordCut.Move.FINISH || !dark && move==SwordCut.Move.RUSH) {
                        test.assertTrue(Math.abs(p.cross().dot(side))<1e-6,"Lateral bevel on thrust or split "+move);
                    } else if(dark && move==SwordCut.Move.BACK) {
                        test.assertTrue(Math.abs(p.cross().cross(p.axis()).dot(forward))<1e-6,"Flat guard");
                    } else {
                        Vec3 a=basis.pose(dark,new SwordCut.Stroke(move,t-.01)).tip();
                        Vec3 b=basis.pose(dark,new SwordCut.Stroke(move,t+.01)).tip();
                        Vec3 v=b.subtract(a);
                        Vec3 tangent=v.subtract(p.axis().scale(v.dot(p.axis()))).normalize();
                        test.assertTrue(Math.abs(p.cross().dot(tangent))>.995,
                                "Flat slap "+move+" dark="+dark+" eyes="+eyes+" dt="+dt);
                    }
                }
            }
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void meleeBladeAndBothHandsStayTogether(GameTestHelper test) {
        Vec3 right=new Vec3(1,0,0),up=new Vec3(0,1,0),ahead=new Vec3(0,0,1);
        for(boolean eyes:List.of(false,true))for(boolean dark:List.of(false,true)) {
            var basis=new SwordplayMotion.Basis(Vec3.ZERO,right,up,ahead,1,eyes);
            var mirrored=new SwordplayMotion.Basis(Vec3.ZERO,right.reverse(),up,ahead,1,eyes);
            for(var move:SwordCut.Move.values()) {
                if(!dark && move==SwordCut.Move.RIPOSTE)continue;
                Vec3 last=null;
                for(int i=0;i<=move.length*16;i++) {
                    var s=new SwordCut.Stroke(move,i/16.);
                    var p=basis.pose(dark,s);
                    Vec3 tip=p.tip();
                    test.assertTrue(Math.abs(p.axis().dot(p.cross()))<1e-6 && Math.abs(p.cross().length()-1)<1e-6
                            && Math.abs(tip.distanceTo(p.grip())-SwordRelic.Pose.bladeLengthAt(12))<1e-6,
                            "Deformed sword "+move);
                    test.assertTrue(mirrored.pose(dark,s).tip().distanceTo(tip.multiply(-1,1,1))<1e-6,"Wrong hand "+move);
                    test.assertTrue(last==null || last.distanceTo(tip)<.32,"Discontinuous motion "+move);
                    if(eyes)test.assertTrue(p.lowerGrip().z>.10 && p.upperGrip().z>.10 && tip.z>.10,"Camera clip "+move);
                    if(i==move.impact*16) {
                        test.assertTrue(SwordplayMotion.weight(s)==1 && SwordplayMotion.glow(dark,s)>.25,
                                "Missing contact "+move);
                        if(!dark || move!=SwordCut.Move.BACK)
                            test.assertTrue(p.axis().dot(ahead)>.93,"Off-axis contact "+move);
                    }
                    last=tip;
                }
            }
            var start=new SwordCut.Stroke(SwordCut.Move.OPEN,0);
            var exit=new SwordCut.Stroke(SwordCut.Move.OPEN,5);
            double rise=basis.pose(dark,exit).tip().y-basis.pose(dark,start).tip().y;
            test.assertTrue(dark?rise>1:rise< -1,"Wrong opening direction");
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void gripFlowsIntoLiftBetweenPackets(GameTestHelper test) {
        for (var form : SwordForm.values()) {
            var grip = SwordMotion.grip(form);
            int duration = form == SwordForm.EXCALIBUR ? 7 : 10;
            var clock = new SwordMotion.Clock();
            // Materialization changes the inventory, not the starting pose of this grip.
            clock.at(0,-form.gripTicks()-1,form.gripTicks(),false);
            clock.at(1,-form.gripTicks(),form.gripTicks(),true);
            test.assertTrue(clock.fromProjection(), "A newly formed sword snapped to the idle carry");
            clock.stop();
            double start = clock.at(1.75, -form.gripTicks(), form.gripTicks(), true);
            test.assertTrue(!clock.fromProjection() && grip.travel(start)==0 && grip.support(start)==0,
                    "Reusing a sword skipped the vanilla carry");
            // Replay repeated packets and then a two-tick update, crossing a client tick.
            double last = start;
            for (int i=1; i<=4*duration; i++) {
                int packet = Math.min(-1,-duration+2*(i/8));
                double t = clock.at(1.75+i*.25,packet,form.gripTicks(),true);
                test.assertTrue(t<0 && Math.abs(t-last-.25)<.00001, "Packet timing interrupted the grip");
                last=t;
            }
            test.assertTrue(grip.support(last)==1 && grip.travel(last)>.9999, "Grip is not complete at normal speed");
            double next = clock.at(2+duration,0,form.gripTicks(),true);
            test.assertTrue(Math.abs(next-.25)<.00001, "Charge reset the motion clock");

            double dt=.001;
            double before=angle(form,grip,-dt), at=angle(form,grip,0), after=angle(form,grip,dt);
            test.assertTrue(after>at && at>before && Math.abs((after-2*at+before)/dt)<.01
                    && grip.arc(-dt)<.000001 && grip.arc(0)==0, "Blade paused or snapped as the hands joined");
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void unassistedCutCarriesThroughContact(GameTestHelper test) {
        for (var form : SwordForm.values()) {
            int hit = form.impactTick;
            var held = SwordMotion.sample(form,form.fullChargeTicks(),-1);
            var start = SwordMotion.sample(form,0,0);
            test.assertTrue(Math.abs(held.angle()-start.angle())<1
                    && Math.hypot(held.gripZ()-start.gripZ(),held.gripY()-start.gripY())<.025,
                    "Release jumped out of the held pose");
            var contact = SwordMotion.sample(form,0,hit);
            test.assertTrue(Math.abs(contact.angle())<.01 && contact.gripY()>1.1 && contact.gripY()<1.32,
                    "Sword missed the chest-high release line");
            double peakSpeed=0, peakTime=0;
            boolean led=false;
            var previous=start;
            // Eight subframes per tick. A discontinuity would mimic a fast stroke.
            for(int i=1;i<=8*(hit+5);i++) {
                double t=i/8.;
                var f=SwordMotion.sample(form,0,t);
                double speed=(previous.angle()-f.angle())*8;
                if(speed>peakSpeed) { peakSpeed=speed; peakTime=t; }
                led |= f.angle()>94 && f.gripZ()>start.gripZ()+.08 && f.hipZ()>-.02;
                test.assertTrue(Math.abs(speed)<70
                        && Math.hypot(f.gripZ()-previous.gripZ(),f.gripY()-previous.gripY())<.08,
                        "Discontinuous cut");
                if(t>=hit+1 && t<=hit+4)
                    test.assertTrue(f.angle()<-14 && f.gripY()<contact.gripY() && f.hipZ()>.08,
                            "Blade bounced or weight shifted off the lead foot");
                previous=f;
            }
            test.assertTrue(led && peakTime>hit-1.5 && peakTime<=hit
                    && SwordMotion.sample(form,0,hit-2).angle()>65,
                    "The blade should lag the hands and accelerate into contact");
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void morganWakeOnlyClearsAtTheHiltDuringConfinement(GameTestHelper test) {
        Vec3 aim=new Vec3(0,0,1), hilt=new Vec3(.3,-.5,2);
        double burst=SwordForm.MORGAN_BURST;
        test.assertTrue(SwordDischarge.containmentView(hilt,aim,15,0)==0
                && SwordDischarge.containmentView(hilt,aim,15,burst+3)==0,
                "Wake changed outside the containment window");
        test.assertTrue(SwordDischarge.containmentView(hilt,aim,15,burst)==1
                && SwordDischarge.containmentView(hilt,aim,15,1.1)>.4
                && SwordDischarge.containmentView(hilt,aim,15,1.1)<.6,
                "The near wake should settle gradually until the core erupts");
        test.assertTrue(SwordDischarge.containmentView(hilt,aim,2.5,6)==0
                && SwordDischarge.containmentView(new Vec3(37,-7,8),aim,15,6)==0
                && SwordDischarge.containmentView(aim.scale(60),aim,15,6)==0,
                "Normal casts, side views and distant views must retain the whole bank");
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void projectionKeepsItsLengthAndGrip(GameTestHelper test) {
        // Minecraft projects the hand pass at 70 degrees even when
        // the player's world FOV changes. Verify the solid mesh, not its aura.
        double tangent=Math.tan(Math.toRadians(35));
        for(double aspect:new double[]{4./3,16./10,16./9,21./9}) {
            for(var arm:HumanoidArm.values()){
                int sign=arm==HumanoidArm.RIGHT?1:-1;
                var hand=new Matrix4f().translation(sign*.56f,-.52f,-.72f);
                var base=SwordStance.projectionBase(hand,arm,aspect,1);
                var basis=base.basis(new Matrix4f());
                double left=1,rightEdge=0;
                for(var face:SwordRelic.Mesh.SURFACE) for(var v:List.of(face.a(),face.b(),face.c(),face.d())){
                    var p=new Vec3(basis.transformPosition(v.p().toVector3f()));
                    double x=.5-sign*p.x/(2*p.z*tangent*aspect),y=.5+p.y/(2*p.z*tangent);
                    test.assertTrue(p.z<-.1 && x>.03 && x<.97 && y>.52 && y<.94,
                            "Projection base left the safe frame at "+aspect+" "+arm);
                    if(face.blade()){left=Math.min(left,x);rightEdge=Math.max(rightEdge,x);}
                }
                var guardAtRest=base.grip().add(base.axis().scale(.20));
                var point=base.tip();
                // Measure the visible blade separately from hilt, arms and glow. A fixed
                // main fist used to leave nearly a third of the right side unused.
                double minWidth=aspect>2?.63:aspect>=16./9?.76:aspect>=1.6?.73:.69;
                test.assertTrue(rightEdge-left>minWidth && rightEdge>.74 && left<.14
                        && sign*point.x<0 && Math.abs(guardAtRest.distanceTo(point)-1.2854244)<1e-5
                        && Math.abs(point.y-guardAtRest.y)<.13 && Math.abs(base.cross().z)>.68,
                        "Projection no longer sweeps across the player with the bevel turned away");
                double span=Math.hypot(guardAtRest.x/guardAtRest.z-point.x/point.z,
                        guardAtRest.y/guardAtRest.z-point.y/point.z)/(2*tangent);
                test.assertTrue(span>1.04*Math.min(1,aspect*9/16),
                        "Formed blade must read long even without the hand and the particles");
                var raised=new SwordRelic.Pose(new Vec3(sign*.15,-.2,-.55),new Vec3(0,1,0),new Vec3(0,0,-1));
                Vec3 right=new Vec3(sign,0,0),up=new Vec3(0,1,0),forward=new Vec3(0,0,-1);
                for(double ratio:new double[]{1,1/tangent}){
                    var catchPose=SwordStance.receive(raised,Vec3.ZERO,right,up,forward,0,ratio);
                    var guard=catchPose.grip().add(catchPose.axis().scale(.20));
                    var tip=catchPose.tip();
                    test.assertTrue((guard.y/guard.z-tip.y/tip.z)/(2*tangent*ratio)>.65
                            && catchPose.lowerGrip().y/catchPose.lowerGrip().z<tangent*ratio,
                            "Camera shortened the blade or lost the support hand at contact");
                    test.assertTrue(SwordStance.receive(raised,Vec3.ZERO,right,up,forward,1,ratio).equals(raised),
                            "Projected grip failed to join the full lift");
                }
                for(int i=0;i<=10;i++){
                    var pose=base.blend(raised,i*.1);
                    test.assertTrue(Math.abs(pose.tip().distanceTo(pose.pommel())-base.tip().distanceTo(base.pommel()))<1e-6
                            && Math.abs(pose.upperGrip().distanceTo(pose.lowerGrip())-.22422)<1e-5,
                            "Grip or length shifted during handover");
                }
            }
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void projectionFollowsSupportHand(GameTestHelper test) {
        for(var form:SwordForm.values())for(var arm:HumanoidArm.values()) {
            int sign=arm==HumanoidArm.RIGHT?1:-1;
            var hand=new Matrix4f().translation(sign*.56f,-.52f,-.72f);
            var complete=SwordStance.projectionBase(hand,arm,16./9,1);
            double previous=0, firstX=0, lastX=0;
            Vec3 last=null;
            int steps=3*form.projectionTicks();
            for(int frame=0;frame<=steps;frame++) {
                double t=(double)frame/steps;
                double material=SwordProjection.material(t);
                test.assertTrue(material>=previous && material-previous<.026,"Projection skipped or drew backwards");
                previous=material;
                var sword=SwordStance.projectionBase(hand,arm,16./9,t);
                var contact=SwordProjection.trace(sword,new Vec3(-sign*.47,-.69,-.55),t,-sign);
                if(frame==0)test.assertTrue(material==0,"Visible blade before projection");
                if(t>=.20 && t<=.22)test.assertTrue(contact.distanceTo(SwordProjection.mainWrist(sword))<.33
                        && sign*contact.x>0,"Support hand failed to meet the main palm before tracing");
                var body=SwordProjection.body(-sign,t);
                var wrist=SwordProjection.mainWrist(body);
                test.assertTrue(Math.abs(wrist.distanceTo(new Vec3(-sign*.3125,.125,0))-.5625)<1e-5,
                        "Main arm must reach the forming hilt without stretching");
                if(t>=.20 && t<=.83) {
                    var handCenter=SwordProjection.mainWrist(sword).add(0,-.068,-.018);
                    double x=.5-sign*handCenter.x/(2*handCenter.z*Math.tan(Math.toRadians(35))*16/9);
                    if(firstX==0)firstX=x;
                    test.assertTrue(x>=lastX && (last==null || sign*(contact.x-last.x)<=0),
                            "The two hands must pull in opposite directions while the sword forms");
                    lastX=x;
                    double along=contact.subtract(sword.grip()).dot(sword.axis());
                    double channel=SwordProjection.deposit(along-.095);
                    test.assertTrue(Math.abs(channel-material)<.018 && contact.y<sword.grip().y,
                            "The light ran ahead of the palm or the wrist covered the blade");
                    var support=SwordProjection.supportWrist(body,t);
                    test.assertTrue(Math.abs(support.subtract(body.grip()).dot(body.axis())-along)<.016,
                            "Spectators saw a different point of contact");
                }
                if(last!=null)test.assertTrue(contact.distanceTo(last)<.065,"Tracing hand teleported");
                last=contact;
            }
            test.assertTrue(lastX-firstX>.24 && lastX>.87 && lastX<.94,
                    "Main hand stayed still or left the frame during the sweep");
            test.assertTrue(Math.abs(previous-1)<1e-6 && last.y<complete.grip().y-.18
                    && sign*(last.x-complete.tip().x)>.3,"Hand did not drop clear of the finished blade");
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void equippedSwordUsesCloseGrip(GameTestHelper test) {
        double tangent=Math.tan(Math.toRadians(35));
        for(int width:new int[]{960,1152,1280,1680}) for(int side:new int[]{-1,1}) {
            double aspect=width/720.;
            // Vanilla handheld.json after applying the main-arm mirror.
            var matrix=new Matrix4f().translation(side*.56f,-.52f,-.72f)
                    .translate(side*1.13f/16,.2f,1.13f/16)
                    .rotateY((float)-Math.PI/2).rotateZ((float)Math.toRadians(25)).scale(.68f);
            var rest=SwordStance.fromItemMatrix(matrix,true,aspect);
            var hand=rest.upperGrip();
            test.assertTrue(Math.abs(hand.x-side*.731525*Math.min(1,aspect*9/16))<1e-5
                    && Math.abs(hand.y+.699)<.002 && Math.abs(hand.z+.873)<.002,
                    "Equipped sword left the native grip");
            test.assertTrue(rest.axis().z>.34 && rest.axis().y>.93 && rest.tip().z>hand.z,
                    "Equipped sword turned into the projection pose");
            var mark=rest.grip().add(rest.axis().scale(SwordRelic.Pose.bladeLengthAt(610)));
            double x=.5-side*mark.x/(2*mark.z*tangent*aspect);
            test.assertTrue(x>.5+SwordStance.hintMargin(width,720)/(double)width && x<.96,
                    "Blade emblem left the view or hit the hint at "+width);
            var pose=rest.basis(new Matrix4f());
            double nearest=1;
            for(var face:SwordRelic.Mesh.SURFACE) for(var v:List.of(face.a(),face.b(),face.c(),face.d())){
                var p=new Vec3(pose.transformPosition(v.p().toVector3f()));
                nearest=Math.min(nearest,.5-side*p.x/(2*p.z*tangent*aspect));
            }
            test.assertTrue(nearest>.5+SwordStance.hintMargin(width,720)/(double)width,
                    "Guard intruded into the text area");
        }
        test.succeed();
    }

    private static double angle(SwordForm form, SwordMotion.Grip grip, double t) {
        return SwordMotion.sample(form,grip.liftKey(t),-1).angle();
    }
}
