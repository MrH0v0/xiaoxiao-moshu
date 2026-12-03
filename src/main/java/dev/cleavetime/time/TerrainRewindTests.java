package dev.cleavetime.time;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.cleave.Cleave;
import dev.cleavetime.cleave.FlyingStructure;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class TerrainRewindTests {
    @GameTest(template = "arena", batch = "cleavetime_terrain_rewind")
    public static void rewindThroughCutInSupportedRidge(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer caster = helper.makeMockServerPlayerInLevel();
        try {
            // A ridge seventeen cells wide with a four-cell sight line through its middle.
            Map<BlockPos, BlockState> original = new LinkedHashMap<>();
            for (int x = 4; x <= 20; x++) {
                int height = 7 + Math.max(0, 3 - Math.abs(x - 12));
                for (int z = 10; z <= 13; z++) {
                    for (int y = 1; y <= height; y++) {
                        BlockPos pos = helper.absolutePos(new BlockPos(x, y, z));
                        BlockState state = (y >= 7 ? Blocks.ANDESITE : Blocks.STONE).defaultBlockState();
                        level.setBlockAndUpdate(pos, state);
                        original.put(pos, state);
                    }
                }
            }
            BlockPos chestPos = helper.absolutePos(new BlockPos(14, 4, 11));
            BlockState chestState = Blocks.CHEST.defaultBlockState();
            level.setBlockAndUpdate(chestPos, chestState);
            original.put(chestPos, chestState);
            ((ChestBlockEntity)level.getBlockEntity(chestPos)).setItem(3, new ItemStack(Items.EMERALD, 13));

            Vec3 eye = Vec3.atCenterOf(helper.absolutePos(new BlockPos(12, 4, 2)));
            caster.moveTo(eye.subtract(0, caster.getEyeHeight(), 0), 0, 0);
            caster.getInventory().setItem(0, new ItemStack(CleaveTime.STAFF.get()));
            HistoryFixture.start(level,caster.blockPosition());
            HistoryFixture.advance(level,400);
            Cleave.cast(level, caster.getEyePosition(), new Vec3(-0.45, 0, 1), new Vec3(0.45, 0, 1));

            for (int z = 10; z <= 13; z++) {
                helper.assertBlockPresent(Blocks.AIR, new BlockPos(12, 4, z));
                helper.assertBlockPresent(Blocks.STONE, new BlockPos(4, 4, z));
                helper.assertBlockPresent(Blocks.STONE, new BlockPos(20, 4, z));
                helper.assertBlockPresent(Blocks.ANDESITE, new BlockPos(12, 7, z));
            }
            Vec3 front = Vec3.atCenterOf(helper.absolutePos(new BlockPos(12, 4, 9)));
            Vec3 back = Vec3.atCenterOf(helper.absolutePos(new BlockPos(12, 4, 14)));
            helper.assertTrue(level.clip(new ClipContext(front, back, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, caster)).getType() == HitResult.Type.MISS, "ridge still blocks the sight line");

            AABB area = new AABB(Vec3.atLowerCornerOf(helper.absolutePos(new BlockPos(3, 1, 9))), Vec3.atLowerCornerOf(helper.absolutePos(new BlockPos(22, 13, 15))));
            helper.assertTrue(level.getEntitiesOfClass(FlyingStructure.class, area).isEmpty(), "terrain entered flight");
            assertChest(helper, chestPos);

            LocalTime.tickEnd(level);
            helper.assertTrue(LocalTime.restore(caster,caster.blockPosition())==LocalTime.Result.SUCCESS,"terrain restore failed");
            for (var cell : original.entrySet()) {
                helper.assertTrue(level.getBlockState(cell.getKey()).equals(cell.getValue()),
                    "terrain was not restored at " + cell.getKey());
            }
            assertChest(helper, chestPos);
            helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, area,
                e -> e.getItem().is(Items.EMERALD)).isEmpty(), "rewind duplicated the protected chest contents");
            helper.assertTrue(level.getEntitiesOfClass(FlyingStructure.class, area).isEmpty(), "rewind spawned a terrain entity");
            helper.succeed();
        } finally {
            LocalTime.unload(level);
            caster.discard();
        }
    }

    private static void assertChest(GameTestHelper helper, BlockPos pos) {
        helper.assertTrue(helper.getLevel().getBlockEntity(pos) instanceof ChestBlockEntity chest
            && chest.getItem(3).is(Items.EMERALD) && chest.getItem(3).getCount() == 13
            && chest.countItem(Items.EMERALD) == 13, "cut or rewind changed the protected chest");
    }
}
