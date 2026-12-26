package dev.cleavetime.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.cleavetime.fabric.DeathDrops;
import dev.cleavetime.time.HourDrops;
import dev.cleavetime.time.RecallBell;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
abstract class DeathLootMixin implements DeathDrops {
    @Unique private List<ItemEntity> cleavetime$drops;

    @Inject(method = "die", at = @At("HEAD"))
    private void cleavetime$death(CallbackInfo ci) {
        var mob = (LivingEntity)(Object)this;
        if (!mob.isRemoved()) RecallBell.death(mob);
    }

    @Override public boolean cleavetime$capture(ItemEntity item) {
        if (cleavetime$drops == null) return false;
        return cleavetime$drops.add(item);
    }

    @WrapMethod(method = "dropAllDeathLoot")
    private void cleavetime$collect(ServerLevel level, DamageSource source, Operation<Void> original) {
        var previous = cleavetime$drops;
        var items = new ArrayList<ItemEntity>();
        cleavetime$drops = items;
        try {
            original.call(level, source);
        } finally {
            cleavetime$drops = previous;
        }
        var mob = (LivingEntity)(Object)this;
        HourDrops.drops(mob, items);
        RecallBell.drops(mob, items);
        for (var item : items) level.addFreshEntity(item);
    }
}
