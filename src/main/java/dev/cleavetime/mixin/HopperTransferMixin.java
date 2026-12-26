package dev.cleavetime.mixin;

import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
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
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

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

    // MixinExtras 0.3 (NeoForge 21.0) supports per-invocation @Share, including nested transfers.
    @Inject(method = "ejectItems", at = @At("HEAD"))
    private static void cleavetime$beforePush(Level level, BlockPos pos, HopperBlockEntity hopper,
            CallbackInfoReturnable<Boolean> ci, @Share("push") LocalRef<AABB> path) {
        if (level instanceof ServerLevel server && LocalTime.tracking(server))
            path.set(cleavetime$path(level,pos,pos.relative(hopper.getBlockState().getValue(HopperBlock.FACING))));
    }

    @Inject(method = "ejectItems", at = @At("RETURN"))
    private static void cleavetime$afterPush(Level level, BlockPos pos, HopperBlockEntity hopper,
            CallbackInfoReturnable<Boolean> ci, @Share("push") LocalRef<AABB> path) {
        if (ci.getReturnValueZ() && path.get() != null) LocalTime.transaction((ServerLevel) level,path.get());
    }

    @Inject(method = "suckInItems", at = @At("HEAD"))
    private static void cleavetime$beforePull(Level level, Hopper hopper,
            CallbackInfoReturnable<Boolean> ci, @Share("pull") LocalRef<AABB> path) {
        if (!(level instanceof ServerLevel server) || !LocalTime.tracking(server)) return;
        BlockPos source = BlockPos.containing(hopper.getLevelX(),hopper.getLevelY(),hopper.getLevelZ());
        path.set(cleavetime$path(level,source,source.above()));
    }

    @Inject(method = "suckInItems", at = @At("RETURN"))
    private static void cleavetime$afterPull(Level level, Hopper hopper,
            CallbackInfoReturnable<Boolean> ci, @Share("pull") LocalRef<AABB> path) {
        if (ci.getReturnValueZ() && path.get() != null) LocalTime.transaction((ServerLevel) level,path.get());
    }

    @Inject(method = "addItem(Lnet/minecraft/world/Container;Lnet/minecraft/world/entity/item/ItemEntity;)Z", at = @At("HEAD"))
    private static void cleavetime$beforePickup(Container target, ItemEntity item, CallbackInfoReturnable<Boolean> ci,
            @Share("pickup") LocalRef<AABB> path, @Share("count") LocalIntRef count) {
        if (!(item.level() instanceof ServerLevel server) || !(target instanceof Hopper hopper) || !LocalTime.tracking(server))
            return;
        path.set(new AABB(item.position(),new Vec3(hopper.getLevelX(),hopper.getLevelY(),hopper.getLevelZ())));
        count.set(item.getItem().getCount());
    }

    @Inject(method = "addItem(Lnet/minecraft/world/Container;Lnet/minecraft/world/entity/item/ItemEntity;)Z", at = @At("RETURN"))
    private static void cleavetime$afterPickup(Container target, ItemEntity item, CallbackInfoReturnable<Boolean> ci,
            @Share("pickup") LocalRef<AABB> path, @Share("count") LocalIntRef count) {
        // A partially accepted stack changes count but returns false.
        if (path.get() != null && (ci.getReturnValueZ() || count.get() != item.getItem().getCount())) {
            LocalTime.transaction((ServerLevel) item.level(),path.get());
            LocalTime.link(item,path.get());
        }
    }
}
