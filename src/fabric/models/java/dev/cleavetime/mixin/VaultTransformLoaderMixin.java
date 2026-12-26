package dev.cleavetime.mixin;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonElement;
import dev.cleavetime.client.VaultTransform;
import java.lang.reflect.Type;
import net.minecraft.client.renderer.block.model.ItemTransform;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.minecraft.client.renderer.block.model.ItemTransform$Deserializer")
abstract class VaultTransformLoaderMixin {
    @Inject(method = "deserialize(Lcom/google/gson/JsonElement;Ljava/lang/reflect/Type;Lcom/google/gson/JsonDeserializationContext;)Lnet/minecraft/client/renderer/block/model/ItemTransform;",
            at = @At("RETURN"))
    private void cleavetime$read(JsonElement element, Type type, JsonDeserializationContext context,
                                 CallbackInfoReturnable<ItemTransform> ci) {
        var json = element.getAsJsonObject();
        if (!json.has("right_rotation")) return;
        var r = json.getAsJsonArray("right_rotation");
        ((VaultTransform)(Object)ci.getReturnValue()).cleavetime$setRightRotation(
                new Vector3f(r.get(0).getAsFloat(), r.get(1).getAsFloat(), r.get(2).getAsFloat()));
    }
}
