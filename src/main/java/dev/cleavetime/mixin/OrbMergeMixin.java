package dev.cleavetime.mixin;

import dev.cleavetime.time.LocalTime;
import net.minecraft.world.entity.ExperienceOrb;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ExperienceOrb.class)
abstract class OrbMergeMixin {
    @Inject(method="merge",at=@At("HEAD"))
    private void cleavetime$recordMerge(ExperienceOrb other,CallbackInfo ci) {
        LocalTime.transfer((ExperienceOrb)(Object)this,other);
    }
}
