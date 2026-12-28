"""Map common rendering code to the 1.21.2 shader manager and sky renderer."""
import json
import re
import struct
import zlib


REGISTER = re.compile(
    r"(\w+)\.registerShader\(new ShaderInstance\(\1\.getResourceProvider\(\),\s*"
    r'CleaveTime.id\("(\w+)"\),\s*DefaultVertexFormat\.(\w+)\),')


def programs(text):
    # The reload hook publishes every newly compiled program to its original owner.
    if 'CleaveTime.id("ea_vortex")' in text:
        start = text.index('var program = new ShaderInstance(')
        end = text.index('        } catch (IOException', start)
        text = text[:start] + '''SpellPrograms.register(event, "ea_vortex", DefaultVertexFormat.POSITION, program -> {
                for (String name : List.of("ClipToWorld", "Origin", "Axis", "Across", "Motion", "Travel")) {
                    if (program.getUniform(name) == null) {
                        LogUtils.getLogger().warn("EA vortex uniform {} unavailable, drawing the wind mesh", name);
                        return;
                    }
                }
                vortex = program;
            });
''' + text[end:]
    text = REGISTER.sub(r'SpellPrograms.register(\1, "\2", DefaultVertexFormat.\3,', text)
    text = text.replace("ShaderInstance", "CompiledShaderProgram").replace(".setSampler(", ".bindSampler(")
    text = re.sub(r"RenderSystem\.setShader\(\(\)\s*->\s*(\w+)\)", r"RenderSystem.setShader(\1)", text)
    text = text.replace("GameRenderer::getPositionTexColorShader",
                        "net.minecraft.client.renderer.CoreShaders.POSITION_TEX_COLOR")
    for name, key in (("PositionColor", "POSITION_COLOR"), ("RendertypeClouds", "RENDERTYPE_CLOUDS")):
        text = text.replace(f"GameRenderer.get{name}Shader()",
                            "net.minecraft.client.Minecraft.getInstance().getShaderManager().getProgram("
                            f"net.minecraft.client.renderer.CoreShaders.{key})")
    return text


def targets(text, minor):
    # 21.4 chooses stencil at allocation. 21.2/21.3 have depth-only texture targets.
    text = re.sub(r",\s*Minecraft.ON_OSX\)", ")", text)
    if minor < 4:
        text = re.sub(r"\s*\|\|\s*\w+\.isStencilEnabled\(\)\s*!=\s*main\.isStencilEnabled\(\)", "", text)
        text = text.replace(" && scene.isStencilEnabled() == main.isStencilEnabled()", "")
    else:
        text = re.sub(r"(new TextureTarget\(main.width,\s*main.height,\s*true)\)"
                      r"(?=;\s*if\s*\(main.isStencilEnabled)", r"\1, main.useStencil)", text)
    text = re.sub(r"\n\s*if\s*\(main.isStencilEnabled\(\)\)\s*\w+\.enableStencil\(\);", "", text)
    return text.replace(".isStencilEnabled()", ".useStencil")


def sky(text):
    # New SkyRenderer appends quads to a shared buffer. Keep the original clipper
    # and duplicate the last vertex of each triangle to stay in QUADS mode.
    text = text.replace("MeshData split(MeshData", "VertexConsumer split(VertexConsumer")
    start = text.index("        float[] quad=")
    end = text.index("        double t=Math.clamp", start)
    text = text[:start] + '''        return new CelestialQuad((quad, tint) -> emit(original, quad, line, body, tint));
    }
    private static void emit(VertexConsumer out, float[] quad, Vec3 line, int body, int tint) {
''' + text[end:]
    text = re.sub(r"        var out=Tesselator.*\n", "", text).replace("        return out.buildOrThrow();\n", "")
    text = text.replace("vertex(out,quad,poly.get(i+1),dx,dy);", "vertex(out,quad,poly.get(i+1),dx,dy);\n" * 2)
    text = text.replace("vertex(out,quad,", "vertex(out,tint,quad,")
    text = text.replace("vertex(BufferBuilder out,", "vertex(VertexConsumer out,int tint,")
    return text.replace("value(q,4,p.x,p.y));", "value(q,4,p.x,p.y)).setColor(tint);")


