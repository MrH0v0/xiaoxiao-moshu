package dev.cleavetime.sword;

import dev.cleavetime.world.TerrainDestruction;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class SwordExcavationTests {
    @GameTest(template="arena",batch="cleavetime_sword_terrain_rule")
    public static void swordDirectExcavationFollowsTerrainRule(GameTestHelper test) {
        var level = test.getLevel();
        var rule = level.getGameRules().getRule(TerrainDestruction.RULE);
        boolean saved = rule.get();
        var caster = test.makeMockServerPlayerInLevel();
        var pos = test.absolutePos(new BlockPos(2,114,2));
        var cut = new SwordExcavation(level.getChunkAt(pos));
        var cover = new SwordBeam.Cover();
        try {
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            cut.column(pos.getX(),pos.getZ(),pos.getY(),pos.getY());
            rule.set(false, level.getServer());
            cut.apply(caster,cover);
            test.assertTrue(level.getBlockState(pos).is(Blocks.STONE) && cover.get(pos)==null,
                    "Disabled direct excavation modified the block or recorded torn cover");
            rule.set(true, level.getServer());
            cut.apply(caster,cover);
            test.assertTrue(level.getBlockState(pos).isAir() && cover.get(pos)!=null,
                    "Re-enabled direct excavation did not remove the block and record torn cover");
        } finally {
            rule.set(saved, level.getServer());
            level.removeBlock(pos,false);
            caster.discard();
        }
        test.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_swords")
    public static void meadowClearsWithoutABurstOfBreakEffects(GameTestHelper test) {
        var level = test.getLevel();
        var caster = test.makeMockServerPlayerInLevel();
        var chunk = level.getChunkAt(test.absolutePos(new BlockPos(4,0,4)));
        var start = chunk.getPos().getBlockAt(2,test.absolutePos(new BlockPos(0,114,0)).getY(),2);
        var crop = start.east(9);
        var outside = crop.south();
        var area = new AABB(start).expandTowards(10,3,8);
        var cut = new SwordExcavation(chunk);
        var original = new SwordBeam.Cover();
        caster.setPos(Vec3.atCenterOf(start.above(4)));
        try {
            // Exercise both halves of tall grass, seed drops and guaranteed flower drops.
            for (int x=0;x<8;x++) {
                for (int z=0;z<8;z++) {
                    var ground = start.offset(x,0,z);
                    level.setBlockAndUpdate(ground,Blocks.GRASS_BLOCK.defaultBlockState());
                    if (x%3==0)
                        DoublePlantBlock.placeAt(level,Blocks.TALL_GRASS.defaultBlockState(),ground.above(),Block.UPDATE_ALL);
                    else
                        level.setBlockAndUpdate(ground.above(),(x%3==1 ? Blocks.DANDELION : Blocks.SHORT_GRASS).defaultBlockState());
                    cut.column(ground.getX(),ground.getZ(),ground.getY(),ground.getY()+2);
                }
            }
            level.setBlockAndUpdate(outside,Blocks.DIRT.defaultBlockState());
            level.setBlockAndUpdate(outside.above(),Blocks.POPPY.defaultBlockState());
            level.setBlockAndUpdate(crop,Blocks.FARMLAND.defaultBlockState());
            level.setBlockAndUpdate(crop.above(),Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,7));
            cut.column(crop.getX(),crop.getZ(),crop.getY(),crop.getY());

            var channel = (EmbeddedChannel)caster.connection.getConnection().channel();
            cut.apply(caster,original);
            var meadow = new AABB(start).expandTowards(7,2,7);
            var breaks = channel.outboundMessages().stream()
                    .filter(p -> p instanceof ClientboundLevelEventPacket event && event.getType()==2001
                            && meadow.contains(Vec3.atCenterOf(event.getPos()))).count();
            int drops = level.getEntitiesOfClass(ItemEntity.class,meadow).size();
            test.assertTrue(breaks==0 && drops==0,
                    "Cut meadow created " + breaks + " break events and " + drops + " drops");
            for (var pos : BlockPos.betweenClosed(start,start.offset(7,2,7)))
                test.assertTrue(level.getBlockState(pos).isAir(),"Uncleared meadow at " + pos);
            test.assertTrue(original.get(start)!=null && original.get(start.above())==null,"Wrong original cover");
            test.assertTrue(level.getBlockState(outside.above()).is(Blocks.POPPY),"Removed a supported flower");
            test.assertTrue(level.getEntitiesOfClass(ItemEntity.class,area).stream()
                    .anyMatch(item -> item.getItem().is(Items.WHEAT)),"Lost the unsupported crop harvest");
        } finally {
            level.getEntitiesOfClass(ItemEntity.class,area).forEach(ItemEntity::discard);
            level.removeBlock(outside.above(),false);
            level.removeBlock(outside,false);
            caster.discard();
        }
        test.succeed();
    }
}
