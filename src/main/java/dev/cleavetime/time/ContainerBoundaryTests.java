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
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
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

    @GameTest(template="arena", batch="cleavetime_hopper_boundary")
    public static void pushAcrossBoundaryBlocksRewind(GameTestHelper helper) {
        checkHopper(helper, Transfer.PUSH);
    }

    @GameTest(template="arena", batch="cleavetime_hopper_boundary")
    public static void pullFromStraddlingChestBlocksRewind(GameTestHelper helper) {
        checkHopper(helper, Transfer.PULL);
    }

    @GameTest(template="arena", batch="cleavetime_hopper_boundary")
    public static void partialPickupAcrossBoundaryBlocksRewind(GameTestHelper helper) {
        checkHopper(helper, Transfer.PARTIAL);
    }

    @GameTest(template="arena", batch="cleavetime_hopper_boundary")
    public static void rejectedPickupDoesNotBlockRewind(GameTestHelper helper) {
        checkHopper(helper, Transfer.REJECTED);
    }

    private enum Transfer { PUSH, PULL, PARTIAL, REJECTED }

    private static void checkHopper(GameTestHelper helper, Transfer operation) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(10,4,10));
        BlockPos anchor = pos.west(LocalTime.HALF_SIZE - 1);
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        BlockState state = Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.EAST);
        level.setBlock(pos, state, flags);
        HopperBlockEntity hopper = (HopperBlockEntity) level.getBlockEntity(pos);
        if (operation == Transfer.PUSH) {
            level.setBlock(pos.east(), Blocks.CHEST.defaultBlockState(), flags);
            hopper.setItem(0, new ItemStack(Items.DIAMOND));
        } else if (operation == Transfer.PULL) {
            BlockState chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
            level.setBlock(pos.above(), chest.setValue(ChestBlock.TYPE, ChestType.LEFT), flags);
            level.setBlock(pos.above().east(), chest.setValue(ChestBlock.TYPE, ChestType.RIGHT), flags);
            ((ChestBlockEntity) level.getBlockEntity(pos.above().east())).setItem(0, new ItemStack(Items.DIAMOND));
        } else {
            for (int i=0; i<hopper.getContainerSize(); i++) hopper.setItem(i, new ItemStack(Items.DIAMOND, 64));
            if (operation == Transfer.PARTIAL) hopper.getItem(0).shrink(1);
        }
        ServerPlayer owner = helper.makeMockServerPlayerInLevel();
        try {
            owner.setPos(Vec3.atCenterOf(pos.west(3)));
            HistoryFixture.start(level,anchor);
            HistoryFixture.advance(level,LocalTime.HISTORY_TICKS);
            switch (operation) {
                case PUSH -> {
                    HopperBlockEntity.pushItemsTick(level, pos, state, hopper);
                    ChestBlockEntity chest = (ChestBlockEntity) level.getBlockEntity(pos.east());
                    helper.assertTrue(hopper.isEmpty() && chest.countItem(Items.DIAMOND)==1, "Push did not move one item");
                }
                case PULL -> helper.assertTrue(HopperBlockEntity.suckInItems(level, hopper)
                        && hopper.countItem(Items.DIAMOND)==1, "Pull did not reach the far chest");
                case PARTIAL, REJECTED -> {
                    // Call vanilla pickup directly so entity travel cannot independently block the rewind.
                    ItemEntity drop = new ItemEntity(level, pos.getX()+1.05, pos.getY()+1, pos.getZ()+0.5,
                            new ItemStack(Items.DIAMOND, 3));
                    helper.assertTrue(!HopperBlockEntity.addItem(hopper,drop), "Expected a remainder");
                    helper.assertTrue(drop.getItem().getCount()==(operation==Transfer.PARTIAL ? 2 : 3)
                            && hopper.countItem(Items.DIAMOND)==320, "Unexpected item counts after pickup");
                }
            }
            LocalTime.tickEnd(level);
            LocalTime.Result result = LocalTime.restore(owner,anchor);
            helper.assertTrue(result==(operation==Transfer.REJECTED ? LocalTime.Result.SUCCESS : LocalTime.Result.BOUNDARY),
                    operation + " got " + result);
            helper.succeed();
        } finally {
            LocalTime.unload(level);
            owner.discard();
        }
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
