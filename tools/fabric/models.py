"""Fabric model baking, entity renderers, shader registrations and resource reloads."""
import base64
import re


def _replace(text, old, new):
    if text.count(old) != 1:
        raise ValueError(f"Expected one occurrence of {old!r}")
    return text.replace(old, new)


def _cut(text, start, end, replacement):
    i = text.index(start)
    return text[:i] + replacement + text[text.index(end, i):]


def _mixin(mixins, *names):
    mixins["client"].extend(names)


def _vault(sources, resources, minor, mixins):
    # The tint, bevel and reflection math is shared verbatim with the NeoForge port.
    path = "client/VaultItemModel.java"
    source = sources[path]
    imports = [
        "com.google.gson.JsonObject", "dev.cleavetime.vault.VaultTreasure", "java.util.Locale",
        "net.minecraft.client.renderer.block.model.BakedQuad",
        "net.minecraft.client.renderer.texture.TextureAtlasSprite",
        "net.minecraft.core.Direction", "net.minecraft.util.GsonHelper", "net.minecraft.world.phys.Vec3",
        "net.minecraft.util." + ("FastColor" if "FastColor" in source else "ARGB"),
    ]
    if minor < 5:
        imports += ["java.util.ArrayList", "java.util.List",
                    "net.minecraft.client.resources.model.BakedModel",
                    "net.minecraft.client.resources.model.SimpleBakedModel"]
    else:
        imports += ["net.minecraft.client.renderer.block.model.TextureSlots",
                    "net.minecraft.client.resources.model.ModelBaker",
                    "net.minecraft.client.resources.model.ModelDebugName",
                    "net.minecraft.client.resources.model.ModelState",
                    "net.minecraft.client.resources.model.QuadCollection"]
    if minor == 11:
        imports += ["net.minecraft.client.model.geom.builders.UVPair"]
    else:
        imports += ["com.mojang.blaze3d.vertex.DefaultVertexFormat", "net.minecraft.resources.ResourceLocation"]
    source = "package dev.cleavetime.client;\n\n" + "".join(f"import {name};\n" for name in sorted(imports)) + """
/** Bake the original VaultMetal faces with the model's inherited display, light and textures. */
public final class VaultItemModel {
    private final VaultTreasure treasure;

    private VaultItemModel(VaultTreasure treasure) {
        this.treasure = treasure;
    }

    public static VaultItemModel read(JsonObject json) {
        return new VaultItemModel(VaultTreasure.valueOf(
                GsonHelper.getAsString(json, "treasure").toUpperCase(Locale.ROOT)));
    }

""" + source[source.index("    // Shadow and lit facets"):]
    if minor < 5:
        overrides = ", base.getOverrides()" if minor < 2 else ""
        bake = """    public BakedModel bake(BakedModel base, TextureAtlasSprite white) {
        var faces = new ArrayList<BakedQuad>();
        emit(white, faces::add);
        var sides = new java.util.EnumMap<Direction, List<BakedQuad>>(Direction.class);
        for (Direction side : Direction.values()) sides.put(side, List.of());
        return new SimpleBakedModel(faces, sides, base.useAmbientOcclusion(), base.usesBlockLight(),
                true, base.getParticleIcon(), base.getTransforms()""" + overrides + """);
    }

"""
    else:
        bake = """    public QuadCollection bake(TextureSlots slots, ModelBaker baker, ModelState state, ModelDebugName name) {
        var model = new QuadCollection.Builder();
        emit(baker.sprites().resolveSlot(slots, "metal", name), model::addUnculledFace);
        return model.build();
    }

"""
    source = _cut(source, "    @Override" if minor < 5 else "    @Override public", "        new VaultMetal(",
                  bake + """    private void emit(TextureAtlasSprite white, java.util.function.Consumer<BakedQuad> faces) {
""")
    source = _cut(source, "    private static void vertex", "        if (band != 0)", """
    private static int vertex(Vec3 point, int color, Vec3 normal, int band) {
""")
    source = source[:source.index("        quad.addVertex(")] + """        return 0xff000000 | color;
    }

"""
    source = re.sub(r"^            quad\.set(?:Direction|Sprite)\(.*\);\n", "", source, flags=re.M)
    direction = "getNearest" if minor < 2 else "getApproximateNearest"
    source = _cut(source, "            vertex(quad", "        }).draw();", f"""            int[] colors = {{vertex(a, inner, normal, band), vertex(b, outer, normal, band),
                    vertex(c, outer, normal, band), vertex(d, inner, normal, band)}};
            Direction side = Direction.{direction}(normal.x, normal.y, normal.z);
            faces.accept(quad(white, side, normal, colors, a, b, c, d));
""")
    source = source.replace("        }).draw();\n        return model.build();", "        }).draw();")
    if minor == 11:
        source += """    private static BakedQuad quad(TextureAtlasSprite white, Direction side, Vec3 normal,
                                  int[] colors, Vec3 a, Vec3 b, Vec3 c, Vec3 d) {
        long uv = UVPair.pack(white.getU(.5f), white.getV(.5f));
        var face = new BakedQuad(a.toVector3f(), b.toVector3f(), c.toVector3f(), d.toVector3f(),
                uv, uv, uv, uv, -1, side, white, true, 0);
        ((VaultFacet)(Object)face).cleavetime$setFacet(colors, normal.toVector3f());
        return face;
    }
}
"""
        _mixin(mixins, "VaultFacetMixin", "VaultVertexMixin")
        del sources["mixin/VaultColorMixin.java"]
        # The vanilla item atlas already includes textures/item.
        del resources["assets/minecraft/atlases/items.json"]
    else:
        source = _replace(source, "    private final VaultTreasure treasure;", """    public static final ResourceLocation METAL =
            ResourceLocation.fromNamespaceAndPath("cleavetime", "block/vault_metal");
    private final VaultTreasure treasure;""")
        source += """    private static BakedQuad quad(TextureAtlasSprite white, Direction side, Vec3 normal,
                                  int[] colors, Vec3... points) {
        int stride = DefaultVertexFormat.BLOCK.getVertexSize() / Integer.BYTES;
        int[] data = new int[stride * 4];
        int packedNormal = ((int)(normal.x * 127) & 255) | (((int)(normal.y * 127) & 255) << 8)
                | (((int)(normal.z * 127) & 255) << 16);
        for (int i = 0; i < 4; i++) {
            int offset = stride * i;
            data[offset] = Float.floatToRawIntBits((float)points[i].x);
            data[offset + 1] = Float.floatToRawIntBits((float)points[i].y);
            data[offset + 2] = Float.floatToRawIntBits((float)points[i].z);
            data[offset + 3] = Integer.reverseBytes(colors[i]) >>> 8 | 0xff000000;
            data[offset + 4] = Float.floatToRawIntBits(white.getU(.5f));
            data[offset + 5] = Float.floatToRawIntBits(white.getV(.5f));
            data[offset + 7] = packedNormal;
        }
        return new BakedQuad(data, -1, side, white, true""" + (", 0" if minor >= 2 else "") + """);
    }
}
"""
        del sources["client/VaultFacet.java"]
        del sources["mixin/VaultFacetMixin.java"]
        del sources["mixin/VaultVertexMixin.java"]
        _mixin(mixins, "VaultColorMixin")
        if minor < 5:
            key = "mixin/VaultColorMixin.java"
            sources[key] = sources[key].replace("quad.sprite()", "quad.getSprite()")
            sources[key] = sources[key].replace("quad.vertices()", "quad.getVertices()")
            sources[key] = sources[key].replace("transformNormal(Lorg/joml/Vector3fc;", "transformNormal(FFF")
    sources[path] = source
    _mixin(mixins, "VaultModelLoaderMixin", "VaultTransformLoaderMixin", "VaultTransformMixin")
    if minor < 5:
        _mixin(mixins, "VaultBakeMixin")
        key = "mixin/VaultModelLoaderMixin.java"
        sources[key] = sources[key].replace("import dev.cleavetime.client.VaultItemModel;", """import dev.cleavetime.client.VaultItemModel;
import dev.cleavetime.client.VaultBake;""")
        sources[key] = _cut(sources[key], "        BlockModel base", "    }\n}",
                            "        ((VaultBake)ci.getReturnValue()).cleavetime$setGeometry(VaultItemModel.read(json));\n")
        key = "mixin/VaultTransformMixin.java"
        sources[key] = sources[key].replace("PoseStack.Pose pose", "PoseStack pose").replace("pose.rotate(", "pose.mulPose(")
        key = "mixin/VaultBakeMixin.java"
        source = sources[key]
        params = "ModelBaker baker, Function<Material, TextureAtlasSprite> sprites, ModelState state"
        sprite = "sprites.apply(((BlockModel)(Object)this).getMaterial(\"metal\"))"
        imports = """import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelState;
"""
        if minor == 4:
            params = """TextureSlots slots, ModelBaker baker, ModelState state,
                                 boolean ambient, boolean lit, ItemTransforms transforms"""
            sprite = 'baker.sprites().get(slots.getMaterial("metal"))'
            imports += """import net.minecraft.client.renderer.block.model.TextureSlots;
import net.minecraft.client.renderer.block.model.ItemTransforms;
"""
        else:
            imports += """import java.util.function.Function;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
"""
        source = source.replace("import dev.cleavetime.client.VaultItemModel;", "import dev.cleavetime.client.VaultItemModel;\n" + imports)
        source = source.replace('method = "bake"', 'method = "bake' + (
            '(Lnet/minecraft/client/renderer/block/model/TextureSlots;Lnet/minecraft/client/resources/model/ModelBaker;Lnet/minecraft/client/resources/model/ModelState;ZZLnet/minecraft/client/renderer/block/model/ItemTransforms;)' if minor == 4 else
            '(Lnet/minecraft/client/resources/model/ModelBaker;Ljava/util/function/Function;Lnet/minecraft/client/resources/model/ModelState;)') +
            'Lnet/minecraft/client/resources/model/BakedModel;"')
        sources[key] = source.replace("cleavetime$bake(", "cleavetime$bake(" + params + ",\n                                 ").replace(
            "cleavetime$geometry.bake(ci.getReturnValue())", f"cleavetime$geometry.bake(ci.getReturnValue(), {sprite})")
    else:
        del sources["mixin/VaultBakeMixin.java"]
        del sources["client/VaultBake.java"]
    # A 16×16 opaque sprite keeps the block atlas's four mip levels intact.
    slot = "item" if minor == 11 else "block"
    base = "assets/cleavetime/models/item/vault_base.json"
    resources[base] = resources[base].replace(b"neoforge:white", b"cleavetime:block/vault_metal")
    resources[f"assets/cleavetime/textures/{slot}/vault_metal.png"] = base64.b64decode(
        "iVBORw0KGgoAAAANSUhEUgAAABAAAAAQCAYAAAAf8/9hAAAAFklEQVR42mP4TyFgGDVg1IBRA4aLAQBdePwurSGpXgAAAABJRU5ErkJggg==")


