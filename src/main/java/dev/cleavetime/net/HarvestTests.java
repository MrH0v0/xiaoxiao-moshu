package dev.cleavetime.net;

import dev.cleavetime.time.HarvestHour;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class HarvestTests {
    @GameTest(template="arena",batch="cleavetime_sundial",timeoutTicks=130)
    public static void sunCrossesIrrigationButSkipsBrokenRows(GameTestHelper t) {
        var l = t.getLevel();
        var p = MindMenuTests.equip(t);
        p.setGameMode(GameType.SURVIVAL);
        var at = t.absolutePos(new BlockPos(6, 49, 5));
        var field = Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7);
        for (int x=-5; x<=7; x++) {
            var pos = at.east(x);
            l.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), 18);
            for (int d : new int[]{1,-1}) l.setBlock(pos.south(d), Blocks.STONE.defaultBlockState(), 18);
            l.setBlock(pos, x==1 ? Blocks.WATER.defaultBlockState() : x==6 ? Blocks.STONE.defaultBlockState() : field,18);
            if (x==1 || x==6) continue;
            var block = switch (x) {
                case -2 -> Blocks.CARROTS;
                case -3 -> Blocks.BEETROOTS;
                case 4 -> Blocks.POTATOES;
                default -> Blocks.WHEAT;
            };
            l.setBlock(pos.above(),block.defaultBlockState(),18);
        }
        var feet = at.south(5);
        l.setBlock(feet,Blocks.STONE.defaultBlockState(),18);
        p.moveTo(feet.getX()+.5,feet.getY()+1,feet.getZ()+.5,180,16);
        MindMenu.input(p,MindMenu.OPEN);
        MindMenu.input(p,4);
        SpellNet.handle(p,SpellNet.Action.TIME_PRESS);
        SpellNet.handle(p,SpellNet.Action.TIME_RELEASE);
        var left = at.west(5).above();
        var right = at.east(5).above();
        var removed = at.east(3).above();
        t.assertTrue(!ripe(t,left) && !ripe(t,right),"no instantaneous growth before the sun rises");
        t.runAfterDelay(28,()->{
            t.assertTrue(ripe(t,left) && !ripe(t,right),"left edge matures ahead of the sunlit center");
            l.setBlock(removed,Blocks.RED_WOOL.defaultBlockState(),18);
        });
        t.runAfterDelay(90,()->{
            t.assertTrue(ripe(t,right) && ripe(t,at.east(4).above()) && ripe(t,at.west(2).above())
                    && ripe(t,at.west(3).above()), "wheat, potatoes, carrots and beetroot across water");
            t.assertTrue(l.getBlockState(removed).is(Blocks.RED_WOOL) && !ripe(t,at.east(7).above()),
                    "replacement block and isolated bed remain intact");
            t.assertTrue(l.getBlockState(at.east(1)).is(Blocks.WATER),"channel remains water");
            t.succeed();
        });
    }

    private static boolean ripe(GameTestHelper t, BlockPos pos) {
        var s = t.getLevel().getBlockState(pos);
        return s.getBlock() instanceof CropBlock c && c.isMaxAge(s);
    }

    @GameTest(template="arena",batch="cleavetime_sundial")
    public static void diagonalDialRebuildsItsSweepFromThreePoints(GameTestHelper t) {
        var c = new Vec3(15,2,25);
        var d = HarvestHour.Dial.read(java.util.List.of(c,c.add(3,0,4),c.add(-8,0,6)));
        t.assertTrue(Math.abs(d.depth()-10)<.001 && Math.abs(d.radius()-5)<.001
                && d.right().dot(d.forward())<1e-6 && d.right().x>0 && d.forward().z<0,"diagonal sweep plane");
        t.succeed();
    }
}
