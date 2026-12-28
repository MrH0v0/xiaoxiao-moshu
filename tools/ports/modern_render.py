"""Client adapters for the GPU abstraction introduced in 1.21.5."""
import json
import re


def material(match):
    desc = match[0]
    key = re.search(r'SpellPrograms.key\("(\w+)"', desc)
    texture = re.search(r'TextureStateShard\(CleaveTime.id\("([^"]+)"', desc)
    program = key[1] if key else "textured" if texture else "flat"
    args = [f'"{program}"', f'"{texture[1]}"' if texture else 'null']
    args += [str(flag).lower() for flag in ("TRANSLUCENT_TRANSPARENCY" in desc, "LIGHTNING_TRANSPARENCY" in desc,
                                            "NO_CULL" not in desc, "COLOR_WRITE" not in desc, "WEATHER_TARGET" in desc)]
    sort = "true" if re.search(r"false,\s*true,\s*RenderType.CompositeState", desc) else "false"
    return (f'new SpellBatch("{match[1]}", DefaultVertexFormat.{match[2]}, {match[3]}, {sort},\n'
            f'            new SpellBatch.Material({", ".join(args)}));')


def buffers(path, text):
    text = re.sub(r'RenderType\.create\("(\w+)",\s*DefaultVertexFormat\.(\w+),\s*'
                  r'VertexFormat.Mode.QUADS,\s*(\w+),.*?\.createCompositeState\(false\)\);', material, text, flags=re.S)
    text = text.replace('import net.minecraft.client.renderer.RenderStateShard;\n', '')
    text = re.sub(r'import (?:net.minecraft.client.renderer.CompiledShaderProgram|'
                  r'com.mojang.blaze3d.vertex.(?:BufferUploader|VertexBuffer));\n', '', text)
    text = text.replace('CompiledShaderProgram', 'SpellProgram')
    text = text.replace('.safeGetUniform(', '.getUniform(')
    text = text.replace('RegisterShadersEvent', 'AddClientReloadListenersEvent')
    text = text.replace('net.minecraft.client.Minecraft.getInstance().getShaderManager().getProgram('
                        'net.minecraft.client.renderer.CoreShaders.POSITION_COLOR)', 'SpellPrograms.get("flat")')
    text = text.replace('com.mojang.blaze3d.platform.GlStateManager', 'com.mojang.blaze3d.opengl.GlStateManager')
    text = text.replace("GlStateManager._glDeleteVertexArrays(", "org.lwjgl.opengl.GL30.glDeleteVertexArrays(")
    text = text.replace("GlStateManager._clearColor(", "GL11.glClearColor(").replace("GlStateManager._clearDepth(", "GL11.glClearDepth(")
    text = text.replace("RenderSystem.blendEquation(", "org.lwjgl.opengl.GL14.glBlendEquation(")
    text = re.sub(r'RenderSystem\.(enableDepthTest|disableDepthTest|enableBlend|disableBlend|blendFuncSeparate|'
                  r'depthFunc|depthMask|enableCull|disableCull|activeTexture|bindTexture|viewport)\(',
                  r'com.mojang.blaze3d.opengl.GlStateManager._\1(', text)
    text = text.replace("RenderSystem.", "SpellGL.")
    text = text.replace("new TextureTarget(", 'new TextureTarget("cleavetime", ')
    text = text.replace(".setFilterMode(GL11.GL_LINEAR)", ".setFilterMode(com.mojang.blaze3d.textures.FilterMode.LINEAR)")
    text = re.sub(r'(\w+|game.getMainRenderTarget\(\)|chain.output\(\))\.frameBufferId', r'SpellGL.fbo(\1)', text)
    text = re.sub(r'(\w+|\(layer == null \? main : layer\))\.get(Color|Depth)TextureId\(\)',
                  r'SpellGL.id(\1.get\2Texture())', text)
    text = re.sub(r'(\w+)\.bindWrite\(', r'SpellGL.bind(\1, ', text)
    text = re.sub(r'((?:Minecraft.getInstance\(\)|game).getTextureManager\(\).getTexture\(\w+\)|currents).getId\(\)',
                  r'SpellGL.id(\1.getTexture())', text)
    # The new mesh wrapper binds only within its draw or upload call and restores the VAO.
    text = re.sub(r'(?:VertexBuffer\.unbind|BufferUploader\.invalidate)\(\);', '', text)
    text = re.sub(r'else (?:grid|quad)\.bind\(\);', '', text)
    text = re.sub(r'\b(?:vb|buffer|grid|mesh|quad|clipQuad)\.bind\(\);', '', text)
    text = text.replace("new VertexBuffer(com.mojang.blaze3d.buffers.BufferUsage.STATIC_WRITE)", "new SpellMesh()")
    text = re.sub(r'\bVertexBuffer\b', 'SpellMesh', text).replace("BufferUploader.", "SpellGL.")
    text = re.sub(r'try \{ ([^\n{}]+) \}\s*finally \{ *\}', r'\1', text)
    if path == "client/FullscreenPass.java":
        text = text.replace(" throws ShaderManager.CompilationException", "")
        text = text[:text.index("        var id =")] + '        shader = SpellPrograms.get(name);\n' + text[text.index("        textures ="):]
        text = text.replace("import net.minecraft.client.renderer.ShaderProgram;\n", "")
    if path == "client/HomeView.java":
        text = text.replace('extends AbstractTexture', '')
        text = text.replace("var image=new HomeView();",
                            'var image=new net.minecraft.client.renderer.texture.DynamicTexture("cleavetime/home",size,size,false);')
        text = text.replace('image.bind();', 'GlStateManager._bindTexture(SpellGL.id(image.getTexture()));')
        text = text.replace('GL11.glCopyTexImage2D(GL11.GL_TEXTURE_2D,0,GL11.GL_RGB8,',
                            'GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D,0,0,0,').replace('size,size,0);', 'size,size);')
    return text


