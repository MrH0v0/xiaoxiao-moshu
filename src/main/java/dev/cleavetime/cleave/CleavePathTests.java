package dev.cleavetime.cleave;

import java.util.List;
import java.util.Map;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.Dynamic;
import dev.cleavetime.world.TerrainDestruction;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class CleavePathTests {
    @GameTest(template="arena",batch="cleavetime_terrain_rule")
    public static void terrainRuleProtectsBlocksAndPreservesCombat(GameTestHelper h) throws CommandSyntaxException {
        var level = h.getLevel();
        var server = level.getServer();
        var dispatcher = server.getCommands().getDispatcher();
        var source = server.createCommandSourceStack();
        String command = "gamerule cleavetimeTerrainDestruction";
        boolean previous = TerrainDestruction.allowed(level);
        var wall = new BlockPos(12,8,14);
        var rays = List.of(new Vec3(-4,0,12),new Vec3(4,0,12));
        var pig = h.spawnWithNoFreeWill(EntityType.PIG,new BlockPos(12,8,10));
        h.setBlock(wall,Blocks.STONE);
        try {
            h.assertTrue(new GameRules().getBoolean(TerrainDestruction.RULE),"Missing default-on rule");
            dispatcher.execute(command + " false",source);
            h.assertTrue(!TerrainDestruction.allowed(level) && dispatcher.execute(command,source)==0,
                    "Command did not disable terrain destruction");
            var saved = new GameRules(new Dynamic<>(NbtOps.INSTANCE,level.getGameRules().createTag()));
            h.assertTrue(!saved.getBoolean(TerrainDestruction.RULE),"Disabled setting was lost on reload");
            var hit = Cleave.castPath(level,eye(h),rays,null);
            h.assertBlockPresent(Blocks.STONE,wall);
            h.assertTrue(pig.isDeadOrDying() && hit.getContents() instanceof TranslatableContents message
                    && message.getKey().equals("message.cleavetime.mob_cut"),"Protected cut lost combat or reported a gash");
            var protectedHit = Cleave.castPath(level,eye(h),rays,null,true);
            h.assertBlockPresent(Blocks.STONE,wall);
            h.assertTrue(protectedHit.getContents() instanceof TranslatableContents message
                    && message.getKey().equals("message.cleavetime.terrain_protected"),"Unbound cut reported destruction");
            dispatcher.execute(command + " true",source);
            h.assertTrue(dispatcher.execute(command,source)==1,"Command did not re-enable terrain destruction");
            Cleave.castPath(level,eye(h),rays,null);
            h.assertBlockPresent(Blocks.AIR,wall);
        } finally {
            level.getGameRules().getRule(TerrainDestruction.RULE).set(previous,server);
            pig.discard();
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_paths")
    public static void shallowStrokeStillHitsExposedLedgeFront(GameTestHelper h) {
        for (int x=5;x<=19;x++) h.setBlock(new BlockPos(x,7,14),Blocks.STONE);
        Cleave.cast(h.getLevel(),eye(h),new Vec3(-4,-1,12),new Vec3(4,-1,12));
        for (int x=8;x<=16;x++) h.assertBlockPresent(Blocks.AIR,new BlockPos(x,7,14));
        h.assertBlockPresent(Blocks.STONE,new BlockPos(19,7,14));
        h.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_paths")
    public static void shallowDiagonalFollowsGroundContacts(GameTestHelper h) {
        for (BlockPos p:BlockPos.betweenClosed(2,5,4,22,5,22)) h.setBlock(p,Blocks.STONE);
        Cleave.cast(h.getLevel(),eye(h),new Vec3(-5,-2.5,9),new Vec3(5,-2.5,15));
        for (int x=7;x<=17;x++) {
            int z=11+Math.round((x-7)*0.6f);
            h.assertBlockPresent(Blocks.AIR,new BlockPos(x,5,z));
            h.assertBlockPresent(Blocks.STONE,new BlockPos(x,5,z+4));
            h.assertBlockPresent(Blocks.STONE,new BlockPos(x,5,z-4));
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_paths")
    public static void cutsSourcesFlowAndWaterloggedBlocks(GameTestHelper h) {
        h.setBlock(new BlockPos(8,8,14),Blocks.WATER);
        h.setBlock(new BlockPos(10,8,14),Blocks.WATER.defaultBlockState()
            .setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL,3));
        h.setBlock(new BlockPos(12,8,14),Blocks.OAK_SLAB.defaultBlockState()
            .setValue(net.minecraft.world.level.block.SlabBlock.WATERLOGGED,true));
        h.setBlock(new BlockPos(16,8,14),Blocks.LAVA);
        h.setBlock(new BlockPos(20,8,14),Blocks.WATER);
        Cleave.cast(h.getLevel(),eye(h),new Vec3(-4,0,12),new Vec3(4,0,12));
        for (int x:new int[]{8,10,12,16}) h.assertBlockPresent(Blocks.AIR,new BlockPos(x,8,14));
        h.assertBlockPresent(Blocks.WATER,new BlockPos(20,8,14));
        h.succeed();
    }

    @GameTest(template="cleave_range",batch="cleavetime_unbound")
    public static void unboundCutsBothSidesThroughDepthButStopsAtReach(GameTestHelper h) {
        Vec3 eye=Vec3.atCenterOf(h.absolutePos(new BlockPos(20,8,3)));
        for (BlockPos p:BlockPos.betweenClosed(14,6,30,26,10,55)) h.setBlock(p,Blocks.STONE);
        h.setBlock(new BlockPos(20,8,103),Blocks.STONE);
        h.setBlock(new BlockPos(20,8,104),Blocks.STONE);
        h.setBlock(new BlockPos(20,8,40),Blocks.BEDROCK);
        var rays=List.of(new Vec3(-.18,0,1),new Vec3(.18,0,1));
        Cleave.castPath(h.getLevel(),eye,rays,null,true);
        for(int z=30;z<=55;z++) for(int x=16;x<=24;x++) for(int y=8;y<=9;y++) {
            if(x==20 && y==8 && z==40) continue;
            h.assertBlockPresent(Blocks.AIR,new BlockPos(x,y,z));
        }
        h.assertBlockPresent(Blocks.BEDROCK,new BlockPos(20,8,40));
        h.assertBlockPresent(Blocks.AIR,new BlockPos(20,8,103));
        h.assertBlockPresent(Blocks.STONE,new BlockPos(20,8,104));
        h.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_paths")
    public static void bladePacketsPreserveTheObliqueCutPlane(GameTestHelper h) {
        Vec3 eye=eye(h);
        var s=new Cleave.Segment(h.getLevel(),eye,new Vec3(-4,-2,12).normalize(),
            new Vec3(4,2,12).normalize(),100);
        Vec3 a=eye.add(s.start.scale(12)).add(s.normal), b=eye.add(s.end.scale(14));
        var hit=new CleaveEffects.Contact(b,Blocks.STONE.defaultBlockState());
        s.impact=new CleaveEffects.Impact(new CleaveEffects.Stroke(a,b,List.of(hit)),hit);
        var disc=CleaveEffects.Disc.of(eye,s,true);
        h.assertTrue(Math.abs(disc.center().subtract(eye).dot(s.normal))<1e-6
            && Math.abs(disc.right().cross(disc.inward()).dot(s.normal))>0.99999,
            "Disc left the stroke plane");
        var buf=new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        try {
            for (var variant:new CleaveEffects.Disc[]{null,CleaveEffects.Disc.of(eye,s,false),disc}) {
                var blade=new CleaveEffects.Blade(a,b,b,true,List.of(),true,variant);
                CleaveEffects.Blade.CODEC.encode(buf,blade);
                h.assertTrue(blade.equals(CleaveEffects.Blade.CODEC.decode(buf)) && !buf.isReadable(),
                    "Blade packet lost mode or geometry");
            }
        } finally { buf.release(); }
        h.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_paths")
    public static void celestialStrokeMustCrossVisibleCore(GameTestHelper h) {
        for(boolean moon:new boolean[]{false,true}) {
            double angle=(moon?Math.PI:0)+.61;
            Vec3 center=new Vec3(-Math.sin(.61),Math.cos(.61),0);
            Vec3 across=new Vec3(0,0,.3);
            Vec3 a=center.subtract(across),b=center.add(across);
            var hit=SkyCut.intersect(a,b,angle,moon);
            h.assertTrue(hit!=null && Math.abs(hit.line().y)>.999 && Math.abs(hit.line().z)<1e-6,
                "Rotated sky stroke missed the body");
            h.assertTrue(SkyCut.intersect(a,center.subtract(across.scale(.4)),angle,moon)==null,
                "Stroke stopping in the halo cut the body");
            h.assertTrue(SkyCut.intersect(a,b,angle,!moon)==null,"Cut the opposite body");
        }
        h.succeed();
    }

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
