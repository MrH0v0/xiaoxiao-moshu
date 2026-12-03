package dev.cleavetime.sword;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class SwordBreakTests {
    @GameTest(template="arena",batch="cleavetime_sword_debris")
    public static void supportBreaksShareOneEffectButKeepDrops(GameTestHelper test) {
        var level = test.getLevel();
        var caster = test.makeMockServerPlayerInLevel();
        var center = test.absolutePos(new BlockPos(4,106,4));
        var chunk = level.getChunkAt(center);
        var start = chunk.getPos().getBlockAt(10, center.getY(), 4);
        var area = new AABB(start).expandTowards(11,2,0);
        caster.setPos(Vec3.atCenterOf(start.above(4)));
        try {
            var channel = (EmbeddedChannel)caster.connection.getConnection().channel();
            // Cross a chunk boundary in the same tick. Torches stand just outside the cut.
            for (int i = 0; i < 12; i += 6) {
                var cut = new SwordExcavation(level.getChunkAt(start.east(i)));
                for (int j = 0; j < 6; j++) {
                    var floor = start.east(i+j);
                    level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
                    level.setBlockAndUpdate(floor.above(), Blocks.TORCH.defaultBlockState());
                    cut.column(floor.getX(),floor.getZ(),floor.getY(),floor.getY());
                }
                cut.apply(caster,null);
            }
            int drops = level.getEntitiesOfClass(ItemEntity.class,area,
                    item -> item.getItem().is(Items.TORCH)).stream().mapToInt(item -> item.getItem().getCount()).sum();
            test.assertTrue(drops == 12, "Lost unsupported torches: " + drops);
            long effects = breaks(channel,area);
            test.assertTrue(effects == 1, "Expected one nearby effect, got " + effects);
            level.setBlockAndUpdate(start,Blocks.STONE.defaultBlockState());
            level.destroyBlock(start,false);
            test.assertTrue(breaks(channel,area) == 2, "Ordinary block destruction was muted");
        } finally {
            level.getEntitiesOfClass(ItemEntity.class,area).forEach(ItemEntity::discard);
            caster.discard();
        }
        test.succeed();
    }

    private static long breaks(EmbeddedChannel channel,AABB area) {
        return channel.outboundMessages().stream()
                .filter(p -> p instanceof ClientboundLevelEventPacket event
                        && event.getType() == LevelEvent.PARTICLES_DESTROY_BLOCK
                        && area.contains(Vec3.atCenterOf(event.getPos()))).count();
    }
}
