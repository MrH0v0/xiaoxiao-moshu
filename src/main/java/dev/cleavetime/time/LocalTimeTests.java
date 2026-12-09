package dev.cleavetime.time;

import dev.cleavetime.world.TerrainDestruction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class LocalTimeTests {
    @GameTest(template="arena",batch="cleavetime_history")
    public static void preciselyFourHundredTicksWithoutStaff(GameTestHelper h) {
        ServerLevel level=h.getLevel();
        BlockPos center=h.absolutePos(new BlockPos(10,6,10));
        ServerPlayer player=h.makeMockServerPlayerInLevel();
        try {
            player.setPos(Vec3.atCenterOf(center));
            AABB area=LocalTime.area(center);
            h.assertTrue(LocalTime.inside(area,center.offset(-80,-80,-80)) && LocalTime.inside(area,center.offset(79,79,79))
                && !LocalTime.inside(area,center.above(80)) && !LocalTime.inside(area,center.below(81))
                && !LocalTime.inside(area,center.north(81)) && !LocalTime.inside(area,center.south(80)),"all three axes are half open");
            BlockPos inside=center.offset(-80,0,79), outside=center.offset(80,0,0);
            level.setBlockAndUpdate(inside,Blocks.DIRT.defaultBlockState());
            level.setBlockAndUpdate(outside,Blocks.DIRT.defaultBlockState());
            HistoryFixture.start(level,center);
            level.setBlockAndUpdate(inside,Blocks.STONE.defaultBlockState());
            LocalTime.tickEnd(level);
            level.setBlockAndUpdate(inside,Blocks.GLASS.defaultBlockState());
            level.setBlockAndUpdate(outside,Blocks.GLASS.defaultBlockState());
            HistoryFixture.advance(level,398);
            h.assertTrue(LocalTime.restore(player,center)==LocalTime.Result.HISTORY_UNAVAILABLE,"399 ticks must refuse");
            h.assertTrue(level.getBlockState(inside).is(Blocks.GLASS),"failed warmup mutated world");
            HistoryFixture.advance(level,2);
            h.assertTrue(LocalTime.restore(player,center)==LocalTime.Result.SUCCESS,"400-tick rolling window unavailable");
            h.assertTrue(level.getBlockState(inside).is(Blocks.STONE) && level.getBlockState(outside).is(Blocks.GLASS),"expired tick or cube boundary wrong");
            level.setBlockAndUpdate(inside,Blocks.GOLD_BLOCK.defaultBlockState());
            h.assertTrue(LocalTime.restore(player,center)==LocalTime.Result.SUCCESS && level.getBlockState(inside).is(Blocks.STONE),"second release at the same instant");
            level.setBlockAndUpdate(inside,Blocks.IRON_BLOCK.defaultBlockState());
            LocalTime.chunkUnloaded(level,new net.minecraft.world.level.ChunkPos(inside));
            h.assertTrue(LocalTime.restore(player,center)==LocalTime.Result.HISTORY_UNAVAILABLE
                && level.getBlockState(inside).is(Blocks.IRON_BLOCK),"unloaded and reappeared chunk must warm up again");
            h.succeed();
        } finally { LocalTime.unload(level); player.discard(); }
    }

    @GameTest(template="arena",batch="cleavetime_history")
    public static void crossingsFailBeforeMutatingAnything(GameTestHelper h) {
        ServerLevel level=h.getLevel();
        BlockPos center=h.absolutePos(new BlockPos(7,4,7));
        ServerPlayer player=h.makeMockServerPlayerInLevel();
        try {
            player.setPos(Vec3.atCenterOf(center));
            level.setBlockAndUpdate(center,Blocks.GLASS.defaultBlockState());
            HistoryFixture.start(level,center);
            HistoryFixture.advance(level,400);
            LocalTime.transaction(level,new AABB(center.offset(79,0,0)).minmax(new AABB(center.offset(80,0,0))));
            level.setBlockAndUpdate(center,Blocks.GOLD_BLOCK.defaultBlockState());
            h.assertTrue(LocalTime.restore(player,center)==LocalTime.Result.BOUNDARY && level.getBlockState(center).is(Blocks.GOLD_BLOCK),"cross-boundary operation partially rewound");
            h.succeed();
        } finally { LocalTime.unload(level); player.discard(); }
    }

    @GameTest(template="arena",batch="cleavetime_history_terrain_protection")
    public static void terrainProtectionChecksTheWholeRewind(GameTestHelper h) {
        ServerLevel level=h.getLevel();
        BlockPos center=h.absolutePos(new BlockPos(7,4,7)), placed=center.east(), removed=center.west(), rotated=center.north();
        var rule=level.getGameRules().getRule(TerrainDestruction.RULE);
        boolean previous=rule.get();
        ServerPlayer player=h.makeMockServerPlayerInLevel();
        var log=Blocks.OAK_LOG.defaultBlockState();
        var sideways=log.setValue(BlockStateProperties.AXIS,Direction.Axis.X);
        try {
            player.setPos(Vec3.atCenterOf(center));
            level.setBlockAndUpdate(center,Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(placed,Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(removed,Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(rotated,log);
            HistoryFixture.start(level,center);
            HistoryFixture.advance(level,400);
            var point=LocalTime.mark(level);
            rule.set(false,level.getServer());
            level.setBlockAndUpdate(center,Blocks.GLASS.defaultBlockState());
            level.setBlockAndUpdate(removed,Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(rotated,sideways);
            h.assertTrue(LocalTime.check(player,center,point)==LocalTime.Result.TERRAIN_PROTECTED,"preview allowed a solid block replacement");
            h.assertTrue(LocalTime.restore(player,center,point,null)==LocalTime.Result.TERRAIN_PROTECTED
                    && level.getBlockState(center).is(Blocks.GLASS) && level.getBlockState(removed).isAir()
                    && level.getBlockState(rotated)==sideways,"rejected rewind changed part of the world");
            level.setBlockAndUpdate(center,Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(placed,Blocks.GLASS.defaultBlockState());
            h.assertTrue(LocalTime.restore(player,center,point,null)==LocalTime.Result.TERRAIN_PROTECTED
                    && level.getBlockState(placed).is(Blocks.GLASS),"rewind removed a protected block");
            level.setBlockAndUpdate(placed,Blocks.AIR.defaultBlockState());
            h.assertTrue(LocalTime.restore(player,center,point,null)==LocalTime.Result.SUCCESS
                    && level.getBlockState(removed).is(Blocks.STONE) && level.getBlockState(rotated)==log,
                    "protected rewind failed to fill air or restore a same-block property");
            level.setBlockAndUpdate(center,Blocks.GLASS.defaultBlockState());
            level.setBlockAndUpdate(placed,Blocks.GLASS.defaultBlockState());
            rule.set(true,level.getServer());
            h.assertTrue(LocalTime.restore(player,center,point,null)==LocalTime.Result.SUCCESS
                    && level.getBlockState(center).is(Blocks.STONE) && level.getBlockState(placed).isAir(),
                    "re-enabled rewind failed to replace or remove a block");
            h.succeed();
        } finally {
            rule.set(previous,level.getServer());
            LocalTime.unload(level);
            player.discard();
        }
    }

    @GameTest(template="arena",batch="cleavetime_history_crossings")
    public static void independentTravelAndOffsetSecondRelease(GameTestHelper h) {
        ServerLevel level=h.getLevel();
        BlockPos center=h.absolutePos(new BlockPos(8,4,8));
        ServerPlayer player=h.makeMockServerPlayerInLevel();
        try {
            player.setPos(Vec3.atCenterOf(center));
            Vec3 edge=Vec3.atCenterOf(center.offset(79,0,0));
            Pig pig=EntityType.PIG.create(level);
            pig.setPos(edge);
            ItemEntity loose=new ItemEntity(level,edge.x,edge.y+1,edge.z,new ItemStack(Items.STICK));
            // Both anchors must have continuous coverage, including the strip added by the offset.
            level.getChunk((center.getX()+80)>>4,(center.getZ()+79)>>4);
            level.addFreshEntity(pig);
            level.addFreshEntity(loose);
            level.setBlockAndUpdate(center,Blocks.STONE.defaultBlockState());
            HistoryFixture.start(level,center.east());
            HistoryFixture.start(level,center);
            HistoryFixture.advance(level,400);
            pig.setPos(edge.add(8,0,0));
            loose.setPos(edge.add(8,1,0));
            level.setBlockAndUpdate(center,Blocks.GLASS.defaultBlockState());
            h.assertTrue(LocalTime.restore(player,center)==LocalTime.Result.SUCCESS,"independent travel must not lock the cube");
            h.assertTrue(level.getBlockState(center).is(Blocks.STONE) && pig.position().equals(edge.add(8,0,0))
                && loose.position().equals(edge.add(8,1,0)),"crossers were dragged back");
            level.setBlockAndUpdate(center,Blocks.GOLD_BLOCK.defaultBlockState());
            h.assertTrue(LocalTime.restore(player,center.east())==LocalTime.Result.SUCCESS
                && level.getBlockState(center).is(Blocks.STONE),"offset restore split no transaction");
            h.succeed();
        } finally { LocalTime.unload(level); player.discard(); }
    }

    @GameTest(template="arena",batch="cleavetime_history_entities")
    public static void restoreContainerMobAndPendingWork(GameTestHelper h) {
        ServerLevel level=h.getLevel();
        BlockPos pos=h.absolutePos(new BlockPos(9,4,9));
        ServerPlayer p=h.makeMockServerPlayerInLevel();
        try {
            p.setPos(Vec3.atCenterOf(pos.above()));
            level.setBlockAndUpdate(pos,Blocks.CHEST.defaultBlockState());
            ChestBlockEntity chest=(ChestBlockEntity)level.getBlockEntity(pos);
            chest.setItem(0,new ItemStack(Items.DIAMOND,4));
            Pig pig=EntityType.PIG.create(level);
            pig.setPos(Vec3.atCenterOf(pos.above()));
            pig.setHealth(6);
            level.addFreshEntity(pig);
            var seed=new ItemEntity(level,pos.getX()+3.5,pos.getY()+2,pos.getZ(),new ItemStack(Items.WHEAT_SEEDS,7));
            seed.setPickUpDelay(29);
            seed.setDeltaMovement(.25,-.125,0);
            var saved=new net.minecraft.nbt.CompoundTag();
            seed.saveAsPassenger(saved);
            saved.putShort("Age",(short)5000);
            seed.load(saved);
            level.addFreshEntity(seed);
            HistoryFixture.start(level,pos);
            var initialPos=seed.position();
            seed.tick();
            seed.setPos(initialPos.add(3,1,2));
            LocalTime.tickEnd(level);
            h.assertTrue(LocalTime.pastPath(level,seed,1).getLast().equals(initialPos),"lost the moving drop's path");
            seed.getItem().shrink(2);
            seed.setDeltaMovement(Vec3.ZERO);
            seed.discard();
            HistoryFixture.advance(level,399);
            chest.setItem(0,ItemStack.EMPTY);
            p.getInventory().setItem(2,new ItemStack(Items.DIAMOND,3));
            p.getEnderChestInventory().setItem(7,new ItemStack(Items.DIAMOND));
            p.giveExperiencePoints(17);
            pig.discard();
            ItemEntity drop=new ItemEntity(level,pos.getX()+0.5,pos.getY()+1,pos.getZ()+0.5,new ItemStack(Items.LEATHER));
            level.addFreshEntity(drop);
            level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
            level.scheduleTick(pos,Blocks.STONE,60);
            h.assertTrue(LocalTime.restore(p,pos)==LocalTime.Result.SUCCESS,"restore failed");
            h.assertTrue(level.getBlockEntity(pos) instanceof ChestBlockEntity restored && restored.getItem(0).getCount()==4,"chest contents");
            h.assertTrue(p.getInventory().getItem(2).isEmpty() && p.getEnderChestInventory().getItem(7).isEmpty() && p.totalExperience==0,"inventory and XP");
            h.assertTrue(level.getEntity(pig.getUUID()) instanceof Pig restored && restored.getHealth()==6,"entity identity and health");
            var restoredSeed=new net.minecraft.nbt.CompoundTag();
            h.assertTrue(level.getEntity(seed.getUUID()) instanceof ItemEntity item && item.saveAsPassenger(restoredSeed),
                    "lost the original drop");
            for(var key : new String[]{"Age","PickupDelay","Pos","Motion","Item"})
                h.assertTrue(saved.get(key).equals(restoredSeed.get(key)), "wrong drop "+key);
            h.assertTrue(level.getEntity(drop.getUUID())==null && !level.getBlockTicks().hasScheduledTick(pos,Blocks.STONE),"duplicate drop or abandoned block tick");
            h.succeed();
        } finally { LocalTime.unload(level); p.discard(); }
    }
}
