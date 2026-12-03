package dev.cleavetime.time;

import dev.cleavetime.CleaveTime;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class ContainerBoundaryTests {
    @GameTest(template="arena", batch="cleavetime_container_boundary")
    public static void doubleChestAcrossBoundaryRetainsTransfer(GameTestHelper helper) {
        transferAndRewind(helper,true);
    }

    @GameTest(template="arena", batch="cleavetime_container_boundary")
    public static void singleChestInsideBoundaryRewindsTransfer(GameTestHelper helper) {
        transferAndRewind(helper,false);
    }

    private static void transferAndRewind(GameTestHelper helper,boolean paired) {
        ServerLevel level = helper.getLevel();
        BlockPos near = helper.absolutePos(new BlockPos(20,4,10));
        BlockPos far = near.east();
        BlockState chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING,Direction.NORTH);
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        level.setBlock(near,chest.setValue(ChestBlock.TYPE,paired ? ChestType.LEFT : ChestType.SINGLE),flags);
        if (paired) level.setBlock(far,chest.setValue(ChestBlock.TYPE,ChestType.RIGHT),flags);
        BlockPos sourcePos = paired ? far : near;
        ChestBlockEntity source = (ChestBlockEntity)level.getBlockEntity(sourcePos);
        source.setItem(0,new ItemStack(Items.DIAMOND,3));

        ServerPlayer owner = helper.makeMockServerPlayerInLevel();
        try {
            owner.setGameMode(GameType.CREATIVE);
            owner.getInventory().setItem(8,new ItemStack(CleaveTime.STAFF.get()));
            owner.setPos(Vec3.atCenterOf(near.west(3)));
            BlockPos anchor=near.west(79);
            HistoryFixture.start(level,anchor);
            HistoryFixture.advance(level,400);
            owner.gameMode.useItemOn(owner,level,owner.getMainHandItem(),InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(near),Direction.WEST,near,false));
            helper.assertTrue(owner.containerMenu instanceof ChestMenu,"Right-click must open a vanilla chest menu");
            ChestMenu menu = (ChestMenu)owner.containerMenu;
            helper.assertTrue((menu.getContainer() instanceof CompoundContainer)==paired,"Unexpected source container");
            int size = menu.getContainer().getContainerSize();
            int slot = 0;
            while (slot<size && !menu.getSlot(slot).getItem().is(Items.DIAMOND)) slot++;
            helper.assertTrue(slot<size,"Source diamonds absent from opened menu");
            menu.quickMoveStack(owner,slot);
            owner.closeContainer();
            helper.assertTrue(source.isEmpty() && owner.getInventory().countItem(Items.DIAMOND)==3,"Transfer did not complete");
            LocalTime.tickEnd(level);
            LocalTime.Result result=LocalTime.restore(owner,anchor);
            helper.assertTrue(result==(paired ? LocalTime.Result.BOUNDARY : LocalTime.Result.SUCCESS),"Unexpected transfer result: "+result);
            ChestBlockEntity after = (ChestBlockEntity)level.getBlockEntity(sourcePos);
            helper.assertTrue(owner.getInventory().countItem(Items.DIAMOND)==(paired ? 3 : 0)
                && after.countItem(Items.DIAMOND)==(paired ? 0 : 3),"Rewind split or incorrectly blocked the transfer");
            helper.succeed();
        } finally {
            LocalTime.unload(level);
            owner.discard();
        }
    }
}