def cloud_uniforms(text):
    text = text.replace("shade, cloudMaterial;", "shade;")
    text = re.sub(r'^\s*SpellPrograms.register\(event, "ea_native_cloud".*\n', '\n', text, flags=re.M)
    a = text.index("    public static SpellProgram nativeMaterial")
    b = text.index("    // Draw into the main", a)
    return text[:a] + '''    public static void bindClouds(int program) {
        int active = GL20.glGetUniformLocation(program, "cleavetimeCount");
        if (active < 0) return;
        var game = Minecraft.getInstance();
        int n = game.level == world && shade != null ? cloudCount : 0;
        GL20.glUniform1i(active, n);
        if (n == 0) return;
        var size = game.getMainRenderTarget();
        GL20.glUniform2f(GL20.glGetUniformLocation(program, "cleavetimeViewport"), size.width, size.height);
        GL20.glUniformMatrix4fv(GL20.glGetUniformLocation(program, "cleavetimeInverse"), false, clipToWorld.get(new float[16]));
        GL20.glUniformMatrix4fv(GL20.glGetUniformLocation(program, "cleavetimeClouds"), false, centers);
    }

'''.replace("GL20.", "org.lwjgl.opengl.GL20.") + text[b:]


def adapt(path, text, minor):
    if minor < 5 or not path.startswith("client/"):
        return text
    text = buffers(path, text)
    if path == "client/AbyssFoldEffects.java":
        light = "Minecraft.getInstance().gameRenderer.lightTexture()"
        read = f"{light}.getTextureView().texture()" if minor >= 6 else "RenderSystem.getShaderTexture(2)"
        text = text.replace(light + ".turnOnLightLayer();",
                            (light + ".turnOnLightLayer();\n        " if minor == 5 else "") +
                            f"SpellGL.setShaderTexture(2, SpellGL.id({read}));")
    if path == "client/EaCloudWeather.java":
        text = cloud_uniforms(text)
    if path == "client/FoldRoads.java":
        text = re.sub(r' +var data = model\.getModelData\(.*\n', '\n', text)
        text = text.replace("            for (var pos : blocks) {",
                            "            var parts = new ArrayList<net.minecraft.client.renderer.block.model.BlockModelPart>();\n"
                            "            for (var pos : blocks) {")
        start = text.index('                for (var layer : model.getRenderTypes(')
        # The road shader writes opaque depth. Preserve the old per-layer exclusion
        # of translucent geometry even when a single model contains several layers.
        reject = ("layer != RenderType.solid() && layer != RenderType.cutout() && "
                  "layer != RenderType.cutoutMipped() && layer != RenderType.tripwire()" if minor == 5 else
                  "layer == net.minecraft.client.renderer.chunk.ChunkSectionLayer.TRANSLUCENT")
        text = text[:start] + f'''                parts.clear();
                model.collectParts(level,pos,state,random,parts);
                parts.removeIf(part -> {{
                    var layer = part.getRenderType(state);
                    return {reject};
                }});
                if (!parts.isEmpty()) renderer.renderBatched(state,pos,level,poses,builder,true,parts);
''' + text[text.index("                poses.popPose();", start):]
    if path == "client/RewindReflection.java":
        text = text.replace("import net.neoforged.neoforge.client.model.data.ModelData;\n", "")
        text = re.sub(r'for \(var layer : baked.getRenderTypes.*\n +renderer.renderBatched\(.*?;',
                      'renderer.renderBatched(state,p,level,poses,builder,false,baked.collectParts(level,p,state,random));', text)
    if path == "client/SwordBed.java":
        text = text.replace(".getParticleIcon()", ".particleIcon()")
    if path == "client/RelicText.java":
        text = text.replace('stack.has(DataComponents.HIDE_ADDITIONAL_TOOLTIP)',
                            'stack.getOrDefault(DataComponents.TOOLTIP_DISPLAY, net.minecraft.world.item.component.TooltipDisplay.DEFAULT).hideTooltip()')
    return text