def _shaders(sources, minor):
    classes = (
        "AbyssFoldEffects.Programs", "EaRefraction", "EaRiftEffects.Programs", "EaVaultGate",
        "ExplosionEffects.Program", "PalmEclipse", "RewindReflection.Programs", "RhoAiasEffects.Programs",
        "RhongoLight.Programs", "SwordAtmosphere.Programs", "SwordWake", "VaultEffects.Shaders", "WardLight.Programs",
    )
    for name in classes + ("EaCloudWeather",):
        path = "client/" + name.split(".")[0] + ".java"
        text = sources[path]
        text = re.sub(r"^import net\.neoforged\.neoforge\.client\.event\.(?:RegisterShadersEvent|AddClientReloadListenersEvent);\n",
                      "", text, flags=re.M)
        if minor < 2:
            text = text.replace("RegisterShadersEvent", "CoreShaderRegistrationCallback.RegistrationContext")
            text = text.replace("package dev.cleavetime.client;\n", """package dev.cleavetime.client;

import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
""")
            text = re.sub(r"(event|e)\.registerShader\(new ShaderInstance\(\1\.getResourceProvider\(\),\s*"
                          r'(CleaveTime\.id\("\w+"\),\s*DefaultVertexFormat\.\w+)\),', r"\1.register(\2,", text)
            if name == "EaRefraction":
                text = _cut(text, "            var program = new ShaderInstance", "            for (String name",
                            """            event.register(CleaveTime.id("ea_vortex"), DefaultVertexFormat.POSITION, program -> {
""")
                text = _replace(text, "                    program.close();\n", "")
                text = _replace(text, "            event.registerShader(program, compiled -> vortex = compiled);",
                                """                vortex = program;
            });""")
        else:
            text = re.sub(r"(?:RegisterShadersEvent|AddClientReloadListenersEvent) (?:event|e)", "", text)
            text = re.sub(r"SpellPrograms.register\((?:event|e),\s*", "SpellPrograms.register(", text)
            text = text.replace("EaCloudWeather.register(event)", "EaCloudWeather.register()")
        sources[path] = text
    if minor >= 2:
        path = "client/SpellPrograms.java"
        text = sources[path]
        text = re.sub(r"^import net\.neoforged\.neoforge\.client\.event\.[^;]+;\n", "", text, flags=re.M)
        text = re.sub(r"(?:RegisterShadersEvent|AddClientReloadListenersEvent) event, ", "", text)
        if minor < 5:
            text = _replace(text, "        event.registerShader(key);\n", "")
        else:
            text = _cut(text, "        if (bindings.isEmpty())", "        if (bindings.putIfAbsent", "")
            text = _replace(text, "    private static void reload(", "    static void reload(")
            text = text.replace("import dev.cleavetime.CleaveTime;\n", "").replace(
                "import net.minecraft.server.packs.resources.ResourceManagerReloadListener;\n", "")
        sources[path] = text

    for name in ("EaImpactBurst", "CasterImpact"):
        path = "client/" + name + ".java"
        text = sources[path]
        text = re.sub(r"^import net\.neoforged\.neoforge\.client\.event\.(?:Add|Register)ClientReloadListenersEvent;\n",
                      "", text, flags=re.M)
        text = re.sub(r"static void reload\((?:Register|Add)ClientReloadListenersEvent event\)", "static void reload()", text)
        text = re.sub(r"event\.(?:registerReloadListener|addListener)\((?:[^;]+?, )?\(ResourceManagerReloadListener\) ",
                      "SpellRegistration.listen(" + ('"impact"' if name == "CasterImpact" else '"ea_burst"') + ", ", text)
        sources[path] = text.replace("import net.minecraft.server.packs.resources.ResourceManagerReloadListener;\n", "")
    resource = "Identifier" if minor == 11 else "ResourceLocation"
    text = f"""package dev.cleavetime.client;

import dev.cleavetime.CleaveTime;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.resources.{resource};
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

public final class SpellRegistration {{
    private SpellRegistration() {{}}

    public static void init() {{
        EaImpactBurst.Resources.reload();
        CasterImpact.Resources.reload();
"""
    indent = "            "
    if minor < 2:
        text = text.replace("import dev.cleavetime.CleaveTime;", """import dev.cleavetime.CleaveTime;
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;""")
        text += "        CoreShaderRegistrationCallback.EVENT.register(event -> {\n"
    else:
        text += "        try {\n"
    text += "".join(f"{indent}{name}.register({'event' if minor < 2 else ''});\n" for name in classes)
    if minor < 2:
        text += "        });\n"
    else:
        text += """        } catch (java.io.IOException ex) {
            throw new IllegalStateException("Cannot register spell shaders", ex);
        }
"""
    if minor >= 5:
        text += '        listen("spell_programs", SpellPrograms::reload);\n'
    text += f"""    }}

    static void listen(String name, ResourceManagerReloadListener listener) {{
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(
                new SimpleSynchronousResourceReloadListener() {{
                    @Override public {resource} getFabricId() {{ return CleaveTime.id(name); }}
                    @Override public void onResourceManagerReload(ResourceManager manager) {{
                        listener.onResourceManagerReload(manager);
                    }}
                }});
    }}
}}
"""
    sources["client/SpellRegistration.java"] = text


