package dev.cleavetime.cleave;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class TerrainShoulderTests {
    @GameTest(template = "arena", batch = "cleavetime_small_cuts")
    public static void saddleAndPillarKeepTheirTopsAboveTheBand(GameTestHelper h) {
        for (int x = 4; x <= 20; x++) {
            int top = 7 - Math.min(Math.abs(x - 8), Math.abs(x - 16));
            for (int z = 12; z <= 14; z++)
                for (int y = 1; y <= top; y++)
                    h.setBlock(new BlockPos(x, y, z), x < 12 && y == top ? Blocks.GRASS_BLOCK : Blocks.STONE);
        }
        for (int y = 1; y <= 7; y++) h.setBlock(new BlockPos(12,y,18), Blocks.OAK_LOG);
        Vec3 eye = Vec3.atLowerCornerOf(h.absolutePos(new BlockPos(12,5,1)));
        Cleave.cast(h.getLevel(), eye, new Vec3(-1,0,1), new Vec3(1,0,1));
        for (int x : new int[]{8,16}) {
            h.assertBlockPresent(Blocks.AIR, new BlockPos(x,5,13));
            h.assertBlockPresent(x == 8 ? Blocks.GRASS_BLOCK : Blocks.STONE, new BlockPos(x,7,13));
        }
        var flyers = h.getLevel().getEntitiesOfClass(FlyingStructure.class,
            new AABB(Vec3.atLowerCornerOf(h.absolutePos(BlockPos.ZERO)), Vec3.atLowerCornerOf(h.absolutePos(new BlockPos(24,20,24)))));
        h.assertTrue(flyers.isEmpty(), "A summit or pillar entered flight");
        h.assertBlockPresent(Blocks.AIR, new BlockPos(12,5,18));
        h.assertBlockPresent(Blocks.OAK_LOG, new BlockPos(12,7,18));
        h.assertBlockPresent(Blocks.OAK_LOG, new BlockPos(12,2,18));
        h.succeed();
    }
}