def resource(path, data, minor):
    if minor >= 5 and path == "cleavetime.mixins.json":
        cfg = json.loads(data)
        cfg["client"].remove("SpellProgramsMixin")
        cfg["client"].append("CloudDrawMixin")
        if minor >= 6:
            cfg["client"].append("ProjectionMixin")
        if minor >= 9:
            cfg["client"].append("FrustumMixin")
        if minor >= 11:
            cfg["client"].append("SpellBatchMixin")
        data = json.dumps(cfg, indent=2).encode()
    return {path: data}


def level_events(text, minor):
    def stage(match):
        event, operator, key = match.groups()
        stage_class = key.title().replace("_", "").replace("AfterCutoutBlocks", "AfterOpaqueBlocks")
        if minor >= 9 and stage_class == "AfterBlockEntities":
            stage_class = "AfterEntities"
        op = "!" if operator == "!=" else ""
        return f"{op}({event} instanceof RenderLevelStageEvent.{stage_class})"

    text = re.sub(r'\b(\w+)\.getStage\(\)\s*([!=]=)\s*RenderLevelStageEvent\.Stage\.(AFTER_\w+)', stage, text)
    # NeoForge only accepts concrete stage types on its event bus. Multi-pass handlers
    # receive each of their original stages at the same priority.
    def listeners(match):
        indent, annotation, method, signature, body = match.groups()
        stages = sorted(set(re.findall(r'instanceof RenderLevelStageEvent\.(After\w+)', body)))
        if not stages:
            raise ValueError(f"Missing render stage for {method}")
        return ''.join(f'{indent}{annotation} public static void {method}{s}(RenderLevelStageEvent.{s} event)'
                       f' {{ {method}(event); }}\n' for s in stages) + indent + 'public static void ' + method + signature + body

    text = re.sub(r'^( +)(@SubscribeEvent(?:\([^\n]*?\))?)\s+public static void (\w+)'
                  r'(\(RenderLevelStageEvent \w+\)\s*\{)(.*?^\1\})', listeners, text, flags=re.M | re.S)
    text = re.sub(r'\b(?:e|event)\.getProjectionMatrix\(\)', "SpellGL.getProjectionMatrix()", text)
    if minor >= 9:
        game = "net.minecraft.client.Minecraft.getInstance()"
        text = re.sub(r'\b(?:e|event)\.getPartialTick\(\)(?=\.getGameTimeDeltaPartialTick)', game + ".getDeltaTracker()", text)
        text = re.sub(r'\b(?:e|event)\.getCamera\(\)', game + ".gameRenderer.getMainCamera()", text)
        text = re.sub(r'\b(?:e|event)\.getFrustum\(\)', "SpellGL.frustum", text)
    return text


