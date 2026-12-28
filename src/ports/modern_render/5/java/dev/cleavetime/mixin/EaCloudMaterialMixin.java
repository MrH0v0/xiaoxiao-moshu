package dev.cleavetime.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.opengl.GlDevice;
import com.mojang.blaze3d.shaders.ShaderType;
import java.util.function.BiFunction;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Retain the active resource pack's cloud material and apply the rift mask after its own shading. */
@Mixin(GlDevice.class)
abstract class EaCloudMaterialMixin {
    @WrapOperation(method = "compileShader", at = @At(value = "INVOKE",
            target = "Ljava/util/function/BiFunction;apply(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object cleavetime$clouds(BiFunction<?, ?, ?> provider, Object id, Object type, Operation<Object> read) {
        Object original = read.call(provider, id, type);
        if (type != ShaderType.FRAGMENT || !"minecraft:core/rendertype_clouds".equals(id.toString())
                || !(original instanceof String source) || !source.contains("out vec4 fragColor")) return original;
        var base = source.replaceFirst("\\bvoid\\s+main\\s*\\(", "void cleavetimeBaseCloud(");
        if (base.equals(source)) return source;
        return base + """

                uniform int cleavetimeCount;
                uniform mat4 cleavetimeClouds;
                uniform mat4 cleavetimeInverse;
                uniform vec2 cleavetimeViewport;
                void main(){
                    cleavetimeBaseCloud();
                    if(cleavetimeCount==0)return;
                    vec4 point=cleavetimeInverse*vec4(2.*gl_FragCoord.xy/cleavetimeViewport-1.,2.*gl_FragCoord.z-1.,1.);
                    float pressure=0.;
                    for(int i=0;i<cleavetimeCount;i++){
                        float r=length(point.xz/point.w-cleavetimeClouds[i].xz);
                        vec4 mask=cleavetimeClouds[i];
                        float edge=mask.w<0.?smoothstep(.86,1.22,r/mask.y):smoothstep(138.,198.,r);
                        pressure=max(pressure,(1.-edge)*abs(mask.w));
                    }
                    fragColor.a*=1.-smoothstep(.06,.83,pressure);
                    if(fragColor.a<.1)discard;
                    fragColor.rgb*=mix(vec3(1.),vec3(.59,.64,.74),pressure);
                }
                """;
    }
}
