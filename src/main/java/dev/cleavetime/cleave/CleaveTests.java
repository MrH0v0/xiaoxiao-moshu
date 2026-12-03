package dev.cleavetime.cleave;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.time.LocalTime;
import dev.cleavetime.time.HistoryFixture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class CleaveTests {
    private static Vec3 eye(GameTestHelper h) {
        return Vec3.atLowerCornerOf(h.absolutePos(new BlockPos(12,4,2)));
    }

    private static List<FlyingStructure> flyers(GameTestHelper h) {
        return h.getLevel().getEntitiesOfClass(FlyingStructure.class,new AABB(Vec3.atLowerCornerOf(h.absolutePos(BlockPos.ZERO)),
            Vec3.atLowerCornerOf(h.absolutePos(new BlockPos(24,20,24)))));
    }

    private static void expect(GameTestHelper h, Component status, String key) {
        h.assertTrue(status.getContents() instanceof TranslatableContents message &&
            message.getKey().equals("message.cleavetime."+key), "Unexpected result: "+status.getString());
    }

    @GameTest(template="arena",batch="cleavetime_small_cuts")
    public static void diagonalCutOnlyRemovesCrossedPartsOfBothRoofs(GameTestHelper h) {
        for (int x=10;x<=14;x++) h.setBlock(new BlockPos(x,4,10), Blocks.STONE);
        for (int y=1;y<=3;y++) h.setBlock(new BlockPos(12,y,10), Blocks.STONE);
        // This separate roof has one column inside the swipe and another outside it.
        for (int x=17;x<=22;x++) h.setBlock(new BlockPos(x,5,10), Blocks.BRICKS);
        for (int x : new int[]{17,22})
            for (int y=1;y<5;y++) h.setBlock(new BlockPos(x,y,10), Blocks.BRICKS);
        expect(h,Cleave.cast(h.getLevel(),eye(h),new Vec3(-1,-0.1,1),new Vec3(1,0.1,1)),"gash");
        h.assertBlockPresent(Blocks.AIR,new BlockPos(17,5,10));
        h.assertBlockPresent(Blocks.BRICKS,new BlockPos(22,5,10));
        h.assertTrue(flyers(h).isEmpty(),"A small roof entered flight");
        h.assertBlockPresent(Blocks.STONE,new BlockPos(12,1,10));
        h.assertBlockPresent(Blocks.AIR,new BlockPos(12,3,10));
        for (int x=10;x<=14;x++) h.assertBlockPresent(Blocks.AIR,new BlockPos(x,4,10));
        h.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_small_cuts")
    public static void uncutSupportAndRoofOutsideStrokeStayInPlace(GameTestHelper h) {
        for (int x=10;x<=17;x++) h.setBlock(new BlockPos(x,4,10),Blocks.STONE);
        for (int y=1;y<=3;y++)
            for (int x:new int[]{10,17}) h.setBlock(new BlockPos(x,y,10),Blocks.STONE);
        // The second column is outside the swipe.
        expect(h,Cleave.cast(h.getLevel(),eye(h),new Vec3(-0.32,0,1),new Vec3(0.32,0,1)),"gash");
        for (int x=10;x<=14;x++) h.assertBlockPresent(Blocks.AIR,new BlockPos(x,4,10));
        for (int x=15;x<=17;x++) h.assertBlockPresent(Blocks.STONE,new BlockPos(x,4,10));
        h.assertBlockPresent(Blocks.STONE,new BlockPos(17,3,10));
        h.assertTrue(flyers(h).isEmpty(),"Unexpected moving entity");
        h.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_small_cuts")
    public static void tallTowerIsCutWithoutMovingItsTop(GameTestHelper h) {
        for (BlockPos p : BlockPos.betweenClosed(7,4,8,16,14,17)) h.setBlock(p,Blocks.STONE);
        h.setBlock(new BlockPos(12,3,10),Blocks.STONE);
        expect(h,Cleave.cast(h.getLevel(),eye(h),new Vec3(-1,0,1),new Vec3(1,0,1)),"gash");
        h.assertBlockPresent(Blocks.AIR,new BlockPos(12,4,8));
        for (BlockPos p : BlockPos.betweenClosed(7,6,8,16,14,17)) h.assertBlockPresent(Blocks.STONE,p);
        h.assertTrue(flyers(h).isEmpty(),"The top of the tower moved");
        h.succeed();
    }

    @GameTest(template="arena")
    public static void airborneChestSurvivesSaveAndLanding(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos base = new BlockPos(10,3,10), chest = base.above();
        for (int x=7;x<=21;x++) h.setBlock(new BlockPos(x,1,10),Blocks.STONE);
        h.setBlock(base,Blocks.STONE);
        BlockState state = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING,Direction.EAST);
        h.setBlock(chest,state);
        ChestBlockEntity inventory = (ChestBlockEntity)level.getBlockEntity(h.absolutePos(chest));
        inventory.setItem(3,new ItemStack(Items.DIAMOND,13));
        h.setBlock(new BlockPos(14,2,10),Blocks.GOLD_BLOCK);
        FlyingStructure first = legacyFlight(h,chest);
        for (int i=0;i<4;i++) first.tick();
        h.assertTrue(first.getY()>h.absolutePos(chest).getY(),"Roof never rose");
        CompoundTag tag = first.saveWithoutId(new CompoundTag());
        first.discard();
        FlyingStructure copy = new FlyingStructure(CleaveTime.ASSEMBLY.get(),level);
        copy.load(tag);
        h.assertTrue(first.position().distanceToSqr(copy.position())<1e-8 &&
            first.getDeltaMovement().distanceToSqr(copy.getDeltaMovement())<1e-8 &&
            copy.getRenderBlocks().equals(first.getRenderBlocks()),"Flight changed on reload");
        for (int i=0;i<100 && !copy.isRemoved();i++) copy.tick();
        h.assertTrue(copy.isRemoved(),"Structure did not settle");
        int count = 0;
        for (BlockPos p : BlockPos.betweenClosed(7,2,10,21,6,10)) {
            BlockPos world = h.absolutePos(p);
            if (level.getBlockEntity(world) instanceof ChestBlockEntity landed) {
                count++;
                ItemStack stack = landed.getItem(3);
                h.assertTrue(p.getX()>chest.getX() && level.getBlockState(world).equals(state) &&
                    stack.is(Items.DIAMOND) && stack.getCount()==13,"Lost position, orientation or inventory");
            }
        }
        h.assertTrue(count==1,"Expected exactly one chest");
        h.assertBlockPresent(Blocks.GOLD_BLOCK,new BlockPos(14,2,10));
        h.assertTrue(level.getEntitiesOfClass(ItemEntity.class,new AABB(h.absolutePos(chest)).inflate(12)).isEmpty(),"Inventory dropped");
        h.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_small_cuts")
    public static void separateRoofsShareOneOpeningBudget(GameTestHelper h) {
        for (int left : new int[]{5,13})
            for (BlockPos p : BlockPos.betweenClosed(left,2,8,left+5,12,17)) h.setBlock(p,Blocks.STONE);
        expect(h,Cleave.cast(h.getLevel(),eye(h),new Vec3(-1,0,1),new Vec3(1,0,1)),"gash");
        h.assertTrue(flyers(h).isEmpty(),"Disconnected roofs entered flight");
        int opened=0;
        for (int left : new int[]{5,13}) {
            for (int y=2;y<=5;y++) h.assertBlockPresent(Blocks.AIR,new BlockPos(left+3,y,8));
            for (BlockPos p : BlockPos.betweenClosed(left,2,8,left+5,5,17))
                if (h.getLevel().getBlockState(h.absolutePos(p)).isAir()) opened++;
            for (BlockPos p : BlockPos.betweenClosed(left,6,8,left+5,12,17)) h.assertBlockPresent(Blocks.STONE,p);
        }
        h.assertTrue(opened<=TerrainCut.MAX_OPENING,"Disconnected roofs exceeded the shared budget");
        h.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_small_cuts")
    public static void hangingTrimOutsideStrokeStaysInPlace(GameTestHelper h) {
        for (int y=1;y<=5;y++) h.setBlock(new BlockPos(12,y,10),Blocks.STONE);
        for (int x=13;x<=16;x++) h.setBlock(new BlockPos(x,5,10),Blocks.STONE);
        for (int y=2;y<=4;y++) h.setBlock(new BlockPos(16,y,10),Blocks.STONE);
        // The arena foundation occupies this cell; hollow it out to leave the trim hanging.
        h.setBlock(new BlockPos(16,1,10),Blocks.AIR);
        h.assertBlockPresent(Blocks.AIR,new BlockPos(16,1,10));
        expect(h,Cleave.cast(h.getLevel(),eye(h),new Vec3(-0.28,0,1),new Vec3(0.28,0,1)),"gash");
        h.assertTrue(flyers(h).isEmpty(),"Dangling decoration entered flight");
        for (int y=2;y<=5;y++) h.assertBlockPresent(Blocks.STONE,new BlockPos(16,y,10));
        h.assertBlockPresent(Blocks.AIR,new BlockPos(12,3,10));
        h.assertBlockPresent(Blocks.AIR,new BlockPos(13,5,10));
        h.succeed();
    }

    @GameTest(template="arena")
    public static void disconnectedRoofsCollideIndependently(GameTestHelper h) {
        int front=8, back=14;
        for (int z : new int[]{front,back}) {
            for (int x=7;x<=21;x++) h.setBlock(new BlockPos(x,1,z),Blocks.STONE);
            h.setBlock(new BlockPos(10,3,z),Blocks.STONE);
            h.setBlock(new BlockPos(10,4,z),Blocks.GOLD_BLOCK);
        }
        // The front roof encounters a wall while the back roof has a clear trajectory.
        for (int y=2;y<=9;y++) h.setBlock(new BlockPos(13,y,front),Blocks.BEDROCK);
        var roofs=List.of(legacyFlight(h,new BlockPos(10,4,front)),legacyFlight(h,new BlockPos(10,4,back)));
        for (int i=0;i<100;i++) {
            for (FlyingStructure roof : roofs) if (!roof.isRemoved()) roof.tick();
        }
        int[] xs={-1,-1};
        for (int x=7;x<=21;x++) {
            for (int i=0;i<2;i++) {
                int z=i==0?front:back;
                if (h.getLevel().getBlockState(h.absolutePos(new BlockPos(x,2,z))).is(Blocks.GOLD_BLOCK))
                    xs[i]=x;
            }
        }
        h.assertTrue(roofs.stream().allMatch(FlyingStructure::isRemoved) && xs[0]>=10 && xs[0]<13 && xs[1]>13,
            "Both roofs must settle on the floor; only the front one should stop at the wall");
        h.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_cut_history")
    public static void rewindLandedRoofResumeAndRestoreTower(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos chest = new BlockPos(10,4,10);
        BlockState facing = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING,Direction.EAST);
        for (int x=7;x<=22;x++) h.setBlock(new BlockPos(x,1,10),Blocks.STONE);
        h.setBlock(chest.below(),Blocks.STONE);
        h.setBlock(chest,facing);
        h.setBlock(chest.east(),Blocks.GOLD_BLOCK);
        ChestBlockEntity original = (ChestBlockEntity)level.getBlockEntity(h.absolutePos(chest));
        original.setItem(3,new ItemStack(Items.DIAMOND,13));
        ServerPlayer owner = h.makeMockServerPlayerInLevel();
        try {
            owner.setGameMode(GameType.CREATIVE);
            owner.setPos(eye(h));
            owner.getInventory().setItem(0,new ItemStack(CleaveTime.STAFF.get()));
            h.assertTrue(owner.getMainHandItem().is(CleaveTime.STAFF.get()),"Staff must be selected");
            HistoryFixture.start(level,owner.blockPosition());
            FlyingStructure first=legacyFlight(h,chest,chest.east());
            LocalTime.tickEnd(level);
            int elapsed=1;
            for (;elapsed<101 && !first.isRemoved();elapsed++) advance(level,first);
            h.assertTrue(first.isRemoved(),"Roof failed to land");
            BlockPos landing=singleRoof(h,facing);
            h.assertTrue(landing.getX()>chest.getX(),"Tower top must shift sideways");
            HistoryFixture.advance(level,400-elapsed);
            h.assertTrue(LocalTime.restore(owner,owner.blockPosition())==LocalTime.Result.SUCCESS,"roof restore failed");
            h.assertTrue(flyers(h).isEmpty(),"Duplicate flying roof after rewind");
            h.assertTrue(singleRoof(h,facing).equals(chest),"Original tower was not reconstructed");
            h.assertBlockPresent(Blocks.STONE,chest.below());
            h.assertBlockPresent(Blocks.AIR,landing);
            h.assertTrue(level.getEntitiesOfClass(ItemEntity.class,new AABB(h.absolutePos(chest)).inflate(12)).isEmpty(),"Duplicate dropped items");
            // A second release one tick later targets the airborne UUID and its original trajectory.
            LocalTime.tickEnd(level);
            h.assertTrue(LocalTime.restore(owner,owner.blockPosition())==LocalTime.Result.SUCCESS,"in-flight restore failed");
            h.assertTrue(level.getEntity(first.getUUID()) instanceof FlyingStructure restored && restored.getRenderBlocks().size()==2,
                "Missing airborne roof identity or shape");
            FlyingStructure restored=(FlyingStructure)level.getEntity(first.getUUID());
            h.assertBlockPresent(Blocks.AIR,chest);
            h.assertTrue(flyUntilLanded(h,restored,facing).equals(landing),"Restored roof trajectory or cargo changed");
            h.succeed();
        } finally {
            LocalTime.unload(level);
            owner.discard();
        }
    }

    @GameTest(template="arena",batch="cleavetime_small_cuts")
    public static void tenWideOpens(GameTestHelper h) { footprint(h,10,false); }

    @GameTest(template="arena",batch="cleavetime_small_cuts")
    public static void elevenWideOpens(GameTestHelper h) { footprint(h,11,false); }

    @GameTest(template="arena",batch="cleavetime_small_cuts")
    public static void tenDeepOpens(GameTestHelper h) { footprint(h,10,true); }

    @GameTest(template="arena",batch="cleavetime_small_cuts")
    public static void elevenDeepOpensThroughWholeWall(GameTestHelper h) { footprint(h,11,true); }

    private static void footprint(GameTestHelper h,int length,boolean depth) {
        for (int i=0;i<length;i++) {
            for (int y=3;y<=5;y++) h.setBlock(new BlockPos(depth?12:7+i,y,depth?6+i:10),Blocks.STONE);
        }
        Component outcome=Cleave.cast(h.getLevel(),eye(h),new Vec3(-1,0,1),new Vec3(1,0,1));
        expect(h,outcome,"gash");
        h.assertTrue(flyers(h).isEmpty(),"Wall generated a flight entity");
        for (int i=0;i<length;i++) {
            BlockPos p=new BlockPos(depth?12:7+i,4,depth?6+i:10);
            h.assertBlockPresent(Blocks.AIR,p);
            h.assertBlockPresent(Blocks.AIR,p.above());
            h.assertBlockPresent(Blocks.AIR,p.below());
        }
        h.succeed();
    }

    @GameTest(template="cleave_range")
    public static void longGashKeepsWidthAtEndsAndPreservesProtectedBlocks(GameTestHelper h) {
        for (BlockPos p:BlockPos.betweenClosed(10,2,19,30,7,22)) h.setBlock(p,Blocks.STONE);
        BlockPos protectedCell=new BlockPos(21,4,20);
        h.setBlock(protectedCell,Blocks.CHEST);
        h.setBlock(protectedCell.below(),Blocks.BEDROCK);
        Vec3 eye=Vec3.atLowerCornerOf(h.absolutePos(new BlockPos(20,5,3)));
        expect(h,Cleave.cast(h.getLevel(),eye,new Vec3(-0.18,0,1),new Vec3(0.18,0,1)),"gash");
        for (int z=19;z<=22;z++) {
            for (int y=3;y<=6;y++) h.assertBlockPresent(Blocks.AIR,new BlockPos(20,y,z));
            h.assertBlockPresent(Blocks.STONE,new BlockPos(20,2,z));
            h.assertBlockPresent(Blocks.STONE,new BlockPos(20,7,z));
        }
        // The end rays enter columns 16 and 23 near the back of the front voxel (z = 20).
        for (int y=3;y<=6;y++) {
            h.assertBlockPresent(Blocks.AIR,new BlockPos(16,y,19));
            h.assertBlockPresent(Blocks.AIR,new BlockPos(23,y,19));
            h.assertBlockPresent(Blocks.STONE,new BlockPos(15,y,19));
            h.assertBlockPresent(Blocks.STONE,new BlockPos(24,y,19));
        }
        h.assertBlockPresent(Blocks.CHEST,protectedCell);
        h.assertBlockPresent(Blocks.BEDROCK,protectedCell.below());
        h.succeed();
    }

    @GameTest(template="arena")
    public static void bandEdgeCutsOverhangWithCentreLineInAir(GameTestHelper h) {
        for (BlockPos p:BlockPos.betweenClosed(3,7,9,21,10,12)) h.setBlock(p,Blocks.STONE);
        expect(h,Cleave.cast(h.getLevel(),eye(h).add(0.5,1.82,0),new Vec3(-0.14,0,1),new Vec3(0.14,0,1)),"gash");
        for (int z=9;z<=12;z++) {
            h.assertBlockPresent(Blocks.AIR,new BlockPos(12,7,z));
            h.assertBlockPresent(Blocks.STONE,new BlockPos(12,8,z));
            h.assertBlockPresent(Blocks.STONE,new BlockPos(17,7,z));
        }
        h.assertTrue(flyers(h).isEmpty(),"Grazing a wide overhang should only remove its lowest row");
        h.succeed();
    }

    @GameTest(template="cleave_range")
    public static void bandEdgeCutsSmallRoofAndLeavesChestInPlace(GameTestHelper h) {
        ServerLevel level=h.getLevel();
        BlockPos chest=new BlockPos(12,5,10);
        BlockState facing=Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING,Direction.EAST);
        for (int x=7;x<=23;x++) h.setBlock(new BlockPos(x,1,10),Blocks.STONE);
        for (int y=2;y<=4;y++) h.setBlock(new BlockPos(12,y,10),Blocks.STONE);
        h.setBlock(chest,facing);
        h.setBlock(chest.east(),Blocks.GOLD_BLOCK);
        ChestBlockEntity cargo=(ChestBlockEntity)level.getBlockEntity(h.absolutePos(chest));
        cargo.setItem(3,new ItemStack(Items.DIAMOND,13));

        BlockPos control=new BlockPos(12,3,16);
        h.setBlock(control.below(2),Blocks.STONE);
        h.setBlock(control.below(),Blocks.STONE);
        h.setBlock(control,Blocks.BRICKS);
        h.setBlock(control.east(),Blocks.BRICKS);
        // The centre plane at 6.75 clears both roofs. Only the higher roof is in the band.
        Vec3 eye=Vec3.atCenterOf(h.absolutePos(new BlockPos(12,6,2))).add(0,0.25,0);
        expect(h,Cleave.cast(level,eye,new Vec3(-0.1,0,1),new Vec3(0.1,0,1)),"gash");
        h.assertTrue(level.getBlockState(h.absolutePos(chest)).equals(facing)
                && level.getBlockEntity(h.absolutePos(chest))==cargo && cargo.getItem(3).is(Items.DIAMOND)
                && cargo.getItem(3).getCount()==13,"The grazing cut changed the chest or its contents");
        h.assertBlockPresent(Blocks.AIR,chest.east());
        h.assertBlockPresent(Blocks.STONE,chest.below());
        h.assertBlockPresent(Blocks.BRICKS,control);
        h.assertBlockPresent(Blocks.BRICKS,control.east());
        h.assertBlockPresent(Blocks.STONE,control.below());
        h.assertTrue(flyers(h).isEmpty(),"Grazed roof entered flight");
        h.assertTrue(level.getEntitiesOfClass(ItemEntity.class,new AABB(h.absolutePos(chest)).inflate(12)).isEmpty(),
                "The grazing cut dropped the roof's cargo");
        h.succeed();
    }

    @GameTest(template="cleave_range")
    public static void thickBudgetedWallHasContinuousCollisionSightline(GameTestHelper h) {
        BlockPos front=new BlockPos(11,2,26), back=new BlockPos(29,8,43);
        for (BlockPos p:BlockPos.betweenClosed(front,back)) h.setBlock(p,Blocks.STONE);
        // Keep the full sector inside this 40 x 116 lane; neighboring tests run in the same level.
        Vec3 eye=Vec3.atLowerCornerOf(h.absolutePos(new BlockPos(20,5,3))).add(0.5,0.25,0.5);
        Component outcome=Cleave.cast(h.getLevel(),eye,new Vec3(-0.18,0,1),new Vec3(0.18,0,1));
        expect(h,outcome,"gash");
        for (int z=front.getZ();z<=back.getZ();z++) h.assertBlockPresent(Blocks.AIR,new BlockPos(20,5,z));
        var ray=h.getLevel().clip(new net.minecraft.world.level.ClipContext(eye,eye.add(0,0,41),
            net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,
            net.minecraft.world.phys.shapes.CollisionContext.empty()));
        h.assertTrue(ray.getType()==net.minecraft.world.phys.HitResult.Type.MISS,
            "18-deep cut must have a real collision-free sightline behind the wall");
        int opened=0;
        for (BlockPos p:BlockPos.betweenClosed(front,back))
            if (h.getLevel().getBlockState(h.absolutePos(p)).isAir()) opened++;
        int reported=((Number)((TranslatableContents)outcome.getContents()).getArgs()[0]).intValue();
        h.assertTrue(opened==reported,"The cut reported "+reported+" opened blocks but only "+opened+" were in the wall");
        // At 23–41 blocks every eligible column in this solid wall has three or four cells.
        int unused=TerrainCut.MAX_OPENING-opened;
        h.assertTrue(unused>=0 && unused<3,"The budget must fit no further complete column, remaining "+unused);
        h.assertBlockPresent(Blocks.STONE,new BlockPos(front.getX(),5,front.getZ()));
        h.succeed();
    }

    @GameTest(template="cleave_range")
    public static void deepWallKeepsTheEntireVisibleFrontOpenUnderBudget(GameTestHelper h) {
        BlockPos front=new BlockPos(13,6,22), back=new BlockPos(26,11,101);
        for (BlockPos p:BlockPos.betweenClosed(front,back)) h.setBlock(p,Blocks.STONE);
        // The two columns beside this exact x boundary contain over 384 candidate cells in depth.
        Vec3 eye=Vec3.atLowerCornerOf(h.absolutePos(new BlockPos(20,8,3))).add(0,0.82,0.5);
        expect(h,Cleave.cast(h.getLevel(),eye,new Vec3(-0.18,0,1),new Vec3(0.18,0,1)),"gash");

        // The horizontal endpoint rays first meet the wall at x=16.67 and x=23.33.
        for (int y=7;y<=10;y++) {
            for (int x=16;x<=23;x++) h.assertBlockPresent(Blocks.AIR,new BlockPos(x,y,front.getZ()));
            h.assertBlockPresent(Blocks.STONE,new BlockPos(15,y,front.getZ()));
            h.assertBlockPresent(Blocks.STONE,new BlockPos(24,y,front.getZ()));
        }
        int opened=0;
        for (BlockPos p:BlockPos.betweenClosed(front,back))
            if (h.getLevel().getBlockState(h.absolutePos(p)).isAir()) opened++;
        h.assertTrue(opened<=TerrainCut.MAX_OPENING,"A continuous front exceeded the opening budget: "+opened);
        h.succeed();
    }

    @GameTest(template="arena")
    public static void contactIsOnTheVisibleUncutRockFace(GameTestHelper h) {
        var level=h.getLevel();
        var stone=Blocks.STONE.defaultBlockState();
        var copper=Blocks.COPPER_BLOCK.defaultBlockState();
        BlockPos face=h.absolutePos(new BlockPos(12,5,10));
        Vec3 eye=Vec3.atCenterOf(face).add(0,0,-6);
        Vec3 swipe=new Vec3(1,0,0), forward=new Vec3(0,0,1);
        for (int z=0;z<=2;z++) level.setBlockAndUpdate(face.south(z),stone);
        var deep=new CleaveEffects.Contact(Vec3.atCenterOf(face.south(2)),stone);
        var impact=CleaveEffects.locate(level,eye,swipe,forward,List.of(deep),Map.of(face,stone));
        h.assertTrue(impact!=null && Math.abs(impact.focus().point().z-(face.getZ()-.035))<1e-5,
            "The blade tip must meet the near face of the intact wall along the eye ray");
        Vec3 point=impact.focus().point();
        Vec3 left=CleaveEffects.approach(eye,new Vec3(-0.7,0,1).normalize(),point.add(-2,0,0),point);
        Vec3 right=CleaveEffects.approach(eye,new Vec3(0.7,0,1).normalize(),point.add(2,0,0),point);
        h.assertTrue(left.x<point.x && right.x>point.x && left.z<face.getZ()-2 && right.z<face.getZ()-2,
            "Both swipe directions must approach from their own side in front of the rock");
        // An intact foreground block outside the cut hides the preferred central contact.
        level.setBlockAndUpdate(face.north(2),Blocks.BEDROCK.defaultBlockState());
        BlockPos side=face.east(3);
        level.setBlockAndUpdate(side,copper);
        var visible=new CleaveEffects.Contact(Vec3.atCenterOf(side),copper);
        var other=CleaveEffects.locate(level,eye,swipe,forward,List.of(deep,visible),Map.of(face,stone,side,copper));
        h.assertTrue(other!=null && other.focus().material().is(Blocks.COPPER_BLOCK)
                && other.focus().point().z<=side.getZ() && other.focus().point().x>side.getX(),
            "A covered sample must yield to the visible struck face");
        h.succeed();
    }

    @GameTest(template="arena")
    public static void mixedDepthSlashFollowsScreenDirection(GameTestHelper h) {
        Vec3 eye=eye(h);
        Vec3 right=new Vec3(-1,0,0);
        double nearAngle=Math.toRadians(15),farAngle=Math.toRadians(4);
        Vec3 near=eye.add(-10*Math.sin(nearAngle),0,10*Math.cos(nearAngle));
        Vec3 far=eye.add(-80*Math.sin(farAngle),0,80*Math.cos(farAngle));
        var stone=Blocks.STONE.defaultBlockState();
        var hits=List.of(new CleaveEffects.Contact(near,stone),new CleaveEffects.Contact(far,stone));
        var outward=CleaveEffects.stroke(eye,right,hits);
        var inward=CleaveEffects.stroke(eye,right.reverse(),hits);
        // Facing +Z, perspective projection onto the swipe axis is proportional to dot(right)/z.
        Vec3 a=outward.start().subtract(eye), b=outward.end().subtract(eye);
        h.assertTrue(a.dot(right)/a.z<b.dot(right)/b.z,"Rightward strike inverted on mixed-depth targets");
        h.assertTrue(inward.start().distanceToSqr(outward.end())<1e-10 &&
            inward.end().distanceToSqr(outward.start())<1e-10,"Reverse stroke must swap the projected ends");
        h.succeed();
    }

    // Old saves and time spells can still contain moving assemblies.
    private static FlyingStructure legacyFlight(GameTestHelper h,BlockPos... blocks) {
        ServerLevel level=h.getLevel();
        Set<BlockPos> positions=new LinkedHashSet<>();
        for (BlockPos p : blocks) positions.add(h.absolutePos(p));
        FlyingStructure flight=new FlyingStructure(CleaveTime.ASSEMBLY.get(),level);
        h.assertTrue(flight.prepare(level,positions,new Vec3(0.24,0.49,0),false)
                && level.addFreshEntity(flight),"Could not prepare legacy assembly");
        flight.removeSource(level);
        return flight;
    }

    private static void advance(ServerLevel level, FlyingStructure e) {
        LocalTime.tickStart(level);
        e.tick();
        LocalTime.tickEnd(level);
    }

    private static BlockPos flyUntilLanded(GameTestHelper h,FlyingStructure e,BlockState facing) {
        for (int i=0;i<100 && !e.isRemoved();i++) advance(h.getLevel(),e);
        h.assertTrue(e.isRemoved(),"Roof failed to land");
        return singleRoof(h,facing);
    }

    private static BlockPos singleRoof(GameTestHelper h,BlockState facing) {
        BlockPos chest = null;
        int gold = 0;
        for (BlockPos p : BlockPos.betweenClosed(6,1,9,23,12,11)) {
            BlockPos world = h.absolutePos(p);
            BlockState state = h.getLevel().getBlockState(world);
            if (state.is(Blocks.GOLD_BLOCK)) gold++;
            if (!state.is(Blocks.CHEST)) continue;
            h.assertTrue(chest==null && state.equals(facing),"Duplicate chest or wrong orientation");
            ChestBlockEntity inventory = (ChestBlockEntity)h.getLevel().getBlockEntity(world);
            ItemStack stack = inventory.getItem(3);
            h.assertTrue(stack.is(Items.DIAMOND) && stack.getCount()==13,"Chest inventory changed");
            chest=p.immutable();
        }
        h.assertTrue(chest!=null && gold==1,"Missing or duplicated roof blocks");
        h.assertBlockPresent(Blocks.GOLD_BLOCK,chest.east());
        return chest;
    }
}