def modern_client(path, text, minor):
    text = re.sub(r',\s*bus\s*=\s*EventBusSubscriber\.Bus\.MOD', '', text)
    # GuiGraphics no longer supplies an opaque alpha channel for 24-bit text.
    # Keep the RGB palette intact for styled components and translucent backplates.
    labels = {
        "client/RelicText.java": ("gui.drawCenteredString(font, line, x, y, color)", "color"),
        "client/SpellWheelScreen.java": ("g.drawCenteredString(font,message,x,y,color)", "color"),
        "client/StaffControls.java": ("gui.drawString(game.font,label,x+12,y,tint)", "tint"),
    }
    if path in labels:
        call, rgb = labels[path]
        if text.count(call) != 1:
            raise ValueError(f"Expected one RGB text draw in {path}")
        text = text.replace(call, call.replace(rgb, "0xff000000 | " + rgb))
    if minor >= 7:
        text = text.replace('PacketDistributor.sendToServer(', 'net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(')
    if 'RenderLevelStageEvent' in text:
        text = level_events(text, minor)
    if minor < 11:
        text = text.replace('.effects().getCloudHeight()', '.dimensionType().cloudHeight().map(Integer::floatValue).orElse(Float.NaN)')
    if path == "client/SpellGL.java":
        text = text.replace("return RenderSystem.getProjectionMatrix();", "return projection;")
        if minor >= 7:
            # NeoForge can expose validation wrappers in development. Keep using
            # its device for resource ownership, resolving native handles only for GL.
            text = text.replace("import com.mojang.blaze3d.opengl.GlDevice;", """import com.mojang.blaze3d.opengl.GlDevice;
import net.neoforged.neoforge.client.blaze3d.validation.ValidationGpuDevice;
import net.neoforged.neoforge.client.blaze3d.validation.ValidationGpuTexture;""")
            start = text.index("    static int id(")
            text = text[:start] + """    private static GlTexture gl(GpuTexture texture) {
        return (GlTexture)(texture instanceof ValidationGpuTexture wrapper ? wrapper.getRealTexture() : texture);
    }
    static int id(GpuTexture texture) { return texture == null ? 0 : gl(texture).glId(); }
    static int fbo(RenderTarget target) {
        var device = RenderSystem.getDevice();
        var backend = (GlDevice)(device instanceof ValidationGpuDevice wrapper ? wrapper.getRealDevice() : device);
        return gl(target.getColorTexture()).getFbo(backend.directStateAccess(), gl(target.getDepthTexture()));
    }
""" + text[text.index("    static void bind("):]
    if path == "client/SpellBatch.java" and minor < 11:
        text = re.sub(r'^    @Override public RenderTarget getRenderTarget.*\n', '', text, flags=re.M)
        if minor >= 9:
            text = text.replace("getRenderPipeline()", "pipeline()")
        else:
            text = re.sub(r'^    @Override public RenderPipeline getRenderPipeline.*\n', '', text, flags=re.M)
    if minor >= 9:
        if path == "client/SpellGL.java":
            text = text.replace("private static SpellProgram shader;",
                                "private static SpellProgram shader;\n    public static net.minecraft.client.renderer.culling.Frustum frustum;")
        text = text.replace('GlStateManager._getActiveTexture()', 'org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL13.GL_ACTIVE_TEXTURE)')
        text = text.replace('target.viewWidth', 'target.width').replace('target.viewHeight', 'target.height')
        text = re.sub(r'\b(display|w)\.getWindow\(\)', r'\1.handle()', text)
        text = text.replace('withFont(LETTERS)', 'withFont(new net.minecraft.network.chat.FontDescription.Resource(LETTERS))')
    return text


