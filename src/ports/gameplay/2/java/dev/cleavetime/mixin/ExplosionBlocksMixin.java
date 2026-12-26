package dev.cleavetime.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.cleavetime.time.ExplosionBlocks;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerExplosion.class)
abstract class ExplosionBlocksMixin implements ExplosionBlocks {
    @Unique private List<BlockPos> cleavetime$blocks = List.of();

    // NeoForge 21.2 sends only the entities in Detonate. Read the actual block list
    // before damage and drops, while the original block states are still available.
    @ModifyExpressionValue(method = "explode", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/ServerExplosion;calculateExplodedPositions()Ljava/util/List;"))
    private List<BlockPos> cleavetime$recordBlocks(List<BlockPos> blocks) {
        cleavetime$blocks = blocks;
        return blocks;
    }

    @Override public List<BlockPos> cleavetime$affectedBlocks() {
        return cleavetime$blocks;
    }
}
