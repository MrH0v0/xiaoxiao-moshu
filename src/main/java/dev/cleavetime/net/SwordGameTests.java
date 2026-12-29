package dev.cleavetime.net;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.net.SpellNet.Action;
import dev.cleavetime.sword.SwordBeam;
import dev.cleavetime.sword.SwordCut;
import dev.cleavetime.sword.SwordForm;
import dev.cleavetime.sword.SwordTremor;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class SwordGameTests {
    @GameTest(template="arena", batch="cleavetime_swords")
    public static void tremorFollowsTheEruption(GameTestHelper test) {
        for (SwordForm form : SwordForm.values()) {
            Vec3 foot=new Vec3(0,60,40), start=foot.add(0,0,-40);
            var beam=new SwordBeam(5,form,start,foot,null,foot,120,form.chargeTicks);
            double strike=form.impactTick+40/form.blocksPerTick;
            double onset=strike+(form==SwordForm.MORGAN?10.18:.04)*SwordForm.ENERGY_STRETCH;
            Vec3 near=foot.add(0,0,-10), far=foot.add(0,0,-100);
            Vec3 peak=SwordTremor.angles(beam,onset+1,near,0);
            test.assertTrue(SwordTremor.angles(beam,onset-.01,near,0).length()==0
                    && peak.x< -2, "Missing impulse at column onset");
            test.assertTrue(SwordTremor.angles(beam,onset+1,far,0).length()<.5*peak.length()
                    && SwordTremor.angles(beam,onset+1,foot.add(0,SwordTremor.radius(beam),0),0).length()==0,
                    "Tremor does not fall off from the endpoint");
            test.assertTrue(SwordTremor.angles(beam,onset+30,near,0).length()<.35*peak.length()
                    && SwordTremor.angles(beam,onset+64,near,0).length()==0, "Tremor outlives the column");
            var air=new SwordBeam(5,form,start,foot,null,null,120,form.chargeTicks);
            test.assertTrue(SwordTremor.angles(air,onset+1,near,0).length()==0
                    && SwordTremor.limit(peak,0).length()==0
                    && SwordTremor.limit(peak.scale(20),1).length()<4.5, "Unexpected or excessive camera motion");
        }
        test.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_swords")
    public static void risingChargeSweepsAndRepels(GameTestHelper test) {
        for(var form:SwordForm.values())try(var a=new Arena(test,206)){
            Mob near=a.pig(3,-1.2,0),far=a.pig(17,-1.2,0),air=a.pig(3,6,0),hidden=a.pig(0,-1.2,6);
            var cover=BlockPos.containing(a.feet).south(3);
            a.player.serverLevel().setBlockAndUpdate(cover,Blocks.STONE.defaultBlockState());
            try {
                a.act(form==SwordForm.MORGAN ? Action.SELECT_MORGAN:Action.SELECT_EXCALIBUR);
                a.startCharge();
                a.ticks((int)form.pulseBirth(0));
                test.assertTrue(near.getHealth()==100,"Damage preceded the first visible wave");
                a.ticks(3);
                float h=near.getHealth();
                test.assertTrue(h<100 && far.getHealth()==100 && near.getDeltaMovement().x>0 &&
                        near.getDeltaMovement().length()<.30,"Wrong arrival or charge impulse");
                near.invulnerableTime=0;
                a.ticks(8);
                test.assertTrue(near.getHealth()==h && far.getHealth()<100 && far.getHealth()>h &&
                        hidden.getHealth()==100 && air.getHealth()==100,"Pulse repeated, lacked falloff or pierced cover");
                a.ticks(form.fullChargeTicks());
                near.invulnerableTime=0;
                h=near.getHealth();
                a.ticks(14);
                test.assertTrue(near.getHealth()<h,"Full hold stopped emitting waves");
                a.act(Action.CANCEL);
                h=near.getHealth();near.invulnerableTime=0;a.ticks(22);
                test.assertTrue(near.getHealth()==h,"Charge continued after cancel");
            } finally {a.player.serverLevel().removeBlock(cover,false);}
        }
        test.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_swords")
    public static void passingFringeDoesNotStopTheBeam(GameTestHelper test) {
        for(var form:SwordForm.values())try(var a=new Arena(test,222)){
            var inner=a.pig(12,form.radius+1.05);
            var outer=a.pig(12,form.pathWidth(form.chargeTicks)+.05);
            var miss=a.pig(12,form.pathWidth(form.chargeTicks)+1.);
            var target=a.pig(36,0);
            var flight=new SwordBeam.Flight(SwordBeam.prepare(a.player,form));
            test.assertTrue(flight.predict(a.player,0).end().x>a.feet.x+34,"A graze became the endpoint");
            for(int k=0;k<form.impactTick+1;k++)flight.advance(a.player);
            test.assertTrue(inner.getHealth()==100 && outer.getHealth()==100,"Fringe outran the beam");
            while(flight.travelling())flight.advance(a.player);
            test.assertTrue(inner.getHealth()<outer.getHealth() && outer.getHealth()<100 &&
                    miss.getHealth()==100 && !target.isAlive(),"Wrong graze or lost downstream impact");
        }
        test.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_swords")
    public static void rejectedSwordHitsNeedAnotherLiveContact(GameTestHelper test) {
        for (var form : SwordForm.values()) try (var a = new Arena(test,new BlockPos(2,125,2),true)) {
            var direct=a.pig(5.5,0);
            var stayed=a.pig(5.5,1.5);
            var escaped=a.pig(5.5,-1.5);
            var immune=a.pig(5.5,14,0);
            var normal=a.pig(1,0);
            for (var e:a.targets) {
                e.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
                e.setHealth(1000);
                e.setInvulnerable(e!=normal);
            }
            var flight=new SwordBeam.Flight(SwordBeam.prepare(a.player,form));
            for(int i=0;i<30 && flight.travelling();i++) flight.advance(a.player);
            test.assertTrue(!flight.travelling() && direct.getHealth()==1000 && stayed.getHealth()==1000
                    && escaped.getHealth()==1000 && normal.getHealth()==1000-form.damage,"Wrong first contact "+form);
            direct.setInvulnerable(false);
            stayed.setInvulnerable(false);
            escaped.setInvulnerable(false);
            escaped.setPos(a.feet.add(5.5,0,32));
            int hits=0;
            for(int tick=0;tick<180;tick++) {
                float before=direct.getHealth();
                for (var e:a.targets) e.invulnerableTime=0;
                boolean done=flight.advance(a.player);
                if (direct.getHealth()<before) hits++;
                if(done)break;
            }
            test.assertTrue(hits==1 && stayed.getHealth()<1000 && stayed.getHealth()>=1000-form.damage
                    && escaped.getHealth()==1000 && immune.getHealth()==1000 && normal.getHealth()==1000-form.damage,
                    "Lost live contact, repeated damage or hit outside beam "+form+" hits="+hits+" stayed="+stayed.getHealth());
        }
        test.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_swords")
    public static void swordDamageIgnoresOnlyThePreviousHurtCooldown(GameTestHelper test) {
        for (var form: SwordForm.values()) try(var a=new Arena(test,116)) {
            var l=test.getLevel();
            var mob=a.pig(5,0);
            mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
            mob.setHealth(1000);
            test.assertTrue(mob.hurt(l.damageSources().magic(),300)
                    && !mob.hurt(l.damageSources().magic(),5),"Vanilla control did not establish cooldown");
            SwordBeam.cast(a.player,form);
            test.assertTrue(mob.getHealth()==700-form.damage && !mob.hurt(l.damageSources().magic(),5),
                    "Sword lost damage or changed unrelated cooldown "+form+" hp="+mob.getHealth());
        }
        test.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_swords")
    public static void verticalJetReachesElevatedAndLateTargetsOnce(GameTestHelper test) {
        for(var form:SwordForm.values())try(var a=new Arena(test,235)){
            a.pig(10,0);
            var target=a.pig(10,63,0);
            var miss=a.pig(10,62,10);
            target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500); target.setHealth(500);
            var flight=new SwordBeam.Flight(SwordBeam.prepare(a.player,form));
            while(flight.travelling())flight.advance(a.player);
            test.assertTrue(target.getHealth()==500,"Column dealt damage before it rose");
            for(int k=0;k<form.burstDelay()+28;k++)flight.advance(a.player);
            float health=target.getHealth();
            test.assertTrue(health<500 && health>500-form.damage && miss.getHealth()==100,"Vertical column or its height falloff missing");
            target.invulnerableTime=0;
            miss.setPos(target.position().add(0,0,1));
            for(int k=0;k<6;k++)flight.advance(a.player);
            test.assertTrue(target.getHealth()==health && miss.getHealth()<100,"Repeated column damage or missed a late entrant");
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void assemblyAndGripContributeZeroCharge(GameTestHelper test) {
        for (var form : SwordForm.values()) {
            try (var a = new Arena(test, 95)) {
                a.act(form == SwordForm.MORGAN ? Action.SELECT_MORGAN : Action.SELECT_EXCALIBUR);
                Mob target=a.pig(5,0);
                for (int stop : new int[]{form.projectionTicks()-1, form.projectionTicks(), form.introTicks()-1}) {
                    a.player.getInventory().selected = stop < form.projectionTicks() ? 0 : stop == form.projectionTicks() ? 1 : 2;
                    a.act(Action.SWORD_PRESS);
                    a.ticks(stop);
                    a.act(Action.SWORD_PRESS);
                    var state=SpellNet.state(a.player);
                    test.assertTrue(state.introTicks()==stop && state.swordTicks()==-1,
                            "Charge started or repeated press restarted projection");
                    var stack=a.player.getMainHandItem();
                    test.assertTrue(stop<form.projectionTicks()?stack.isEmpty():SpellNet.relic(stack)==state.mode(),
                            "Sword must become an item precisely at the end of projection");
                    a.act(Action.SWORD_RELEASE);
                    a.ticks(form.impactTick+3);
                    test.assertTrue(a.player.getMainHandItem()==stack,"Cancelling grip removed or replaced the sword");
                    test.assertTrue(SpellNet.state(a.player).introTicks()==-1 && target.getHealth()==100,
                            "Preparation survived release or dealt damage");
                }
                a.startCharge();
                test.assertTrue(SpellNet.state(a.player).swordTicks()==0,"Two-hand contact must start at zero");
                a.ticks(1);
                test.assertTrue(SpellNet.state(a.player).swordTicks()==1,"First charge tick missing");
                a.player.getInventory().setItem(a.player.getInventory().selected,new ItemStack(CleaveTime.STAFF.get()));
                a.ticks(1);
                a.act(Action.SWORD_PRESS);
                MindMenu.input(a.player,MindMenu.OPEN);
                test.assertTrue(!SpellNet.canCast(a.player) && SpellNet.state(a.player).swordTicks()==-1
                        && SpellNet.state(a.player).introTicks()==-1,"A held legacy item allowed casting");
            }
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void projectedSwordCanBeStoredDroppedAndReused(GameTestHelper test) {
        for(var form:SwordForm.values()) try(var a=new Arena(test,96)) {
            var inv=a.player.getInventory();
            var item=form==SwordForm.MORGAN?CleaveTime.MORGAN.get():CleaveTime.EXCALIBUR.get();
            a.act(form==SwordForm.MORGAN?Action.SELECT_MORGAN:Action.SELECT_EXCALIBUR);
            a.act(Action.SWORD_PRESS);
            a.ticks(form.projectionTicks()-1);
            var occupied=new ItemStack(net.minecraft.world.item.Items.STONE);
            inv.setItem(0,occupied);
            a.ticks(1);
            test.assertTrue(inv.getItem(0)==occupied && SpellNet.state(a.player).introTicks()<0,
                    "Projection replaced an occupied slot");
            inv.selected=1;
            a.startCharge();
            a.ticks(form.chargeTicks);
            var stack=inv.getItem(1);
            a.act(Action.SWORD_RELEASE);
            a.ticks(100);
            test.assertTrue(stack.is(item) && inv.getItem(1)==stack && inv.countItem(item)==1,
                    "Release must leave the same sword in the hand");
            inv.selected=2;
            a.act(Action.SELECT_CLEAVE);
            inv.setItem(4,inv.removeItem(1,1));
            inv.load(inv.save(new net.minecraft.nbt.ListTag()));
            inv.selected=4;
            a.act(Action.SWORD_PRESS);
            a.ticks(form.gripTicks()-1);
            test.assertTrue(SpellNet.state(a.player).swordTicks()==-1,"Reused sword skipped grip");
            a.ticks(1);
            test.assertTrue(SpellNet.state(a.player).swordTicks()==0 && inv.countItem(item)==1,
                    "Saved sword could not charge without projecting again");
            var dropped=a.player.drop(inv.removeItem(4,1),false);
            a.ticks(1);
            test.assertTrue(SpellNet.state(a.player).swordTicks()==-1 && inv.countItem(item)==0
                    && SpellNet.state(a.player).mode()==SpellNet.Mode.CLEAVE,
                    "Dropping a sword must stop charging and restore the empty-hand spell");
            dropped.setNoPickUpDelay();
            dropped.playerTouch(a.player);
            test.assertTrue(inv.countItem(item)==1,"Dropped sword could not be picked up");
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void projectedSwordsHitAsMainHandWeapons(GameTestHelper test) {
        var sharpness = test.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolderOrThrow(Enchantments.SHARPNESS);
        for (var form : SwordForm.values()) try (var a = new Arena(test, 90)) {
            a.act(form == SwordForm.MORGAN ? Action.SELECT_MORGAN : Action.SELECT_EXCALIBUR);
            a.act(Action.SWORD_PRESS);
            a.ticks(form.projectionTicks());
            a.act(Action.CANCEL);
            var p = a.player;
            var sword = p.getMainHandItem();
            test.assertTrue(sword.is(ItemTags.SWORDS) && !sword.isDamageableItem(), "Wrong projected item: " + form);
            p.setNoGravity(true);
            var target = a.pig(2, 0);
            int base = form == SwordForm.EXCALIBUR ? 10 : 11;
            for (boolean enchanted : List.of(false, true)) {
                if (enchanted) sword.enchant(sharpness, 5);
                for (int i = 0; i < 20; i++) p.doTick();
                test.assertTrue(Math.abs(p.getAttributeValue(Attributes.ATTACK_SPEED) - 1.6) < .001,
                        "Wrong sword swing rate: " + form);
                target.invulnerableTime = 0;
                float before = target.getHealth();
                p.attack(target);
                float hit = before - target.getHealth();
                test.assertTrue(hit == base + (enchanted ? 3 : 0), form + " melee damage: " + hit);
            }
            target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);
            target.setHealth(500);
            target.invulnerableTime = 0;
            SwordBeam.cast(p, form);
            test.assertTrue(500 - target.getHealth() == form.damage, "Melee bonuses changed beam damage: " + form);
            p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            p.setItemInHand(InteractionHand.OFF_HAND, sword);
            p.doTick();
            test.assertTrue(p.getAttributeValue(Attributes.ATTACK_DAMAGE) == 1, "Offhand granted melee damage");
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void swordEnchantingFiltersDurabilityEvenInMixedBooks(GameTestHelper test) {
        var registry = test.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        var sharpness = registry.getHolderOrThrow(Enchantments.SHARPNESS);
        var unbreaking = registry.getHolderOrThrow(Enchantments.UNBREAKING);
        var mending = registry.getHolderOrThrow(Enchantments.MENDING);
        try (var a = new Arena(test, 92)) {
            var p = a.player;
            for (var item : List.of(CleaveTime.EXCALIBUR.get(), CleaveTime.MORGAN.get())) {
                var sword = new ItemStack(item);
                for (var key : List.of(Enchantments.SHARPNESS, Enchantments.SMITE, Enchantments.BANE_OF_ARTHROPODS,
                        Enchantments.SWEEPING_EDGE, Enchantments.KNOCKBACK, Enchantments.FIRE_ASPECT, Enchantments.LOOTING))
                    test.assertTrue(sword.isPrimaryItemFor(registry.getHolderOrThrow(key)), "Missing " + key);
                test.assertTrue(!sword.isPrimaryItemFor(unbreaking) && !sword.isPrimaryItemFor(mending),
                        "Table may offer durability enchantments");
                var table = new EnchantmentMenu(1, p.getInventory(), ContainerLevelAccess.create(p.serverLevel(), p.blockPosition()));
                table.getSlot(0).set(sword.copy());
                test.assertTrue(table.clickMenuButton(p, 0) && table.getSlot(0).getItem().isEnchanted(),
                        "Table failed to enchant " + item);
                for (var mode : List.of(GameType.SURVIVAL, GameType.CREATIVE)) {
                    p.setGameMode(mode);
                    var anvil = new AnvilMenu(2, p.getInventory());
                    anvil.getSlot(0).set(sword.copy());
                    for (var banned : List.of(unbreaking, mending)) {
                        var book = new ItemStack(Items.ENCHANTED_BOOK);
                        EnchantmentHelper.updateEnchantments(book, e -> e.set(banned, 1));
                        anvil.getSlot(1).set(book);
                        test.assertTrue(anvil.getSlot(2).getItem().isEmpty(), mode + " allowed " + banned);
                    }
                    var mixed = new ItemStack(Items.ENCHANTED_BOOK);
                    EnchantmentHelper.updateEnchantments(mixed, e -> {
                        e.set(sharpness, 5);
                        e.set(unbreaking, 3);
                        e.set(mending, 1);
                    });
                    anvil.getSlot(1).set(mixed);
                    var result = anvil.getSlot(2).getItem().getTagEnchantments();
                    test.assertTrue(result.getLevel(sharpness) == 5 && result.size() == 1, mode + " mishandled mixed book");
                    anvil.getSlot(0).set(new ItemStack(Items.DIAMOND_SWORD));
                    test.assertTrue(anvil.getSlot(2).getItem().getTagEnchantments().size() == 3, "Vanilla sword was restricted");
                }
            }
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void swordplayLinksOnlyOnContact(GameTestHelper test) {
        for(var form:SwordForm.values())try(var a=new Arena(test,72)) {
            a.arm(form);
            boolean dark=form==SwordForm.MORGAN;
            var first=a.pig(2,0);
            var side=a.pig(2,.96);
            a.player.setOnGround(true);
            a.act(Action.SWORD_ATTACK);
            a.meleeTicks(1);
            a.act(Action.SWORD_ATTACK);
            test.assertTrue(first.getHealth()==100,"Early or duplicate hit "+form);
            a.meleeTicks(1);
            test.assertTrue(first.getHealth()==(dark?89:90) && side.getHealth()==(dark?97:100),
                    form+" opening "+first.getHealth()+" / "+side.getHealth());
            first.discard();
            side.discard();
            a.meleeTicks(13);
            var second=a.pig(2,0);
            var flank=a.pig(2,1.5);
            a.act(Action.SWORD_ATTACK);
            a.meleeTicks(2);
            test.assertTrue(second.getHealth()==(dark?87:89) && flank.getHealth()==(dark?92:94),
                    form+" return "+second.getHealth()+" / "+flank.getHealth());
            second.discard();
            flank.discard();
            a.meleeTicks(13);
            var far=a.pig(5.3,0);
            a.act(Action.SWORD_ATTACK);
            a.meleeTicks(4);
            test.assertTrue(far.getHealth()==(dark?83:85),form+" finish "+far.getHealth());
            far.discard();
            a.meleeTicks(15);
            a.act(Action.SWORD_ATTACK);
            a.meleeTicks(15);
            var afterMiss=a.pig(2,0);
            a.act(Action.SWORD_ATTACK);
            a.meleeTicks(2);
            test.assertTrue(afterMiss.getHealth()==(dark?89:90),"Whiff advanced chain "+form);
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void swordplaySustainedChainAndExpiry(GameTestHelper test) {
        for(var form:SwordForm.values())try(var a=new Arena(test,73)) {
            a.arm(form);
            var foe=a.pig(2,0);
            Vec3 spawn=foe.position();
            boolean dark=form==SwordForm.MORGAN;
            // Keep real hurt frames and attack recharge. The test target only resists displacement.
            int[] intervals={13,13,17,30,14};
            int[] damage=dark?new int[]{11,13,17,11,11}:new int[]{10,11,15,10,10};
            for(int n=0;n<intervals.length;n++) {
                float before=foe.getHealth();
                a.act(Action.SWORD_ATTACK);
                for(int i=0;i<intervals[n];i++) {
                    a.meleeTicks(1);
                    foe.tick();
                    foe.setDeltaMovement(Vec3.ZERO);
                    foe.setPos(spawn);
                }
                test.assertTrue(before-foe.getHealth()==damage[n],form+" chain step "+n+" damage "+(before-foe.getHealth()));
            }
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void swordplayBackStepsOrGuards(GameTestHelper test) {
        try(var a=new Arena(test,75)) {
            a.arm(SwordForm.EXCALIBUR);
            a.player.setOnGround(true);
            var foe=a.pig(2,0);
            a.act(Action.SWORD_BACK);
            test.assertTrue(a.player.getDeltaMovement().x<-.6,"No retreat");
            a.meleeTicks(2);
            test.assertTrue(foe.getHealth()<100 && foe.getDeltaMovement().x>.5,"Retreat did not separate");
        }
        var l=test.getLevel();
        for(int mode=0;mode<3;mode++)try(var a=new Arena(test,new BlockPos(2,75,2),true)) {
            a.arm(SwordForm.MORGAN);
            var p=a.player;
            var foe=a.pig(mode==1?-2:2,0);
            a.act(Action.SWORD_BACK);
            a.meleeTicks(mode==2?7:2);
            float health=p.getHealth();
            p.hurt(l.damageSources().mobAttack(foe),10);
            float loss=health-p.getHealth();
            test.assertTrue(loss==(mode==0?2:10),"Guard direction/time "+mode+" loss "+loss);
            test.assertTrue(foe.getHealth()==100,"Instant counter");
            a.meleeTicks(2);
            test.assertTrue(foe.getHealth()==(mode==0?84:100),"Counter "+mode+" hp "+foe.getHealth());
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void swordplayBranchesRespectWallsAndSwaps(GameTestHelper test) {
        for(var form:SwordForm.values()) {
            boolean dark=form==SwordForm.MORGAN;
            try(var a=new Arena(test,76)) {
                a.arm(form);
                a.player.setSprinting(true);
                a.player.setOnGround(true);
                var foe=a.pig(3.95,0);
                a.act(Action.SWORD_ATTACK);
                double dash=a.player.getDeltaMovement().x;
                test.assertTrue(dash>.5 && (dash>.8)!=dark,form+" dash "+dash);
                a.meleeTicks(3);
                test.assertTrue(foe.getHealth()<100,form+" rush missed");
            }
            try(var a=new Arena(test,76)) {
                a.arm(form);
                a.player.setShiftKeyDown(true);
                var front=a.pig(2,0);
                var side=a.pig(3,2.8);
                var behind=a.pig(5,0);
                var wall=BlockPos.containing(a.player.getEyePosition()).east(4);
                test.getLevel().setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());
                try {
                    a.act(Action.SWORD_ATTACK);
                    a.meleeTicks(5);
                    test.assertTrue(front.getHealth()==(dark?82:87) && side.getHealth()==(dark?86:100),
                            form+" heavy "+front.getHealth()+" / "+side.getHealth());
                    test.assertTrue(behind.getHealth()==100 && test.getLevel().getBlockState(wall).is(Blocks.STONE),
                            form+" heavy passed through or broke stone");
                } finally { test.getLevel().removeBlock(wall,false); }
            }
            try(var a=new Arena(test,76)) {
                a.arm(form);
                var foe=a.pig(2,0);
                a.act(Action.SWORD_ATTACK);
                a.player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(CleaveTime.EA.get()));
                a.meleeTicks(15);
                a.act(Action.SWORD_ATTACK);
                a.meleeTicks(5);
                test.assertTrue(foe.getHealth()==100,"Weapon swap retained a pending hit");
            }
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void swordplayStrokeCodecAndChargePriority(GameTestHelper test) {
        for(var form:SwordForm.values())try(var a=new Arena(test,78)) {
            for(var move:SwordCut.Move.values()) {
                var buf=new FriendlyByteBuf(Unpooled.buffer());
                try {
                    var stroke=new SwordCut(a.player.getId(),form,move);
                    SwordCut.CODEC.encode(buf,stroke);
                    test.assertTrue(stroke.equals(SwordCut.CODEC.decode(buf)) && !buf.isReadable(),"Lost stroke data");
                    var impact=new SwordCut.Impact(a.player.getId(),form,move,a.player.getLookAngle(),
                            java.util.List.of(a.player.position(),a.player.getEyePosition()));
                    SwordCut.Impact.CODEC.encode(buf,impact);
                    test.assertTrue(impact.equals(SwordCut.Impact.CODEC.decode(buf)) && !buf.isReadable(),
                            "Lost sword contact positions");
                } finally { buf.release(); }
            }
            a.arm(form);
            var foe=a.pig(2,0);
            a.act(Action.SWORD_ATTACK);
            a.act(Action.SWORD_PRESS);
            a.act(Action.SWORD_ATTACK);
            a.meleeTicks(form.gripTicks());
            test.assertTrue(foe.getHealth()==100 && SpellNet.state(a.player).swordTicks()==0,
                    "Left click interfered with grip "+form);
            a.act(Action.CANCEL);
        }
        test.succeed();
    }

    private static final class Arena implements AutoCloseable {
        final ServerPlayer player;
        final Vec3 feet;
        final List<Mob> targets = new ArrayList<>();

        Arena(GameTestHelper test, int height) {
            this(test, new BlockPos(2, height, 2));
        }

        Arena(GameTestHelper test, BlockPos start) {
            this(test,start,false);
        }

        Arena(GameTestHelper test, BlockPos start, boolean survival) {
            player = survival ? guardPlayer(test) : test.makeMockServerPlayerInLevel();
            player.setGameMode(survival ? GameType.SURVIVAL : GameType.CREATIVE);
            player.getInventory().setItem(0, ItemStack.EMPTY);
            player.getInventory().selected = 0;
            feet = Vec3.atBottomCenterOf(test.absolutePos(start));
            player.moveTo(feet.x, feet.y, feet.z, -90, 0);
        }

        // The stock mock always reports creative, even after a game mode change.
        private static ServerPlayer guardPlayer(GameTestHelper test) {
            var l=test.getLevel();
            var cookie=net.minecraft.server.network.CommonListenerCookie.createInitial(
                    new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"guard"),false);
            var p=new ServerPlayer(l.getServer(),l,cookie.gameProfile(),cookie.clientInformation());
            var connection=new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
            new io.netty.channel.embedded.EmbeddedChannel(connection);
            l.getServer().getPlayerList().placeNewPlayer(connection,p,cookie);
            for(int i=0;i<61;i++)p.tick(); // Wait out spawn protection, independent of the melee clock.
            return p;
        }

        Mob pig(double x, double z) { return pig(x,0,z); }

        Mob pig(double x,double y,double z) {
            var level = player.serverLevel();
            var target = EntityType.PIG.create(level);
            target.setNoAi(true);
            target.setNoGravity(true);
            target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
            target.setHealth(100);
            target.setPos(feet.add(x, y+player.getEyeHeight()-.40, z));
            level.addFreshEntity(target);
            targets.add(target);
            return target;
        }

        void ticks(int count) {
            for (int i=0; i<count; i++) SpellNet.afterTick(player);
        }

        void arm(SwordForm form) {
            player.setGameMode(GameType.SURVIVAL);
            player.setNoGravity(true);
            player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(
                    form==SwordForm.MORGAN ? CleaveTime.MORGAN.get() : CleaveTime.EXCALIBUR.get()));
            meleeTicks(24);
        }

        void meleeTicks(int count) {
            for(int i=0;i<count;i++) {
                player.doTick();
                SpellNet.afterTick(player);
            }
        }

        void startCharge() {
            act(Action.SWORD_PRESS);
            var form = SpellNet.state(player).mode().sword;
            ticks(player.getMainHandItem().isEmpty() ? form.introTicks() : form.gripTicks());
        }

        void act(Action action) { SpellNet.handle(player, action); }

        @Override public void close() {
            targets.forEach(Mob::discard);
            player.discard();
        }
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void travellingSwordCutsOnlyArrivedGround(GameTestHelper test) {
        for (SwordForm form : SwordForm.values()) {
            boolean dark = form == SwordForm.MORGAN;
            try (var a = new Arena(test, dark ? 94 : 82)) {
                var level = a.player.serverLevel();
                BlockPos ground = BlockPos.containing(a.feet).below();
                BlockPos near = ground.east(6), far = ground.east(26), edge = near.south(3);
                BlockPos chest = near.east(), unbreakable = near.west(), water = near.east(3);
                List<BlockPos> fixture = List.of(near,near.below(),far,edge,chest,unbreakable,water);
                for (var pos : fixture) level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(chest,Blocks.CHEST.defaultBlockState());
                level.setBlockAndUpdate(unbreakable,Blocks.BEDROCK.defaultBlockState());
                level.setBlockAndUpdate(water,Blocks.WATER.defaultBlockState());
                try {
                    var flight = new SwordBeam.Flight(SwordBeam.prepare(a.player,form));
                    for(int t=0;t<form.impactTick;t++)flight.advance(a.player);
                    test.assertTrue(level.getBlockState(near).is(Blocks.STONE),"Terrain moved during the windup");
                    for(int t=form.impactTick;t<(int)Math.ceil(form.impactTick+10/form.blocksPerTick);t++)flight.advance(a.player);
                    test.assertTrue(level.getBlockState(near).isAir() && level.getBlockState(near.below()).isAir()
                            && level.getBlockState(far).is(Blocks.STONE),"Terrain did not follow the travelling front");
                    test.assertTrue(level.getBlockState(water).isAir() && level.getBlockState(chest).is(Blocks.CHEST)
                            && level.getBlockState(unbreakable).is(Blocks.BEDROCK),"Water or protected blocks mishandled");
                    test.assertTrue(level.getBlockState(edge).isAir()==dark,"The two physical trench widths were identical");
                    for(int t=0;t<Math.ceil(26/form.blocksPerTick);t++)flight.advance(a.player);
                    test.assertTrue(level.getBlockState(far).isAir(),"The far bank never opened");
                } finally { for (var pos : fixture) level.removeBlock(pos,false); }
            }
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void goldWaitsForReleaseThenUsesCurrentAimOnce(GameTestHelper test) {
        try (var a = new Arena(test, 38)) {
            // Test the stroke above the low charge waves. Ground targets are covered separately.
            var near = a.pig(4, .52, 0);
            var grazing = a.pig(5, .52, 1.8);
            var outside = a.pig(5, .52, 2.35);
            var behind = a.pig(14, .52, 0);
            BlockPos wall = BlockPos.containing(a.player.getEyePosition()).east(12);
            test.getLevel().setBlockAndUpdate(wall.above(), Blocks.STONE.defaultBlockState());
            test.getLevel().setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
            try {
                a.act(Action.SELECT_EXCALIBUR);
                a.startCharge();
                a.ticks(39);
                a.act(Action.SWORD_RELEASE);
                test.assertTrue(near.getHealth()==100 && SpellNet.state(a.player).swordTicks()==-1, "Early release fired gold");
                a.player.moveTo(a.feet.x, a.feet.y, a.feet.z-5, 0, 0);
                a.startCharge();
                a.ticks(17);
                a.act(Action.SWORD_PRESS);
                a.ticks(23);
                a.ticks(12);
                test.assertTrue(SpellNet.state(a.player).swordTicks()==52 && near.getHealth()==100, "Ready hold fired or restarted");
                a.player.moveTo(a.feet.x, a.feet.y, a.feet.z, -90, 0);
                a.act(Action.SWORD_RELEASE);
                test.assertTrue(near.getHealth()==100, "Gold dealt damage before the blade struck");
                a.player.setYRot(90);
                a.act(Action.SWORD_PRESS);
                a.ticks(SwordForm.EXCALIBUR.impactTick-1);
                test.assertTrue(near.getHealth()==100 && SpellNet.state(a.player).swordTicks()==-1,
                        "A committed sword fired early or allowed a second charge");
                a.ticks(1);
                test.assertTrue(near.getHealth()==100, "Gold hit before its front left the blade");
                a.ticks(1);
                float health = near.getHealth();
                test.assertTrue(health<100 && grazing.getHealth()<100 && outside.getHealth()<100,
                        "First target failed to trigger splash on arrival");
                a.ticks(30);
                test.assertTrue(behind.getHealth()==100 && test.getLevel().getBlockState(wall).isAir(),
                        "Gold must fracture its contact and stop damage at the original wall");
                near.invulnerableTime = 0;
                a.act(Action.SWORD_RELEASE);
                test.assertTrue(near.getHealth()==health, "A second release damaged the target again");
            } finally { test.getLevel().removeBlock(wall, false); test.getLevel().removeBlock(wall.above(),false); }
            test.succeed();
        }
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void fullHorizontalStrokeIgnoresFlankAndClearsTheHilt(GameTestHelper test) {
        for(var form:SwordForm.values()) try(var a=new Arena(test,180)) {
            var overlap=a.pig(.8,0);
            var flank=a.pig(.9,8);
            var downstream=a.pig(12,8);
            var centre=a.pig(22,0);
            // A second, off-axis hit after the first travelling slice is still a full hit.
            for(var e:List.of(flank,downstream)) {
                e.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
                e.setHealth(1000);
            }
            var ray=SwordBeam.prepare(a.player,form,form.fullChargeTicks());
            var shot=new SwordBeam.Flight(ray);
            double stop=centre.getBoundingBox().minX-a.feet.x;
            test.assertTrue(SwordBeam.sight(a.player,form,form.fullChargeTicks())==centre,
                    "Blade light missed the intercept or marked a passing hit");
            centre.setInvisible(true);
            test.assertTrue(SwordBeam.sight(a.player,form,form.fullChargeTicks())==null,
                    "Blade light revealed an invisible intercept");
            centre.setInvisible(false);
            test.assertTrue(Math.abs(shot.predict(a.player,0).end().x-a.feet.x-stop)<.01,
                    "Full power pulled the endpoint off aim");
            for(int i=0;i<form.impactTick+1;i++)shot.advance(a.player);
            test.assertTrue(shot.travelling() && !overlap.isAlive() && !flank.isAlive()
                    && downstream.isAlive() && centre.isAlive(), "Premature landing or lost launch damage");
            for(int i=1;i<Math.ceil(stop/form.blocksPerTick);i++) {
                test.assertTrue(shot.travelling() && centre.isAlive(),"Wide stroke ended before the aimed mob");
                shot.advance(a.player);
            }
            test.assertTrue(!shot.travelling() && !downstream.isAlive() && !centre.isAlive(),
                    "Wide damage or direct endpoint missed");
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void launchClearanceStillRespectsWallsAndAimedDives(GameTestHelper test) {
        for(var form:SwordForm.values()) try(var a=new Arena(test,184)) {
            var wall=BlockPos.containing(a.player.getEyePosition()).east(1);
            var level=a.player.serverLevel();
            var behind=a.pig(9,0);
            level.setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());
            try {
                var shot=new SwordBeam.Flight(SwordBeam.prepare(a.player,form,form.fullChargeTicks()));
                test.assertTrue(SwordBeam.sight(a.player,form,form.fullChargeTicks())==null,
                        "Blade light revealed a mob behind a close wall");
                test.assertTrue(shot.predict(a.player,0).hitFace()==Direction.WEST,
                        "Launch clearance pierced a close wall");
            } finally { level.removeBlock(wall,false); }
            test.assertTrue(SwordBeam.sight(a.player,form,form.fullChargeTicks())==behind,
                    "Blade light failed to pick up the exposed target");
            a.player.setXRot(90);
            var target=a.pig(0,-1.74,0);
            var shot=new SwordBeam.Flight(SwordBeam.prepare(a.player,form,form.fullChargeTicks()));
            test.assertTrue(Math.abs(shot.predict(a.player,0).end().y-target.getBoundingBox().maxY)<.01,
                    "Deliberate downward strike passed through a nearby enemy");
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void diagonalOverchargeKeepsItsLaunchBank(GameTestHelper test) {
        for(var form:SwordForm.values()) try(var a=new Arena(test,180)) {
            var level=a.player.serverLevel();
            a.player.setYRot(-45);
            var bank=BlockPos.containing(a.feet).below();
            var back=bank.offset(-8,0,2);
            var step=bank.offset(1,0,1);
            var wall=bank.offset(15,2,15);
            var front=bank.offset(77,0,77);
            var side=bank.offset(76,0,-46);
            var blocks=List.of(bank,back,step,wall,front,side);
            for(var pos:blocks)level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
            try {
                var ray=SwordBeam.prepare(a.player,form,form.fullChargeTicks());
                test.assertTrue(ray.hitFace()!=null && ray.end().distanceTo(a.feet)>19,
                        "Level diagonal failed to reach the wall");
                var shot=new SwordBeam.Flight(ray);
                a.player.setPos(a.feet.add(-16,0,-16));
                int i=0;
                while(!shot.advance(a.player) && ++i<1200) {}
                test.assertTrue(i<1200 && level.getBlockState(bank).is(Blocks.STONE)
                        && level.getBlockState(back).is(Blocks.STONE) && level.getBlockState(step).is(Blocks.STONE),
                        "Excavation cut back through the original stance");
                test.assertTrue(level.getBlockState(wall).isAir() && level.getBlockState(front).isAir()
                        && level.getBlockState(side).isAir(),"Launch protection shrank the forward or lateral crater");
            } finally { for(var pos:blocks)level.removeBlock(pos,false); }
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void sustainedChargeAmplifiesAndCapsCommittedPower(GameTestHelper test) {
        for (var form : SwordForm.values()) {
            boolean dark = form == SwordForm.MORGAN;
            for (int extra : new int[]{20, 220}) {
                try (var a = new Arena(test, 180)) {
                    var level = a.player.serverLevel();
                    // Keep this power measurement above the independent charge waves. Their
                    // damage can no longer be subtracted from the discharge by vanilla cooldown.
                    var victim = a.pig(5, .65, dark ? 4 : 2.6);
                    victim.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
                    victim.setHealth(1000);
                    BlockPos impact = BlockPos.containing(a.player.getEyePosition()).east(10);
                    BlockPos near = impact.south(dark ? 27 : 18);
                    BlockPos far = impact.south(dark ? 267 : 177);
                    BlockPos beyond = impact.south(dark ? 275 : 185);
                    var fixture = List.of(impact,near,far,beyond);
                    for (var pos : fixture) level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
                    FriendlyByteBuf wire = new FriendlyByteBuf(Unpooled.buffer());
                    try {
                        a.act(dark ? Action.SELECT_MORGAN : Action.SELECT_EXCALIBUR);
                        a.startCharge();
                        a.ticks(form.chargeTicks + extra);
                        var state = SpellNet.state(a.player);
                        SpellNet.State.CODEC.encode(wire,state);
                        int held = SpellNet.State.CODEC.decode(wire).swordTicks();
                        test.assertTrue(held == form.chargeTicks + Math.min(187,extra),
                                "Long charge wrapped or failed to cap: " + held);
                        var beam = SwordBeam.prepare(a.player,form,held);
                        test.assertTrue(victim.getHealth()==1000,"Charge reached the elevated discharge fixture");
                        SwordBeam.CODEC.encode(wire,beam);
                        test.assertTrue(beam.equals(SwordBeam.CODEC.decode(wire)), "Release lost its power on the wire");
                        a.act(Action.SWORD_RELEASE);
                        a.player.getInventory().selected = 1;
                        a.act(Action.SELECT_CLEAVE);
                        a.ticks(form.impactTick + (dark ? 2 : 1));
                        float expected = (dark ? 240 : 160) * (extra == 20 ? 2.5f : 15f);
                        test.assertTrue(victim.getHealth()==Math.max(0,1000-expected) && beam.power()*form.damage==expected,
                                form+" +"+extra+" ticks: expected damage "+expected+", committed "+beam.power()*form.damage
                                        +", remaining health "+victim.getHealth()+", target "+victim.position()+", beam "+beam);
                        a.ticks(1200);
                        test.assertTrue(level.getBlockState(near).isAir() && level.getBlockState(far).isAir()==(extra>187)
                                && level.getBlockState(beyond).is(Blocks.STONE),
                                "Crater failed to scale with committed charge");
                    } finally {
                        wire.release();
                        for (var pos : fixture) level.removeBlock(pos,false);
                    }
                }
            }
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void eruptionHitsOnceAndExcavatesPastTheBeam(GameTestHelper test) {
        for (var form : SwordForm.values()) {
            boolean dark = form == SwordForm.MORGAN;
            try (var a = new Arena(test, 138)) {
                var level = a.player.serverLevel();
                var direct = a.pig(5, 0);
                var splash = a.pig(6, .52, 5);
                var fringe = a.pig(6, .52, 9);
                for (var mob : a.targets) {
                    mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);
                    mob.setHealth(500);
                }
                BlockPos impact = BlockPos.containing(a.player.getEyePosition()).east(10);
                var deep = impact.below(8);
                var rim = impact.south(14);
                var chest = impact.south(4);
                var bedrock = impact.south(5);
                var outside = impact.south(20);
                var fixture = List.of(impact,deep,rim,chest,bedrock,outside);
                for (var pos : fixture) level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(chest,Blocks.CHEST.defaultBlockState());
                level.setBlockAndUpdate(bedrock,Blocks.BEDROCK.defaultBlockState());
                try {
                    a.act(dark ? Action.SELECT_MORGAN : Action.SELECT_EXCALIBUR);
                    a.startCharge();
                    a.ticks(form.chargeTicks);
                    a.act(Action.SWORD_RELEASE);
                    int arrival = form.impactTick + (dark ? 2 : 1);
                    a.ticks(arrival-1);
                    test.assertTrue(direct.getHealth()==500 && splash.getHealth()==500, "Hit before arrival");
                    a.ticks(1);
                    float health = direct.getHealth();
                    test.assertTrue(health == (dark ? 260 : 340), "Wrong direct damage: " + health);
                    direct.invulnerableTime = 0;
                    if (dark) {
                        a.ticks(form.burstDelay()-1);
                        test.assertTrue(splash.getHealth()==500 && fringe.getHealth()==500,
                                "The blast reached off-axis targets before the eruption");
                        a.ticks(1);
                    }
                    test.assertTrue(splash.getHealth()<fringe.getHealth() && fringe.getHealth()<500,
                            "Missing radial falloff: " + splash.getHealth() + ", " + fringe.getHealth());
                    a.act(Action.SWORD_PRESS);
                    test.assertTrue(SpellNet.state(a.player).introTicks()==form.projectionTicks()
                            && SpellNet.state(a.player).swordTicks()==-1, "A fading crater blocked the next two-hand grip");
                    a.act(Action.CANCEL);
                    a.ticks(30);
                    test.assertTrue(direct.getHealth()==health, "Contact and eruption struck the same target twice");
                    test.assertTrue(level.getBlockState(impact).isAir() && level.getBlockState(rim).isAir()==dark
                            && level.getBlockState(deep).isAir()==dark, "Wrong crater depth or radius");
                    test.assertTrue(level.getBlockState(chest).is(Blocks.CHEST) && level.getBlockState(bedrock).is(Blocks.BEDROCK)
                            && level.getBlockState(outside).is(Blocks.STONE), "Crater exceeded a protected boundary");
                } finally {
                    for (var pos : fixture) level.removeBlock(pos,false);
                }
            }
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void morganIsWiderAndSideCoverStillShields(GameTestHelper test) {
        // The negative-Z targets also need to be inside the template's loaded footprint.
        try (var a = new Arena(test, new BlockPos(2, 48, 8))) {
            var exposed = a.pig(8, .52, -2.62);
            var hidden = a.pig(10, .52, 2.60);
            var outside = a.pig(7, .52, -3.12);
            var corner = a.pig(6, -2.42);
            corner.setPos(corner.position().add(0, 2.35, 0));
            test.assertTrue(a.targets.stream().allMatch(mob -> test.getLevel().getEntity(mob.getId()) == mob),
                    "A side-cover target was missing from the test world before release");
            BlockPos wall = BlockPos.containing(a.player.getEyePosition()).east(5).south();
            test.getLevel().setBlockAndUpdate(wall, Blocks.BRICKS.defaultBlockState());
            try {
                a.act(Action.SELECT_MORGAN);
                a.startCharge();
                a.ticks(59);
                a.act(Action.SWORD_RELEASE);
                test.assertTrue(exposed.getHealth()==100, "Morgan fired before its full hold");
                a.startCharge();
                a.ticks(60);
                test.assertTrue(exposed.getHealth()==100, "Morgan damaged a target at readiness");
                a.act(Action.SWORD_RELEASE);
                a.ticks(SwordForm.MORGAN.impactTick-1);
                test.assertTrue(exposed.getHealth()==100, "Morgan dealt damage before its discharge");
                a.ticks(1);
                test.assertTrue(exposed.getHealth()==100, "Morgan's thin leader damaged the target");
                a.ticks(2);
                test.assertTrue(exposed.getHealth()==0 && hidden.getHealth()==100 && outside.getHealth()<100
                        && corner.getHealth()<100 && corner.getHealth()>outside.getHealth(), "Five-block section/cover health: "+exposed.getHealth()+", "+hidden.getHealth()+", "+outside.getHealth()+", "+corner.getHealth());
            } finally { test.getLevel().removeBlock(wall, false); }
            test.succeed();
        }
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void switchingOrInterruptingAReadySwordDisperses(GameTestHelper test) {
        try (var a = new Arena(test, 58)) {
            var target = a.pig(3, 0);
            int[] slots = {0, 1};
            a.player.getInventory().setItem(1, ItemStack.EMPTY);
            for (int run=0; run<4; run++) {
                a.player.getInventory().selected = slots[0];
                a.act(Action.SELECT_MORGAN);
                a.startCharge();
                a.ticks(60);
                switch (run) {
                    case 0 -> a.act(Action.CANCEL);
                    case 1 -> a.player.getInventory().selected = slots[1];
                    case 2 -> {
                        a.player.getInventory().selected = slots[1];
                        a.ticks(1);
                        a.act(Action.SELECT_EXCALIBUR);
                    }
                    case 3 -> a.player.hurtTime = 5;
                }
                a.act(Action.SWORD_RELEASE);
                test.assertTrue(target.getHealth()==100 && SpellNet.state(a.player).swordTicks()<0,
                        "Interrupted ready sword hit in scenario " + run);
            }
            a.player.hurtTime = 0;
            a.player.getInventory().selected = slots[1];
            a.act(Action.SELECT_CLEAVE);
            a.act(Action.SWORD_PRESS);
            a.ticks(61);
            a.act(Action.SWORD_RELEASE);
            test.assertTrue(target.getHealth()==100 && !SpellNet.state(a.player).aiming(), "Sword input leaked into Cleave");
            test.succeed();
        }
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void swordWaveStopsAtFirstLivingHitbox(GameTestHelper test) {
        for (var form : SwordForm.values()) {
            try (var a = new Arena(test, 110)) {
                a.player.setXRot(-90);
                var near = a.pig(0, 5, 0);
                var far = a.pig(0, 52, 0);
                a.act(form == SwordForm.EXCALIBUR ? Action.SELECT_EXCALIBUR : Action.SELECT_MORGAN);
                a.startCharge();
                a.ticks(form.chargeTicks);
                a.act(Action.SWORD_RELEASE);
                // The front first intersects these vertical hitboxes at 4.6 and 51.6 blocks.
                int nearTick = form == SwordForm.EXCALIBUR ? 1 : 2;
                int farTick = form == SwordForm.EXCALIBUR ? 9 : 13;
                a.ticks(form.impactTick + nearTick - 1);
                test.assertTrue(near.getHealth() == 100, form + " hit the near target before its front arrived");
                a.ticks(1);
                test.assertTrue(near.getHealth() < 100, form + " missed the near target on arrival");
                test.assertTrue(far.getHealth() == 100, form + " hit the far target alongside the near one");
                float health = near.getHealth();
                near.invulnerableTime = 0;
                a.ticks(farTick - nearTick - 1);
                test.assertTrue(far.getHealth() == 100, form + " struck a tick ahead of the wave");
                a.ticks(1);
                test.assertTrue(far.getHealth() == 100 && near.getHealth() == health,
                        form + " pierced the first target or hit it twice");
            }
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void movingTargetsCanDodgeAndIntercept(GameTestHelper test) {
        for (var form : SwordForm.values()) {
            try (var a = new Arena(test, 125)) {
                a.player.setXRot(-90);
                var dodge = a.pig(0, 14, 0);
                var intercept = a.pig(4, 32, 0);
                var far = a.pig(0, 60, 0);
                var flight = new SwordBeam.Flight(SwordBeam.prepare(a.player,form));
                test.assertTrue(SwordBeam.sight(a.player,form,form.chargeTicks-1)==null &&
                                SwordBeam.sight(a.player,form,form.chargeTicks)==dodge,
                        "Blade light should appear on the first intercept when ready");
                var prediction = flight.predict(a.player,0);
                test.assertTrue(Math.abs(prediction.origin().distanceTo(prediction.end())-13.6)<.01,
                        "Stroke preview did not lock to the front of the nearest living hitbox");
                for(int i=0;i<=form.impactTick;i++) flight.advance(a.player);
                dodge.setPos(dodge.position().add(8,0,0));
                intercept.setPos(intercept.position().add(-4,0,0));
                test.assertTrue(SwordBeam.sight(a.player,form,form.chargeTicks)==intercept,
                        "Blade light stuck to a target that left the ray");
                while(flight.travelling()) flight.advance(a.player);
                test.assertTrue(dodge.getHealth()==100 && intercept.getHealth()<100 && far.getHealth()==100,
                        "The travelling wave did not re-evaluate moving hitboxes");
            }
        }
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_swords")
    public static void beamRangeImpactAndWireAgree(GameTestHelper test) {
        try (var a = new Arena(test, 68)) {
            var level = test.getLevel();
            Vec3 eye = a.player.getEyePosition();
            // The test structure's column tracks entities along the entire vertical firing lane.
            // Merely obtaining a distant LevelChunk does not make its pigs visible to entity queries.
            a.player.setXRot(-90);
            var between = a.pig(0,80,0);
            var outside = a.pig(0,97,0);
            var dark = SwordBeam.cast(a.player, SwordForm.MORGAN);
            test.assertTrue(Math.abs(dark.end().distanceTo(eye)-64)<1e-5 && dark.hitFace()==null
                    && between.getHealth()==100, "Morgan exceeded its range or produced a false impact");
            var light = SwordBeam.prepare(a.player, SwordForm.EXCALIBUR);
            test.assertTrue(Math.abs(light.end().distanceTo(eye)-96)<1e-5 && light.hitFace()==null,
                    "Excalibur did not end at 96 unobstructed blocks");
            var enhanced = SwordBeam.prepare(a.player,SwordForm.EXCALIBUR,60);
            test.assertTrue(enhanced.end().distanceTo(eye)>150 && enhanced.end().distanceTo(eye)<153,
                    "Holding a second longer failed to extend the unobstructed path");
            var contact = SwordBeam.cast(a.player,SwordForm.EXCALIBUR);
            test.assertTrue(Math.abs(contact.end().distanceTo(eye)-79.6)<.01 && contact.landfall()!=null,
                    "The airborne mob failed to become the endpoint");
            test.assertTrue(between.getHealth()<100 && outside.getHealth()==100,
                    "Excalibur must hit the 80-block target and spare the 97-block target");
            a.player.setXRot(0);
            var wall = BlockPos.containing(eye).east(7);
            level.setBlockAndUpdate(wall, Blocks.STONE_SLAB.defaultBlockState());
            try {
                Vec3 slabEye = new Vec3(eye.x, wall.getY()+.25, eye.z);
                a.player.setPos(slabEye.add(0,-a.player.getEyeHeight(),0));
                var hit = SwordBeam.cast(a.player, SwordForm.MORGAN);
                var wire = new FriendlyByteBuf(Unpooled.buffer());
                try {
                    SwordBeam.CODEC.encode(wire, hit);
                    var decoded = SwordBeam.CODEC.decode(wire);
                    test.assertTrue(hit.equals(decoded) && decoded.hitFace()==Direction.WEST
                            && Math.abs(decoded.end().x-wall.getX())<1e-6, "Client endpoint disagrees with collider face");
                    a.act(Action.SELECT_MORGAN);
                    a.startCharge();
                    a.ticks(31);
                    var state = SpellNet.state(a.player);
                    SpellNet.State.CODEC.encode(wire, state);
                    test.assertTrue(state.equals(SpellNet.State.CODEC.decode(wire)) && state.swordTicks()==31,
                            "Sword selection or charge lost in state codec");
                    a.ticks(SwordForm.MORGAN.chargeTicks - 31);
                    var ready = SpellNet.state(a.player);
                    SpellNet.State.CODEC.encode(wire, ready);
                    test.assertTrue(SpellNet.State.CODEC.decode(wire).swordTicks()==SwordForm.MORGAN.chargeTicks,
                            "Morgan loses its full charge on the client");
                } finally { wire.release(); }
                a.player.setPos(slabEye.add(0,.50-a.player.getEyeHeight(),0));
                test.assertTrue(SwordBeam.cast(a.player,SwordForm.MORGAN).hitFace()==null, "Upper half of slab stopped beam");
            } finally { level.removeBlock(wall, false); }
            test.succeed();
        }
    }
}
