package dev.cleavetime.check;

import dev.cleavetime.cleave.Cleave;
import dev.cleavetime.cleave.FlyingStructure;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class TerrainPhysicsTests {
    @GameTest(template = "arena", batch = "cleavetime_terrain_physics")
    public static void gravelFallsAndWaterEntersTheCut(GameTestHelper test) {
        for (BlockPos pos : BlockPos.betweenClosed(4, 1, 10, 20, 7, 13)) test.setBlock(pos, Blocks.STONE);
        BlockPos gravel = new BlockPos(11, 7, 11);
        BlockPos landing = gravel.below(4);
        BlockPos spring = new BlockPos(14, 7, 11);
        test.setBlock(gravel, Blocks.GRAVEL);
        test.setBlock(spring, Blocks.WATER);
        var level = test.getLevel();

        // Let the ticks caused by placement run while both blocks are still supported.
        test.runAfterDelay(10, () -> {
            test.assertBlockPresent(Blocks.GRAVEL, gravel);
            test.assertBlockPresent(Blocks.STONE, spring.below());
            Vec3 eye = Vec3.atCenterOf(test.absolutePos(new BlockPos(12, 4, 2)));
            Cleave.cast(level, eye, new Vec3(-0.5, 0, 1), new Vec3(0.5, 0, 1));
            for (int depth = 1; depth <= 4; depth++) test.assertBlockPresent(Blocks.AIR, gravel.below(depth));
            test.assertBlockPresent(Blocks.AIR, spring.below());
            test.assertBlockPresent(Blocks.GRAVEL, gravel);
            test.assertBlockPresent(Blocks.STONE, landing.below());
        });
        test.runAfterDelay(36, () -> {
            test.assertTrue(!level.getBlockState(test.absolutePos(gravel)).is(Blocks.GRAVEL), "Gravel stayed suspended");
            test.assertBlockPresent(Blocks.GRAVEL, landing);
            test.assertTrue(level.getFluidState(test.absolutePos(spring)).isSource()
                    && level.getFluidState(test.absolutePos(spring.below())).is(FluidTags.WATER), "Water failed to enter the slit");
            test.assertBlockPresent(Blocks.STONE, new BlockPos(12, 7, 11));
            test.assertTrue(level.getEntitiesOfClass(FlyingStructure.class, new AABB(test.absolutePos(spring)).inflate(24)).isEmpty(),
                    "Cutting a ridge spawned a flying building");
            test.succeed();
        });
    }
}
