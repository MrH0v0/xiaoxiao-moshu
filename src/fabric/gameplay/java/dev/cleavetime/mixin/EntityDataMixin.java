package dev.cleavetime.mixin;

import dev.cleavetime.fabric.EntityData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
abstract class EntityDataMixin implements EntityData {
    @Unique private CompoundTag cleavetime$data;

    @Override public CompoundTag cleavetime$data() {
        if (cleavetime$data == null) cleavetime$data = new CompoundTag();
        return cleavetime$data;
    }

    @Inject(method = "saveWithoutId", at = @At("RETURN"))
    private void cleavetime$save(CompoundTag tag, CallbackInfoReturnable<CompoundTag> ci) {
        if (cleavetime$data != null && !cleavetime$data.isEmpty())
            tag.put("cleavetime:data", cleavetime$data.copy());
    }

    @Inject(method = "load", at = @At("HEAD"))
    private void cleavetime$load(CompoundTag tag, CallbackInfo ci) {
        cleavetime$data = tag.contains("cleavetime:data") ? tag.getCompound("cleavetime:data").copy() : null;
    }
}
