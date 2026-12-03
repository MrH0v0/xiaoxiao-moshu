package dev.cleavetime.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.cleavetime.time.LocalTime;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.Hopper;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(HopperBlockEntity.class)
abstract class HopperTransferMixin {
    @Unique
    private static AABB cleavetime$path(Level level, BlockPos source, BlockPos neighbour) {
        Vec3 center = Vec3.atCenterOf(source);
        AABB bounds = new AABB(center,Vec3.atCenterOf(neighbour));
        BlockState state = level.getBlockState(neighbour);
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE)
            bounds = bounds.minmax(new AABB(center,Vec3.atCenterOf(neighbour.relative(ChestBlock.getConnectedDirection(state)))));
        return bounds;
    }

    @WrapMethod(method = "ejectItems")
    private static boolean cleavetime$push(Level level, BlockPos pos, HopperBlockEntity hopper, Operation<Boolean> vanilla) {
        if (!(level instanceof ServerLevel server) || !LocalTime.tracking(server)) return vanilla.call(level,pos,hopper);
        AABB path = cleavetime$path(level,pos,pos.relative(hopper.getBlockState().getValue(HopperBlock.FACING)));
        boolean moved = vanilla.call(level,pos,hopper);
        if (moved) LocalTime.transaction(server,path);
        return moved;
    }

    @WrapMethod(method = "suckInItems")
    private static boolean cleavetime$pull(Level level, Hopper hopper, Operation<Boolean> vanilla) {
        if (!(level instanceof ServerLevel server) || !LocalTime.tracking(server)) return vanilla.call(level,hopper);
        BlockPos source = BlockPos.containing(hopper.getLevelX(),hopper.getLevelY(),hopper.getLevelZ());
        AABB path = cleavetime$path(level,source,source.above());
        boolean moved = vanilla.call(level,hopper);
        if (moved) LocalTime.transaction(server,path);
        return moved;
    }

    @WrapMethod(method = "addItem(Lnet/minecraft/world/Container;Lnet/minecraft/world/entity/item/ItemEntity;)Z")
    private static boolean cleavetime$takeLooseItem(Container target, ItemEntity item, Operation<Boolean> vanilla) {
        if (!(item.level() instanceof ServerLevel server) || !(target instanceof Hopper hopper) || !LocalTime.tracking(server))
            return vanilla.call(target,item);
        AABB path = new AABB(item.position(),new Vec3(hopper.getLevelX(),hopper.getLevelY(),hopper.getLevelZ()));
        int count = item.getItem().getCount();
        boolean consumed = vanilla.call(target,item);
        if (consumed || count != item.getItem().getCount()) {
            LocalTime.transaction(server,path);
            LocalTime.link(item,path);
        }
        return consumed;
    }
}
