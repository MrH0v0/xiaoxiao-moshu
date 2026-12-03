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

    private static double angle(SwordForm form, SwordMotion.Grip grip, double t) {
        return SwordMotion.sample(form,grip.liftKey(t),-1).angle();
    }
}
