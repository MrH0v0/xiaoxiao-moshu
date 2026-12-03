package dev.cleavetime.net;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.time.HistoryFixture;
import dev.cleavetime.time.LocalTime;
import io.netty.buffer.Unpooled;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class SpellControlTests {
    private static ServerPlayer equip(GameTestHelper test) {
        ServerPlayer player = test.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.CREATIVE);
        player.getInventory().setItem(0, ItemStack.EMPTY);
        player.getInventory().selected = 0;
        return player;
    }

    private static void aimAtSlab(ServerPlayer player, BlockPos center) {
        var level=player.serverLevel();
        // Adjacent GameTest structures can occupy the same horizontal ray at a random grid origin.
        for (int step=1;step<=13;step++) level.setBlock(center.west(step),Blocks.AIR.defaultBlockState(),2);
        level.setBlockAndUpdate(center, Blocks.STONE_SLAB.defaultBlockState());
        player.setPos(center.getX() - 12.5, center.getY() + .25 - player.getEyeHeight(), center.getZ() + .5);
        player.setYRot(-90);
        player.setXRot(0);
    }

    @GameTest(template = "arena", batch = "cleavetime_controls")
    public static void manualReleaseUsesTwentySecondsBeforeRelease(GameTestHelper test) {
        var level = test.getLevel();
        ServerPlayer player = equip(test);
        try {
            BlockPos center = test.absolutePos(new BlockPos(3, 24, 3));
            aimAtSlab(player, center);
            BlockPos target = center.east(2);
            BlockPos inTargetOnly = center.east(LocalTime.HALF_SIZE - 1);
            BlockPos inCasterOnly = center.west(LocalTime.HALF_SIZE + 1);
            level.setBlockAndUpdate(inTargetOnly, Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(inCasterOnly, Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(target, Blocks.STONE.defaultBlockState());
            HistoryFixture.start(level, center);
            HistoryFixture.advance(level, 40);
            level.setBlockAndUpdate(target, Blocks.GOLD_BLOCK.defaultBlockState());
            HistoryFixture.advance(level, 60);
            level.setBlockAndUpdate(target, Blocks.EMERALD_BLOCK.defaultBlockState());
            HistoryFixture.advance(level, 100);
            level.setBlockAndUpdate(target, Blocks.IRON_BLOCK.defaultBlockState());
            HistoryFixture.advance(level, 80);
            SpellNet.handle(player, SpellNet.Action.SELECT_TIME);
            SpellNet.handle(player, SpellNet.Action.TIME_PRESS);
            int cast = SpellNet.state(player).castId();
            SpellNet.handle(player, SpellNet.Action.TIME_PRESS);
            test.assertTrue(SpellNet.state(player).castId() == cast, "Duplicate press restarted the cast");
            level.setBlockAndUpdate(target, Blocks.DIAMOND_BLOCK.defaultBlockState());
            level.setBlockAndUpdate(inTargetOnly, Blocks.DIAMOND_BLOCK.defaultBlockState());
            level.setBlockAndUpdate(inCasterOnly, Blocks.DIAMOND_BLOCK.defaultBlockState());
            player.setYRot(90);
            for (int i = 0; i < 160; i++) {
                LocalTime.tickEnd(level);
                SpellNet.afterTick(player);
            }
            test.assertTrue(SpellNet.state(player).phase() == SpellNet.Phase.READY, "Missing eight-second ready latch");
            // Wait an extra two seconds at full charge. At release tick 480, target tick 80 is gold.
            for (int i = 0; i < 40; i++) {
                LocalTime.tickEnd(level);
                SpellNet.afterTick(player);
            }
            test.assertTrue(level.getBlockState(target).is(Blocks.DIAMOND_BLOCK), "The world rewound before release");
            player.setPos(Vec3.atBottomCenterOf(center.east(3)));
            test.assertTrue(SpellNet.state(player).anchor().equals(Vec3.atCenterOf(center))
                    && center.equals(SpellNet.state(player).targetBlock()), "Moved or rotated caster changed the slab anchor");
            // Only the nearest twelve of these actual writes should be reported, irrespective of insertion order.
            int samples = LocalTime.MAX_REWOUND_BLOCKS;
            for (int i = samples; i >= 0; i--) {
                BlockPos extra = center.east(20 + i);
                level.setBlock(extra, (level.getBlockState(extra).is(Blocks.IRON_BLOCK)
                        ? Blocks.GOLD_BLOCK : Blocks.IRON_BLOCK).defaultBlockState(), 2);
            }
            SpellNet.handle(player, SpellNet.Action.TIME_RELEASE);
            test.assertTrue(SpellNet.state(player).phase() == SpellNet.Phase.RELEASED, "A fully formed seal failed to release");
            for (int age = 0; age < SpellNet.REWIND_RECOVERY_TICK; age++) {
                test.assertTrue(level.getBlockState(target).is(Blocks.DIAMOND_BLOCK)
                        && SpellNet.state(player).rewoundBlocks().isEmpty(), "Recovered before the end of the impact frame at " + age);
                if (age == SpellNet.REWIND_IMPACT_TICK)
                    level.setBlockAndUpdate(inTargetOnly, Blocks.COPPER_BLOCK.defaultBlockState());
                LocalTime.tickEnd(level);
                SpellNet.afterTick(player);
            }
            List<BlockPos> reported = SpellNet.state(player).rewoundBlocks();
            test.assertTrue(reported.size() == samples && reported.getFirst().equals(target)
                    && reported.getLast().equals(center.east(20 + samples - 2)), "Incorrect nearest rewound positions: " + reported);
            test.assertTrue(level.getBlockState(target).is(Blocks.GOLD_BLOCK), "Expected the state exactly 400 ticks before release");
            test.assertTrue(level.getBlockState(inTargetOnly).is(Blocks.STONE)
                    && level.getBlockState(inCasterOnly).is(Blocks.DIAMOND_BLOCK), "The restored cube did not follow the aimed block");
            level.setBlockAndUpdate(target, Blocks.COPPER_BLOCK.defaultBlockState());
            SpellNet.handle(player, SpellNet.Action.TIME_RELEASE);
            test.assertTrue(level.getBlockState(target).is(Blocks.COPPER_BLOCK), "Duplicate release restored twice");
            aimAtSlab(player, center);
            SpellNet.handle(player, SpellNet.Action.TIME_PRESS);
            var next = SpellNet.state(player);
            test.assertTrue(next.phase() == SpellNet.Phase.CHARGING && next.castId() == cast + 1
                    && next.rewoundBlocks().isEmpty(), "Release tail blocked a new cast or leaked its samples");
            test.succeed();
        } finally {
            player.discard();
            LocalTime.unload(level);
            SpellNet.unload(level);
        }
    }

    @GameTest(template = "arena", batch = "cleavetime_controls")
    public static void earlyReleaseSlotChangeAndExplicitInterruptOnlyDisperse(GameTestHelper test) {
        var level = test.getLevel();
        ServerPlayer player = equip(test);
        try {
            BlockPos center = test.absolutePos(new BlockPos(3, 24, 3));
            aimAtSlab(player, center);
            BlockPos target = center.east(2);
            level.setBlockAndUpdate(target, Blocks.STONE.defaultBlockState());
            HistoryFixture.start(level, center);
            HistoryFixture.advance(level, 400);
            level.setBlockAndUpdate(target, Blocks.EMERALD_BLOCK.defaultBlockState());
            SpellNet.handle(player, SpellNet.Action.SELECT_TIME);
            for (int run = 0; run < 3; run++) {
                SpellNet.handle(player, SpellNet.Action.TIME_PRESS);
                int ticks = run == 0 ? 159 : 160;
                for (int i = 0; i < ticks; i++) SpellNet.afterTick(player);
                if (run == 0) SpellNet.handle(player, SpellNet.Action.TIME_RELEASE);
                if (run == 1) SpellNet.handle(player, SpellNet.Action.CANCEL);
                if (run == 2) {
                    player.getInventory().setItem(1, ItemStack.EMPTY);
                    player.getInventory().selected = 1;
                    SpellNet.handle(player, SpellNet.Action.TIME_RELEASE);
                }
                var state = SpellNet.state(player);
                test.assertTrue(state.phase() == SpellNet.Phase.CANCELLED && state.ticks() == ticks,
                        "Cancel should retain its actual stage for the collapse animation");
                test.assertTrue(state.rewoundBlocks().isEmpty(), "Cancellation emitted rewound positions");
                test.assertTrue(level.getBlockState(target).is(Blocks.EMERALD_BLOCK), "An interruption rewound a block");
            }
            test.succeed();
        } finally {
            player.discard();
            LocalTime.unload(level);
            SpellNet.unload(level);
        }
    }

    @GameTest(template = "arena", batch = "cleavetime_controls")
    public static void emptyRewindSucceedsWithoutImprints(GameTestHelper test) {
        var level = test.getLevel();
        ServerPlayer player = equip(test);
        try {
            BlockPos center = test.absolutePos(new BlockPos(3, 24, 3));
            aimAtSlab(player, center);
            HistoryFixture.start(level, center);
            HistoryFixture.advance(level, LocalTime.HISTORY_TICKS);
            SpellNet.handle(player, SpellNet.Action.SELECT_TIME);
            SpellNet.handle(player, SpellNet.Action.TIME_PRESS);
            for (int i = 0; i < SpellNet.CAST_TICKS; i++) SpellNet.afterTick(player);
            SpellNet.handle(player, SpellNet.Action.TIME_RELEASE);
            for (int i = 1; i < SpellNet.REWIND_RECOVERY_TICK + SpellNet.RELEASE_EFFECT_TICKS; i++) SpellNet.afterTick(player);
            var state = SpellNet.state(player);
            test.assertTrue(state.phase() == SpellNet.Phase.RELEASED && state.rewoundBlocks().isEmpty(),
                    "An empty but valid restore must still have its full release tail");
            SpellNet.afterTick(player);
            test.assertTrue(SpellNet.state(player).phase() == SpellNet.Phase.IDLE, "Release tail did not expire");
            test.succeed();
        } finally {
            player.discard();
            LocalTime.unload(level);
            SpellNet.unload(level);
        }
    }

    @GameTest(template = "arena", batch = "cleavetime_controls")
    public static void recoveryBelongsToReleasedCastWhileNextCharges(GameTestHelper test) {
        var level = test.getLevel();
        var player = equip(test);
        var wire = new FriendlyByteBuf(Unpooled.buffer());
        var pig = test.spawn(EntityType.PIG,new BlockPos(6,25,3));
        try {
            BlockPos center = test.absolutePos(new BlockPos(3,24,3)), wall = center.east(2);
            aimAtSlab(player,center);
            level.setBlockAndUpdate(wall,Blocks.BRICKS.defaultBlockState());
            Vec3 originalPig = pig.position(), movedPig = originalPig.add(4,0,0);
            HistoryFixture.start(level,center);
            HistoryFixture.advance(level,LocalTime.HISTORY_TICKS);
            level.removeBlock(wall,false);
            pig.setPos(movedPig);
            SpellNet.handle(player,SpellNet.Action.SELECT_TIME);
            SpellNet.handle(player,SpellNet.Action.TIME_PRESS);
            for (int i=0; i<SpellNet.CAST_TICKS; i++) SpellNet.afterTick(player);
            SpellNet.handle(player,SpellNet.Action.TIME_RELEASE);
            var original = SpellNet.state(player);
            SpellNet.handle(player,SpellNet.Action.TIME_PRESS);
            for (int age=0; age<SpellNet.REWIND_RECOVERY_TICK; age++) {
                test.assertTrue(level.getBlockState(wall).isAir() && pig.position().distanceToSqr(movedPig)<1e-8,
                        "A block or entity recovered before the impact had finished");
                LocalTime.tickEnd(level);
                SpellNet.afterTick(player);
            }
            var next = SpellNet.state(player);
            test.assertTrue(level.getBlockState(wall).is(Blocks.BRICKS) && pig.position().distanceToSqr(originalPig)<1e-8
                    && next.phase()==SpellNet.Phase.CHARGING
                    && next.castId()==original.castId()+1 && next.rewoundBlocks().isEmpty(),"Old recovery overwrote the active cast");
            var restored = new SpellNet.State(original.mode(),false,SpellNet.Phase.RELEASED,original.ticks(),original.anchor(),
                    original.facing(),original.castId(),List.of(wall),center,-1,original.releasedAt());
            SpellNet.Recovery.CODEC.encode(wire,new SpellNet.Recovery(restored));
            var received = SpellNet.Recovery.CODEC.decode(wire).state();
            SpellNet.clearClientState();
            SpellNet.receiveState(original);
            SpellNet.receiveState(next);
            test.assertTrue(SpellNet.consumeRecovery()==null,"Release or charge opened the recovery filter");
            SpellNet.receiveRecovery(received);
            test.assertTrue(SpellNet.clientState().equals(next) && restored.equals(SpellNet.consumeRecovery()),
                    "Recovery receipt lost its original target, timing or block samples");
            SpellNet.receiveRecovery(received);
            test.assertTrue(SpellNet.consumeRecovery()==null,"Duplicate packet restarted the recovery filter");
            test.succeed();
        } finally {
            wire.release();
            SpellNet.clearClientState();
            pig.discard();
            player.discard();
            LocalTime.unload(level);
            SpellNet.unload(level);
        }
    }

    @GameTest(template = "arena", batch = "cleavetime_controls")
    public static void crossingDuringCollapseCancelsTheWholeRecovery(GameTestHelper test) {
        var level = test.getLevel();
        var player = equip(test);
        try {
            BlockPos center=test.absolutePos(new BlockPos(3,24,3)), wall=center.east(2);
            aimAtSlab(player,center);
            level.setBlockAndUpdate(wall,Blocks.BRICKS.defaultBlockState());
            HistoryFixture.start(level,center);
            HistoryFixture.advance(level,LocalTime.HISTORY_TICKS);
            level.removeBlock(wall,false);
            SpellNet.handle(player,SpellNet.Action.SELECT_TIME);
            SpellNet.handle(player,SpellNet.Action.TIME_PRESS);
            for (int i=0;i<SpellNet.CAST_TICKS;i++) SpellNet.afterTick(player);
            SpellNet.handle(player,SpellNet.Action.TIME_RELEASE);
            var released=SpellNet.state(player);
            test.assertTrue(released.phase()==SpellNet.Phase.RELEASED && center.equals(released.targetBlock()),
                    "Boundary fixture did not release at its slab: " + released.phase() + " " + released.targetBlock());
            LocalTime.transaction(level,new AABB(center.east(79)).expandTowards(2,0,0));
            for (int i=0;i<SpellNet.REWIND_RECOVERY_TICK;i++) {
                LocalTime.tickEnd(level);
                SpellNet.afterTick(player);
            }
            var state=SpellNet.state(player);
            test.assertTrue(state.phase()==SpellNet.Phase.CANCELLED && state.rewoundBlocks().isEmpty()
                    && level.getBlockState(wall).isAir(),"Late boundary conflict: " + state.phase() + " " + level.getBlockState(wall));
            test.succeed();
        } finally {
            player.discard();
            LocalTime.unload(level);
            SpellNet.unload(level);
        }
    }

    @GameTest(template = "arena", batch = "cleavetime_controls")
    public static void rewindUsesFirstOutlineWithinIndependentReach(GameTestHelper test) {
        var level = test.getLevel();
        ServerPlayer player = equip(test);
        try {
            BlockPos slab = test.absolutePos(new BlockPos(3, 80, 3));
            aimAtSlab(player, slab);
            BlockPos behind = slab.east(3);
            level.setBlockAndUpdate(behind, Blocks.STONE.defaultBlockState());
            RewindTarget side = RewindTarget.pick(player).orElseThrow();
            test.assertTrue(side.block().equals(slab) && side.surface().equals(Vec3.atCenterOf(slab)), "Missed first slab side");
            player.setPos(Vec3.atBottomCenterOf(slab.above(8)));
            player.setXRot(90);
            test.assertTrue(RewindTarget.pick(player).orElseThrow().equals(side), "Top and side disagree on anchor");
            player.setXRot(0);
            player.setPos(slab.getX() - 12.5, slab.getY() + .75 - player.getEyeHeight(), slab.getZ() + .5);
            test.assertTrue(RewindTarget.pick(player).orElseThrow().block().equals(behind), "Ray through empty half of slab was blocked");
            level.setBlockAndUpdate(slab, Blocks.STONE.defaultBlockState());
            BlockPos start = slab.west(RewindTarget.RANGE);
            // The ray starts exactly on a block face. Its first traversal sample also
            // needs the loaded cell immediately behind the eye.
            for (int step=1;step<=RewindTarget.RANGE+1;step++) level.setBlock(slab.west(step),Blocks.AIR.defaultBlockState(),2);
            player.setPos(start.getX(), start.getY() + .5 - player.getEyeHeight(), start.getZ() + .5);
            test.assertTrue(RewindTarget.pick(player).orElseThrow().block().equals(slab), "Face at 100 blocks missed");
            player.setPos(player.getX() - .125, player.getY(), player.getZ());
            SpellNet.handle(player, SpellNet.Action.SELECT_TIME);
            SpellNet.handle(player, SpellNet.Action.TIME_PRESS);
            test.assertTrue(SpellNet.state(player).phase() == SpellNet.Phase.IDLE && SpellNet.state(player).castId() == 0,
                    "Out-of-range target started a seal");
            player.setXRot(-90);
            SpellNet.handle(player, SpellNet.Action.TIME_PRESS);
            test.assertTrue(SpellNet.state(player).targetBlock() == null, "Sky miss used a fallback block");
            test.succeed();
        } finally {
            player.discard();
            SpellNet.unload(level);
        }
    }

    @GameTest(template = "arena", batch = "cleavetime_controls")
    public static void rewindNeverLoadsItsRayOrMissingDomain(GameTestHelper test) {
        var level = test.getLevel();
        ServerPlayer player = equip(test);
        try {
            // This remote chunk is explicitly loaded by the fixture, with no player tickets around it.
            BlockPos slab = new BlockPos(1_000_008, level.getMaxBuildHeight()-8, 1_000_008);
            level.getChunk(slab);
            aimAtSlab(player, slab);
            player.setPos(slab.getX() - 2, player.getY(), player.getZ());
            SpellNet.handle(player, SpellNet.Action.SELECT_TIME);
            int missingX = (slab.getX() >> 4) - 2, z = slab.getZ() >> 4;
            test.assertTrue(level.getChunkSource().getChunkNow(missingX,z) == null, "Missing-chunk fixture already loaded");
            test.assertTrue(RewindTarget.pick(player).isPresent(), "Expected a loaded aim block");
            SpellNet.handle(player, SpellNet.Action.TIME_PRESS);
            test.assertTrue(SpellNet.state(player).phase() == SpellNet.Phase.CHARGING, "Required complete domain history before release");
            for (int i = 0; i < SpellNet.CAST_TICKS; i++) SpellNet.afterTick(player);
            SpellNet.handle(player, SpellNet.Action.TIME_RELEASE);
            test.assertTrue(SpellNet.state(player).phase() == SpellNet.Phase.CANCELLED, "Released with missing history");
            for (int i = 0; i < SpellNet.END_EFFECT_TICKS; i++) SpellNet.afterTick(player);
            player.setYRot(90);
            SpellNet.handle(player, SpellNet.Action.TIME_PRESS);
            test.assertTrue(SpellNet.state(player).targetBlock() == null
                    && level.getChunkSource().getChunkNow(missingX,z) == null, "Aim miss loaded a chunk or spawned a seal");
            test.succeed();
        } finally {
            player.discard();
            SpellNet.unload(level);
        }
    }

    @GameTest(template = "arena", batch = "cleavetime_controls")
    public static void survivalUnboundRequiresFreshAimAfterSwitch(GameTestHelper test) {
        var player=equip(test);
        try {
            player.setGameMode(GameType.SURVIVAL);
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(12,7,2))));
            player.setYRot(0);
            player.setXRot(0);
            var target=new BlockPos(12,8,14);
            test.setBlock(target,Blocks.STONE);
            var stroke=new SpellNet.Stroke(player.getEyePosition(),
                List.of(new Vec3(-.2,0,1).normalize(),new Vec3(.2,0,1).normalize()));
            SpellNet.handle(player,SpellNet.Action.AIM);
            SpellNet.handle(player,SpellNet.Action.SELECT_UNBOUND);
            test.assertTrue(SpellNet.state(player).mode()==SpellNet.Mode.UNBOUND,"Unbound selection failed");
            SpellNet.finishCut(player,stroke);
            test.assertBlockPresent(Blocks.STONE,target);
            SpellNet.handle(player,SpellNet.Action.AIM);
            SpellNet.finishCut(player,stroke);
            test.assertBlockPresent(Blocks.AIR,target);
            SpellNet.handle(player,SpellNet.Action.SELECT_CLEAVE);
            test.assertTrue(SpellNet.state(player).mode()==SpellNet.Mode.CLEAVE,"Normal selection failed");
            test.succeed();
        } finally {
            player.discard();
            SpellNet.unload(test.getLevel());
        }
    }

    @GameTest(template = "arena", batch = "cleavetime_controls")
    public static void strokePacketCutsOnlyDrawnSide(GameTestHelper test) {
        var level = test.getLevel();
        ServerPlayer player = equip(test);
        try {
            BlockPos feet = test.absolutePos(new BlockPos(2,3,2));
            player.setPos(Vec3.atBottomCenterOf(feet));
            player.setYRot(0);
            player.setXRot(0);
            int z = feet.getZ()+7, y = feet.getY()+1;
            for (int x = feet.getX()-8; x <= feet.getX()+8; x++) {
                for (int offset = -2; offset <= 2; offset++)
                    level.setBlock(new BlockPos(x,y+offset,z), Blocks.STONE.defaultBlockState(), 2);
            }
            var eye = player.getEyePosition();
            var start = new Vec3(eye.x,eye.y,z+.5).subtract(eye).normalize();
            var end = new Vec3(eye.x+5,eye.y,z+.5).subtract(eye).normalize();
            SpellNet.handle(player, SpellNet.Action.AIM);
            for (int i = 0; i < 130; i++) SpellNet.afterTick(player);
            test.assertTrue(SpellNet.state(player).aiming(), "Long continuous strokes were cut short");
            SpellNet.finishCut(player,new SpellNet.Stroke(eye,List.of(start,end)));
            test.assertTrue(level.getBlockState(new BlockPos(feet.getX()+2,y,z)).isAir(), "Drawn wall was missed");
            test.assertTrue(level.getBlockState(new BlockPos(feet.getX()-2,y,z)).is(Blocks.STONE), "Untraced mirror was carved");
            test.succeed();
        } finally {
            player.discard();
            SpellNet.unload(level);
        }
    }
}