def adapt(path, text, minor):
    if path == "mixin/SkyMixin.java" and minor < 4:
        return (text.replace("LevelRenderer", "SkyRenderer")
                .replace('method="renderSky",index=0,at=@At(value="INVOKE",ordinal=1,',
                         'method="renderSun",index=0,at=@At(value="INVOKE",')
                .replace('method="renderSky",index=0,at=@At(value="INVOKE",ordinal=2,',
                         'method="renderMoon",index=0,at=@At(value="INVOKE",'))
    if path == "mixin/RhongoVacancyMixin.java":
        if minor >= 2:
            mesh = "getSectionMesh" if minor >= 6 else "getCompiled"
            text = text.replace("!section.getCompiled().hasNoRenderableLayers()",
                                f"section.{mesh}().hasRenderableLayers()")
            text = text.replace("boolean cancelTasks();", "void cancelTasks();")
        if minor >= 5:
            text = text.replace("section.getOrigin()", "section.getRenderOrigin()")
        if minor >= 6:
            text = text.replace("SectionRenderDispatcher dispatcher,RenderRegionCache cache", "RenderRegionCache cache")
            text = text.replace("dispatcher.rebuildSectionSync(", "net.minecraft.client.Minecraft.getInstance().levelRenderer.getSectionRenderDispatcher().rebuildSectionSync(")
        return text
    if not path.startswith("client/"):
        return text
    if path == "client/SplitSky.java" and minor >= 4:
        return sky(text)
    if path == "client/RelicText.java":
        text = text.replace("RenderTooltipEvent.Color", "RenderTooltipEvent.Texture")
        pattern = r"        event.setBackgroundStart.*?event.setBorderEnd\(.*?\);"
        text = re.sub(pattern, '''        String name = ink == HOLY ? "holy" : ink == MORGAN ? "morgan" :
                ink == EA ? "ea" : ink == BLAST ? "blast" : "vault";
        event.setTexture(CleaveTime.id(name));''', text, flags=re.S)
    if path == "client/RhongoLight.java" and minor >= 4:
        # TextureManager.preload disappeared in 1.21.4. Bind the sheet during
        # resource application, before a render frame can request it.
        start = text.index("        if (!skyRequested")
        end = text.index("    }\n\n    @SubscribeEvent public static void draw(", start)
        text = text[:start] + text[end:]
        text = text.replace("p->field=p);", "p->{ field=p; Minecraft.getInstance().getTextureManager().getTexture(SKY); });")
    if path == "client/HomeView.java" and minor >= 4:
        text = re.sub(r"    @Override public void load\(ResourceManager resources\) \{.*?\n    }\n", "", text, flags=re.S)
    if path == "client/EaCloudWeather.java":
        text = text.replace("DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL", "DefaultVertexFormat.POSITION_COLOR")
    for symbol, name in {"surface": "ea_gate", "metal": "ea_key", "shader": {
            "client/PalmEclipse.java": "palm_eclipse", "client/SwordWake.java": "sword_wake"}.get(path)}.items():
        if name and f'"{name}"' in text:
            text = text.replace(f"ShaderStateShard(()->{symbol})", f'ShaderStateShard(SpellPrograms.key("{name}", DefaultVertexFormat.POSITION_TEX_COLOR))')
    if "TextureTarget" in text:
        text = targets(text, minor)
    if "ShaderInstance" in text or "ShaderStateShard" in text:
        text = programs(text)
    text = re.sub(r'(\.setFOV\()(.+)\);', r'\1(float)(\2));', text)
    text = re.sub(r"(\.isSolidRender)\(\w+,\s*\w+\)", r"\1()", text)
    for old, new in (
        ("net.minecraft.client.ParticleStatus", "net.minecraft.server.level.ParticleStatus"),
        ("net.minecraft.util.FastColor;", "net.minecraft.util.ARGB;"), ("FastColor.ARGB32.", "ARGB."),
        ("Direction.getNearest(", "Direction.getApproximateNearest("), (".getNormal()", ".getUnitVec3i()"),
        (".getMinBuildHeight()", ".getMinY()"), (".getMaxBuildHeight()", ".getMaxY()+1"),
        (".getTimer()", ".getDeltaTracker()"), ("REWIND_ECHO.get().getLocation()", "REWIND_ECHO.get().location()"),
        ("VertexBuffer.Usage.STATIC", "com.mojang.blaze3d.buffers.BufferUsage.STATIC_WRITE"),
        ("import com.mojang.blaze3d.shaders.ProgramManager;\n", ""),
        ("ProgramManager.glUseProgram(", "com.mojang.blaze3d.platform.GlStateManager._glUseProgram("),
        ("MissingTextureAtlasSprite.getTexture()", "game.getTextureManager().getTexture(MissingTextureAtlasSprite.getLocation())"),
    ):
        text = text.replace(old, new)
    return re.sub(r'(TextureStateShard\([^\n]*?),\s*(false|true),\s*false\)',
                  lambda m: m[1] + ",net.minecraft.util.TriState." + m[2].upper() + ",false)", text)


