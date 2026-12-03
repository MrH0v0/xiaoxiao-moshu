package dev.cleavetime.mixin;

import com.mojang.blaze3d.vertex.MeshData;
import dev.cleavetime.client.SplitSky;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(LevelRenderer.class)
abstract class SkyMixin {
    @ModifyArg(method="renderSky",index=0,at=@At(value="INVOKE",ordinal=1,
        target="Lcom/mojang/blaze3d/vertex/BufferUploader;drawWithShader(Lcom/mojang/blaze3d/vertex/MeshData;)V"))
    private MeshData cleavetime$sun(MeshData mesh){return SplitSky.split(mesh,0);}

    @ModifyArg(method="renderSky",index=0,at=@At(value="INVOKE",ordinal=2,
        target="Lcom/mojang/blaze3d/vertex/BufferUploader;drawWithShader(Lcom/mojang/blaze3d/vertex/MeshData;)V"))
    private MeshData cleavetime$moon(MeshData mesh){return SplitSky.split(mesh,1);}
}
