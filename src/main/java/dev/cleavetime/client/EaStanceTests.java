package dev.cleavetime.client;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class EaStanceTests {
    @GameTest(template="arena", batch="cleavetime_ea_pose")
    public static void handAndBeamShareTheSameWorldPoint(GameTestHelper test) {
        for(int hand : new int[]{-1,1}) for(float scale : new float[]{.5f,1f,1.75f}) {
            for(int yaw=-180;yaw<=180;yaw+=15) {
                Vec3 aim=Vec3.directionFromRotation(34,yaw+17);
                Vec3 offset=new Vec3(-.52*hand,1.36,.65).yRot((float)-Math.toRadians(yaw)).scale(scale);
                Vec3 grip=EaStance.modelPoint(offset,yaw,scale);
                Vec3 localAim=EaStance.modelPoint(offset.add(aim),yaw,scale).subtract(grip).normalize();
                Vec3 tip=grip.add(localAim.scale(2.67*EaStance.BODY_SCALE));
                Vec3 worldTip=EaStance.feetOffset(tip,yaw,scale);
                test.assertTrue(worldTip.distanceTo(offset.add(aim.normalize().scale(2.67*scale)))<1e-6,
                        "The physical point separated from the hilt at yaw "+yaw);
            }
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_ea_pose")
    public static void reachStaysOnTheSwordSideWhenTurning(GameTestHelper test) {
        for(int hand : new int[]{-1,1}) for(int yaw=-180;yaw<=180;yaw+=5) {
            Vec3 gate=EaStance.reachBearing(Vec3.directionFromRotation(0,yaw),0,hand,1);
            Vec3 seat=gate.scale(.69).add(gate.cross(new Vec3(0,1,0)).scale(.29*hand));
            test.assertTrue(seat.x*hand<-.12 && seat.z>.30,"Reach crossed the torso at yaw "+yaw);
            double lift=EaStance.highYaw(hand,Math.toRadians(yaw),0);
            test.assertTrue(hand*lift>=.07 && hand*lift<=.51,"Raised wrist crossed the head");
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_ea_pose")
    public static void verticalAimHasAContinuousDownstroke(GameTestHelper test) {
        Vec3 sweep=new Vec3(0,0,-1);
        for(int hand : new int[]{-1,1}) for(int pitch=-90;pitch<=90;pitch+=5) {
            Vec3 from=new Vec3(-hand*.05,-1,-.055).normalize();
            Vec3 aim=new Vec3(0,Math.sin(Math.toRadians(pitch)),-Math.cos(Math.toRadians(pitch)));
            Vec3 prev=from;
            for(int i=1;i<=64;i++) {
                Vec3 tip=EaStance.stroke(from,aim,sweep,i/64.);
                test.assertTrue(Math.abs(tip.lengthSqr()-1)<1e-6 && tip.dot(prev)>.986 && tip.z<=1e-6,
                        "Stroke collapsed or reversed at pitch "+pitch);
                prev=tip;
            }
            test.assertTrue(prev.distanceTo(aim)<1e-6,"Missed the release bearing");
        }
        test.succeed();
    }
}
