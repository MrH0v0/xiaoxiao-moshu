package dev.cleavetime.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LivingEntity.class)
public interface LivingDeathAccessor {
    @org.spongepowered.asm.mixin.gen.Invoker("detectEquipmentUpdates")
    void cleavetime$syncEquipment();
    @Accessor("dead")
    void cleavetime$setDead(boolean dead);
    @Accessor("lastHurtByPlayerTime")
    void cleavetime$setLastHurtByPlayerTime(int ticks);
}