def tooltip_sprites():
    # Since 1.21.2 the tooltip frame is a pair of nine-slice sprites.
    def chunk(kind, raw):
        return struct.pack(">I", len(raw)) + kind + raw + struct.pack(">I", zlib.crc32(kind + raw))

    def sprite(top, bottom, border):
        rows = bytearray()
        for y in range(32):
            rows.append(0)
            tint = bytes(round(a + (b - a) * y / 31) for a, b in zip(top, bottom))
            for x in range(32):
                edge = min(x, y, 31 - x, 31 - y)
                rows.extend(tint if (edge == 8 if border else edge >= 7) else bytes(4))
        return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 32, 32, 8, 6, 0, 0, 0))
                + chunk(b"IDAT", zlib.compress(rows)) + chunk(b"IEND", b""))

    metadata = b'{"gui":{"scaling":{"type":"nine_slice","width":32,"height":32,"border":10,"stretch_inner":true}}}'
    files = {}
    for name, upper, lower in (("holy", "ffe4a0", "274b93"), ("morgan", "ff92ac", "781d51"),
                               ("ea", "ffd574", "962827"), ("blast", "ff9363", "992e1a"), ("vault", "ffd36c", "714125")):
        base = f"assets/cleavetime/textures/gui/sprites/tooltip/{name}_"
        files[base + "background.png"] = sprite(bytes.fromhex("100e1bf3"), bytes.fromhex("090811f5"), False)
        files[base + "frame.png"] = sprite(bytes.fromhex(upper + "e0"), bytes.fromhex(lower + "d0"), True)
        for suffix in ("frame", "background"):
            files[base + suffix + ".png.mcmeta"] = metadata
    return files


def resource(path, data, minor):
    if path == "cleavetime.mixins.json":
        config = json.loads(data)
        config["client"].append("SpellProgramsMixin")
        return {path: json.dumps(config, indent=2).encode(), **tooltip_sprites()}
    if path.startswith("assets/cleavetime/shaders/core/"):
        if path.endswith(".json"):
            config = json.loads(data)
            for key in ("vertex", "fragment"):
                config[key] = config[key].replace(":", ":core/")
            if path.endswith("/ea_native_cloud.json"):
                config["samplers"] = []
                config["uniforms"].append(dict(name="ModelOffset", type="float", count=3, values=[0, 0, 0]))
            data = json.dumps(config, indent=2).encode()
        if path.endswith("/ea_native_cloud.fsh"):
            data = (data.replace(b"<fog.glsl>", b"<minecraft:fog.glsl>")
                    .replace(b"uniform sampler2D Sampler0;", b"").replace(b"in vec2 texCoord0;", b"")
                    .replace(b"texture(Sampler0, texCoord0) * vertexColor * ColorModulator", b"vertexColor"))
    return {path: data}
