package dev.cleavetime.net;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.explosion.ExplosionCast;
import dev.cleavetime.explosion.ExplosionScene;
import dev.cleavetime.explosion.ExplosionSpell;
import dev.cleavetime.explosion.ExplosionView;
import dev.cleavetime.world.TerrainDestruction;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class ExplosionGameTests {
    private static final String TERRAIN_RULE_BATCH = "cleavetime_explosion_terrain_rule";
    private static final TicketType<BlockPos> OUTER_TARGET = TicketType.create("cleavetime_crater_test", BlockPos::compareTo, 642);
    private static boolean previousTerrainRule;

    @BeforeBatch(batch=TERRAIN_RULE_BATCH)
    public static void saveTerrainRule(ServerLevel level) {
        previousTerrainRule = TerrainDestruction.allowed(level);
    }

    @AfterBatch(batch=TERRAIN_RULE_BATCH)
    public static void restoreTerrainRule(ServerLevel level) {
        level.getGameRules().getRule(TerrainDestruction.RULE).set(previousTerrainRule, level.getServer());
    }

    @GameTest(template="arena",batch=TERRAIN_RULE_BATCH,timeoutTicks=320)
    public static void explosionHitsWithoutExcavatingWhenTerrainIsDisabled(GameTestHelper test) {
        var level = test.getLevel();
        var rule = level.getGameRules().getRule(TerrainDestruction.RULE);
        var target = test.absolutePos(new BlockPos(2,170,2));
        level.setBlockAndUpdate(target, Blocks.STONE.defaultBlockState());
        var player = aim(test,target);
        var pig = EntityType.PIG.create(level);
        pig.setNoGravity(true);
        pig.setNoAi(true);
        pig.setPos(Vec3.atCenterOf(target.above(2)));
        level.addFreshEntity(pig);
        SpellNet.handle(player,SpellNet.Action.EXPLOSION_PRESS);

        test.runAfterDelay(ExplosionCast.PROJECTION+ExplosionCast.CHARGE+2, () -> {
            rule.set(false, level.getServer());
            SpellNet.handle(player,SpellNet.Action.EXPLOSION_RELEASE);
            test.runAfterDelay(ExplosionCast.IMPACT+1, () -> {
                test.assertTrue(!pig.isAlive(), "Explosion lost its damage with terrain destruction disabled");
                test.assertTrue(level.getBlockState(target).is(Blocks.STONE), "Disabled explosion excavated the impact block");
                rule.set(true, level.getServer());
                test.runAfterDelay(3, () -> {
                    try {
                        test.assertTrue(level.getBlockState(target).is(Blocks.STONE), "Disabled explosion resumed excavation");
                    } finally {
                        restoreTerrainRule(level);
                        level.removeBlock(target,false);
                        pig.discard();
                        player.discard();
                    }
                    test.succeed();
                });
            });
        });
    }

    @GameTest(template="arena",batch="cleavetime_explosion")
    public static void localChantFollowsConfirmationNotClockCorrections(GameTestHelper test) {
        var viewer=test.makeMockServerPlayerInLevel();
        var owner=viewer.getUUID();
        var pos=viewer.position();
        long open=test.getLevel().getGameTime()+3;
        var chant=ExplosionCast.Stage.CHANT;
        var cancel=new ExplosionCast(owner,pos,pos,pos,open,ExplosionCast.Stage.CANCEL,open+21);
        try {
            viewer.getInventory().setItem(viewer.getInventory().selected,new ItemStack(CleaveTime.EXPLOSION_STAFF.get()));
            new ExplosionCast(owner,pos,pos,pos,open,chant,open-1).receive(viewer);
            test.assertTrue(ExplosionCast.chantStart(viewer)<0,"Projection began narrating early");
            new ExplosionCast(owner,pos,pos,pos,open,chant,open).receive(viewer);
            test.assertTrue(ExplosionCast.chantStart(viewer)==open,"A client behind the opening cut the voice");
            new ExplosionCast(owner,pos,pos,pos,open,chant,open+20).receive(viewer);
            new ExplosionCast(UUID.randomUUID(),pos,pos,pos,open,ExplosionCast.Stage.CANCEL,open+20).receive(viewer);
            test.assertTrue(ExplosionCast.chantStart(viewer)==open,"Heartbeat or observer interrupted narration");
            cancel.receive(viewer);
            test.assertTrue(ExplosionCast.chantStart(viewer)<0,"Local cancellation left a voice playing");
            // A cast received late may already have fallen out of the visual list.
            long late=Math.max(0,open-100);
            new ExplosionCast(owner,pos,pos,pos,late,chant,late).receive(viewer);
            test.assertTrue(ExplosionCast.chantStart(viewer)==late,"Late confirmation lost the chant");
            new ExplosionCast(owner,pos,pos,pos,late,ExplosionCast.Stage.RELEASE,late+ExplosionCast.CHARGE).receive(viewer);
            test.assertTrue(ExplosionCast.chantStart(viewer)<0,"Release overlapped its chant");
        } finally { cancel.receive(viewer); viewer.discard(); }
        test.succeed();
    }
    @GameTest(template="arena",batch="cleavetime_explosion")
    public static void explosionProjectionPrecedesArrayAndRemainsSolidOnRecoil(GameTestHelper test) {
        var gaze=new Vec3(0,0,-1);
        var eye=new Vec3(0,0,82);
        var owner=UUID.randomUUID();
        int open=ExplosionCast.PROJECTION;
        var cast=new ExplosionCast(owner,eye,gaze,Vec3.ZERO,open,ExplosionCast.Stage.CHANT,0);
        var half=ExplosionView.arms(cast,eye,open/2.);
        test.assertTrue(half.material()>.4 && half.material()<.6
                && ExplosionScene.collect(cast,eye,eye,gaze,1,open-1).isEmpty()
                && ExplosionView.sample(cast,eye,gaze,open-1).zoom()==1,
                "Projection must build the staff before the chant and framing");
        test.assertTrue(ExplosionView.arms(cast,eye,open).material()==1
                && !ExplosionScene.collect(cast,eye,eye,gaze,1,open+20).isEmpty(),
                "Completed projection did not open the array");
        var cancel=new ExplosionCast(owner,eye,gaze,Vec3.ZERO,open,ExplosionCast.Stage.CANCEL,open-1);
        test.assertTrue(ExplosionScene.collect(cancel,eye,eye,gaze,1,open+2).isEmpty()
                && ExplosionScene.exposure(cancel,eye,eye,cast.forward(),open+2)==0
                && ExplosionView.arms(cancel,eye,open+ExplosionCast.CANCEL_TAIL).material()==0,
                "A cancelled projection must not flash the array at the scheduled chant");
        var release=new ExplosionCast(owner,eye,gaze,Vec3.ZERO,open,ExplosionCast.Stage.RELEASE,open+ExplosionCast.CHARGE);
        var wave=ExplosionView.arms(release,eye,release.changed()+ExplosionCast.IMPACT+25.5);
        test.assertTrue(wave.brace()>.9 && wave.material()==1 && wave.lift()==0 && wave.drive()==0,
                "The wave must brace the still-solid staff without lifting the other hand");
        test.succeed();
    }
    @GameTest(template="arena",batch="cleavetime_explosion")
    public static void explosionStaffChargesFromBindingToRubyAndCancelsCleanly(GameTestHelper test) {
        var eye=new Vec3(0,1.62,32);
        var owner=UUID.randomUUID();
        int open=ExplosionCast.PROJECTION;
        var chant=new ExplosionCast(owner,eye,eye.reverse(),Vec3.ZERO,open,ExplosionCast.Stage.CHANT,0);
        var idle=ExplosionView.Resonance.IDLE;
        test.assertTrue(ExplosionView.arms(null,eye,0).solid().resonance().equals(idle)
                && ExplosionView.arms(chant,eye,open-.5).resonance().equals(idle),
                "The solid staff or unfinished projection reacted before the chant");
        var rise=ExplosionView.arms(chant,eye,open+40).resonance();
        test.assertTrue(rise.heat(.1)>rise.heat(.35) && rise.heat(.35)>0 && rise.heat(.752)==0,
                "The ruby lit before the charge travelled through the binding");
        var refresh=new ExplosionCast(owner,eye,chant.forward(),Vec3.ZERO,open,ExplosionCast.Stage.CHANT,open+80);
        var turning=ExplosionView.arms(chant,eye,open+86.5).resonance();
        test.assertTrue(turning.equals(ExplosionView.arms(refresh,eye,open+86.5).solid().resonance())
                && turning.heat(.752)>.6 && turning.spin()>0 && turning.spin()<2*Math.PI && turning.orbit()>0,
                "The chant refresh or solid item reset the glowing, turning ruby");
        var held=ExplosionView.arms(refresh,eye,open+ExplosionCast.CHARGE+30).resonance();
        test.assertTrue(held.power()==1 && held.flash()==0 && held.orbit()>0,
                "Holding a fully charged staff produced a false release");
        var cancel=new ExplosionCast(owner,eye,chant.forward(),Vec3.ZERO,open,ExplosionCast.Stage.CANCEL,open+87);
        var fading=ExplosionView.arms(cancel,eye,cancel.changed()+4).resonance();
        test.assertTrue(fading.power()>0 && fading.power()<turning.power() && fading.flash()==0
                && ExplosionView.arms(cancel,eye,cancel.changed()+ExplosionCast.CANCEL_TAIL).resonance().equals(idle),
                "Cancelled staff failed to fade back to rest");
        test.succeed();
    }
    @GameTest(template="arena",batch="cleavetime_explosion")
    public static void explosionStaffFlashesOnReleaseAndEchoesOnlyAtWaveArrival(GameTestHelper test) {
        var far=new Vec3(0,0,82);
        var near=new Vec3(0,0,9);
        int fire=ExplosionCast.CHARGE;
        var cast=new ExplosionCast(UUID.randomUUID(),far,new Vec3(0,0,-1),Vec3.ZERO,0,ExplosionCast.Stage.RELEASE,fire);
        var start=ExplosionView.arms(cast,far,fire).resonance();
        var kick=ExplosionView.arms(cast,far,fire+2).resonance();
        var settle=ExplosionView.arms(cast,far,fire+6).resonance();
        test.assertTrue(start.flash()==0 && kick.flash()==1 && kick.tilt()>start.tilt() && settle.tilt()<start.tilt()
                && start.orbit()>kick.orbit() && settle.orbit()==0,"The blocks must converge as the shaft recoils");
        var rest=ExplosionView.Resonance.IDLE;
        double impact=fire+ExplosionCast.IMPACT;
        test.assertTrue(ExplosionView.arms(cast,far,fire+ExplosionScene.LINK_END).resonance().equals(rest)
                && ExplosionView.arms(cast,far,impact+5).resonance().equals(rest)
                && ExplosionView.arms(cast,near,impact+5).resonance().flash()>0,
                "The far staff reacted to the nearby front or kept glowing after discharge");
        double arrival=impact+far.length()/ExplosionCast.WAVE_SPEED;
        var echo=ExplosionView.arms(cast,far,arrival+2).resonance();
        test.assertTrue(echo.flash()>0 && echo.flash()<kick.flash() && echo.power()==0 && echo.orbit()==0
                && ExplosionView.arms(cast,far,arrival+12).resonance().equals(rest),
                "The distant front should briefly light the gem without starting another charge");
        test.succeed();
    }
    @GameTest(template="arena",batch="cleavetime_explosion")
    public static void explosionKeepsTheWristPlantedDuringRelease(GameTestHelper test) {
        var eye=new Vec3(0,1.62,32);
        var gaze=eye.reverse().normalize();
        var cast=new ExplosionCast(UUID.randomUUID(),eye,gaze,Vec3.ZERO,0,ExplosionCast.Stage.RELEASE,160);
        var held=ExplosionView.arms(cast,eye,cast.changed()).grip(1);
        for (int tick=0;tick<=36;tick++) {
            double now=cast.changed()+tick;
            var arm=ExplosionView.arms(cast,eye,now);
            var hand=arm.grip(1);
            test.assertTrue(arm.lift()==1 && hand.distanceTo(held)<.06 && hand.x>.6
                            && arm.grip(-1).equals(hand.multiply(-1,1,1)),
                    "The casting wrist thrust forward, dropped or crossed the sight line at tick "+tick);
            if (tick>=6) test.assertTrue(arm.drive()==1,"The staff returned before the seal was established");
            var view=ExplosionView.sample(cast,eye,gaze,now);
            test.assertTrue(view.pitch()==0 && view.roll()==0,"Early throw recoil before ignition");
        }
        test.succeed();
    }
    @GameTest(template="arena",batch="cleavetime_explosion")
    public static void explosionPointsTheStaffForwardUntilTheLinkCloses(GameTestHelper test) {
        var eye=new Vec3(0,1.62,32);
        var cast=new ExplosionCast(UUID.randomUUID(),eye,eye.reverse().normalize(),Vec3.ZERO,0,
                ExplosionCast.Stage.RELEASE,ExplosionCast.CHARGE);
        var ready=ExplosionView.arms(cast,eye,cast.changed());
        Vec3 raised=ready.shaft(1),prev=raised;
        test.assertTrue(raised.y>.94,"The staff should still be raised at the end of the chant");
        for(int frame=1;frame<=64*3;frame++){
            double t=frame/3.;
            var pose=ExplosionView.arms(cast,eye,cast.changed()+t);
            var axis=pose.shaft(1);
            test.assertTrue(axis.y>0 && axis.z<0 && axis.dot(prev)>Math.cos(Math.toRadians(9))
                            && pose.shaft(-1).equals(axis.multiply(-1,1,1)),
                    "The pointing arc jumped, flipped or did not mirror at frame "+frame);
            if(t>=5 && t<=ExplosionScene.LINK_END) {
                test.assertTrue(-axis.z>.87 && axis.dot(raised)<Math.cos(Math.toRadians(50))
                                && pose.grip(1).distanceTo(ready.grip(1))<.06,
                        "The wrist lunged or the staff stayed upright during the link at frame "+frame);
            }
            prev=axis;
        }
        test.assertTrue(prev.equals(ExplosionView.Arms.REST.shaft(1)),"The staff did not return to rest");
        test.succeed();
    }
    @GameTest(template="arena",batch="cleavetime_explosion")
    public static void explosionConnectsTheRubyAndDropsTheColumnOnTheLockedPoint(GameTestHelper test) {
        Vec3 point=new Vec3(0,0,-9);
        Vec3 seed=point.add(0,ExplosionScene.SPARK_HEIGHT,0);
        Vec3 eye=new Vec3(0,1.62,0);
        Vec3 gaze=point.subtract(eye).normalize();
        var cast=new ExplosionCast(UUID.randomUUID(),Vec3.ZERO,gaze,point,0,ExplosionCast.Stage.RELEASE,160);
        double last=0;
        for (int i=1;i<ExplosionCast.POINT;i++) {
            double now=cast.changed()+i;
            Vec3 tip=eye.add(.6+.01*i,.46,-1.2);
            var planes=ExplosionScene.collect(cast,cast.feet(),eye,gaze,1,now,tip);
            var links=planes.stream().filter(p->p.kind()==ExplosionScene.Kind.LINK).toList();
            test.assertTrue(links.size()==(i<ExplosionScene.LINK_END?1:0),"Link cut early or lingered at tick "+i);
            for(var line:links) {
                test.assertTrue(line.center().subtract(line.up()).distanceTo(tip)<1e-6 &&
                                line.center().add(line.up()).distanceTo(seed)<1e-6,
                        "Link slipped off the moving ruby or retargeted the cast");
            }
            for (var p:planes) {
                if (p.kind()==ExplosionScene.Kind.CORE)
                    test.assertTrue(p.center().equals(tip) || p.center().equals(seed),"A loose projectile reappeared");
            }
            if (i==25) test.assertTrue(planes.stream().anyMatch(p->p.kind()==ExplosionScene.Kind.PILLAR &&
                            p.center().subtract(p.up()).distanceTo(point)<1e-6 && p.up().y>0),
                    "No downward column reached the locked point");
            double lift=ExplosionView.sample(cast,eye,gaze,now).lift();
            test.assertTrue(Math.abs(lift-last)<4.4,"Close framing snapped at tick "+i);
            last=lift;
        }
        var detached=ExplosionScene.collect(cast,cast.feet(),eye,gaze,1,cast.changed()+25);
        test.assertTrue(detached.stream().noneMatch(p->p.kind()==ExplosionScene.Kind.LINK)
                        && detached.stream().anyMatch(p->p.kind()==ExplosionScene.Kind.PILLAR),
                "Switching away must release only the connection to the staff");
        test.succeed();
    }
    @GameTest(template="arena",batch="cleavetime_explosion")
    public static void explosionFramesOnlyTheTargetAndBracesAsTheWaveArrives(GameTestHelper test) {
        var gaze=new Vec3(0,0,-1);
        var near=new Vec3(0,0,34);
        var far=new Vec3(0,0,82);
        var cast=new ExplosionCast(UUID.randomUUID(),far,gaze,Vec3.ZERO,0,ExplosionCast.Stage.RELEASE,160);
        double point=cast.changed()+ExplosionCast.POINT, fire=cast.changed()+ExplosionCast.IMPACT;
        var focus=ExplosionView.sample(cast,far,gaze,point);
        var away=ExplosionView.sample(cast,far,gaze.scale(-1),point);
        test.assertTrue(focus.zoom()>.76 && focus.zoom()<.9 && away.zoom()==1 && away.lift()==0
                        && Math.abs(Math.tan(Math.toRadians(focus.lift()))*82-ExplosionScene.SPARK_HEIGHT)<.01,
                "Frame the spark above the ground and leave room for the expanding crown");
        for(int i=0;i<=32;i++)
            test.assertTrue(Math.abs(ExplosionView.sample(cast,far,gaze,fire+i).zoom()-focus.zoom())<.001,
                    "Pulling back during recoil cancels the expansion at tick "+i);
        var close=ExplosionView.sample(cast,new Vec3(0,0,9),gaze,fire+14);
        test.assertTrue(close.lift()<=27 && close.zoom()>1.1,"Keep the near horizon visible under the fire");
        test.assertTrue(ExplosionView.sample(cast,near,gaze,fire+11).pitch()<-3
                        && ExplosionView.sample(cast,far,gaze,fire+11).pitch()==0
                        && ExplosionView.arms(cast,far,fire+11).brace()==0,
                "The far observer must not recoil when the front reaches the near observer");
        var recoil=ExplosionView.arms(cast,far,fire+25.5);
        test.assertTrue(ExplosionView.sample(cast,far,gaze,fire+25.5).pitch()<-3
                        && recoil.brace()>.9 && recoil.grip(1).y>ExplosionView.Arms.REST.grip(1).y,
                "The staff hand should rise as the camera recoils at the far observer");
        var clear=ExplosionView.sample(cast,far,gaze,cast.changed()+ExplosionCast.END-1);
        test.assertTrue(clear.zoom()==1 && clear.lift()==0 && clear.pitch()==0 && clear.roll()==0
                        && clear.yaw()==0 && ExplosionView.arms(cast,far,fire+61).brace()==0,
                "The spell must restore the view and arm");
        test.succeed();
    }
    @GameTest(template="arena",batch="cleavetime_explosion")
    public static void explosionGrowsInWorldSpaceAndLetsTheViewerTurnAway(GameTestHelper test) {
        var gaze=new Vec3(0,0,-1);
        var far=new Vec3(0,0,82);
        var cast=new ExplosionCast(UUID.randomUUID(),far,gaze,Vec3.ZERO,0,ExplosionCast.Stage.RELEASE,160);
        int fire=160+ExplosionCast.IMPACT;
        double previous=0;
        for (int i : new int[]{1,6,12,18,24,47,90,133}) {
            var planes=ExplosionScene.collect(cast,far,far,gaze,1,fire+i);
            var clouds=planes.stream().filter(p->p.kind()==ExplosionScene.Kind.CLOUD).toList();
            test.assertTrue(clouds.size()==1 && clouds.getFirst().progress()>previous,
                    "The expanding fireball must turn into a single rising cap at tick "+i);
            var cap=clouds.getFirst();
            previous=cap.progress();
            var close=ExplosionScene.collect(cast,far,new Vec3(0,0,9),gaze,1,fire+i);
            test.assertTrue(close.contains(cap),"Moving the camera changed the size of the blast");
            if (i==133) test.assertTrue(cap.progress()>ExplosionSpell.RADIUS && cap.seed()>60,
                    "The mushroom should rise above the trees and spread beyond the crater");
        }
        test.assertTrue(ExplosionScene.lens(cast,far,gaze.reverse(),fire+24)==null
                        && ExplosionScene.exposure(cast,far,far,gaze.reverse(),fire)==0
                        && ExplosionScene.exposure(cast,far,far,gaze,fire+90)==0,
                "The flash must not follow the viewer or darken the remainder of the smoke tail");
        test.succeed();
    }
    private static ServerPlayer aim(GameTestHelper test, BlockPos target) {
        var p=test.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.CREATIVE);
        p.getInventory().setItem(0,ItemStack.EMPTY);
        p.getInventory().selected=0; p.setNoGravity(true); p.getAbilities().flying=true;
        p.moveTo(target.getX()+.5,target.getY()+.5-p.getEyeHeight(),target.getZ()+20.5,180,0);
        SpellNet.handle(p,SpellNet.Action.SELECT_EXPLOSION);
        return p;
    }
    @GameTest(template="arena",batch="cleavetime_explosion",timeoutTicks=642)
    public static void explosionCommitsAimedCraterAtFirstFlame(GameTestHelper test) {
        var level=test.getLevel();
        var target=test.absolutePos(new BlockPos(2,170,2));
        BlockPos protectedRock=target.east(), chest=target.west(), deep=target.below(17), rim=target.east(49);
        BlockPos inside=target.east(47), floor=target.below(15), second=target.above(75);
        // The 55-block target can be outside the entity-ticking chunks of the 24-block test arena.
        var outerChunk = new ChunkPos(target.east(55));
        level.getChunkSource().addRegionTicket(OUTER_TARGET, outerChunk, 2, target);
        for (var p:List.of(target,floor,deep,inside,rim,second)) level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(protectedRock,Blocks.BEDROCK.defaultBlockState());
        level.setBlockAndUpdate(chest,Blocks.CHEST.defaultBlockState());
        var player=aim(test,target);
        var pig=EntityType.PIG.create(level);
        pig.setNoGravity(true); pig.setNoAi(true); pig.setPos(Vec3.atCenterOf(target.above(2))); level.addFreshEntity(pig);
        var outer=EntityType.COW.create(level);
        outer.setNoGravity(true); outer.setNoAi(true); outer.setPos(Vec3.atCenterOf(target.east(55))); level.addFreshEntity(outer);
        SpellNet.handle(player,SpellNet.Action.EXPLOSION_PRESS);
        test.runAfterDelay(70,()->{
            player.setYRot(90); SpellNet.handle(player,SpellNet.Action.EXPLOSION_PRESS);
        });
        test.runAfterDelay((ExplosionCast.PROJECTION+ExplosionCast.CHARGE)+2,()->{
            test.assertTrue(level.getEntity(outer.getUUID()) == outer, "The outer blast target must be loaded before release");
            test.assertTrue(!level.getBlockState(target).isAir() && pig.isAlive(),"Holding a ready spell struck early");
            SpellNet.handle(player,SpellNet.Action.EXPLOSION_RELEASE);
            var staff=player.getMainHandItem();
            test.assertTrue(staff.is(CleaveTime.EXPLOSION_STAFF.get()),"First release consumed the projected staff");
            test.assertTrue(!player.swinging,"A vanilla swing was layered over the channelled release");
            player.getInventory().selected=1;
            SpellNet.handle(player,SpellNet.Action.SELECT_CLEAVE);
            player.getInventory().selected=0;
            player.moveTo(second.getX()+.5,second.getY()+.5-player.getEyeHeight(),second.getZ()+20.5,180,0);
            SpellNet.handle(player,SpellNet.Action.EXPLOSION_PRESS);
            test.runAfterDelay(ExplosionCast.IMPACT-1,()-> test.assertTrue(!level.getBlockState(target).isAir(),"White point or gold ring struck early"));
            test.runAfterDelay(ExplosionCast.IMPACT+1,()->{
                test.assertTrue(level.getBlockState(target).isAir(), "The released blast missed its locked surface");
                test.assertTrue(level.getBlockState(floor).isAir(), "The crater did not reach the floor below its center");
                test.assertTrue(!pig.isAlive(), "The released blast missed its inner target");
                test.assertTrue(!level.getBlockState(inside).isAir(),"Outside of the bowl excavated before the wave arrived");
            });
            test.runAfterDelay(ExplosionCast.IMPACT+14,()->{
                test.assertTrue(level.getEntity(outer.getUUID())==outer && outer.getHealth()==outer.getMaxHealth(),
                        "The observer 55 blocks away must remain unharmed until the front arrives");
            });
            test.runAfterDelay(ExplosionCast.IMPACT+18,()->{
                test.assertTrue(outer.getHealth()<outer.getMaxHealth(),"The front missed the target 55 blocks away");
            });
            test.runAfterDelay(ExplosionCast.CHARGE+2,()->{
                test.assertTrue(level.getBlockState(inside).isAir(),"Bowl did not reach the 47th column");
                test.assertTrue(level.getBlockState(deep).is(Blocks.STONE) && level.getBlockState(rim).is(Blocks.STONE)
                        && level.getBlockState(protectedRock).is(Blocks.BEDROCK) && level.getBlockState(chest).is(Blocks.CHEST),"Crater escaped its bounds");
                test.assertTrue(!level.getBlockState(second).isAir(),"Second cast was released while held");
                SpellNet.handle(player,SpellNet.Action.EXPLOSION_RELEASE);
                SpellNet.handle(player,SpellNet.Action.EXPLOSION_RELEASE);
                test.assertTrue(player.getMainHandItem()==staff && player.getInventory().countItem(staff.getItem())==1,
                        "Repeated chant replaced or duplicated the staff");
                test.runAfterDelay(ExplosionCast.IMPACT+2,()->{
                    test.assertTrue(level.getBlockState(second).isAir(),"Next cast could not begin on the first release tick");
                    level.setBlockAndUpdate(second,Blocks.STONE.defaultBlockState());
                });
            });
            test.runAfterDelay((ExplosionCast.PROJECTION+ExplosionCast.CHARGE)+ExplosionCast.IMPACT+89,()->{
                test.assertTrue(level.getBlockState(second).is(Blocks.STONE),"Repeated release struck twice");
                for (var p:List.of(second,deep,rim,protectedRock,chest)) level.removeBlock(p,false);
                level.getChunkSource().removeRegionTicket(OUTER_TARGET, outerChunk, 2, target);
                outer.discard(); pig.discard(); player.discard(); test.succeed();
            });
        });
    }
    @GameTest(template="arena",batch="cleavetime_explosion",timeoutTicks=462)
    public static void explosionEarlyReleaseAndSlotChangeDispel(GameTestHelper test) {
        var level=test.getLevel(); var target=test.absolutePos(new BlockPos(2,70,2));
        level.setBlockAndUpdate(target,Blocks.GRASS_BLOCK.defaultBlockState());
        var player=aim(test,target);
        SpellNet.handle(player,SpellNet.Action.EXPLOSION_PRESS);
        SpellNet.handle(player,SpellNet.Action.EXPLOSION_RELEASE);
        test.assertTrue(player.getMainHandItem().isEmpty(),"Incomplete projection made a staff");
        SpellNet.handle(player,SpellNet.Action.EXPLOSION_PRESS);
        test.runAfterDelay(ExplosionCast.PROJECTION+1,()->{
            SpellNet.afterTick(player);
            test.assertTrue(player.getMainHandItem().is(CleaveTime.EXPLOSION_STAFF.get()),
                    "Staff was not placed before the end of the chant");
        });
        test.runAfterDelay((ExplosionCast.PROJECTION+ExplosionCast.CHARGE)-2,()->{
            SpellNet.handle(player,SpellNet.Action.EXPLOSION_RELEASE);
            SpellNet.handle(player,SpellNet.Action.EXPLOSION_PRESS);
            player.getInventory().selected=1; SpellNet.afterTick(player);
            player.getInventory().selected=0;
        });
        test.runAfterDelay((ExplosionCast.PROJECTION+ExplosionCast.CHARGE)*2+2,()->{
            SpellNet.handle(player,SpellNet.Action.EXPLOSION_RELEASE);
            test.assertTrue(player.getInventory().countItem(CleaveTime.EXPLOSION_STAFF.get())==1,
                    "Cancelling the chant or changing slots consumed the staff");
            test.assertTrue(level.getBlockState(target).is(Blocks.GRASS_BLOCK),
                    "Interrupted cast survived slot change");
            level.removeBlock(target,false); player.discard(); test.succeed();
        });
    }
    @GameTest(template="arena",batch="cleavetime_explosion")
    public static void explosionKeepsOneFrameCrossAndTwoFrameNegative(GameTestHelper test) {
        var eye=new Vec3(0,2,0);
        var cast=new ExplosionCast(UUID.randomUUID(),Vec3.ZERO,new Vec3(0,0,-1),new Vec3(0,0,-32),
                12,ExplosionCast.Stage.RELEASE,172);
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            ExplosionCast.CODEC.encode(buf,cast);
            test.assertTrue(cast.equals(ExplosionCast.CODEC.decode(buf)),"Cast packet lost its clock or aim");
        } finally { buf.release(); }
        long now=test.getLevel().getGameTime();
        var previous=new ExplosionCast(cast.owner(),cast.feet(),cast.forward(),cast.target(),
                now-160,ExplosionCast.Stage.RELEASE,now);
        var next=new ExplosionCast(cast.owner(),cast.feet(),cast.forward(),cast.target(),
                now,ExplosionCast.Stage.CHANT,now);
        previous.receive(test.getLevel());
        next.receive(test.getLevel());
        test.assertTrue(ExplosionCast.get(test.getLevel(),cast.owner())==next &&
                ExplosionCast.visible(test.getLevel()).contains(previous),"Second chant replaced the incoming blast");
        for (int frame=0;frame<=13;frame++) {
            double sample=cast.changed()+ExplosionCast.POINT+(frame+.5)/1.5;
            var planes=ExplosionScene.collect(cast,cast.feet(),eye,cast.forward(),1,sample);
            var expected=frame<3 ? ExplosionScene.Kind.CORE : frame==3 ? ExplosionScene.Kind.CROSS :
                    frame<11 ? ExplosionScene.Kind.WAVE : frame<13 ? ExplosionScene.Kind.NEGATIVE : ExplosionScene.Kind.FIRE;
            test.assertTrue(planes.stream().anyMatch(p->p.kind()==expected),"Wrong source beat at relative frame "+frame);
        }
        test.succeed();
    }
}
