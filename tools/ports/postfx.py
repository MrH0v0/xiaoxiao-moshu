"""Keep each world effect's output alive across frames, outside the vanilla frame graph."""

import json


def adapt(path: str, text: str, minor: int) -> str:
    if path == "client/RewindExposure.java":
        text = text.replace("import com.mojang.blaze3d.pipeline.TextureTarget;\n", "")
        text = text.replace("import net.minecraft.client.renderer.PostPass;\n", "")
        text = text.replace("TextureTarget filtered;", "RenderTarget filtered;")
        text = text.replace("PostPass pass;", "FullscreenPass pass;")
        text = text.replace(
            'filtered = new TextureTarget(target.width, target.height, false, Minecraft.ON_OSX);\n'
            '                pass = new PostPass(game.getResourceManager(), "cleavetime:rewind", target, filtered, false);',
            'pass = new FullscreenPass(game, target, "rewind");\n'
            '                filtered = pass.output();',
        )
        text = text.replace("filtered.resize(target.width, target.height, Minecraft.ON_OSX);",
                            "pass.resize(target.width, target.height);")
        text = text.replace("            pass.setOrthoMatrix(new Matrix4f().setOrtho(0, target.width, 0, target.height, .1f, 1000f));\n", "")
        # LevelRenderer can replace individual depth layers without replacing main.
        start = text.index("                var effect = pass.getEffect();")
        end = text.index("            } else {", start)
        samplers = text[start:end].replace("                ", "            ")
        samplers = samplers.replace("effect.setSampler(", "effect.bindSampler(").replace(", () -> depth(", ", depth(")
        text = text[:start] + text[end:]
        text = text.replace("            var effect = pass.getEffect();\n", samplers.replace("pass.getEffect()", "pass.shader()"))
        text = text.replace("effect.safeGetUniform(", "effect.getUniform(")
        text = text.replace("pass.process(0);", "pass.draw();")
        text = text.replace("Copy back only colour. A normal return PostPass clears main's world depth.",
                            "Copy back only colour so the world depth survives this pass.")
        text = text.replace("            // EffectInstance.clear leaves the last depth sampler active.\n", "")
        return text.replace("        if (filtered != null) filtered.destroyBuffers();\n", "")

    if path not in ("client/CasterImpact.java", "client/EaImpactBurst.java"):
        return text

    text = text.replace("import net.minecraft.client.renderer.PostChain;\n", "")
    text = text.replace("PostChain chain;", "FullscreenPass chain;")
    if path == "client/CasterImpact.java":
        text = text.replace('    private static final ResourceLocation EFFECT = ResourceLocation.fromNamespaceAndPath("cleavetime","shaders/post/impact.json");\n', '')
        text = text.replace("new PostChain(mc.getTextureManager(),mc.getResourceManager(),main,EFFECT)",
                            'new FullscreenPass(mc,main,"impact")')
        text = text.replace('chain.getTempTarget("cleave_ink")', "chain.output()")
        text = text.replace("presentImpact(mc,timer)", "presentImpact(mc)")
        text = text.replace("presentImpact(Minecraft mc,DeltaTracker timer)", "presentImpact(Minecraft mc)")
        listener = "impact"
    else:
        text = text.replace('new PostChain(mc.getTextureManager(),mc.getResourceManager(),main,CleaveTime.id("shaders/post/ea_burst.json"))',
                            'new FullscreenPass(mc,main,"ea_burst")')
        text = text.replace('chain.getTempTarget("ea_ink")', "chain.output()")
        listener = "ea_burst"
    text = text.replace("chain.process(timer.getGameTimeDeltaTicks());", "chain.draw();")
    if minor >= 4:
        text = text.replace("RegisterClientReloadListenersEvent", "AddClientReloadListenersEvent")
        text = text.replace("event.registerReloadListener(", 'event.addListener(ResourceLocation.fromNamespaceAndPath("cleavetime", "' + listener + '"), ')
        if path == "client/EaImpactBurst.java":
            text = text.replace("import net.minecraft.server.packs.resources.ResourceManagerReloadListener;",
                                "import net.minecraft.resources.ResourceLocation;\nimport net.minecraft.server.packs.resources.ResourceManagerReloadListener;")
    elif path == "client/CasterImpact.java":
        text = text.replace("import net.minecraft.resources.ResourceLocation;\n", "")
    return text


def resource(path: str, data: bytes, minor: int) -> dict[str, bytes]:
    root = "assets/cleavetime/shaders/"
    if path in (root + "post/impact.json", root + "post/ea_burst.json"):
        return {}
    if path in (root + "program/impact.json", root + "program/ea_burst.json", root + "program/rewind.json"):
        config = json.loads(data)
        config.pop("attributes")
        config["vertex"] = "cleavetime:program/fullscreen"
        config["fragment"] = config["fragment"].replace("cleavetime:", "cleavetime:program/")
        return {path: (json.dumps(config, indent=2) + "\n").encode()}
    return {path: data}
