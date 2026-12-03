package dev.cleavetime.mixin;

import dev.cleavetime.sword.SwordBreakEvents;
import dev.cleavetime.time.LocalTime;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.LevelEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerLevel.class)
abstract class ServerLevelMixin {
    @Unique private long cleavetime$lastSwordBreak = Long.MIN_VALUE;

    // Event 2001 plays a sound and spawns debris even for listeners beyond audible range.
    // Keep one nearby break per tick across all chunks. The block still breaks normally.
    @Inject(method = "levelEvent", at = @At("HEAD"), cancellable = true)
    private void cleavetime$limitSwordBreaks(Player player, int event, BlockPos pos, int data, CallbackInfo ci) {
        if (event != LevelEvent.PARTICLES_DESTROY_BLOCK || player != null) return;
        var level = (ServerLevel)(Object)this;
        if (!SwordBreakEvents.active(level)) return;
        long tick = level.getGameTime();
        if (tick == cleavetime$lastSwordBreak ||
                level.getNearestPlayer(pos.getX()+.5, pos.getY()+.5, pos.getZ()+.5, 16, null) == null)
            ci.cancel();
        else cleavetime$lastSwordBreak = tick;
    }

    @Inject(method = "addFreshEntity", at = @At("HEAD"), cancellable = true)
    private void cleavetime$preventIncidentalDrops(Entity entity, CallbackInfoReturnable<Boolean> ci) {
        if (LocalTime.suppressSpawn((ServerLevel)(Object)this,entity)) ci.setReturnValue(false);
    }
}
