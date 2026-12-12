package dev.cleavetime.time;

import dev.cleavetime.net.SpellNet;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class RewindMemoryTests {
    @GameTest(template="arena",batch="cleavetime_rewind_memory")
    public static void movingHistoryAndConfirmedLamp(GameTestHelper h) {
        var level = h.getLevel();
        var player = h.makeMockServerPlayerInLevel();
        var center = h.absolutePos(new BlockPos(9,32,9));
        var lamp = center.east(18);
        var distant = center.east(40);
        try {
            player.setPos(Vec3.atCenterOf(center.north(2)));
            level.setBlock(center,Blocks.STONE.defaultBlockState(),2);
            level.setBlock(lamp,Blocks.GLOWSTONE.defaultBlockState(),2);
            level.setBlock(distant,Blocks.STONE.defaultBlockState(),2);
            HistoryFixture.start(level,center);
            HistoryFixture.advance(level,40);
            level.setBlock(center,Blocks.GOLD_BLOCK.defaultBlockState(),2);
            HistoryFixture.advance(level,60);
            level.setBlock(center,Blocks.IRON_BLOCK.defaultBlockState(),2);
            HistoryFixture.advance(level,180);
            level.setBlock(center,Blocks.AIR.defaultBlockState(),2);
            level.setBlock(lamp,Blocks.AIR.defaultBlockState(),2);
            level.setBlock(distant,Blocks.AIR.defaultBlockState(),2);
            var first = LocalTime.preview(level,center,SpellNet.CAST_TICKS);
            h.assertTrue(first.size()==2 && first.get(center).is(Blocks.STONE) && first.get(lamp).is(Blocks.GLOWSTONE),
                    "Preview lost the first edit, leaked distant cells or ignored the open tick");
            h.assertTrue(LocalTime.preview(level,center,0).isEmpty(),"Incomplete history presented as ready");
            HistoryFixture.advance(level,80);
            h.assertTrue(first.equals(LocalTime.preview(level,center,80)),"Target slipped while winding");
            HistoryFixture.advance(level,100);
            var held = LocalTime.preview(level,center,0);
            h.assertTrue(held.get(center).is(Blocks.GOLD_BLOCK) && level.getBlockState(center).isAir(),
                    "Holding ready did not advance the preview or changed world state");
            for (int i=1;i<=14;i++) level.setBlock(center.east(i),Blocks.DIRT.defaultBlockState(),2);
            var pin = LocalTime.mark(level);
            HistoryFixture.advance(level,SpellNet.REWIND_RECOVERY_TICK);
            var actual = new AtomicReference<BlockPos>();
            var result = LocalTime.restoreWithLanding(player,center,pin,(cells,landing) -> {
                h.assertTrue(cells.size()==12 && !cells.contains(lamp),"Lamp displaced an existing near sample");
                actual.set(landing);
            });
            h.assertTrue(result==LocalTime.Result.SUCCESS && lamp.equals(actual.get()) &&
                    level.getBlockState(center)==held.get(center) && level.getBlockState(lamp).is(Blocks.GLOWSTONE),
                    "Successful rewind did not return the pinned state or the real restored lamp");
            h.succeed();
        } finally {
            LocalTime.unload(level);
            player.discard();
        }
    }

    @GameTest(template="arena",batch="cleavetime_rewind_memory")
    public static void mirrorAndDryCoda(GameTestHelper h) {
        var level = h.getLevel();
        var focus = h.absolutePos(new BlockPos(12,40,8));
        var object = Vec3.atCenterOf(focus);
        var eye = object.add(0,0,8);
        var at = focus.below(3).south(4);
        var stone = Blocks.STONE_BRICKS.defaultBlockState();
        var lamp = Blocks.GLOWSTONE.defaultBlockState();
        var water = Blocks.WATER.defaultBlockState();
        var air = Blocks.AIR.defaultBlockState();
        level.setBlock(focus,stone,2);
        level.setBlock(focus.east(),stone,2);
        level.setBlock(focus.west(),stone,2);
        var memory = new RewindMemory(4,focus,false,Map.of(focus,lamp,focus.east(),air));
        var dry = RewindScene.models(level,memory,focus,false);
        var wet = RewindScene.models(level,memory,focus,true);
        h.assertTrue(dry.equals(Map.of(focus,lamp)) && wet.get(focus)==lamp && wet.get(focus.west())==stone
                && !wet.containsKey(focus.east()),"Reflection omitted its pier, resurrected a new block or duplicated the dry scene");
        for (boolean hasWater : new boolean[]{false,true}) {
            if (hasWater) for (var p : BlockPos.betweenClosed(at.offset(-3,0,-3),at.offset(3,0,3))) level.setBlock(p,water,2);
            for (boolean hasLamp : new boolean[]{false,true}) {
                var state = hasLamp ? lamp : stone;
                level.setBlock(focus,state,2);
                var landing = new RewindMemory(4,focus,true,Map.of(focus,state));
                var path = RewindScene.coda(level,eye,object,landing,List.of());
                h.assertTrue(path.lit()==hasLamp && path.water()==hasWater,"Wrong coda for water="+hasWater+" lamp="+hasLamp);
                h.assertTrue(path.point(0).distanceTo(path.start())<1e-6 && path.point(1).distanceTo(path.end())<1e-6
                        && path.end().z>focus.getZ()+1,"Final glint was buried inside the block");
                if (hasWater) h.assertTrue(Math.abs(path.start().z-at.getZ()-.5)<1e-5 &&
                        Math.abs(path.start().y-at.getY()-RewindScene.WATER_TOP-.04)<1e-5,"Light missed the reflected lamp");
            }
        }
        for (var p : BlockPos.betweenClosed(at.offset(-3,2,-3),at.offset(3,2,3))) level.setBlock(p,stone,2);
        var roof = RewindScene.coda(level,eye,object,null,List.of(focus));
        h.assertTrue(!roof.water() && roof.lit(),"Hidden underground water stole the dry coda");
        for (var p : BlockPos.betweenClosed(at.offset(-3,2,-3),at.offset(3,2,3))) level.setBlock(p,air,2);
        level.setBlock(at.above(),stone,2);
        h.assertTrue(!RewindScene.flat(level,at),"Covered water admitted a mirror");
        level.setBlock(at.above(),air,2);
        level.setBlock(at.east(),water.setValue(LiquidBlock.LEVEL,4),2);
        h.assertTrue(!RewindScene.flat(level,at),"Sloping source edge admitted a flat mirror");
        h.assertTrue(RewindScene.pool(level,eye.add(0,-5,0),object)==null,"Underwater camera drew an inverted bridge");
        level.setBlock(focus,air,2);
        var empty = RewindScene.coda(level,eye,object,null,List.of(focus));
        h.assertTrue(!empty.lit() && empty.end().equals(object.add(0,.16,0)) &&
                RewindScene.PENDULUM_TICK-SpellNet.RELEASE_EFFECT_TICKS==15,"Empty recovery lost the seal or the wooden beat");
        h.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_rewind_memory")
    public static void boundedMemoryWire(GameTestHelper h) {
        var center = new BlockPos(-1100040,52,490203);
        var wire = new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (boolean committed : new boolean[]{false,true}) {
                BlockPos pos = committed ? center.offset(-80,79,79) : center.west(32);
                var m = new RewindMemory(73,center,committed,Map.of(pos,Blocks.OAK_STAIRS.defaultBlockState()));
                RewindMemory.CODEC.encode(wire,m);
                h.assertTrue(m.equals(RewindMemory.CODEC.decode(wire)) && !wire.isReadable(),"Memory lost its signed offset or state");
            }
            wire.writeVarInt(73); wire.writeBlockPos(center); wire.writeBoolean(false); wire.writeVarInt(RewindMemory.LIMIT+1);
            boolean refused = false;
            try { RewindMemory.CODEC.decode(wire); } catch (DecoderException expected) { refused = true; }
            h.assertTrue(refused,"Oversized memory reached the renderer");
            h.succeed();
        } finally {
            wire.release();
        }
    }
}
