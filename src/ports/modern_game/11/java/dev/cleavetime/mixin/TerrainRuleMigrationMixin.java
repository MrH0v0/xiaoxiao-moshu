package dev.cleavetime.mixin;

import com.mojang.serialization.Dynamic;
import dev.cleavetime.world.TerrainRuleMigration;
import net.minecraft.world.level.LevelSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(LevelSettings.class)
abstract class TerrainRuleMigrationMixin {
    @ModifyVariable(method = "parse", at = @At("HEAD"), argsOnly = true)
    private static Dynamic<?> cleavetime$convertTerrainRule(Dynamic<?> level) {
        return TerrainRuleMigration.migrate(level);
    }
}