def _blocks(sources, minor):
    path = "client/StructureRenderer.java"
    text = sources[path].replace("import net.neoforged.neoforge.client.event.EntityRenderersEvent;",
                                 "import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;")
    text = text.replace("register(EntityRenderersEvent.RegisterRenderers event)", "register()")
    sources[path] = text.replace("event.registerEntityRenderer(", "EntityRendererRegistry.register(")
    path = "client/FoldRoads.java"
    text = sources[path]
    if minor < 5:
        text = re.sub(r"^ +var (?:model|data) = .*\n", "", text, flags=re.M)
        text = _cut(text, "                for (var layer : model.getRenderTypes", "                poses.popPose();",
                    """                var layer = net.minecraft.client.renderer.ItemBlockRenderTypes.getChunkRenderType(state);
                if (layer == RenderType.solid() || layer == RenderType.cutout() || layer == RenderType.cutoutMipped()
                        || layer == RenderType.tripwire())
                    renderer.renderBatched(state,pos,level,poses,builder,true,random);
""")
    else:
        text = text.replace("model.collectParts(level,pos,state,random,parts)", "model.collectParts(random,parts)")
        text = text.replace("part.getRenderType(state)", "net.minecraft.client.renderer.ItemBlockRenderTypes.getChunkRenderType(state)")
        text = _cut(text, "                parts.removeIf(part -> {", "                if (!parts.isEmpty())",
                    """                var layer = net.minecraft.client.renderer.ItemBlockRenderTypes.getChunkRenderType(state);
                if (layer == """ + ("RenderType.translucent()" if minor == 5 else
                                    "net.minecraft.client.renderer.chunk.ChunkSectionLayer.TRANSLUCENT") + """) parts.clear();
""")
    sources[path] = text
    path = "client/RewindReflection.java"
    text = sources[path]
    if minor < 5:
        text = text.replace("import net.neoforged.neoforge.client.model.data.ModelData;\n", "")
        text = _replace(text, "            var baked = renderer.getBlockModel(state);\n", "")
        text = _cut(text, "            for (var layer : baked.getRenderTypes", "            poses.popPose();",
                    "            renderer.renderBatched(state,p,level,poses,builder,false,random);\n")
    else:
        text = text.replace("baked.collectParts(level,p,state,random)", "baked.collectParts(random)")
    sources[path] = text.replace(".getLightEmission(level,focus)", ".getLightEmission()")
    if minor < 4:
        path = "client/SwordCarry.java"
        sources[path] = _replace(sources[path], "diamond.applyTransform(context, pose, left);",
                                 "diamond.getTransforms().getTransform(context).apply(left, pose);")