def render_setup(text):
    # 1.21.11 no longer exposes a RenderType constructor. Tag only our render types
    # by identity so vanilla and other mods keep the normal draw path.
    return text[:text.index("final class SpellBatch")] + """public final class SpellBatch {
    private static final java.util.Map<RenderType, Material> materials = new java.util.IdentityHashMap<>();

    static RenderType create(String name, VertexFormat format, int size, boolean sort, Material material) {
        RenderPipeline pipeline = format == com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX_COLOR
                ? RenderPipelines.GUI_TEXTURED : RenderPipelines.DEBUG_QUADS;
        if (pipeline.getVertexFormat() != format) throw new IllegalArgumentException(name);
        var builder = net.minecraft.client.renderer.rendertype.RenderSetup.builder(pipeline).bufferSize(size);
        if (sort) builder.sortOnUpload();
        var type = RenderType.create(name, builder.createRenderSetup());
        materials.put(type, material);
        return type;
    }

    public static boolean drawSpell(RenderType type, MeshData mesh) {
        Material material = materials.get(type);
        if (material == null) return false;
        material.draw(mesh);
        return true;
    }

""" + text[text.index("    record Material"):]


def defer_buffers(text):
    # 1.21.11 discovers subscribers on a loader worker before the render thread
    # starts. ByteBufferBuilder initializes LWJGL, so allocate on first draw.
    field = re.compile(r'^    private static final MultiBufferSource\.BufferSource (\w+)'
                       r'\s*=\s*MultiBufferSource\.immediate\(new ByteBufferBuilder\(.+\)\);\n', re.M)
    buffers = list(field.finditer(text))
    if not buffers:
        return text
    text = field.sub('', text)
    for match in buffers:
        text = re.sub(r'\b' + match[1] + r'\b', 'DrawBuffers.' + match[1], text)
    holder = "    private static final class DrawBuffers {\n"
    for match in buffers:
        holder += "    " + match[0]
    return text[:text.rindex('}')] + '\n' + holder + '    }\n}\n'


