package dev.cleavetime.client;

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
                var base=SwordStance.projectionBase(hand,arm,aspect);
                var basis=base.basis(new Matrix4f());
                double high=1,low=0;
                for(var face:SwordRelic.Mesh.SURFACE) for(var v:List.of(face.a(),face.b(),face.c(),face.d())){
                    if(v.p().y<SwordRelic.Pose.alongBlade(810))continue;
                    var p=new Vec3(basis.transformPosition(v.p().toVector3f()));
                    double x=.5-sign*p.x/(2*p.z*tangent*aspect),y=.5+p.y/(2*p.z*tangent);
                    test.assertTrue(p.z<-.1 && x>.56 && x<.985 && y>.025 && y<.99,
                            "Projection base left the safe frame at "+aspect+" "+arm);
                    if(face.blade()){high=Math.min(high,y);low=Math.max(low,y);}
                }
                test.assertTrue(low-high>.65 && base.tip().z<base.upperGrip().z-.20,
                        "Blade reads as a foreshortened wedge");
                var raised=new SwordRelic.Pose(new Vec3(sign*.15,-.2,-.55),new Vec3(0,1,0),new Vec3(0,0,-1));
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
