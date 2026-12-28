package dev.cleavetime.net;

import dev.cleavetime.flower.FlowerField.Bloom;
import dev.cleavetime.flower.FlowerSignal.Gesture;
import dev.cleavetime.flower.FlowerSpell;
import dev.cleavetime.flower.Wildflower;
import dev.cleavetime.time.HistoryFixture;
import dev.cleavetime.time.LocalTime;
import dev.cleavetime.world.TerrainDestruction;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.cleavetime.net.FlowerGameTests.*;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class FlowerGardenTests {
    @GameTest(template="arena",batch="cleavetime_flower_garden")
    public static void flowerGardenTapAndReplay(GameTestHelper t) {
        var g=lawn(t,43,1,5);
        var l=t.getLevel();
        var lamp=g.south(2).above();
        l.setBlock(lamp,Blocks.LANTERN.defaultBlockState(),18);
        var p=caster(t,g,Wildflower.DAISY,7);
        send(p,Gesture.PLANT,1); send(p,Gesture.TAP,1); send(p,Gesture.TAP,1);
        t.assertTrue(FlowerSpell.active(p)!=null && FlowerSpell.active(p).blooms().size()==2,"tap did not stop at lantern");
        t.runAfterDelay(6,()->{
            send(p,Gesture.PLANT,1); send(p,Gesture.TAP,1);
            t.assertTrue(l.getBlockState(g.above()).is(Blocks.OXEYE_DAISY)
                    && l.getBlockState(g.south().above()).is(Blocks.OXEYE_DAISY)
                    && l.getBlockState(lamp).is(Blocks.LANTERN) && l.isEmptyBlock(lamp.south()),
                    "two ordinary garden flowers expected, no pass through lantern");
            t.assertTrue(FlowerSpell.meal(p)==5 && p.getOffhandItem().getCount()==1,"replay or sample was charged");
            done(t,"flowerGardenTapAndReplay",p);
        });
    }

    // Register a real, temporary placement veto at just the attempted position.
    private static boolean denied(ServerLevel l,BlockPos at) {
        var hit=new boolean[1];
        java.util.function.Consumer<BlockEvent.EntityPlaceEvent> listener=e->{
            if (e.getPos().equals(at)) { hit[0]=true; e.setCanceled(true); }
        };
        var bus=NeoForge.EVENT_BUS;
        bus.addListener(BlockEvent.EntityPlaceEvent.class,listener);
        try { FlowerSpell.tick(l); }
        finally { bus.unregister(listener); }
        return hit[0];
    }

    @GameTest(template="arena",batch="cleavetime_flower_veto")
    public static void flowerActualPlaceVeto(GameTestHelper t) {
        var g=lawn(t,48,0,1);
        var p=caster(t,g,Wildflower.POPPY,1);
        send(p,Gesture.PLANT,1); send(p,Gesture.TAP,1);
        t.assertTrue(denied(t.getLevel(),g.above()),"no real place event reached the protection listener");
        t.assertTrue(t.getLevel().isEmptyBlock(g.above()) && FlowerSpell.meal(p)==1,
                "a denied place must restore air and preserve bone meal");
        done(t,"flowerActualPlaceVeto",p);
    }

    @GameTest(template="arena",batch="cleavetime_flower_garden")
    public static void flowerContestedPreviewAndBlockers(GameTestHelper t) {
        var g=lawn(t,54,3,14);
        var l=t.getLevel();
        var old=g.offset(1,1,2);
        l.setBlock(old,Blocks.DANDELION.defaultBlockState(),18);
        var wheat=g.offset(-1,1,3);
        l.setBlock(wheat.below(),Blocks.FARMLAND.defaultBlockState(),18);
        l.setBlock(wheat,Blocks.WHEAT.defaultBlockState(),18);
        var wire=g.south(5).above();
        l.setBlock(wire,Blocks.REDSTONE_WIRE.defaultBlockState(),18);
        var a=caster(t,g,Wildflower.CORNFLOWER,9);
        var b=caster(t,g,Wildflower.POPPY,9);
        send(a,Gesture.PLANT,1); send(b,Gesture.PLANT,1);
        t.runAfterDelay(26,()->{
            var first=FlowerSpell.preview(a);
            var second=FlowerSpell.preview(b);
            t.assertTrue(first!=null && second!=null && first.cost()==9 && second.cost()==9,"both gardeners need funded previews");
            var picks=first.blooms().stream().filter(Bloom::plant).map(Bloom::at).toList();
            t.assertTrue(picks.equals(second.blooms().stream().filter(Bloom::plant).map(Bloom::at).toList())
                    && !picks.contains(old) && !picks.contains(wheat) && !picks.contains(wire),"changed target set or overwrote a crop");
            var taken=picks.getLast();
            l.setBlock(taken,Blocks.OAK_FENCE.defaultBlockState(),18);
            send(a,Gesture.RELEASE,1); send(a,Gesture.RELEASE,1); send(b,Gesture.RELEASE,1);
            t.runAfterDelay(57,()->{
                int paid=18-FlowerSpell.meal(a)-FlowerSpell.meal(b);
                t.assertTrue(paid==8 && picks.stream().filter(pos->l.getBlockState(pos).is(Blocks.POPPY)
                        || l.getBlockState(pos).is(Blocks.CORNFLOWER)).count()==paid,"contested cells duplicated or moved");
                t.assertTrue(l.getBlockState(taken).is(Blocks.OAK_FENCE) && l.getBlockState(old).is(Blocks.DANDELION)
                        && l.getBlockState(wheat).is(Blocks.WHEAT) && l.getBlockState(wire).is(Blocks.REDSTONE_WIRE),
                        "flower field overwrote existing work");
                done(t,"flowerContestedPreviewAndBlockers",a,b);
            });
        });
    }

    @GameTest(template="arena",batch="cleavetime_flower_garden")
    public static void flowerCreativeAndDisconnect(GameTestHelper t) {
        var g=lawn(t,66,3,17);
        var l=t.getLevel();
        var p=caster(t,g,Wildflower.CORNFLOWER,0);
        var q=caster(t,g.south(2),Wildflower.DAISY,0);
        p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        q.getInventory().setItem(15,new ItemStack(Items.BONE_MEAL,40));
        send(p,Gesture.PLANT,1); send(q,Gesture.PLANT,1);
        t.runAfterDelay(26,()->{
            var plan=FlowerSpell.preview(p);
            t.assertTrue(plan!=null && plan.cost()==24 && FlowerSpell.preview(q)!=null && FlowerSpell.preview(q).cost()==0,
                    "creative must be capped and survival cannot spend from beyond the hotbar");
            send(p,Gesture.RELEASE,1); send(q,Gesture.RELEASE,1);
            t.runAfterDelay(9,()->{
                long placed=plan.blooms().stream().filter(b->l.getBlockState(b.at()).is(Blocks.CORNFLOWER)).count();
                t.assertTrue(placed>0 && placed<24 && p.getOffhandItem().getCount()==1,"creative planting never started");
                l.getServer().getPlayerList().remove(p);
                t.runAfterDelay(49,()->{
                    t.assertTrue(FlowerSpell.active(p)==null && plan.blooms().stream()
                            .filter(b->l.getBlockState(b.at()).is(Blocks.CORNFLOWER)).count()==placed
                            && q.getInventory().getItem(15).getCount()==40,
                            "a disconnected player left a planting job or the wrong slot was charged");
                    done(t,"flowerCreativeAndDisconnect",q);
                });
            });
        });
    }

    @GameTest(template="arena",batch="cleavetime_flower_garden")
    public static void flowerInterruptedHolds(GameTestHelper t) {
        var g=lawn(t,61,1,7);
        var a=caster(t,g,Wildflower.DAISY,6);
        var b=caster(t,g.south(),Wildflower.POPPY,6);
        var c=caster(t,g.south(2),Wildflower.DANDELION,6);
        var d=caster(t,g.south(3),Wildflower.CORNFLOWER,6);
        for (var p:java.util.List.of(a,b,c,d)) send(p,Gesture.PLANT,1);
        send(a,Gesture.RELEASE,1);
        t.runAfterDelay(26,()->{
            t.assertTrue(FlowerSpell.preview(a)==null && FlowerSpell.preview(b)!=null,"early release or ready preview broken");
            send(b,Gesture.CANCEL,1);
            c.getInventory().selected=1;
            d.setItemSlot(EquipmentSlot.OFFHAND,new ItemStack(Items.POPPY));
            t.runAfterDelay(4,()->{
                for (var p:java.util.List.of(a,b,c,d)) {
                    send(p,Gesture.RELEASE,1);
                    t.assertTrue(FlowerSpell.active(p)==null && FlowerSpell.preview(p)==null && FlowerSpell.meal(p)==6,
                            "released after cancellation, changing slot or swapping a sample");
                }
                done(t,"flowerInterruptedHolds",a,b,c,d);
            });
        });
    }

    @GameTest(template="arena",batch="cleavetime_flower_rule",timeoutTicks=135)
    public static void flowerRuleStopsPendingPlants(GameTestHelper t) {
        var g=lawn(t,69,4,23);
        var l=t.getLevel();
        var p=caster(t,g,Wildflower.CORNFLOWER,24);
        send(p,Gesture.PLANT,1);
        t.runAfterDelay(26,()->{
            var plan=FlowerSpell.preview(p);
            t.assertTrue(plan!=null && plan.cost()==24,"need a complete funded field before rule changes");
            send(p,Gesture.RELEASE,1);
            t.runAfterDelay(9,()->{
                int paid=24-FlowerSpell.meal(p);
                t.assertTrue(paid>0 && paid<24,"rule must switch in the middle of planting");
                var rule=l.getGameRules().getRule(TerrainDestruction.RULE);
                boolean previous=rule.get();
                var q=caster(t,g.south(18),Wildflower.DAISY,2);
                rule.set(false,l.getServer());
                try {
                    send(q,Gesture.PLANT,1); send(q,Gesture.TAP,1);
                    t.assertTrue(FlowerSpell.active(q)!=null && FlowerSpell.active(q).blooms().stream().noneMatch(Bloom::plant),
                            "protected ground must still show free blooms");
                } catch (RuntimeException | AssertionError failure) {
                    rule.set(previous,l.getServer());
                    throw failure;
                }
                t.runAfterDelay(4,()->rule.set(previous,l.getServer()));
                t.runAfterDelay(60,()->{
                    t.assertTrue(FlowerSpell.meal(q)==2 && 24-FlowerSpell.meal(p)==paid &&
                            plan.blooms().stream().filter(b->l.getBlockState(b.at()).is(Blocks.CORNFLOWER)).count()==paid,
                            "planting resumed after protection or performed an unpaid write");
                    done(t,"flowerRuleStopsPendingPlants",p,q);
                });
            });
        });
    }

    @GameTest(template="arena",batch="cleavetime_flower_time",timeoutTicks=140)
    public static void flowerActualRewindBoundary(GameTestHelper t) {
        var g=lawn(t,73,1,6);
        var l=t.getLevel();
        var p=caster(t,g,Wildflower.DANDELION,1);
        var at=g.south(2).above();
        p.setXRot(45);
        t.assertTrue(at.below().equals(dev.cleavetime.flower.FlowerField.aim(p)),"the first flower must be beyond the boundary");
        var split=g.north(LocalTime.HALF_SIZE-1);
        var full=split.south(4);
        try {
            for (int x=-80;x<80;x+=8) l.getChunk((full.getX()+x)>>4,(full.getZ()+79)>>4);
            l.getChunk((full.getX()+79)>>4,(full.getZ()+79)>>4);
            HistoryFixture.start(l,split);
            HistoryFixture.advance(l,LocalTime.HISTORY_TICKS);
            send(p,Gesture.PLANT,1); send(p,Gesture.TAP,1); FlowerSpell.tick(l);
            t.assertTrue(l.getBlockState(at).is(Blocks.DANDELION) && FlowerSpell.meal(p)==0,"the input never placed and paid");
            LocalTime.tickEnd(l);
            var outside=LocalTime.restore(p,split);
            t.assertTrue(outside==LocalTime.Result.BOUNDARY && l.getBlockState(at).is(Blocks.DANDELION)
                    && FlowerSpell.meal(p)==0,"split transaction was not refused: "+outside);
            var inside=LocalTime.restore(p,full);
            t.assertTrue(inside==LocalTime.Result.SUCCESS && l.isEmptyBlock(at) && FlowerSpell.meal(p)==1,
                    "full rewind must restore both the block and hotbar: "+inside+" / "+FlowerSpell.meal(p));
            done(t,"flowerActualRewindBoundary",p);
        } finally { LocalTime.unload(l); }
    }
}
