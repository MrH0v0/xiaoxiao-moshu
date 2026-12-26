package dev.cleavetime.mixin;

import dev.cleavetime.time.BlastRepair;
import dev.cleavetime.time.TimeInteractions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PersistentEntitySectionManager.class)
abstract class EntityJoinMixin {
    // The tracking callback loses the disk flag and can fire again when a chunk becomes visible.
    @Inject(method = "addEntity", at = @At("RETURN"))
    private void cleavetime$joined(EntityAccess access, boolean disk, CallbackInfoReturnable<Boolean> ci) {
        if (ci.getReturnValue() && access instanceof Entity entity && entity.level() instanceof ServerLevel level) {
            TimeInteractions.joined(level, entity, disk);
            BlastRepair.drop(level, entity, disk);
        }
    }
}
