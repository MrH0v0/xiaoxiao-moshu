package dev.cleavetime.net;

import dev.cleavetime.CleaveTime;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class MindMenuTests {
    static ServerPlayer equip(GameTestHelper t) {
        var p=t.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.CREATIVE);
        p.getInventory().setItem(0,ItemStack.EMPTY);
        p.getInventory().selected=0;
        return p;
    }
    @GameTest(template="arena",batch="cleavetime_mind")
    public static void clockSelectionAndRestore(GameTestHelper t) {
        var rate=t.getLevel().getServer().tickRateManager();
        float was=rate.tickrate();
        var a=equip(t); var b=equip(t);
        try {
            rate.setTickRate(20);
            MindMenu.input(a,MindMenu.OPEN);
            MindMenu.input(a,MindMenu.OPEN);
            t.assertTrue(rate.tickrate()==1,"opening and changing pages must yield one world tick per second");
            MindMenu.input(b,MindMenu.OPEN);
            MindMenu.input(a,2);
            t.assertTrue(SpellNet.loadedHour(a)==2 && SpellNet.state(a).mode()==SpellNet.Mode.TIME
                    && SpellNet.state(a).phase()==SpellNet.Phase.IDLE,"loading an hour must not cast it");
            t.assertTrue(rate.tickrate()==1,"the other player's open brain still owns the slowdown");
            b.getInventory().selected=1;
            SpellNet.afterTick(b);
            t.assertTrue(rate.tickrate()==20,"changing hand slot releases the last clock");
            MindMenu.input(a,9);
            t.assertTrue(SpellNet.loadedHour(a)==2,"closed menu cannot change the loaded hour");
            rate.setTickRate(10);
            MindMenu.input(a,MindMenu.OPEN);
            t.assertTrue(rate.tickrate()==.5F,"custom clock must also slow by twenty");
            var wake=(dev.cleavetime.mixin.MindClockWake)t.getLevel().getServer();
            long deadline=net.minecraft.Util.getNanos()+2_000_000_000L;
            wake.cleavetime$nextTick(deadline); wake.cleavetime$delayedTick(deadline);
            SpellNet.leave(a);
            t.assertTrue(rate.tickrate()==10,"disconnect must restore the prior clock");
            t.assertTrue(wake.cleavetime$nextTick()<=net.minecraft.Util.getNanos()+100_000_000L
                    && wake.cleavetime$delayedTick()<deadline,"exiting must cancel the old two-second wait");
        } finally {
            MindMenu.close(a); MindMenu.close(b); rate.setTickRate(was);
        }
        t.succeed();
    }
    @GameTest(template="arena",batch="cleavetime_mind")
    public static void loadedHandsUseTheStaffCastRoute(GameTestHelper t) {
        var p=equip(t); var l=t.getLevel();
        var mark=t.absolutePos(new net.minecraft.core.BlockPos(5,65,5));
        l.setBlock(mark,net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(),18);
        p.moveTo(mark.getX()-5.5,mark.getY()+.5-p.getEyeHeight(),mark.getZ()+.5,-90,0);
        for(int h=1;h<=12;h++) {
            MindMenu.input(p,MindMenu.OPEN); MindMenu.input(p,h);
            t.assertTrue(SpellNet.loadedHour(p)==h && SpellNet.state(p).phase()==SpellNet.Phase.IDLE,"selecting "+h+" cannot cast it");
            if(h==2) {
                SpellNet.handle(p,SpellNet.Action.TIME_PRESS); SpellNet.handle(p,SpellNet.Action.TIME_RELEASE);
                t.assertTrue(dev.cleavetime.time.HourField.in(l).stream().anyMatch(f->f.owner().equals(p.getUUID()) && f.hour()==2),
                        "the loaded second hour must pass from staff input to the local field");
            }
        }
        SpellNet.handle(p,SpellNet.Action.TIME_PRESS);
        t.assertTrue(SpellNet.state(p).phase()==SpellNet.Phase.CHARGING && mark.equals(SpellNet.state(p).targetBlock()),
                "loading XII must route into the original block-anchored charge");
        SpellNet.handle(p,SpellNet.Action.CANCEL);
        t.succeed();
    }
    @GameTest(template="arena",batch="cleavetime_mind")
    public static void survivalCanSelectCastAndReuseAProjection(GameTestHelper t) {
        var p=equip(t);
        var rate=t.getLevel().getServer().tickRateManager();
        float before=rate.tickrate();
        try {
            p.setGameMode(GameType.SURVIVAL);
            MindMenu.input(p,MindMenu.OPEN);
            MindMenu.input(p,10);
            SpellNet.handle(p,SpellNet.Action.TIME_PRESS);
            t.assertTrue(SpellNet.loadedHour(p)==10 && rate.tickrate()==before
                    && dev.cleavetime.time.HourField.in(t.getLevel()).stream()
                    .anyMatch(f->f.owner().equals(p.getUUID()) && f.hour()==10),
                    "Survival must select an hour, exit the wheel and cast it");
            SpellNet.handle(p,SpellNet.Action.CANCEL);
            SpellNet.handle(p,SpellNet.Action.SELECT_EXCALIBUR);
            SpellNet.handle(p,SpellNet.Action.SWORD_PRESS);
            var sword=SpellNet.Mode.EXCALIBUR.sword;
            for(int i=0;i<sword.projectionTicks();i++) SpellNet.afterTick(p);
            SpellNet.handle(p,SpellNet.Action.CANCEL);
            t.assertTrue(p.getMainHandItem().is(CleaveTime.EXCALIBUR.get()) && !SpellNet.canCast(p),
                    "Survival projection must occupy the slot and leave the empty-hand wheel disabled");
            SpellNet.handle(p,SpellNet.Action.SWORD_PRESS);
            for(int i=0;i<sword.gripTicks();i++) SpellNet.afterTick(p);
            t.assertTrue(SpellNet.state(p).swordTicks()==0,"Equipped sword must charge without another projection");
            p.setGameMode(GameType.SPECTATOR);
            SpellNet.afterTick(p);
            t.assertTrue(SpellNet.state(p).swordTicks()<0,"Spectating must interrupt the charge");
            p.getInventory().selected=1;
            for(var mode : new GameType[]{GameType.SPECTATOR,GameType.ADVENTURE}) {
                p.setGameMode(mode);
                MindMenu.input(p,MindMenu.OPEN);
                SpellNet.handle(p,SpellNet.Action.SWORD_PRESS);
                t.assertTrue(rate.tickrate()==before && SpellNet.state(p).introTicks()<0,
                        "Restricted mode must not slow the world or project an item");
            }
        } finally {
            SpellNet.leave(p);
        }
        t.succeed();
    }
    @GameTest(template="arena",batch="cleavetime_mind")
    public static void hitEveryIllustrationAndHour(GameTestHelper t) {
        for(var s:MindDial.Seal.values())
            t.assertTrue(MindDial.hit(s.x,s.y)==s,"visible world must be clickable: "+s);
        t.assertTrue(MindDial.hit(MindDial.X,MindDial.Y)==null,"brain centre cancels");
        t.assertTrue(MindDial.hour(MindDial.X,MindDial.Y,3)==0,"recentring must not load III");
        for(int h=1;h<=12;h++) {
            double a=h*Math.PI/6;
            t.assertTrue(MindDial.hour(MindDial.X+70*Math.sin(a),MindDial.Y-70*Math.cos(a),0)==h,"numeral "+h);
        }
        t.succeed();
    }
}
