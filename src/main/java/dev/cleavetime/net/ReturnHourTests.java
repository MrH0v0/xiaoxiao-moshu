package dev.cleavetime.net;

import dev.cleavetime.world.TerrainDestruction;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class ReturnHourTests {
    private static Vec3 platform(GameTestHelper t) {
        var at = t.absolutePos(new BlockPos(3,55,3));
        for (var pos : BlockPos.betweenClosed(at.offset(-1,0,-1), at.offset(9,0,7)))
            t.getLevel().setBlock(pos,Blocks.STONE.defaultBlockState(),18);
        return Vec3.atBottomCenterOf(at.above());
    }

    private static ServerPlayer caster(GameTestHelper t, Vec3 pos) {
        var p = MindMenuTests.equip(t);
        p.setGameMode(GameType.SURVIVAL);
        p.moveTo(pos.x,pos.y,pos.z,-90,0);
        MindMenu.input(p,MindMenu.OPEN);
        MindMenu.input(p,6);
        t.assertTrue(SpellNet.loadedHour(p)==6,"load VI on the clock");
        return p;
    }

    private static void tap(ServerPlayer p) {
        SpellNet.handle(p,SpellNet.Action.TIME_PRESS);
        SpellNet.handle(p,SpellNet.Action.TIME_RELEASE);
    }

    @GameTest(template="arena",batch="cleavetime_homecoming",timeoutTicks=155)
    public static void walkThroughBringsTheNewHaulOnlyOnce(GameTestHelper t) {
        var home = platform(t);
        var p = caster(t, home);
        var rule = t.getLevel().getGameRules().getRule(TerrainDestruction.RULE);
        boolean was = rule.get();
        try {
            rule.set(false,t.getLevel().getServer());
            tap(p);
            // Unload VI, do something else, then come back to the dial.
            MindMenu.input(p,MindMenu.OPEN);
            MindMenu.input(p,4);
            p.moveTo(home.x+1,home.y,home.z+4,-90,0);
            p.getInventory().setItem(4,new ItemStack(Items.DIAMOND,7));
            var mark = BlockPos.containing(home).south(2);
            t.getLevel().setBlock(mark,Blocks.BLUE_WOOL.defaultBlockState(),18);
            MindMenu.input(p,MindMenu.OPEN);
            MindMenu.input(p,6);
            tap(p);
        } finally {
            rule.set(was,t.getLevel().getServer());
        }
        t.runAfterDelay(17,()->{
            t.assertTrue(p.distanceToSqr(home)>9,"opening the gate must not teleport immediately");
            p.moveTo(home.x+5.3,home.y,home.z+4,-90,0);
        });
        t.runAfterDelay(23,()->{
            t.assertTrue(p.distanceToSqr(home)<.001,"crossing plane returns early to the exact stored feet");
            t.assertTrue(p.getInventory().countItem(Items.DIAMOND)==7 && p.fallDistance==0,
                    "inventory acquired after marking intact without duplication");
            t.assertTrue(t.getLevel().getBlockState(BlockPos.containing(home).south(2)).is(Blocks.BLUE_WOOL),
                    "the world has not been rewound");
            p.moveTo(home.x+2,home.y,home.z+6,-90,0);
            tap(p);
        });
        t.runAfterDelay(93,()->{
            t.assertTrue(p.distanceToSqr(home)>25,"first use after success must mark a new location");
            t.succeed();
        });
    }

    @GameTest(template="arena",batch="cleavetime_homecoming_block",timeoutTicks=160)
    public static void obstructionOnLastTickKeepsTheOriginalEcho(GameTestHelper t) {
        var home = platform(t);
        var p = caster(t, home);
        tap(p);
        p.moveTo(home.x+2,home.y,home.z+5,-90,0);
        tap(p);
        var head = BlockPos.containing(home).above();
        t.runAfterDelay(56,()->t.getLevel().setBlock(head,Blocks.OBSIDIAN.defaultBlockState(),18));
        t.runAfterDelay(65,()->{
            t.assertTrue(p.distanceToSqr(home)>16,"refuse to materialize inside a newly placed block");
            t.getLevel().setBlock(head,Blocks.AIR.defaultBlockState(),18);
            tap(p);
        });
        t.runAfterDelay(131,()->{
            t.assertTrue(p.distanceToSqr(home)<.001,"next use can return without re-marking");
            t.succeed();
        });
    }

    @GameTest(template="arena",batch="cleavetime_homecoming_two",timeoutTicks=140)
    public static void echoesArePersonalAndCancellable(GameTestHelper t) {
        var a = platform(t);
        var b = a.add(0,0,6);
        var p = caster(t,a);
        var q = caster(t,b);
        tap(p); tap(q);
        p.moveTo(a.x+5,a.y,a.z,-90,0);
        q.moveTo(b.x+5,b.y,b.z,-90,0);
        tap(p); tap(q);
        p.setShiftKeyDown(true);
        t.runAfterDelay(5,()->p.setShiftKeyDown(false));
        t.runAfterDelay(65,()->{
            t.assertTrue(q.distanceToSqr(b)<.001 && p.distanceToSqr(a)>16,"cancelling one door leaves another active");
            SpellNet.handle(p,SpellNet.Action.TIME_PRESS);
        });
        t.runAfterDelay(83,()->SpellNet.handle(p,SpellNet.Action.TIME_RELEASE));
        t.runAfterDelay(88,()->{
            t.assertTrue(p.distanceToSqr(a)<.001,"held release uses the original personal echo");
            t.succeed();
        });
    }

    @GameTest(template="arena",batch="cleavetime_homecoming_reset",timeoutTicks=105)
    public static void sneakCanReplaceButMagmaCannotOverwrite(GameTestHelper t) {
        var a = platform(t);
        var p = caster(t,a);
        tap(p);
        var b = a.add(3,0,0);
        p.moveTo(b.x,b.y,b.z,0,0);
        p.setShiftKeyDown(true);
        tap(p);
        var unsafe = a.add(6,0,2);
        t.getLevel().setBlock(BlockPos.containing(unsafe).below(),Blocks.MAGMA_BLOCK.defaultBlockState(),18);
        p.moveTo(unsafe.x,unsafe.y,unsafe.z,0,0);
        tap(p);
        p.setShiftKeyDown(false);
        p.moveTo(a.x,a.y,a.z+4,0,0);
        tap(p);
        t.runAfterDelay(65,()->{
            t.assertTrue(p.distanceToSqr(b)<.001,"latest safe echo and no magma");
            t.succeed();
        });
    }
}