def last_release(path, text):
    text = text.replace("ResourceLocation", "Identifier")
    text = text.replace("net.minecraft.Util", "net.minecraft.util.Util")
    text = text.replace("animal.IronGolem", "animal.golem.IronGolem")
    text = text.replace("vehicle.AbstractMinecart", "vehicle.minecart.AbstractMinecart")
    text = text.replace("net.minecraft.client.renderer.RenderType", "net.minecraft.client.renderer.rendertype.RenderType")
    if path == "mixin/WardCameraMixin.java":
        text = text.replace("getPosition()", "position()").replace("getYRot()", "yRot()").replace("getXRot()", "xRot()")
    if path == "mixin/EaCloudMaterialMixin.java":
        text = text.replace('java.util.function.BiFunction', 'com.mojang.blaze3d.shaders.ShaderSource')
        text = text.replace('Ljava/util/function/BiFunction;apply(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;',
                            'Lcom/mojang/blaze3d/shaders/ShaderSource;get(Lnet/minecraft/resources/Identifier;'
                            'Lcom/mojang/blaze3d/shaders/ShaderType;)Ljava/lang/String;')
        text = text.replace('Object cleavetime$clouds(BiFunction<?, ?, ?> provider, Object id, Object type, Operation<Object>',
                            'String cleavetime$clouds(ShaderSource provider, Identifier id, ShaderType type, Operation<String>')
        text = text.replace('Object original =', 'String source =').replace('!(original instanceof String source)', 'source == null')
        text = text.replace('return original;', 'return source;')
    if not path.startswith("client/"):
        return text
    text = defer_buffers(text)
    if path == "client/SpellBatch.java":
        return render_setup(text)
    text = text.replace('new SpellBatch(', 'SpellBatch.create(')
    text = text.replace('RenderType.solid()', 'RenderType.solidMovingBlock()')
    text = re.sub(r'\bRenderType\.(?=\w+\()', 'net.minecraft.client.renderer.rendertype.RenderTypes.', text)
    for old, new in [('getPosition', 'position'), ('getLookVector', 'forwardVector'), ('getLeftVector', 'leftVector'),
                     ('getUpVector', 'upVector'), ('getEntity', 'entity'), ('getXRot', 'xRot'), ('getYRot', 'yRot')]:
        text = re.sub(r'\b(camera|cam|casterCamera|getMainCamera\(\))\.' + old + r'\(\)', r'\1.' + new + '()', text)
    text = text.replace("ARGB.lerp(", "ARGB.srgbLerp(")
    text = text.replace("new Vec3(look.x,look.y,look.z)", "new Vec3(look)")
    if path in ('client/ClockVoice.java', 'client/TemporalAudio.java'):
        text = text.replace('.getLocation()', '.getIdentifier()')
    if path in ('client/SliceCapture.java', 'client/CelestialQuad.java'):
        text = re.sub(r'^([ ]+)((?:@Override )?public VertexConsumer setNormal)',
                      r'\1public VertexConsumer setLineWidth(float width) { return this; }\n'
                      r'\1public VertexConsumer setColor(int c) { return setColor(c >> 16 & 255, c >> 8 & 255, c & 255, c >>> 24); }\n\1\2',
                      text, flags=re.M)
    env = 'net.minecraft.world.attribute.EnvironmentAttributes.'
    text = text.replace('world.effects().getCloudHeight()', f'world.environmentAttributes().getValue({env}CLOUD_HEIGHT, center)')
    text = text.replace('level.effects().getCloudHeight()', f'level.environmentAttributes().getValue({env}CLOUD_HEIGHT, actor.position())')
    text = text.replace('level.getTimeOfDay(partial) * 2 * Math.PI',
                        f'Math.toRadians(Minecraft.getInstance().gameRenderer.getMainCamera().attributeProbe().getValue({env}SUN_ANGLE, partial))')
    text = re.sub(r'(\w+)\.setFilterMode\(com.mojang.blaze3d.textures.FilterMode.LINEAR\);',
                  r'SpellGL.filter(\1.getColorTexture(), org.lwjgl.opengl.GL11.GL_LINEAR);', text)
    text = text.replace('image.setFilter(false,false);', 'SpellGL.filter(image.getTexture(), GL11.GL_NEAREST);')
    if path == 'client/SpellGL.java':
        text = text[:text.rindex('}')] + """
    static void filter(GpuTexture target, int mode) {
        int last = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GlStateManager._bindTexture(id(target));
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, mode);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, mode);
        GlStateManager._bindTexture(last);
    }
}
"""
    return text


def finalize(sources, resources, minor):
    if minor < 5:
        return
    # Shader reloads are now explicit client resource listeners.
    del sources["mixin/SpellProgramsMixin.java"]
    if minor >= 6:
        audio = "mixin/ClockSoundEngineMixin.java"
        sources[audio] = sources[audio].replace('method="pause"', 'method="pauseAllExcept"')
        for name, text in sources.items():
            if name.startswith("client/"):
                sources[name] = modern_client(name, text, minor)
    if minor >= 11:
        for name in sources:
            sources[name] = last_release(name, sources[name])
