package dev.cleavetime.cleave;

import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class CleavePathTests {
    private static void wall(GameTestHelper h,int front,int back) {
        for (BlockPos p:BlockPos.betweenClosed(2,2,front,22,14,back)) h.setBlock(p,Blocks.STONE);
    }

    private static Vec3 eye(GameTestHelper h) {
        return Vec3.atCenterOf(h.absolutePos(new BlockPos(12,8,2)));
    }

    @GameTest(template="arena",batch="cleavetime_paths")
    public static void shortOffCentreStrokeKeepsWidthWhenRetraced(GameTestHelper h) {
        wall(h,14,16);
        Vec3 eye=eye(h).add(0,0.32,0);
        Vec3 start = new Vec3(-8,0,12);
        Vec3 end = new Vec3(-5,0,12);
        Cleave.castPath(h.getLevel(),eye,List.of(start,end,start),null);
        for (int z=14;z<=16;z++) {
            for (int y=7;y<=10;y++) h.assertBlockPresent(Blocks.AIR,new BlockPos(5,y,z));
            h.assertBlockPresent(Blocks.STONE,new BlockPos(5,6,z));
            h.assertBlockPresent(Blocks.STONE,new BlockPos(5,11,z));
            h.assertBlockPresent(Blocks.STONE,new BlockPos(9,8,z));
        }
        // At the front face, the stroke stops in column 7 with the same width as its middle.
        for (int y=7;y<=10;y++) h.assertBlockPresent(Blocks.AIR,new BlockPos(7,y,14));
        for (int y=7;y<=10;y++) h.assertBlockPresent(Blocks.STONE,new BlockPos(8,y,14));
        h.succeed();
    }

    @GameTest(template="cleave_range",batch="cleavetime_paths")
    public static void zStrokeCutsItsThreeLegsAndLeavesItsChordIntact(GameTestHelper h) {
        int z=25;
        for (BlockPos p:BlockPos.betweenClosed(12,2,z,28,19,z+1)) h.setBlock(p,Blocks.STONE);
        Vec3 eye=Vec3.atCenterOf(h.absolutePos(new BlockPos(20,3,3)));
        Cleave.castPath(h.getLevel(),eye,List.of(new Vec3(-4,13,22),new Vec3(4,13,22),
                new Vec3(-4,1,22),new Vec3(4,1,22)),null);
        for (BlockPos p:List.of(new BlockPos(16,16,z),new BlockPos(24,16,z),new BlockPos(20,16,z),
                new BlockPos(18,7,z),new BlockPos(22,13,z),new BlockPos(16,4,z),new BlockPos(24,4,z),
                new BlockPos(20,4,z))) h.assertBlockPresent(Blocks.AIR,p);
        // Exactly on the pen-down to pen-up chord, and over two blocks from every real segment plane.
        h.assertBlockPresent(Blocks.STONE,new BlockPos(18,13,z));
        h.assertBlockPresent(Blocks.STONE,new BlockPos(22,7,z));
        h.assertBlockPresent(Blocks.STONE,new BlockPos(27,10,z));
        h.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_paths")
    public static void bladeContactsKeepBothPenEndpointsInsideOneFace(GameTestHelper h) {
        BlockPos face=h.absolutePos(new BlockPos(8,8,14));
        var stone=Blocks.STONE.defaultBlockState();
        h.getLevel().setBlockAndUpdate(face,stone);
        Vec3 eye=eye(h);
        Vec3 centre=new Vec3(face.getX()+0.5,face.getY()+0.5,face.getZ());
        Vec3 left=centre.add(-0.32,0,0).subtract(eye).normalize();
        Vec3 right=centre.add(0.32,0,0).subtract(eye).normalize();
        var impact=CleaveEffects.locateSegment(h.getLevel(),eye,right.subtract(left).normalize(),left,right,100,
                List.of(new CleaveEffects.Contact(centre,stone)),Map.of(face,stone));
        h.assertTrue(impact!=null,"Expected a visible rock face at both pen endpoints");
        h.assertTrue(impact.stroke().start().subtract(eye).normalize().distanceToSqr(left)<1e-10 &&
                impact.focus().point().subtract(eye).normalize().distanceToSqr(right)<1e-10,
                "Two sub-voxel pen endpoints collapsed to a single face centre");
        h.succeed();
    }

    @GameTest(template="cleave_range",batch="cleavetime_paths")
    public static void foldedStrokeSharesOneOpeningBudget(GameTestHelper h) {
        BlockPos front=new BlockPos(10,3,26), back=new BlockPos(30,18,41);
        for (BlockPos p:BlockPos.betweenClosed(front,back)) h.setBlock(p,Blocks.STONE);
        Vec3 eye=Vec3.atCenterOf(h.absolutePos(new BlockPos(20,11,3)));
        // The three sectors stay above the world floor through the full default 100-block range.
        Cleave.castPath(h.getLevel(),eye,List.of(new Vec3(-4,2,23),new Vec3(4,2,23),
                new Vec3(-4,-2,23),new Vec3(4,-2,23)),null);
        int air=0;
        for (BlockPos p:BlockPos.betweenClosed(front,back))
            if (h.getLevel().getBlockState(h.absolutePos(p)).isAir()) air++;
        h.assertTrue(air==TerrainCut.MAX_OPENING,"Large folded stroke did not use exactly one opening budget: "+air);
        h.assertBlockPresent(Blocks.AIR,new BlockPos(20,13,front.getZ()));
        h.assertBlockPresent(Blocks.AIR,new BlockPos(20,11,front.getZ()));
        h.assertBlockPresent(Blocks.AIR,new BlockPos(20,9,front.getZ()));
        h.succeed();
    }
}
