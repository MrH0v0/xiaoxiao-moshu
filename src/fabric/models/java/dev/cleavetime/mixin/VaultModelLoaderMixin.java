package dev.cleavetime.mixin;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonElement;
import dev.cleavetime.client.VaultItemModel;
import java.lang.reflect.Type;
import net.minecraft.client.renderer.block.model.BlockModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockModel.Deserializer.class)
abstract class VaultModelLoaderMixin {
    @Inject(method = "deserialize(Lcom/google/gson/JsonElement;Ljava/lang/reflect/Type;Lcom/google/gson/JsonDeserializationContext;)Lnet/minecraft/client/renderer/block/model/BlockModel;",
            at = @At("RETURN"), cancellable = true)
    private void cleavetime$load(JsonElement element, Type type, JsonDeserializationContext context,
                                 CallbackInfoReturnable<BlockModel> ci) {
        var json = element.getAsJsonObject();
        if (!json.has("loader") || !"cleavetime:vault".equals(json.get("loader").getAsString())) return;
        BlockModel base = ci.getReturnValue();
        var geometry = VaultItemModel.read(json);
        ci.setReturnValue(new BlockModel(geometry::bake, base.guiLight(), base.ambientOcclusion(),
                base.transforms(), base.textureSlots(), base.parent()));
    }
}
