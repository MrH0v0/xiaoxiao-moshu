package dev.cleavetime.client;

import dev.cleavetime.sword.SwordForm;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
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

    private static double angle(SwordForm form, SwordMotion.Grip grip, double t) {
        return SwordMotion.sample(form,grip.liftKey(t),-1).angle();
    }
}
