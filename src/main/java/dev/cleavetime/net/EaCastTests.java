package dev.cleavetime.net;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.ea.EaCast;
import dev.cleavetime.ea.EaDischargeWind;
import dev.cleavetime.ea.EaRift;
import dev.cleavetime.ea.EaSignal;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class EaCastTests {
    private static ServerPlayer choose(GameTestHelper test) {
        var actor = MindMenuTests.equip(test);
        actor.setGameMode(GameType.SURVIVAL);
        Vec3 feet = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(3, 96, 3)));
        actor.moveTo(feet.x, feet.y, feet.z, 0, 0);
        SpellNet.handle(actor, SpellNet.Action.SELECT_EA);
        return actor;
    }

    @GameTest(template = "arena", batch = "cleavetime_ea_hold")
    public static void earlyReleaseAndSlotInterruptRestoreGravity(GameTestHelper test) {
        var actor = choose(test);
        var gravity = actor.getAttribute(Attributes.GRAVITY);
        var extra = new AttributeModifier(CleaveTime.id("test_gravity"), .02, AttributeModifier.Operation.ADD_VALUE);
        gravity.addTransientModifier(extra);
        double initial = gravity.getValue();
        try {
            SpellNet.handle(actor, SpellNet.Action.EA_PRESS);
            test.assertTrue(gravity.getValue() == initial, "Drawing on the ground changed an existing gravity modifier");
            SpellNet.handle(actor, SpellNet.Action.EA_RISE);
            test.assertTrue(gravity.getValue() == 0, "Choosing ascent must suspend gravity");
            SpellNet.handle(actor, SpellNet.Action.EA_RELEASE);
            test.assertTrue(actor.getMainHandItem().isEmpty() && gravity.getValue() == initial,
                    "An early release created the sword or removed another gravity modifier");
            actor.setGameMode(GameType.CREATIVE);
            actor.getAbilities().flying = true;
            actor.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(CleaveTime.EA.get()));
            SpellNet.handle(actor, SpellNet.Action.EA_PRESS);
            SpellNet.handle(actor, SpellNet.Action.EA_RISE);
            actor.getInventory().selected = 1;
            SpellNet.afterTick(actor);
            test.assertTrue(gravity.getValue() == initial && actor.getAbilities().flying
                            && actor.getInventory().countItem(CleaveTime.EA.get()) == 1,
                    "Slot change must cancel without changing creative flight or inventory");
        } finally {
            gravity.removeModifier(extra.id());
            SpellNet.leave(actor);
            actor.discard();
        }
        test.succeed();
    }

    @GameTest(template = "arena", batch = "cleavetime_ea_controls", timeoutTicks = EaCast.READY_TICKS + EaCast.IGNITION_TICKS + 12)
    public static void groundCastKeepsLocomotionAndTakesAimOnRelease(GameTestHelper test) {
        var actor = choose(test);
        var level = actor.serverLevel();
        Vec3 start = actor.position();
        actor.setNoGravity(true);
        var target = targetAt(level, start.add(0, 0, -7));
        float health = target.getHealth();
        double gravity = actor.getAttributeValue(Attributes.GRAVITY);
        SpellNet.handle(actor, SpellNet.Action.EA_PRESS);
        test.runAfterDelay(EaCast.DRAW_TICKS + 1, () -> {
            Vec3 strafe = new Vec3(.35, 0, .2);
            actor.setDeltaMovement(strafe);
            actor.setYRot(85);
            actor.setXRot(-23);
            SpellNet.afterTick(actor);
            test.assertTrue(actor.getDeltaMovement().equals(strafe) && actor.getXRot() == -23 && actor.getYRot() == 85
                            && actor.getAttributeValue(Attributes.GRAVITY) == gravity && actor.getMainHandItem().is(CleaveTime.EA.get()),
                    "Ground charge overrode movement, orientation, gravity or the projected sword");
        });
        test.runAfterDelay(EaCast.READY_TICKS + 2, () -> {
            actor.setPos(start);
            actor.setXRot(0);
            actor.setYRot(180);
            SpellNet.handle(actor, SpellNet.Action.EA_RELEASE);
            actor.setYRot(0);
            test.assertTrue(!actor.hasEffect(MobEffects.SLOW_FALLING), "A standing cast granted a forced descent");
        });
        test.runAfterDelay(EaCast.READY_TICKS + EaCast.IGNITION_TICKS + 6, () -> {
            test.assertTrue(target.getHealth() < health, "The cast did not follow the last aim before release");
            SpellNet.leave(actor);
            target.discard();
            actor.discard();
            test.succeed();
        });
    }

    private static net.minecraft.world.entity.animal.IronGolem targetAt(net.minecraft.server.level.ServerLevel level, Vec3 position) {
        var target = EntityType.IRON_GOLEM.create(level);
        target.setNoAi(true);
        target.setNoGravity(true);
        target.setPos(position);
        level.addFreshEntity(target);
        return target;
    }

    private static final int OVERCHARGED = EaCast.READY_TICKS + 160;

    @GameTest(template = "arena", batch = "cleavetime_ea_signals")
    public static void storedWindFollowsBothDrawPathsAndEndsWithTheDischarge(GameTestHelper test) {
        Vec3 source = Vec3.ZERO, target = new Vec3(0,0,92);
        for (boolean vault : new boolean[]{true,false}) {
            int ready = EaCast.readyTicks(vault);
            test.assertTrue(EaCast.powerAt(ready,vault)==1 && EaCast.powerAt(ready+40,vault)==4
                    && EaCast.powerAt(ready+187,vault)==15 && EaCast.powerAt(ready+12000,vault)==15,
                    "The sustained charge did not follow the holy-sword curve on both draw paths");
        }
        for (double flight : new double[]{2,33,78,EaRift.FEED_TICKS+3,EaRift.LIFETIME-.5}) {
            var base=EaDischargeWind.angles(flight,source,target,source,1,7);
            var full=EaDischargeWind.angles(flight,source,target,source,15,7);
            test.assertTrue(base.lengthSqr()>0 && full.length()>base.length(),
                    "The gust stopped before the tail or did not respond to stored charge at "+flight);
        }
        test.assertTrue(EaDischargeWind.angles(-1,source,target,source,15,7).lengthSqr()==0
                && EaDischargeWind.angles(EaRift.LIFETIME,source,target,source,15,7).lengthSqr()==0
                && EaDischargeWind.angles(56,source,target,new Vec3(140,0,12),15,7).lengthSqr()==0,
                "Wind escaped the discharge interval or the local pressure field");
        test.succeed();
    }

    @GameTest(template = "arena", batch = "cleavetime_ea_reuse",
            timeoutTicks = 2 * EaCast.DRAW_TICKS + EaCast.IN_HAND_READY_TICKS + EaCast.IGNITION_TICKS + 12)
    public static void cancellingTheDrawAndReusingTheFormedSword(GameTestHelper test) {
        var actor = choose(test);
        actor.setNoGravity(true);
        actor.setYRot(0);
        actor.setXRot(0);
        var target = targetAt(actor.serverLevel(), actor.position().add(0, 0, 8));
        float fullHealth = target.getHealth();
        int cancelled = EaCast.DRAW_TICKS - 1;
        int formed = cancelled + EaCast.DRAW_TICKS;
        int fired = formed + EaCast.IN_HAND_READY_TICKS;
        SpellNet.handle(actor, SpellNet.Action.EA_PRESS);
        test.runAfterDelay(cancelled, () -> {
            SpellNet.handle(actor, SpellNet.Action.EA_RELEASE);
            test.assertTrue(actor.getMainHandItem().isEmpty(), "Releasing during the last lift tick kept an unfinished sword");
            SpellNet.handle(actor, SpellNet.Action.EA_PRESS);
        });
        test.runAfterDelay(formed, () -> {
            SpellNet.handle(actor, SpellNet.Action.EA_RELEASE);
            test.assertTrue(actor.getMainHandItem().is(CleaveTime.EA.get()), "The completed draw lost the inventory sword");
            SpellNet.handle(actor, SpellNet.Action.EA_PRESS);
        });
        test.runAfterDelay(fired, () -> {
            test.assertTrue(target.getHealth() == fullHealth, "A cancelled or held cast fired");
            SpellNet.handle(actor, SpellNet.Action.EA_RELEASE);
        });
        test.runAfterDelay(fired + EaCast.IGNITION_TICKS + 5, () -> {
            test.assertTrue(Math.abs(fullHealth - target.getHealth() - 48) < .09
                            && actor.getInventory().countItem(CleaveTime.EA.get()) == 1,
                    "The in-hand sword should fire once at base power without repeating the treasury");
            target.discard();
            SpellNet.leave(actor);
            actor.discard();
            test.succeed();
        });
    }

    @GameTest(template = "arena", batch = "cleavetime_ea_sustain", timeoutTicks = OVERCHARGED + EaCast.IGNITION_TICKS + 37)
    public static void oneContinuousHoldStoresMorePressureUntilRelease(GameTestHelper test) {
        var actor = choose(test);
        var level = actor.serverLevel();
        actor.setNoGravity(true);
        Vec3 impactPosition = actor.position().add(0, 0, 8);
        var target = targetAt(level, impactPosition);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(700);
        target.setHealth(700);
        target.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DAMAGE_RESISTANCE,2000,3));
        float fullHealth = target.getHealth();
        long started = level.getGameTime();
        SpellNet.handle(actor, SpellNet.Action.EA_PRESS);
        test.runAfterDelay(EaCast.DRAW_TICKS + 1, () -> SpellNet.afterTick(actor));
        test.runAfterDelay(EaCast.READY_TICKS + 66, () -> {
            test.assertTrue(actor.getMainHandItem().is(CleaveTime.EA.get()) && target.getHealth() == fullHealth,
                    "Crossing the ready threshold fired the sword or interrupted the hold");
            SpellNet.handle(actor, SpellNet.Action.EA_PRESS);
        });
        test.runAfterDelay(OVERCHARGED, () -> {
            test.assertTrue(target.getHealth() == fullHealth && actor.getInventory().countItem(CleaveTime.EA.get()) == 1,
                    "A sustained hold emitted an attack or duplicated the relic");
            test.assertTrue(Math.abs(EaCast.powerAt(level.getGameTime() - started) - 13) < .003,
                    "Eight seconds beyond readiness should store thirteen times base power");
            actor.setYRot(0);
            actor.setXRot(0);
            SpellNet.handle(actor, SpellNet.Action.EA_RELEASE);
        });
        test.runAfterDelay(OVERCHARGED + EaCast.IGNITION_TICKS + 17, () -> {
            test.assertTrue(Math.abs((fullHealth - target.getHealth()) - .2 * dev.cleavetime.ea.EaRift.damage(13)) < .09,
                    "The longer hold did not deliver its stored power on impact: " + (fullHealth - target.getHealth()));
            target.setPos(impactPosition);
            target.setDeltaMovement(Vec3.ZERO);
            target.setHealth(fullHealth);
            SpellNet.handle(actor, SpellNet.Action.EA_RELEASE);
        });
        test.runAfterDelay(OVERCHARGED + EaCast.IGNITION_TICKS + 31, () -> {
            test.assertTrue(target.getHealth() == fullHealth, "Duplicate button-up launched another shot");
            SpellNet.leave(actor);
            target.discard();
            actor.discard();
            test.succeed();
        });
    }

    @GameTest(template = "arena", batch = "cleavetime_ea_ceiling")
    public static void ascentRespectsCeilingAndWorldTop(GameTestHelper test) {
        var actor = choose(test);
        Vec3 feet = actor.position();
        BlockPos roof = actor.blockPosition().above(6);
        var level = actor.serverLevel();
        var old = level.getBlockState(roof);
        try {
            level.setBlockAndUpdate(roof, Blocks.STONE.defaultBlockState());
            for (int age = 0; age < 65; age++) {
                EaCast.guide(actor, true);
                actor.move(MoverType.SELF, actor.getDeltaMovement());
            }
            test.assertTrue(actor.getY() > feet.y + 3 && actor.getBoundingBox().maxY <= roof.getY() + .001,
                    "The cast must rise and stop under a solid ceiling");
            level.removeBlock(roof, false);
            double blocked = actor.getY();
            EaCast.guide(actor, true);
            actor.move(MoverType.SELF, actor.getDeltaMovement());
            test.assertTrue(actor.getY() > blocked && actor.getY() - blocked < .75,
                    "Waiting under a roof accumulated a jump in altitude");
            int ceiling = level.getMaxBuildHeight();
            actor.setPos(feet.x, ceiling - actor.getBbHeight() - .25, feet.z);
            for (int i = 0; i < 10; i++) {
                EaCast.guide(actor, true);
                actor.move(MoverType.SELF, actor.getDeltaMovement());
            }
            test.assertTrue(Math.abs(actor.getBoundingBox().maxY - ceiling) < .001
                            && Math.abs(actor.getDeltaMovement().y) < .001,
                    "Ascent continued past the dimension ceiling");
        } finally {
            level.setBlockAndUpdate(roof, old);
            SpellNet.leave(actor);
            actor.discard();
        }
        test.succeed();
    }

    @GameTest(template = "arena", batch = "cleavetime_ea_hold")
    public static void jumpCanPauseAndResumeWithoutEndingCharge(GameTestHelper test) {
        var actor = choose(test);
        double start = actor.getY(), gravity = actor.getAttributeValue(Attributes.GRAVITY);
        try {
            SpellNet.handle(actor, SpellNet.Action.EA_PRESS);
            SpellNet.handle(actor, SpellNet.Action.EA_HOVER);
            test.assertTrue(actor.getAttributeValue(Attributes.GRAVITY) == gravity, "Key-up initiated flight");
            SpellNet.handle(actor, SpellNet.Action.EA_RISE);
            moveDuringCharge(actor, 85);
            double pause = actor.getY();
            test.assertTrue(pause > start + 40, "Holding jump stopped at the old lift height");
            SpellNet.handle(actor, SpellNet.Action.EA_HOVER);
            moveDuringCharge(actor, 40);
            test.assertTrue(Math.abs(actor.getY() - pause) < .001 && actor.getAttributeValue(Attributes.GRAVITY) == 0,
                    "Releasing jump drifted or dropped the caster");
            actor.setDeltaMovement(.31, 0, -.18);
            SpellNet.afterTick(actor);
            test.assertTrue(actor.getDeltaMovement().equals(new Vec3(.31, 0, -.18)), "Hover changed horizontal controls");
            actor.setDeltaMovement(Vec3.ZERO);
            SpellNet.handle(actor, SpellNet.Action.EA_RISE);
            moveDuringCharge(actor, 50);
            test.assertTrue(actor.getY() > pause + 20, "Pressing jump again failed to resume ascent");
            SpellNet.handle(actor, SpellNet.Action.CANCEL);
            var slow = actor.getEffect(MobEffects.SLOW_FALLING);
            test.assertTrue(actor.getAttributeValue(Attributes.GRAVITY) == gravity && actor.getDeltaMovement().y == 0
                            && slow != null && slow.getDuration() > 180,
                    "Cancelling high up lost takeoff height, carried thrust or left gravity disabled");
        } finally {
            SpellNet.leave(actor);
            actor.discard();
        }
        test.succeed();
    }

    @GameTest(template = "arena", batch = "cleavetime_ea_hold")
    public static void descentCanFollowACraterButNeverReplacesAnotherEffect(GameTestHelper test) {
        var actor = choose(test);
        try {
            actor.setOnGround(false);
            var effect = new net.minecraft.world.effect.MobEffectInstance(MobEffects.SLOW_FALLING, 8);
            actor.addEffect(effect);
            long now = actor.level().getGameTime();
            var landing = new EaCast.Descent(effect, now + 120);
            test.assertTrue(landing.tick(actor) && effect.getDuration() > 10, "Protection expired above the crater");
            test.assertTrue(!new EaCast.Descent(effect, now).tick(actor), "Descent outlived its deadline");
            actor.setOnGround(true);
            test.assertTrue(!landing.tick(actor), "Protection continued after landing");
            actor.setOnGround(false);
            actor.removeEffect(MobEffects.SLOW_FALLING);
            test.assertTrue(!landing.tick(actor) && !actor.hasEffect(MobEffects.SLOW_FALLING), "Cleansed effect returned");
            var other = new net.minecraft.world.effect.MobEffectInstance(MobEffects.SLOW_FALLING, 6);
            actor.addEffect(other);
            test.assertTrue(!landing.tick(actor) && other.getDuration() == 6, "Extended an unrelated effect");
        } finally {
            SpellNet.leave(actor);
            actor.discard();
        }
        test.succeed();
    }

    private static void moveDuringCharge(ServerPlayer actor, int steps) {
        for (int i = 0; i < steps; i++) {
            SpellNet.afterTick(actor);
            actor.move(MoverType.SELF, actor.getDeltaMovement());
        }
    }

    @GameTest(template = "arena", batch = "cleavetime_ea_release", timeoutTicks = EaCast.READY_TICKS + EaCast.IGNITION_TICKS + 60)
    public static void projectedSwordFiresOnlyOnReleaseAndKeepsAim(GameTestHelper test) {
        var level = test.getLevel();
        var actor = choose(test);
        actor.setNoGravity(true);
        Vec3 feet = actor.position();
        var target = targetAt(level, feet.add(8, 0, 0));
        float health = target.getHealth();
        SpellNet.handle(actor, SpellNet.Action.EA_PRESS);
        SpellNet.handle(actor, SpellNet.Action.EA_RISE);
        test.runAfterDelay(EaCast.DRAW_TICKS + 1, () -> {
            SpellNet.afterTick(actor);
            test.assertTrue(actor.getMainHandItem().is(CleaveTime.EA.get()), "The same slot must receive a real sword");
        });
        test.runAfterDelay(EaCast.READY_TICKS + 48, () -> {
            test.assertTrue(target.getHealth() == health && actor.getAttributeValue(Attributes.GRAVITY) == 0,
                    "A held charge released itself or stopped hovering");
            moveDuringCharge(actor, 100);
            test.assertTrue(actor.getY() > feet.y + 50, "The projected sword could not ascend past the old ceiling");
            SpellNet.handle(actor, SpellNet.Action.EA_HOVER);
            target.setPos(actor.position().add(8, 0, 0));
            actor.setOnGround(false);
            actor.setYRot(-90);
            SpellNet.handle(actor, SpellNet.Action.EA_RELEASE);
            actor.setYRot(90);
            test.assertTrue(actor.hasEffect(MobEffects.SLOW_FALLING) && actor.getAttributeValue(Attributes.GRAVITY) > 0,
                    "Releasing in midair must restore weight and grant a safe descent");
        });
        test.runAfterDelay(EaCast.READY_TICKS + EaCast.IGNITION_TICKS + 52, () -> {
            test.assertTrue(target.getHealth() < health, "The rift missed the saved release axis");
            SpellNet.handle(actor, SpellNet.Action.EA_PRESS);
            SpellNet.handle(actor, SpellNet.Action.CANCEL);
            test.assertTrue(actor.getInventory().countItem(CleaveTime.EA.get()) == 1, "Reusing the sword duplicated it");
            SpellNet.leave(actor);
            target.discard();
            actor.discard();
            test.succeed();
        });
    }

    @GameTest(template = "arena", batch = "cleavetime_ea_signals")
    public static void oneActorsNewHoldKeepsBothReleasedFaults(GameTestHelper test) {
        var level = test.getLevel();
        long now = level.getGameTime();
        var first = new EaSignal(72, EaSignal.Stage.RELEASE, now, new Vec3(5, 6, 7), new Vec3(0, 1, 0),
                true, new EaSignal.Lift(now, 79.5), OVERCHARGED, 36.75f);
        var second = new EaSignal(73, EaSignal.Stage.RELEASE, now, Vec3.ZERO, new Vec3(0, 0, 1));
        var next = new EaSignal(72, EaSignal.Stage.HOLD, now + 1, Vec3.ZERO, new Vec3(1, 0, 0),
                true, new EaSignal.Lift(now + 5, 81.25));
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            EaSignal.CODEC.encode(buf, first);
            var shot = EaSignal.CODEC.decode(buf);
            test.assertTrue(shot.equals(first) && Math.abs(shot.power() - 13) < .00001,
                    "An observer without a prior hold must receive the actual release power");
            shot.receive(level);
            second.receive(level);
            EaSignal.CODEC.encode(buf, next);
            EaSignal.CODEC.decode(buf).receive(level);
            test.assertTrue(next.equals(EaSignal.held(level, 72)) && EaSignal.latestRelease(level, 72) == null
                            && second.equals(EaSignal.latestRelease(level, 73)) && EaSignal.releases(level).contains(first),
                    "The new hold must supersede only its own arm animation");
            EaSignal.dismissHold(level, 72);
            next.receive(level);
            test.assertTrue(EaSignal.held(level, 72) == null && EaSignal.releases(level).size() == 2,
                    "A late heartbeat replayed a cancelled hold or cleared an independent rift");
        } finally {
            buf.release();
            EaSignal.bind(null);
        }
        test.succeed();
    }
}
