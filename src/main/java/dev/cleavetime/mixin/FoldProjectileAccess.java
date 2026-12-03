package dev.cleavetime.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Projectile.class)
public interface FoldProjectileAccess {
    @Invoker("canHitEntity") boolean cleavetime$canHit(Entity entity);
}
