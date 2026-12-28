package dev.cleavetime.net;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.net.SpellNet.Action;
import dev.cleavetime.vault.VaultCast;
import dev.cleavetime.vault.VaultPattern;
import dev.cleavetime.vault.VaultSignal;
import dev.cleavetime.vault.VaultTreasure;
import dev.cleavetime.ward.WardGeometry;
import io.netty.buffer.Unpooled;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class VaultGameTests {
    @GameTest(template="arena",batch="cleavetime_vault")
    public static void creativeShelvesSeparateTreasureFromCastingItems(GameTestHelper t) {
        var level = t.getLevel();
        var parameters = new CreativeModeTab.ItemDisplayParameters(level.enabledFeatures(), false, level.registryAccess());
        var vault = CleaveTime.VAULT_TAB.get();
        var magic = CleaveTime.MAGIC_TAB.get();
        vault.buildContents(parameters);
        magic.buildContents(parameters);
        var treasures = List.copyOf(vault.getDisplayItems());
        var expected=("silverwing tidefork eclipse shellcrescent sunspire blue_lotus "
                +"firewing star_ring ivory_fork sun_lotus nightfin skyneedle "
                +"jade_ring crimson_fork ripple dawnwing duskspire golden_crescent "
                +"jade_lotus frostspire moon_ring azurewing sunfork bloodfin "
                +"merodach dainsleif durandal harpe vajra caladbolg").split(" ");
        t.assertTrue(treasures.size() == expected.length && treasures.size() == VaultTreasure.values().length,
                "Expected one item per treasure, not one per firing slot");
        var diamond = Items.DIAMOND_SWORD.getDefaultInstance();
        int index = 0;
        for (var treasure : VaultTreasure.values()) {
            var stack = treasures.get(index++);
            t.assertTrue(BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(CleaveTime.id("vault_"+expected[index-1]))
                    && VaultTreasure.byId(treasure.id())==treasure && VaultTreasure.of(stack)==treasure
                    && stack.is(ItemTags.SWORDS) && stack.getMaxDamage() == diamond.getMaxDamage()
                    && diamond.get(DataComponents.ATTRIBUTE_MODIFIERS).equals(stack.get(DataComponents.ATTRIBUTE_MODIFIERS))
                    && SpellNet.relic(stack) == null && vault.getSearchTabDisplayItems().contains(stack),
                    "Missing, unusable or spell-bound treasure: " + treasure);
        }
        var casters = magic.getDisplayItems().stream().map(ItemStack::getItem).toList();
        t.assertTrue(casters.equals(List.of(CleaveTime.EXCALIBUR.get(), CleaveTime.MORGAN.get(),
                        CleaveTime.EA.get(), CleaveTime.EXPLOSION_STAFF.get(), CleaveTime.RHONGOMYNIAD.get()))
                && magic.getSearchTabDisplayItems().size() == 5
                && magic.getDisplayItems().stream().allMatch(stack -> SpellNet.relic(stack) != null),
                "Casting tab must contain exactly the five usable foci");
        t.succeed();
    }

    private static ServerPlayer choose(GameTestHelper t, int height) {
        var p = MindMenuTests.equip(t);
        var pos = Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(3, height, 3)));
        p.moveTo(pos.x, pos.y, pos.z, 0, 0);
        p.setNoGravity(true);
        var seal = MindDial.hit(222, 134);
        t.assertTrue(seal == MindDial.Seal.VAULT && MindDial.hit(195,155) == MindDial.Seal.EA, "Adjacent seals overlap");
        SpellNet.handle(p, seal.mode.select);
        return p;
    }

    private static IronGolem dummy(ServerPlayer p, double x, double z) {
        var target = EntityType.IRON_GOLEM.create(p.serverLevel());
        target.setNoAi(true);
        target.setNoGravity(true);
        target.setPos(p.position().add(x, 0, z));
        p.serverLevel().addFreshEntity(target);
        return target;
    }

    @GameTest(template="arena",batch="cleavetime_vault")
    public static void batchedTapsKeepBothBearings(GameTestHelper t) {
        var p=choose(t,122);
        var front=dummy(p,0,14);
        var side=dummy(p,14,0);
        SpellNet.handle(p,Action.VAULT_PRESS);
        SpellNet.handle(p,Action.VAULT_RELEASE);
        p.setYRot(-90);
        SpellNet.handle(p,Action.VAULT_PRESS);
        SpellNet.handle(p,Action.VAULT_RELEASE);
        p.setYRot(180);
        t.runAfterDelay(18,()->{
            try {
                t.assertTrue(front.getHealth()==90 && side.getHealth()==90,
                        "two taps lost an original bearing: "+front.getHealth()+" / "+side.getHealth());
                t.succeed();
            } finally { finish(p,front,side); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_vault")
    public static void hurtRetractsOnlyItsOwnBank(GameTestHelper t) {
        var a=choose(t,200);
        var b=choose(t,210);
        var one=dummy(a,0,16);
        var two=dummy(b,0,16);
        SpellNet.handle(a,Action.VAULT_PRESS);
        SpellNet.handle(b,Action.VAULT_PRESS);
        t.runAfterDelay(12,()->{
            a.hurtTime=10;
            SpellNet.afterTick(a);
            SpellNet.handle(a,Action.VAULT_RELEASE);
            SpellNet.handle(b,Action.VAULT_RELEASE);
        });
        t.runAfterDelay(34,()->{
            try {
                t.assertTrue(one.getHealth()==100 && two.getHealth()<100,
                        "cancellation crossed banks: "+one.getHealth()+" / "+two.getHealth());
                t.succeed();
            } finally { finish(a,one); finish(b,two); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_variants",timeoutTicks=126)
    public static void chainRestrainsThenLetsGo(GameTestHelper t) {
        var p=choose(t,58);
        var victim=mobile(p,13);
        var free=mobile(p,13);
        free.setPos(free.position().add(4,0,0));
        var baseline=free.position();
        var start=victim.position();
        SpellNet.handle(p,Action.SELECT_CHAIN);
        SpellNet.handle(p,Action.VAULT_PRESS);
        SpellNet.handle(p,Action.VAULT_RELEASE);
        SpellNet.handle(p,Action.SELECT_VAULT);
        t.runAfterDelay(11,()->{
            victim.setDeltaMovement(.52,0,0);
            free.setDeltaMovement(.52,0,0);
        });
        t.runAfterDelay(22,()->t.assertTrue(free.position().distanceTo(baseline)>1,
                "control golem did not move under the same impulse: "+free.position().distanceTo(baseline)));
        t.runAfterDelay(25,()->t.assertTrue(victim.position().distanceTo(start)<.12 && victim.getHealth()==100,
                "chain did not restrain harmlessly after switching spells "+victim.position().distanceTo(start)));
        t.runAfterDelay(91,()->victim.setDeltaMovement(.52,0,0));
        t.runAfterDelay(102,()->{
            try {
                t.assertTrue(victim.position().distanceTo(start)>1,"binding outlived the chain "+victim.position().distanceTo(start));
                t.succeed();
            } finally { finish(p,victim,free); }
        });
    }

    private static IronGolem mobile(ServerPlayer p,double distance) {
        var golem=dummy(p,0,distance);
        golem.setNoAi(false);
        golem.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0);
        return golem;
    }

    @GameTest(template="arena",batch="cleavetime_variants")
    public static void chainCannotReachThroughGlass(GameTestHelper t) {
        var p=choose(t,72);
        var victim=mobile(p,12);
        var start=victim.position();
        var wall=BlockPos.containing(p.getEyePosition().add(0,0,6));
        p.serverLevel().setBlockAndUpdate(wall,Blocks.GLASS.defaultBlockState());
        SpellNet.handle(p,Action.SELECT_CHAIN);
        SpellNet.handle(p,Action.VAULT_PRESS);
        SpellNet.handle(p,Action.VAULT_RELEASE);
        t.runAfterDelay(10,()->{
            p.serverLevel().removeBlock(wall,false);
            victim.setDeltaMovement(.6,0,0);
        });
        t.runAfterDelay(23,()->{
            try {
                t.assertTrue(victim.position().distanceTo(start)>1 && victim.getHealth()==100,
                        "obstructed movement "+victim.position().distanceTo(start)+" hp="+victim.getHealth());
                t.succeed();
            } finally { finish(p,victim); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_variants")
    public static void newWallBreaksActiveChain(GameTestHelper t) {
        var p=choose(t,91);
        var victim=mobile(p,14);
        var start=victim.position();
        var wall=BlockPos.containing(p.getEyePosition().add(0,0,6));
        SpellNet.handle(p,Action.SELECT_CHAIN);
        SpellNet.handle(p,Action.VAULT_PRESS);
        SpellNet.handle(p,Action.VAULT_RELEASE);
        t.runAfterDelay(12,()->victim.setDeltaMovement(.46,0,0));
        t.runAfterDelay(22,()->{
            t.assertTrue(victim.position().distanceTo(start)<.12,"lock missed before wall went up");
            p.serverLevel().setBlockAndUpdate(wall,Blocks.GLASS.defaultBlockState());
        });
        t.runAfterDelay(26,()->victim.setDeltaMovement(.46,0,0));
        t.runAfterDelay(37,()->{
            try {
                t.assertTrue(victim.position().distanceTo(start)>1,"chain persisted behind new glass");
                t.succeed();
            } finally {
                p.serverLevel().removeBlock(wall,false);
                finish(p,victim);
            }
        });
    }

    @GameTest(template="arena",batch="cleavetime_variants",timeoutTicks=100)
    public static void shieldStopsChainBeforeClasp(GameTestHelper t) {
        var p=choose(t,128);
        var guard=MindMenuTests.equip(t);
        var pos=p.position().add(0,0,14);
        guard.moveTo(pos.x,pos.y,pos.z,180,0);
        guard.setNoGravity(true);
        SpellNet.handle(guard,Action.SELECT_RHO_AIAS);
        SpellNet.handle(guard,Action.WARD_PRESS);
        var victim=mobile(p,13);
        var start=victim.position();
        t.runAfterDelay(WardGeometry.FULLY_OPEN+1,()->{
            t.assertTrue(SpellNet.ward(guard).struck()<0,"shield already hit before test");
            SpellNet.handle(p,Action.SELECT_CHAIN);
            SpellNet.handle(p,Action.VAULT_PRESS);
            SpellNet.handle(p,Action.VAULT_RELEASE);
            var frame=SpellNet.ward(guard);
            t.assertTrue(frame.struck()==p.serverLevel().getGameTime() && frame.hitLayer()>=0
                    && frame.mask()==WardGeometry.FULL,"chain must hit without breaking a fresh layer");
        });
        t.runAfterDelay(WardGeometry.FULLY_OPEN+12,()->victim.setDeltaMovement(.52,0,0));
        t.runAfterDelay(WardGeometry.FULLY_OPEN+24,()->{
            try {
                t.assertTrue(victim.position().distanceTo(start)>1 && victim.getHealth()==100,
                        "victim restrained despite interception "+victim.position().distanceTo(start));
                t.succeed();
            } finally { SpellNet.leave(guard); finish(p,guard,victim); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_variants",timeoutTicks=200)
    public static void canopyRequiresFullChargeAndLocksBearing(GameTestHelper t) {
        var p=choose(t,160);
        var target=dummy(p,0,16);
        var side=dummy(p,15,0);
        var opposite=dummy(p,-15,0);
        SpellNet.handle(p,Action.SELECT_VAULT_SKY);
        SpellNet.handle(p,Action.VAULT_PRESS);
        t.runAfterDelay(41,()-> SpellNet.handle(p,Action.VAULT_RELEASE));
        t.runAfterDelay(51,()->SpellNet.handle(p,Action.VAULT_PRESS));
        t.runAfterDelay(101,()->{
            t.assertTrue(target.getHealth()==100,"early release or a stray flank shot");
            SpellNet.handle(p,Action.VAULT_RELEASE);
            p.setYRot(-90);
        });
        t.runAfterDelay(127,()->t.assertTrue(target.getHealth()<=56 && side.getHealth()==100,
                "expected multiple waves along original bearing "+target.getHealth()+" / "+side.getHealth()));
        t.runAfterDelay(188,()->{
            try {
                t.assertTrue(side.getHealth()==100 && opposite.getHealth()==100,
                        "a delayed diagonal crossed a flank "+side.getHealth()+" / "+opposite.getHealth());
                t.succeed();
            } finally { finish(p,target,side,opposite); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_variants")
    public static void canopyAndChainWireRoundTrip(GameTestHelper t) {
        var p=choose(t,110);
        var f=VaultPattern.Frame.of(p,1);
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            var shots=new java.util.ArrayList<VaultPattern.Shot>();
            for(int n=0;n<VaultPattern.SKY_COUNT;n++) {
                int i=n+VaultPattern.SKY_FIRST;
                int tick=VaultPattern.opens(i);
                t.assertTrue(VaultPattern.skyCount(tick)>n && VaultPattern.skyCount(tick-1)<=n,"gate timing "+i);
                var origin=f.gate(i);
                t.assertTrue(shots.stream().noneMatch(s->s.gate().distanceToSqr(origin)<.25),"overlap "+i);
                var shot=f.skyShot(i,f.position(0,0,35));
                t.assertTrue(!shot.flank() && shot.sky() && shot.delay()<=32,"slot collision "+i);
                shots.add(shot);
            }
            t.assertTrue(shots.size()==1000 && shots.getLast().slot()==1077
                    && shots.stream().anyMatch(s->s.axis().x>.65)
                    && shots.stream().anyMatch(s->s.axis().x<-.65)
                    && shots.stream().anyMatch(s->s.axis().y<-.8),"missing diagonal or overhead approaches");
            var horizon=new VaultSignal.Horizon(f,f.position(0,0,35));
            t.assertTrue(horizon.forward().distanceToSqr(f.forward())<1.e-8,"vault points backwards");
            var v=new VaultSignal(8,20,73,VaultSignal.Stage.RELEASE_SKY,shots,horizon);
            VaultSignal.CODEC.encode(buf,v);
            p.setYRot(97);
            t.assertTrue(buf.readableBytes()<12288 && v.equals(VaultSignal.CODEC.decode(buf)) && !buf.isReadable()
                    && horizon.forward().dot(VaultPattern.Frame.of(p,1).forward())<0,"truncated or redirected canopy");
            var anchor=new VaultSignal.Anchor(p.position(),false);
            var parked=new VaultSignal(8,20,20,VaultSignal.Stage.PARK_SKY,shots,horizon,anchor,VaultTreasure.DAINSLEIF);
            VaultSignal.CODEC.encode(buf,parked);
            int whole=buf.readableBytes();
            var frozen=VaultSignal.CODEC.decode(buf);
            t.assertTrue(frozen.equals(parked) && !buf.isReadable(),"first viewer missed sky or foot position");
            var queued=new VaultSignal.Anchor(p.position(),true);
            var pulse=new VaultSignal(8,20,40,VaultSignal.Stage.PULSE,List.of(),null,queued);
            VaultSignal.CODEC.encode(buf,pulse);
            int bytes=buf.readableBytes();
            var cached=frozen.refresh(VaultSignal.CODEC.decode(buf));
            t.assertTrue(!buf.isReadable() && cached.anchor().queued() && cached.stamp()==40
                    && cached.shots()==frozen.shots() && cached.horizon()==frozen.horizon()
                    && whole<12288 && cached.featured()==VaultTreasure.DAINSLEIF
                    && cached.shots().stream().filter(s->cached.feature(s.slot())!=null).count()==1
                    && cached.feature(78)==VaultTreasure.DAINSLEIF
                    && bytes<48 && bytes*30<whole,"heartbeat rebuilt, lost or resent the bank");
            t.assertTrue(cached.refresh(new VaultSignal(8,19,45,VaultSignal.Stage.PULSE,List.of(),null,anchor))==cached
                    && cached.refresh(new VaultSignal(8,20,30,VaultSignal.Stage.PULSE,List.of(),null,anchor))==cached,
                    "stale refresh overwrote a different placement");
            t.assertTrue(Math.abs(anchor.remaining(p.position().add(0,12,16))-12)<.001,
                    "station meter must measure 3D distance");
            var h=new VaultSignal.Contacts(8,73,103,List.of(new VaultSignal.Hit(shots.getLast().slot(),
                    f.eye(),f.up(),VaultSignal.Surface.SHIELD)));
            VaultSignal.HIT_CODEC.encode(buf,h);
            t.assertTrue(h.equals(VaultSignal.HIT_CODEC.decode(buf)),"high-index contact wrapped");
            var q=new VaultSignal.Tether(8,2,73,160,f.eye(),0b100010,List.of(f.gate(1),f.gate(5)));
            VaultSignal.Tether.CODEC.encode(buf,q);
            t.assertTrue(q.equals(VaultSignal.Tether.CODEC.decode(buf)) && !buf.isReadable()
                    && q.until(130).mask()==0b100010,"missing gate shifted chain positions");
            t.succeed();
        } finally { buf.release();finish(p); }
    }

    @GameTest(template="arena",batch="cleavetime_stations",timeoutTicks=120)
    public static void standingBankSurvivesToolsAndDifferentSpell(GameTestHelper t) {
        var p=choose(t,76);
        var front=dummy(p,0,15);
        var side=dummy(p,15,0);
        SpellNet.handle(p,Action.VAULT_PARK);
        SpellNet.handle(p,Action.VAULT_RELEASE);
        t.runAfterDelay(6,()->{
            SpellNet.handle(p,Action.SELECT_CHAIN);
            p.setYRot(-90);
            p.getInventory().setItem(1,new net.minecraft.world.item.ItemStack(Blocks.STONE));
            p.getInventory().selected=1;
            p.setPos(p.position().add(-7,0,0));
        });
        t.runAfterDelay(65,()->{
            t.assertTrue(front.getHealth()==100 && side.getHealth()==100,"parked normal bank fired by itself");
            p.getInventory().selected=0;
            SpellNet.handle(p,Action.SELECT_VAULT);
            SpellNet.handle(p,Action.VAULT_FIRE);
            SpellNet.handle(p,Action.VAULT_FIRE);
        });
        t.runAfterDelay(71,()->SpellNet.handle(p,Action.VAULT_FIRE));
        t.runAfterDelay(99,()->{
            try {
                t.assertTrue(front.getHealth()<75 && side.getHealth()==100,"station turned, vanished or fired on stale click");
                t.succeed();
            } finally { finish(p,front,side); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_stations",timeoutTicks=145)
    public static void fullSkyFiresOnlyBeyondAnchorRadius(GameTestHelper t) {
        var p=choose(t,170);
        var front=dummy(p,0,16);
        var origin=p.position();
        SpellNet.handle(p,Action.SELECT_VAULT_SKY);
        SpellNet.handle(p,Action.VAULT_PARK);
        SpellNet.handle(p,Action.SELECT_CLEAVE);
        t.runAfterDelay(7,()->{
            p.setYRot(180);
            p.setPos(origin.add(VaultPattern.STATION_RANGE,0,0));
        });
        t.runAfterDelay(73,()->{
            t.assertTrue(front.getHealth()==100,"standing sky fired within the radius");
            p.setPos(origin.add(VaultPattern.STATION_RANGE+.2,0,0));
        });
        t.runAfterDelay(128,()->{
            try {
                t.assertTrue(front.getHealth()<=56,"leaving the radius did not release the locked sky");
                t.succeed();
            } finally { finish(p,front); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_stations",timeoutTicks=106)
    public static void earlyTriggerWaitsForOpeningAndDepartureDisarms(GameTestHelper t) {
        var p=choose(t,246);
        var other=choose(t,270);
        var a=dummy(p,0,16);
        var b=dummy(other,0,16);
        for (var owner:List.of(p,other)) {
            SpellNet.handle(owner,Action.VAULT_PARK);
            SpellNet.handle(owner,Action.VAULT_FIRE);
        }
        t.runAfterDelay(19,()->SpellNet.leave(other));
        t.runAfterDelay(39,()->t.assertTrue(a.getHealth()==100,"trigger bypassed opening time"));
        t.runAfterDelay(78,()->{
            try {
                t.assertTrue(a.getHealth()<75 && b.getHealth()==100,"lost early trigger or fired after leaving");
                t.succeed();
            } finally { finish(p,a); finish(other,b); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_stations",timeoutTicks=156)
    public static void recallCancelsQueuedAndReadyBanks(GameTestHelper t) {
        var p=choose(t,112);
        var target=dummy(p,0,15);
        SpellNet.handle(p,Action.SELECT_VAULT_SKY);
        SpellNet.handle(p,Action.VAULT_PARK);
        SpellNet.handle(p,Action.VAULT_FIRE);
        t.runAfterDelay(13,()->{
            SpellNet.handle(p,Action.VAULT_RECALL);
            SpellNet.handle(p,Action.VAULT_FIRE);
        });
        t.runAfterDelay(66,()->{
            t.assertTrue(target.getHealth()==100,"queued sky fired after recall");
            SpellNet.handle(p,Action.SELECT_VAULT);
            SpellNet.handle(p,Action.VAULT_PARK);
        });
        t.runAfterDelay(111,()->{
            SpellNet.handle(p,Action.VAULT_RECALL);
            SpellNet.handle(p,Action.VAULT_RECALL);
            p.setPos(p.position().add(34,0,0));
        });
        t.runAfterDelay(149,()->{
            try {
                t.assertTrue(target.getHealth()==100,"a recalled bank survived the radius trigger");
                t.succeed();
            } finally { finish(p,target); }
        });
    }

    private static void finish(ServerPlayer p, Entity... others) {
        SpellNet.leave(p);
        p.discard();
        for (var e : others) e.discard();
    }

    @GameTest(template="arena",batch="cleavetime_vault")
    public static void tapHasFlightAndKeepsReleaseBearing(GameTestHelper t) {
        var p = choose(t, 58);
        var target = dummy(p, 0, 16);
        var other = dummy(p, 12, 0);
        SpellNet.handle(p, Action.VAULT_PRESS);
        SpellNet.handle(p, Action.VAULT_RELEASE);
        p.setYRot(-90);
        SpellNet.handle(p, Action.SELECT_EA);
        t.runAfterDelay(5, () -> t.assertTrue(target.getHealth() == 100, "tap was hitscan"));
        t.runAfterDelay(15, () -> {
            try {
                t.assertTrue(target.getHealth() == 90 && other.getHealth() == 100, "a tap must hit once on the original bearing: "+target.getHealth()+"/"+other.getHealth()+" target "+target.position());
                t.assertTrue(p.getMainHandItem().isEmpty(), "treasure leaked into inventory");
                t.succeed();
            } finally { finish(p, target, other); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_vault")
    public static void newlyPlacedWallAndSlotChange(GameTestHelper t) {
        var p = choose(t, 70);
        var target = dummy(p, 0, 17);
        var wall = BlockPos.containing(p.getEyePosition().add(0, 0, 10));
        SpellNet.handle(p, Action.VAULT_PRESS);
        SpellNet.handle(p, Action.VAULT_RELEASE);
        t.runAfterDelay(5, () -> {
            for (int x=-2;x<=2;x++) p.serverLevel().setBlockAndUpdate(wall.offset(x,0,0), Blocks.GLASS.defaultBlockState());
            SpellNet.handle(p, Action.VAULT_PRESS);
            p.getInventory().selected = 1;
            SpellNet.afterTick(p);
            p.getInventory().selected = 0;
        });
        t.runAfterDelay(14, () -> {
            t.assertTrue(p.serverLevel().getBlockState(wall).is(Blocks.GLASS) && target.getHealth()==100, "wall was pierced or broken");
            for (int x=-2;x<=2;x++) p.serverLevel().removeBlock(wall.offset(x,0,0), false);
            SpellNet.handle(p, Action.VAULT_RELEASE);
        });
        t.runAfterDelay(32, () -> {
            try {
                t.assertTrue(target.getHealth()==100, "slot change left the bank armed");
                t.succeed();
            } finally { finish(p, target); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_vault", timeoutTicks=94)
    public static void barrageThenAimSalvoAtDifferentTarget(GameTestHelper t) {
        var p = choose(t, 83);
        var a = dummy(p, 0, 13);
        var b = dummy(p, 14, 0);
        SpellNet.handle(p, Action.VAULT_PRESS);
        t.runAfterDelay(44, () -> {
            t.assertTrue(a.getHealth() <= 86 && b.getHealth() == 100, "held flank shots did not fire repeatedly");
            p.setYRot(-90);
            SpellNet.handle(p, Action.VAULT_RELEASE);
        });
        t.runAfterDelay(67, () -> {
            try {
                t.assertTrue(b.getHealth() < 80, "charged volley failed to converge on new aim: "+b.getHealth()+" pos="+b.position());
                t.succeed();
            } finally { finish(p, a, b); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_vault", timeoutTicks=94)
    public static void sevenPetalsCatchApproachingTreasures(GameTestHelper t) {
        var p = choose(t, 103);
        var guard = MindMenuTests.equip(t);
        var pos = p.position().add(0,0,14);
        guard.moveTo(pos.x,pos.y,pos.z,180,0);
        guard.setNoGravity(true);
        SpellNet.handle(guard, Action.SELECT_RHO_AIAS);
        SpellNet.handle(guard, Action.WARD_PRESS);
        var a = dummy(p, 0, 13);
        t.runAfterDelay(WardGeometry.FULLY_OPEN + 1, () -> SpellNet.handle(p,Action.VAULT_PRESS));
        t.runAfterDelay(WardGeometry.FULLY_OPEN + 32, () -> {
            try {
                t.assertTrue(SpellNet.ward(guard).mask() < 127 && a.getHealth() == 100, "projectiles bypassed shield layers");
                t.succeed();
            } finally { SpellNet.leave(guard); finish(p, guard, a); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_vault")
    public static void tapDoesNotSwallowNextHold(GameTestHelper t) {
        var p = choose(t, 131);
        var b = dummy(p, 15, 0);
        SpellNet.handle(p, Action.VAULT_PRESS);
        SpellNet.handle(p, Action.VAULT_RELEASE);
        t.runAfterDelay(1, () -> {
            p.setYRot(-90);
            SpellNet.handle(p, Action.VAULT_PRESS);
        });
        t.runAfterDelay(29, () -> {
            try {
                t.assertTrue(b.getHealth()<100, "the next hold was ignored");
                t.succeed();
            } finally { finish(p, b); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_vault")
    public static void cancelRetractsPrimedFlank(GameTestHelper t) {
        var p = choose(t, 142);
        var target = dummy(p, 0, 14);
        SpellNet.handle(p, Action.VAULT_PRESS);
        t.runAfterDelay(12, () -> SpellNet.handle(p, Action.CANCEL));
        t.runAfterDelay(28, () -> {
            try {
                t.assertTrue(target.getHealth()==100, "a primed gate fired after cancellation: "+target.getHealth());
                t.succeed();
            } finally { finish(p, target); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_vault")
    public static void interruptedFlightKeepsOnlyLaunchedShot(GameTestHelper t) {
        var p = choose(t, 153);
        var target = dummy(p, 0, 24);
        SpellNet.handle(p, Action.VAULT_PRESS);
        t.runAfterDelay(16, () -> {
            t.assertTrue(target.getHealth()==100, "test target was too close");
            p.getInventory().selected = 1;
            SpellNet.afterTick(p);
        });
        t.runAfterDelay(31, () -> {
            try {
                t.assertTrue(target.getHealth()==93, "the launched flight must survive a slot change");
                t.succeed();
            } finally { finish(p, target); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_vault")
    public static void batchedTapThenHold(GameTestHelper t) {
        var p = choose(t, 167);
        var a = dummy(p, 0, 15);
        var b = dummy(p, 16, 0);
        SpellNet.handle(p, Action.VAULT_PRESS);
        SpellNet.handle(p, Action.VAULT_RELEASE);
        p.setYRot(-90);
        SpellNet.handle(p, Action.VAULT_PRESS);
        t.runAfterDelay(27, () -> {
            try {
                t.assertTrue(a.getHealth()==90 && b.getHealth()<100, "batched second press lost: "+a.getHealth()+" / "+b.getHealth());
                t.succeed();
            } finally { finish(p, a, b); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_vault")
    public static void interruptQueuedHoldBeforeItOpens(GameTestHelper t) {
        var p = choose(t, 197);
        var target = dummy(p, 16, 0);
        SpellNet.handle(p, Action.VAULT_PRESS);
        SpellNet.handle(p, Action.VAULT_RELEASE);
        p.setYRot(-90);
        SpellNet.handle(p, Action.VAULT_PRESS);
        SpellNet.handle(p, Action.CANCEL);
        t.runAfterDelay(28, () -> {
            try {
                t.assertTrue(target.getHealth()==100, "cancelled re-press still fired");
                t.succeed();
            } finally { finish(p, target); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_vault",timeoutTicks=92)
    public static void volleyCannotCrossSolidWall(GameTestHelper t) {
        var p = choose(t, 180);
        var target = dummy(p, 0, 12);
        var wall = BlockPos.containing(p.getEyePosition().add(0,0,1));
        for (int i=-7;i<=7;i++) for (int j=-3;j<=8;j++)
            p.serverLevel().setBlockAndUpdate(wall.offset(i,j,0),Blocks.GLASS.defaultBlockState());
        var frame = VaultPattern.Frame.of(p,1);
        var toward = VaultCast.aim(p,frame);
        var side = frame.position(.32,0,.08);
        var blade = new VaultPattern.Shot(0,side,toward.subtract(side).normalize(),0);
        double shown = VaultCast.clearLength(p.level(),blade,blade.ready());
        t.assertTrue(shown<blade.ready() && blade.point(shown).distanceTo(toward)<.001, "preview pokes through glass");
        SpellNet.handle(p, Action.VAULT_PRESS);
        t.runAfterDelay(41, () -> SpellNet.handle(p, Action.VAULT_RELEASE));
        t.runAfterDelay(69, () -> {
            try {
                t.assertTrue(target.getHealth()==100, "near wall leaked a shot");
                for (int i=-7;i<=7;i++) for (int j=-3;j<=8;j++)
                    t.assertTrue(p.serverLevel().getBlockState(wall.offset(i,j,0)).is(Blocks.GLASS), "terrain damaged");
                t.succeed();
            } finally {
                for (int i=-7;i<=7;i++) for (int j=-3;j<=8;j++)
                    p.serverLevel().removeBlock(wall.offset(i,j,0),false);
                finish(p,target);
            }
        });
    }

    @GameTest(template="arena",batch="cleavetime_vault")
    public static void bankSequenceAndNetwork(GameTestHelper t) {
        var p = choose(t, 116);
        try {
            t.assertTrue(VaultPattern.count(5)==1 && VaultPattern.count(40)==72, "tap / full bank");
            p.setXRot(-90);
            var f = VaultPattern.Frame.of(p,1);
            Vec3 near = f.position(0,0,.75);
            Vec3 front = VaultCast.origin(p,f,near,0);
            t.assertTrue(front.subtract(f.eye()).dot(f.forward()) < .75 &&
                    f.gate(71).equals(VaultCast.origin(p,f,near,71)), "near aim reverses a gate or collapses the arch");
            var shots = new java.util.ArrayList<VaultPattern.Shot>();
            for (int i=0;i<72;i++) {
                Vec3 pos = f.gate(i);
                Vec3 target = f.position(0,0,VaultPattern.RANGE);
                var shot = new VaultPattern.Shot(i,pos,target.subtract(pos).normalize(),i/8);
                t.assertTrue(shot.point(shot.limit(f.eye())).distanceTo(target)<.001, "range varies with row");
                t.assertTrue(shots.stream().noneMatch(s -> s.gate().distanceToSqr(pos)<.36), "overlapping vertical gates");
                int age = VaultPattern.opens(i);
                t.assertTrue(VaultPattern.count(age)>i && (i==0 || VaultPattern.count(age-1)<=i), "activation order");
                shots.add(shot);
            }
            var eyeRay = new VaultPattern.Shot(0, Vec3.ZERO, new Vec3(0,0,1),0);
            t.assertTrue(eyeRay.visibleLength(new Vec3(0,0,.48),2)==0
                    && Math.abs(eyeRay.visibleLength(new Vec3(0,0,2),2)-1.15)<.001
                    && eyeRay.visibleLength(new Vec3(1.1,0,2),2)==2
                    && eyeRay.visibleLength(new Vec3(0,0,-1),2)==2, "near clipping removed an off-axis blade");
            var flank = new VaultSignal(78,182,192,VaultSignal.Stage.FLANK,
                    List.of(new VaultPattern.Shot(72,f.gate(72),f.forward(),4)));
            t.assertTrue(flank.primedFlank(78,182,195) && !flank.primedFlank(78,182,196)
                    && !flank.primedFlank(79,182,195) && !flank.primedFlank(78,184,195), "retraction crossed a cast boundary");
            var signal = new VaultSignal(78,182,222,VaultSignal.Stage.SALVO,List.copyOf(shots));
            var buf = new FriendlyByteBuf(Unpooled.buffer());
            try {
                VaultSignal.CODEC.encode(buf, signal);
                t.assertTrue(buf.readableBytes()<4096 && signal.equals(VaultSignal.CODEC.decode(buf)) && !buf.isReadable(), "volley packet");
                var lead=new VaultSignal(78,182,222,VaultSignal.Stage.SALVO,List.copyOf(shots),null,null,VaultTreasure.MERODACH);
                VaultSignal.CODEC.encode(buf,lead);
                t.assertTrue(buf.readableBytes()<4096 && lead.equals(VaultSignal.CODEC.decode(buf))
                        && lead.feature(0)==VaultTreasure.MERODACH && lead.feature(1)==null,"single leader packet");
            } finally { buf.release(); }
            t.succeed();
        } finally { finish(p); }
    }
}
