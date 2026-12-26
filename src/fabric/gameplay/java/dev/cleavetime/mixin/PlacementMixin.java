package dev.cleavetime.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.cleavetime.fabric.BlockHooks;
import dev.cleavetime.time.HourStructures;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ItemStack.class)
abstract class PlacementMixin {
    @WrapMethod(method = "useOn")
    private InteractionResult cleavetime$place(UseOnContext context, Operation<InteractionResult> original) {
        if (!(context.getPlayer() instanceof ServerPlayer player)) return original.call(context);
        var previous = BlockHooks.CURRENT.get();
        var placement = new BlockHooks.Placement(player);
        BlockHooks.CURRENT.set(placement);
        InteractionResult result;
        try {
            result = original.call(context);
        } finally {
            if (previous == null) BlockHooks.CURRENT.remove();
            else BlockHooks.CURRENT.set(previous);
        }
        if (result.consumesAction()) HourStructures.placed(player, placement.positions());
        return result;
    }
}