def _targets(sources, minor):
    # Vanilla's depth attachments have no separate stencil flag or validation wrapper.
    for name in ("AbyssFoldEffects", "EaRefraction", "ExplosionEffects", "RhongoLight", "SwordAtmosphere", "WardLight"):
        path = "client/" + name + ".java"
        text = sources[path]
        text = re.sub(r"\s*\|\|\s*\w+\.(?:isStencilEnabled\(\)|useStencil)\s*!=\s*main\.(?:isStencilEnabled\(\)|useStencil)", "", text)
        text = re.sub(r"\s*&&\s*scene\.(?:isStencilEnabled\(\)|useStencil)\s*==\s*main\.(?:isStencilEnabled\(\)|useStencil)", "", text)
        text = re.sub(r"^ +if\s*\(main.isStencilEnabled\(\)\)\s*\w+\.enableStencil\(\);\n", "", text, flags=re.M)
        sources[path] = text.replace(", main.useStencil)", ")")
    if minor >= 7:
        path = "client/SpellGL.java"
        text = sources[path]
        text = re.sub(r"^import net\.neoforged\.neoforge\.client\.blaze3d\.validation\..*;\n", "", text, flags=re.M)
        text = _cut(text, "    private static GlTexture gl(", "    static void bind(", """    static int id(GpuTexture texture) { return texture == null ? 0 : ((GlTexture)texture).glId(); }
    static int fbo(RenderTarget target) {
        var device = (GlDevice)RenderSystem.getDevice();
        return ((GlTexture)target.getColorTexture()).getFbo(device.directStateAccess(), target.getDepthTexture());
    }
""")
        sources[path] = text


