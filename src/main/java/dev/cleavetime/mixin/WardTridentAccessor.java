package dev.cleavetime.mixin;

import net.minecraft.world.entity.projectile.ThrownTrident;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ThrownTrident.class)
public interface WardTridentAccessor {
    @Accessor("dealtDamage") boolean cleavetime$spent();
    @Accessor("dealtDamage") void cleavetime$spent(boolean value);
}
