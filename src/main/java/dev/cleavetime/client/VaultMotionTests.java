package dev.cleavetime.client;

import dev.cleavetime.vault.VaultTreasure;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static dev.cleavetime.client.VaultMotion.*;
import static dev.cleavetime.vault.VaultTreasure.*;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class VaultMotionTests {
    @GameTest(template="arena", batch="cleavetime_vault_footing")
    public static void vaultDrawMaintainsPlantedBootAndGrip(GameTestHelper test) {
        for (VaultTreasure w:values()) for (int hand:new int[]{-1,1}) {
            double rear=0, lead=0;
            for(int i=0;i<=80;i++) {
                double t=i*.2;
                var f=sample(w,Action.DRAW,t,hand,1,0,true);
                test.assertTrue(Math.abs(f.rear().sole()-24)<1e-6 && f.front().sole()<24.00001,"Foot through floor");
                if (t>=5.05) test.assertTrue(f.grip().distanceTo(f.palm())<1e-7,"Grip separation");
                test.assertTrue(Math.abs(f.edge().dot(f.axis()))<1e-6,"Blade basis drift");
                rear=Math.max(rear,f.hips().x*hand);
                lead=Math.min(lead,f.hips().x*hand);
            }
            test.assertTrue(rear>1.3 && lead< -1.2 && sample(w,Action.DRAW,6.7,hand,1,0,true).front().sole()<23,
                    "Missing rear transfer or lateral plant");
            var open=sample(w,Action.STOW,14,hand,1,1,true);
            var seat=sample(w,Action.STOW,9,hand,1,1,true);
            test.assertTrue(open.clasp()==0 && open.opening()>0 && seat.support()>.9 && seat.clasp()==1,
                    "Release must follow the support hand");
            var support=seat.grip().add(seat.axis().scale(-3.05)).add(0,1.55,0);
            test.assertTrue(seat.free().point(hand,8.7,0).distanceTo(support)<1e-5,"Floating support hand");
            test.assertTrue(sample(w,Action.STOW,9,hand,0,1,false).support()==0,"Occupied offhand");
            var pull=volley(hand,1,0,1,0,0,0);
            var shot=volley(hand,1,1,1,0,0,0);
            test.assertTrue(Math.abs(shot.rear().sole()-24)<1e-6 && pull.chest().yaw()*shot.chest().yaw()<0
                    && shot.chest().at().z<pull.chest().at().z,"Unbraced release");
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_vault_footing")
    public static void vaultThrustSlashAndHammerTransferInOrder(GameTestHelper test) {
        for (var w:new VaultTreasure[]{MERODACH,TIDEFORK,VAJRA}) {
            var still=sample(w,Action.CARRY,0,1,1,0,true);
            double hip=99,shoulder=99,arm=99,wrist=99;
            for(int i=0;i<=120;i++) {
                double t=i*.1;
                var f=sample(w,Action.STRIKE,t,1,1,0,true);
                if(f.hips().z<-.6) hip=Math.min(hip,t);
                if(f.chest().yaw()<-.14) shoulder=Math.min(shoulder,t);
                if(f.drive()>.78) arm=Math.min(arm,t);
                if(f.wrist()>.82) wrist=Math.min(wrist,t);
                test.assertTrue(Math.abs(f.rear().sole()-24)<1e-6,"Rear boot lifted during transfer");
                test.assertTrue(f.chest().yaw()*f.head().yaw()<=0,"Head follows the whole swing");
                test.assertTrue(f.arm().point(-1,8.7,0).distanceTo(f.grip())<1e-6,"Detached weapon");
            }
            test.assertTrue(hip<shoulder && shoulder<arm && arm<wrist && wrist<6,
                    w+" transfer order "+hip+" / "+shoulder+" / "+arm+" / "+wrist);
            test.assertTrue(sample(w,Action.STRIKE,12,1,1,0,true).tip().distanceTo(still.tip())<1e-6,"Unfinished recovery");
        }
        var edge=sample(MERODACH,Action.STRIKE,5,1,1,0,true);
        var pole=sample(TIDEFORK,Action.STRIKE,5,1,1,0,true);
        var head=sample(VAJRA,Action.STRIKE,5,1,1,0,true);
        test.assertTrue(pole.tip().z<edge.tip().z-8 && pole.tip().z<head.tip().z-8 && edge.tip().x>head.tip().x+5,
                "Same attack must read as thrust, slash and weighted descent");
        test.succeed();
    }
}
