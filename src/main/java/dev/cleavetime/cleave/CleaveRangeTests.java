package dev.cleavetime.cleave;

import dev.cleavetime.CleaveConfig;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.TreeFeatures;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class CleaveRangeTests {
    private static final int CUT_HEIGHT = 8;
    private static final Vec3 LEFT = new Vec3(-0.25, 0, 1);
    private static final Vec3 RIGHT = new Vec3(0.25, 0, 1);

    @GameTest(template = "cleave_range", batch = "cleavetime_range")
    public static void oneStrokeCutsFourThreeAndTwoRowsAtIncreasingDistance(GameTestHelper test) {
        int range = CleaveConfig.rangeBlocks();
        int near = 3 + Math.round(range * 0.15f);
        int middle = 3 + Math.round(range * 0.50f);
        int far = 3 + Math.round(range * 0.85f);
        for (int z : new int[]{near, middle, far}) {
            for (BlockPos pos : BlockPos.betweenClosed(6, 4, z, 20, 12, z)) test.setBlock(pos, Blocks.STONE);
        }
        Vec3 eye = Vec3.atCenterOf(test.absolutePos(new BlockPos(13, CUT_HEIGHT, 3))).add(0, 0.32, 0);
        Cleave.cast(test.getLevel(), eye, LEFT, RIGHT);
        assertOpening(test, near, 7, 10);
        assertOpening(test, middle, 7, 9);
        assertOpening(test, far, 8, 9);
        test.succeed();
    }

    private static void assertOpening(GameTestHelper test, int z, int bottom, int top) {
        for (int y = bottom; y <= top; y++) test.assertBlockPresent(Blocks.AIR, new BlockPos(13, y, z));
        test.assertBlockPresent(Blocks.STONE, new BlockPos(13, bottom - 1, z));
        test.assertBlockPresent(Blocks.STONE, new BlockPos(13, top + 1, z));
    }

    // The template reserves and loads the entire lane, including both control trees.
    @GameTest(template = "cleave_range", batch = "cleavetime_range")
    public static void oneStrokeCutsNearRidgeSecondWallAndDistantOak(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Vec3 eye = Vec3.atCenterOf(test.absolutePos(new BlockPos(13, CUT_HEIGHT, 3)));
        ridge(test, 15, 18);
        ridge(test, 48, 59);
        BlockPos inside = oak(test, 13, 91);
        BlockPos beyond = oak(test, 13, 110);
        BlockPos outsideSwipe = oak(test, 34, 39);
        // This oak is inside the horizontal swipe angle, but entirely above the cut.
        for (int y = 0; y <= CUT_HEIGHT + 2; y++) test.setBlock(new BlockPos(17, y, 72), Blocks.BEDROCK);
        BlockPos abovePlane = growOak(test, 17, CUT_HEIGHT + 4, 72);
        Map<BlockPos, BlockState> untouched = new LinkedHashMap<>();
        captureOak(level, inside, untouched);
        // At 88 blocks only two rows intersect the band. Keep the trunk base and canopy in place.
        untouched.keySet().removeIf(pos -> pos.getY() == inside.getY() || pos.getY() == inside.getY() + 1);
        captureOak(level, beyond, untouched);
        captureOak(level, outsideSwipe, untouched);
        captureOak(level, abovePlane, untouched);
        test.assertTrue(level.getBlockState(inside).is(Blocks.OAK_LOG), "expected a trunk on the cutting plane");

        Cleave.cast(level, eye, LEFT, RIGHT);

        for (int z = 15; z <= 18; z++) {
            test.assertBlockPresent(Blocks.AIR, new BlockPos(13, CUT_HEIGHT, z));
            test.assertBlockPresent(Blocks.STONE, new BlockPos(6, CUT_HEIGHT, z));
        }
        // Trace the full thickness of both ridges, including the back of the 12-block wall.
        for (int z = 48; z <= 59; z++)
            test.assertBlockPresent(Blocks.AIR, new BlockPos(13, CUT_HEIGHT, z));
        Vec3 behindWall = Vec3.atCenterOf(test.absolutePos(new BlockPos(13, CUT_HEIGHT, 60)));
        test.assertTrue(level.clip(new ClipContext(eye, behindWall, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS,
                "the blade did not pass through the back face of the second ridge");
        test.assertTrue(level.getBlockState(inside).isAir(), "oak 88 blocks away was not severed");
        test.assertTrue(level.getEntitiesOfClass(FlyingStructure.class, new AABB(inside).inflate(10)).isEmpty(),
                "the distant canopy entered flight");
        for (var entry : untouched.entrySet())
            test.assertTrue(level.getBlockState(entry.getKey()).equals(entry.getValue()), "oak changed outside the band at " + entry.getKey());
        test.succeed();
    }

    private static void ridge(GameTestHelper test, int front, int back) {
        for (int x = 5; x <= 21; x++) {
            int height = 11 + Math.max(0, 2 - Math.abs(x - 13));
            for (int z = front; z <= back; z++) {
                for (int y = 0; y <= height; y++)
                    test.setBlock(new BlockPos(x, y, z), y < 11 ? Blocks.STONE : Blocks.ANDESITE);
            }
        }
    }

    private static BlockPos oak(GameTestHelper test, int x, int z) {
        for (int y = 0; y < CUT_HEIGHT - 3; y++) test.setBlock(new BlockPos(x, y, z), Blocks.DIRT);
        return growOak(test, x, CUT_HEIGHT - 2, z);
    }

    private static BlockPos growOak(GameTestHelper test, int x, int y, int z) {
        ServerLevel level = test.getLevel();
        test.setBlock(new BlockPos(x, y - 1, z), Blocks.DIRT);
        BlockPos root = test.absolutePos(new BlockPos(x, y, z));
        var feature = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).getHolderOrThrow(TreeFeatures.OAK).value();
        test.assertTrue(feature.place(level, level.getChunkSource().getGenerator(), RandomSource.create(42), root),
            "vanilla oak feature did not grow at " + root);
        return root.above(2);
    }

    private static void captureOak(ServerLevel level, BlockPos cut, Map<BlockPos, BlockState> blocks) {
        int leaves = 0;
        for (BlockPos p : BlockPos.betweenClosed(cut.offset(-3, -2, -3), cut.offset(3, 8, 3))) {
            BlockState state = level.getBlockState(p);
            if (state.is(Blocks.OAK_LOG) || state.is(Blocks.OAK_LEAVES)) blocks.put(p.immutable(), state);
            if (state.is(Blocks.OAK_LEAVES)) leaves++;
        }
        if (leaves == 0 || !level.getBlockState(cut).is(Blocks.OAK_LOG))
            throw new AssertionError("control oak missing trunk or canopy at " + cut);
    }
}
