package dev.cleavetime.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.cleavetime.time.BlastRepair;
import dev.cleavetime.time.TimeInteractions;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Explosion.class)
abstract class ExplosionJournalMixin {
    @Shadow @Final private Level level;

    // Both lists have been calculated, but no damage or terrain mutation has happened yet.
    @ModifyExpressionValue(method = "explode", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
    private List<Entity> cleavetime$detonate(List<Entity> entities) {
        if (level instanceof ServerLevel server) {
            var explosion = (Explosion)(Object)this;
            var blocks = explosion.getToBlow();
            TimeInteractions.recordBlast(server, explosion, blocks, entities);
            BlastRepair.blast(server, explosion, blocks);
        }
        return entities;
    }
}