def _mob(sources, minor, mixins):
    if minor < 9:
        return
    path = "mixin/PhaseMobRenderMixin.java"
    text = sources[path].replace("import net.minecraft.util.context.ContextKey;\n", "")
    text = _cut(text, "    @Unique private static final ContextKey", "    @Inject(method=\"extractEntity\"", "")
    text = text.replace("if (MobPieces.replaces(entity)) ci.getReturnValue().setRenderData(cleavetime$replaced, true);",
                        "((PhaseMobState)ci.getReturnValue()).cleavetime$setReplaced(MobPieces.replaces(entity));")
    text = text.replace("Boolean.TRUE.equals(state.getRenderData(cleavetime$replaced))", "((PhaseMobState)state).cleavetime$isReplaced()")
    sources[path] = text.replace("import org.spongepowered.asm.mixin.Unique;", "import dev.cleavetime.client.PhaseMobState;")
    sources["mixin/PhaseMobStateMixin.java"] = """package dev.cleavetime.mixin;

import dev.cleavetime.client.PhaseMobState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(EntityRenderState.class)
abstract class PhaseMobStateMixin implements PhaseMobState {
    @Unique private boolean cleavetime$replaced;
    @Override public void cleavetime$setReplaced(boolean replaced) { cleavetime$replaced = replaced; }
    @Override public boolean cleavetime$isReplaced() { return cleavetime$replaced; }
}
"""
    sources["client/PhaseMobState.java"] = """package dev.cleavetime.client;

public interface PhaseMobState {
    void cleavetime$setReplaced(boolean replaced);
    boolean cleavetime$isReplaced();
}
"""
    _mixin(mixins, "PhaseMobStateMixin")


def apply(sources, resources, minor, mixins):
    _vault(sources, resources, minor, mixins)
    _shaders(sources, minor)
    _blocks(sources, minor)
    _targets(sources, minor)
    _mob(sources, minor, mixins)
