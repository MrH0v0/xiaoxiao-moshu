package dev.cleavetime.mixin;

import dev.cleavetime.client.VaultFacet;
import net.minecraft.client.renderer.block.model.BakedQuad;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(BakedQuad.class)
abstract class VaultFacetMixin implements VaultFacet {
    @Unique private int[] cleavetime$colors;
    @Unique private Vector3f cleavetime$normal;

    @Override
    public void cleavetime$setFacet(int[] colors, Vector3f normal) {
        cleavetime$colors = colors;
        cleavetime$normal = normal;
    }

    @Override public int[] cleavetime$colors() { return cleavetime$colors; }
    @Override public Vector3f cleavetime$normal() { return cleavetime$normal; }
}
