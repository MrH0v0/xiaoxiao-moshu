"""Model, entity submission, and input changes after the 1.21.4 port."""
import re


def _replace(text, old, new):
    if text.count(old) != 1:
        raise ValueError(f"Expected one occurrence of {old!r}")
    return text.replace(old, new)


def _vault(text, minor):
    text = _replace(text, "import net.minecraft.client.resources.model.BakedModel;", """import net.minecraft.client.resources.model.ModelDebugName;
import net.minecraft.client.resources.model.QuadCollection;
import net.minecraft.client.resources.model.UnbakedGeometry;
import net.minecraft.resources.ResourceLocation;""")
    text = _replace(text, "import net.minecraft.client.resources.model.SimpleBakedModel;\n", "")
    start = text.index("    @Override\n    public void resolveDependencies")
    end = text.index("        var quad =", start)
    text = text[:start] + """    @Override public ResourceLocation parent() { return base.parent(); }
    @Override public TextureSlots.Data textureSlots() { return base.textureSlots(); }
    @Override public ItemTransforms transforms() { return base.transforms(); }
    @Override public GuiLight guiLight() { return base.guiLight(); }
    @Override public Boolean ambientOcclusion() { return base.ambientOcclusion(); }
    @Override public UnbakedGeometry geometry() { return this::bake; }

    private QuadCollection bake(TextureSlots slots, ModelBaker baker, ModelState state, ModelDebugName name) {
        var model = new QuadCollection.Builder();
        var white = baker.sprites().resolveSlot(slots, "metal", name);
""" + text[end:]
    if minor >= 11:
        # bakeQuad resets the sprite to the unit atlas after every face.
        text = _replace(text, "        quad.setSprite(white);\n", "")
        text = _replace(text, "            quad.setDirection(",
                        "            quad.setSprite(white);\n            quad.setDirection(")
        text = text.replace("ARGB.lerp(", "ARGB.srgbLerp(")
    return text


def _carry(text):
    text = _replace(text, """        var diamond = new net.minecraft.client.renderer.item.ItemStackRenderState();
        game.getItemModelResolver().updateForLiving(diamond, Items.DIAMOND_SWORD.getDefaultInstance(), context, left, game.player);
        diamond.transform().apply(left, pose);""", """        // Capture the resource pack's actual display transform as the item model sets it.
        var diamond = new net.minecraft.client.renderer.item.ItemStackRenderState() {
            net.minecraft.client.renderer.block.model.ItemTransform transform;
            @Override public LayerRenderState newLayer() {
                return new LayerRenderState() {
                    @Override public void setTransform(net.minecraft.client.renderer.block.model.ItemTransform value) {
                        if (transform == null) transform = value;
                    }
                };
            }
        };
        game.getItemModelResolver().updateForLiving(diamond, Items.DIAMOND_SWORD.getDefaultInstance(), context, game.player);
        if (diamond.transform != null) diamond.transform.apply(left, pose.last());""")
    return text


def _structure(text, minor):
    text = _replace(text, "LevelRenderer.getLightColor(chestLevel, state, position)",
                    "LevelRenderer.getLightColor(LevelRenderer.BrightnessGetter.DEFAULT, chestLevel, state, position)")
    if minor < 9:
        return _replace(text, "renderer.render(model, 0, poses, buffers, blockLight, OverlayTexture.NO_OVERLAY);",
                        "renderer.render(model, 0, poses, buffers, blockLight, OverlayTexture.NO_OVERLAY, game.gameRenderer.getMainCamera().getPosition());")
    text = _replace(text, "public void render(State structure, PoseStack poses, MultiBufferSource buffers, int light)",
                    """public void submit(State structure, PoseStack poses, net.minecraft.client.renderer.SubmitNodeCollector nodes,
                       net.minecraft.client.renderer.state.CameraRenderState camera)""")
    text = _replace(text, "        var blocks = game.getBlockRenderer();\n", "")
    text = _replace(text, """                var renderer = game.getBlockEntityRenderDispatcher().getRenderer(model);
                if (renderer != null)
                    renderer.render(model, 0, poses, buffers, blockLight, OverlayTexture.NO_OVERLAY);""",
                    """                var dispatcher = game.getBlockEntityRenderDispatcher();
                var chestState = dispatcher.tryExtractRenderState(model, 0, null);
                if (chestState != null) {
                    chestState.lightCoords = blockLight;
                    dispatcher.submit(chestState, poses, nodes, camera);
                }""")
    text = _replace(text, "blocks.renderSingleBlock(state, poses, buffers, blockLight, OverlayTexture.NO_OVERLAY);",
                    "nodes.submitBlock(poses, state, blockLight, OverlayTexture.NO_OVERLAY, 0);")
    return _replace(text, "super.render(structure, poses, buffers, light);", "super.submit(structure, poses, nodes, camera);")


def _gui(text, path, minor):
    text = text.replace("net.minecraft.client.renderer.RenderType::guiTextured", "net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED")
    text = text.replace("RenderType::guiTextured", "net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED")
    if path == "client/StaffControls.java":
        text = text.replace("getNarrator().say(", "getNarrator().saySystemNow(")
        text = _replace(text, """            var type=SlashInscription.Texture.TYPE;
            gui.drawSpecial(buffers -> SlashInscription.hud(points,width,height,
                    SlashInscription.textured(buffers.getBuffer(type),gui.pose().last().pose())));
            gui.flush();""", """            SlashInscription.hud(points,width,height,SlashInscription.screen(gui));""")
        text = _replace(text, "pose.translate(a.x(), a.y(), 0);", "pose.translate((float)a.x(), (float)a.y());")
        text = _replace(text, "pose.mulPose(Axis.ZP.rotation((float)Math.atan2(b.y()-a.y(), b.x()-a.x())));",
                        "pose.rotate((float)Math.atan2(b.y()-a.y(), b.x()-a.x()));")
        text = text.replace("pose.pushPose();", "pose.pushMatrix();").replace("pose.popPose();", "pose.popMatrix();")
    if path == "client/SpellWheelScreen.java":
        text = text.replace("p.pushPose()", "p.pushMatrix()").replace("p.popPose()", "p.popMatrix()")
        text = re.sub(r"p\.(translate|scale)\(([^;]+),[01]\);", r"p.\1(\2);", text)
        text = text.replace("p.mulPose(Axis.ZP.rotationDegrees((float)degrees));", "p.rotate((float)Math.toRadians(degrees));")
        text = text.replace("p.mulPose(Axis.ZP.rotation((float)(wheel.phase+wheel.direction*t*2*Math.PI*1.8/wheel.teeth)));",
                            "p.rotate((float)(wheel.phase+wheel.direction*t*2*Math.PI*1.8/wheel.teeth));")
    if path == "client/SlashInscription.java":
        sampler = ", texture.getSampler()" if minor >= 11 else ""
        text = _replace(text, "    static Sink textured(VertexConsumer out, Matrix4f pose) {", """    static Sink screen(net.minecraft.client.gui.GuiGraphics gui) {
        var texture = net.minecraft.client.Minecraft.getInstance().getTextureManager()
                .getTexture(CleaveTime.id("textures/effect/slash_marks.png"));
        var setup = net.minecraft.client.gui.render.TextureSetup.singleTexture(texture.getTextureView()""" + sampler + """);
        return (key, tl, tr, br, bl, color) -> {
            var mark = SlashMarks.get(key);
            gui.submitGuiElementRenderState(new net.minecraft.client.gui.render.state.GuiElementRenderState() {
                public net.minecraft.client.gui.render.TextureSetup textureSetup() { return setup; }
                public com.mojang.blaze3d.pipeline.RenderPipeline pipeline() {
                    return net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED;
                }
                public net.minecraft.client.gui.navigation.ScreenRectangle scissorArea() { return null; }
                public net.minecraft.client.gui.navigation.ScreenRectangle bounds() {
                    int x = (int)Math.floor(Math.min(Math.min(tl.x,tr.x),Math.min(br.x,bl.x)));
                    int y = (int)Math.floor(Math.min(Math.min(tl.y,tr.y),Math.min(br.y,bl.y)));
                    int right = (int)Math.ceil(Math.max(Math.max(tl.x,tr.x),Math.max(br.x,bl.x)));
                    int bottom = (int)Math.ceil(Math.max(Math.max(tl.y,tr.y),Math.max(br.y,bl.y)));
                    return new net.minecraft.client.gui.navigation.ScreenRectangle(x,y,right-x,bottom-y);
                }
                public void buildVertices(VertexConsumer out) {
                    out.addVertex((float)tl.x,(float)tl.y,0).setUv(mark.u0(),mark.v0()).setColor(color);
                    out.addVertex((float)bl.x,(float)bl.y,0).setUv(mark.u0(),mark.v1()).setColor(color);
                    out.addVertex((float)br.x,(float)br.y,0).setUv(mark.u1(),mark.v1()).setColor(color);
                    out.addVertex((float)tr.x,(float)tr.y,0).setUv(mark.u1(),mark.v0()).setColor(color);
                }
            });
        };
    }

    static Sink textured(VertexConsumer out, Matrix4f pose) {""")
    if minor >= 9 and path == "client/FoldControls.java":
        text = text.replace("KeyMapping.CATEGORY_GAMEPLAY", "KeyMapping.Category.GAMEPLAY")
    if minor >= 9 and path in ("client/StaffControls.java", "client/SpellWheelScreen.java"):
        text = re.sub(r"(keyPressed|keyReleased)\(int key, ?int scan, ?int mods\)", r"\1(net.minecraft.client.input.KeyEvent event)", text)
        text = re.sub(r"(keyPressed|keyReleased)\(key, ?scan, ?mods\)", r"\1(event)", text)
        text = text.replace(".matches(key, scan)", ".matches(event)")
        text = text.replace("key==GLFW.GLFW_KEY_TAB", "event.key()==GLFW.GLFW_KEY_TAB")
        text = text.replace("key!=GLFW.GLFW_KEY_TAB", "event.key()!=GLFW.GLFW_KEY_TAB")
        if minor >= 11:
            text = text.replace("resize(Minecraft game, int w, int h)", "resize(int w, int h)")
        text = re.sub(r"mouseReleased\(double x, ?double y, ?int button\)", "mouseReleased(net.minecraft.client.input.MouseButtonEvent event)", text)
        text = text.replace("mouseClicked(double x,double y,int button)", "mouseClicked(net.minecraft.client.input.MouseButtonEvent event,boolean doubleClick)")
        text = text.replace("if (button==GLFW.", "if (event.button()==GLFW.").replace("if (button != GLFW.", "if (event.button() != GLFW.")
        text = text.replace("point(x,y,false); commit();", "point(event.x(),event.y(),false); commit();")
        text = text.replace("sample(x,y);\n            var points", "sample(event.x(),event.y());\n            var points")
        for key, name in [("Control", "CONTROL"), ("Shift", "SHIFT")]:
            text = text.replace(f"has{key}Down()", f"modifier(GLFW.GLFW_KEY_LEFT_{name},GLFW.GLFW_KEY_RIGHT_{name})")
        if path == "client/SpellWheelScreen.java":
            text = _replace(text, "    private boolean sky()", """    private boolean modifier(int left, int right) {
        var window = minecraft.getWindow();
        return com.mojang.blaze3d.platform.InputConstants.isKeyDown(window,left)
                || com.mojang.blaze3d.platform.InputConstants.isKeyDown(window,right);
    }
    private boolean sky()""")
    return text


def _sky(text, minor):
    if minor < 9:
        return text
    # The static GPU buffers use a unit quad. Rebuild only the active cut,
    # preserving the original winding and texture coordinates for each body.
    if minor >= 11:
        textures = """    @Shadow @org.spongepowered.asm.mixin.Final
    private net.minecraft.client.renderer.texture.TextureAtlas celestialsAtlas;"""
        phase = "net.minecraft.world.level.MoonPhase"
        sun = """        var sprite = celestialsAtlas.getSprite(net.minecraft.resources.ResourceLocation.withDefaultNamespace("sun"));
        cleavetime$draw(poses, alpha, 0, celestialsAtlas, 100, 30, new float[]{
                -1,0,-1,sprite.getU0(),sprite.getV0(), 1,0,-1,sprite.getU1(),sprite.getV0(),
                 1,0, 1,sprite.getU1(),sprite.getV1(),-1,0, 1,sprite.getU0(),sprite.getV1()});"""
        moon = """        var sprite = celestialsAtlas.getSprite(net.minecraft.resources.ResourceLocation.withDefaultNamespace(
                "moon/" + phase.getSerializedName()));
        cleavetime$draw(poses, alpha, 1, celestialsAtlas, 100, 20, new float[]{
                -1,0,-1,sprite.getU1(),sprite.getV1(), 1,0,-1,sprite.getU0(),sprite.getV1(),
                 1,0, 1,sprite.getU0(),sprite.getV0(),-1,0, 1,sprite.getU1(),sprite.getV0()});"""
        sampler = 'pass.bindTexture("Sampler0", texture.getTextureView(), texture.getSampler());'
        uniform = ""
    else:
        textures = """    @Shadow private AbstractTexture sunTexture;
    @Shadow private AbstractTexture moonTexture;"""
        phase = "int"
        sun = """        if (sunTexture == null) return;
        cleavetime$draw(poses, alpha, 0, sunTexture, 100, 30, new float[]{
                -1,0,-1,0,0, 1,0,-1,1,0, 1,0,1,1,1, -1,0,1,0,1});"""
        moon = """        if (moonTexture == null) return;
        int tile = phase & 7;
        float u0 = (tile % 4) / 4f, v0 = (tile / 4) / 2f;
        float u1 = u0 + .25f, v1 = v0 + .5f;
        cleavetime$draw(poses, alpha, 1, moonTexture, -100, 20, new float[]{
                -1,0,1,u1,v1, 1,0,1,u0,v1, 1,0,-1,u0,v0, -1,0,-1,u1,v0});"""
        sampler = 'pass.bindSampler("Sampler0", texture.getTextureView());'
        uniform = ", 0"
    return text[:text.index("import ")] + f"""import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import dev.cleavetime.client.SplitSky;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SkyRenderer.class)
abstract class SkyMixin {{
{textures}

    @Inject(method = "renderSun", at = @At("HEAD"), cancellable = true)
    private void cleavetime$sun(float alpha, PoseStack poses, CallbackInfo ci) {{
        if (!SplitSky.active(0)) return;
{sun}
        ci.cancel();
    }}

    @Inject(method = "renderMoon", at = @At("HEAD"), cancellable = true)
    private void cleavetime$moon({phase} phase, float alpha, PoseStack poses, CallbackInfo ci) {{
        if (!SplitSky.active(1)) return;
{moon}
        ci.cancel();
    }}

    @Unique
    private static void cleavetime$draw(PoseStack poses, float alpha, int body, AbstractTexture texture,
                                       float height, float size, float[] quad) {{
        var model = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(poses.last().pose())
                .translate(0, height, 0).scale(size, 1, size);
        var transforms = RenderSystem.getDynamicUniforms().writeTransform(model,
                new Vector4f(1, 1, 1, alpha), new Vector3f(), new Matrix4f(){uniform});
        var target = Minecraft.getInstance().getMainRenderTarget();
        var device = RenderSystem.getDevice();
        var indices = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
        try (var bytes = new ByteBufferBuilder(24 * DefaultVertexFormat.POSITION_TEX.getVertexSize())) {{
            var builder = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            SplitSky.emitCut(builder, quad, body);
            try (var mesh = builder.buildOrThrow();
                 var vertices = device.createBuffer(() -> "Cleavetime celestial cut", GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer());
                 var pass = device.createCommandEncoder().createRenderPass(() -> "Cleavetime celestial cut",
                         target.getColorTextureView(), OptionalInt.empty(), target.getDepthTextureView(), OptionalDouble.empty())) {{
                int count = mesh.drawState().indexCount();
                pass.setPipeline(RenderPipelines.CELESTIAL);
                RenderSystem.bindDefaultUniforms(pass);
                pass.setUniform("DynamicTransforms", transforms);
                {sampler}
                pass.setVertexBuffer(0, vertices);
                pass.setIndexBuffer(indices.getBuffer(count), indices.type());
                pass.drawIndexed(0, 0, count, 1);
            }}
        }}
    }}
}}
"""


def _submission(path, text, minor):
    if path.startswith("client/") or path in ("mixin/HolySwordArmsMixin.java", "mixin/HolySwordItemLayerMixin.java"):
        text = text.replace("PlayerRenderState", "AvatarRenderState")
        text = text.replace("net.minecraft.client.resources.PlayerSkin.Model", "net.minecraft.world.entity.player.PlayerModelType")
        text = text.replace("net.minecraft.client.resources.PlayerSkin;", "net.minecraft.world.entity.player.PlayerModelType;")
        text = text.replace("PlayerSkin.Model.SLIM", "PlayerModelType.SLIM")
        text = text.replace(".getSkin().texture()", ".getSkin().body().texturePath()")
        # The hand transform reads the posed model's root, arm and slim flag only.
        text = text.replace(".translateToHand(", ".translateToHand(RenderActors.handPose(), ")
        text = re.sub(r"(\b(?:event|e))\.getMultiBufferSource\(\)", r"SubmissionBuffers.forNodes(\1.getSubmitNodeCollector())", text)
        if minor >= 11:
            text = text.replace("net.minecraft.client.model.PlayerModel", "net.minecraft.client.model.player.PlayerModel")
            text = text.replace("net/minecraft/client/model/PlayerModel", "net/minecraft/client/model/player/PlayerModel")
    if path == "mixin/SkyMixin.java":
        return _sky(text, minor)
    if path == "client/SplitSky.java":
        return _replace(text, "    private static void emit(VertexConsumer out, float[] quad, Vec3 line, int body, int tint) {",
                        """    public static boolean active(int body) {
        var level = Minecraft.getInstance().level;
        return lines[body].lengthSqr() != 0 && level != null && level.dimension() == Level.OVERWORLD;
    }

    public static void emitCut(VertexConsumer out, float[] quad, int body) {
        emit(out, quad, lines[body], body, -1);
    }

    private static void emit(VertexConsumer out, float[] quad, Vec3 line, int body, int tint) {""")
    if path == "client/HourEffects.java":
        return _replace(text, """            mc.getItemRenderer().renderStatic(new ItemStack(BuiltInRegistries.ITEM.byId(-trace.subject()-2)),ItemDisplayContext.GROUND,
                    0xf000f0,OverlayTexture.NO_OVERLAY,pose,batch,l,trace.subject());""",
                        """            var item = new net.minecraft.client.renderer.item.ItemStackRenderState();
            mc.getItemModelResolver().updateForTopItem(item, new ItemStack(BuiltInRegistries.ITEM.byId(-trace.subject()-2)),
                    ItemDisplayContext.GROUND, l, null, trace.subject());
            SubmissionBuffers.drawItem(item, pose, batch, 0xf000f0, OverlayTexture.NO_OVERLAY);""")
    if path == "client/RenderActors.java":
        text = _replace(text, "    private RenderActors() {}", """    private RenderActors() {}

    private static final AvatarRenderState HAND_POSE = new AvatarRenderState();

    static AvatarRenderState handPose() { return HAND_POSE; }""")
    elif path == "client/SwordArms.java":
        text = text.replace("import net.minecraft.client.renderer.entity.player.PlayerRenderer;\n", "")
        text = _replace(text, "if(!(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer renderer))return;",
                        "var renderer = Minecraft.getInstance().getEntityRenderDispatcher().getPlayerRenderer(player);")
    elif path == "client/HomecomingEffect.java":
        text = _replace(text, """            mc.getItemRenderer().renderStatic(tool,net.minecraft.world.item.ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,
                    0xf000f0,OverlayTexture.NO_OVERLAY,stack,batch,mc.level,owner.getId());""",
                        """            var item = new net.minecraft.client.renderer.item.ItemStackRenderState();
            mc.getItemModelResolver().updateForLiving(item, tool,
                    net.minecraft.world.item.ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, owner);
            SubmissionBuffers.drawItem(item, stack, batch, 0xf000f0, OverlayTexture.NO_OVERLAY);""")
    elif path == "client/MobPieces.java":
        text = _replace(text, "renderer.render(state, poses, capture, light);",
                        """state.lightCoords = light;
        renderer.submit(state, poses, new ModelCapture(capture),
                Minecraft.getInstance().gameRenderer.getLevelRenderState().cameraRenderState);""")
    elif path == "client/SwordEffects.java":
        text = text.replace("RenderPlayerEvent.Pre e", "RenderPlayerEvent.Pre<?> e")
        text = text.replace("RenderPlayerEvent.Post e", "RenderPlayerEvent.Post<?> e")
        # Model.setupAnim runs both while submitting layers and again during deferred drawing.
        text = _replace(text, """    public static void poseArms(HumanoidModel<?> model,LivingEntity entity) {
        if(body==null || body.actor!=entity || body.model!=model)return;""",
                        """    public static void poseArms(PlayerModel model,LivingEntity entity,float partialTick) {
        if (body != null && body.actor == entity && body.model == model) {
            applyPose(model, body);
        } else if (entity instanceof AbstractClientPlayer player) {
            var state = casting(player, partialTick);
            if (state != null) applyPose(model, new Body(model, player, state, partialTick));
        }
    }

    private static void applyPose(PlayerModel model,Body body) {""")
    elif path == "mixin/HolySwordArmsMixin.java":
        text = _replace(text, "SwordEffects.poseArms(model,actor);", "SwordEffects.poseArms(model,actor,partial);")
    elif path == "mixin/HolySwordItemLayerMixin.java":
        text = text.replace("net.minecraft.client.renderer.MultiBufferSource", "net.minecraft.client.renderer.SubmitNodeCollector")
        text = text.replace("net/minecraft/client/renderer/MultiBufferSource", "net/minecraft/client/renderer/SubmitNodeCollector")
        text = text.replace("MultiBufferSource buffers", "SubmitNodeCollector nodes")
        text = text.replace('method="renderArmWithItem"', 'method="submitArmWithItem"').replace('method="render(', 'method="submit(')
        text = text.replace("poses,buffers,light", "poses,dev.cleavetime.client.SubmissionBuffers.forNodes(nodes),light")
        if minor >= 11:
            text = _replace(text, "ItemStackRenderState item,HumanoidArm arm,", "ItemStackRenderState item,ItemStack stack,HumanoidArm arm,")
            text = _replace(text, "        ItemStack stack = actor.getItemHeldByArm(arm);\n", "")
    elif path == "mixin/PhaseMobRenderMixin.java":
        text = text.replace("import net.minecraft.client.renderer.MultiBufferSource;", """import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.util.context.ContextKey;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;""")
        start = text.index("    @Inject(")
        text = text[:start] + """    @Unique private static final ContextKey<Boolean> cleavetime$replaced =
            new ContextKey<>(dev.cleavetime.CleaveTime.id("phase_mob_replaced"));

    @Inject(method="extractEntity", at=@At("RETURN"))
    private void cleavetime$markDeathModel(Entity entity, float partial, CallbackInfoReturnable<EntityRenderState> ci) {
        if (MobPieces.replaces(entity)) ci.getReturnValue().setRenderData(cleavetime$replaced, true);
    }

    @Inject(method="submit", at=@At("HEAD"), cancellable=true)
    private void cleavetime$replaceDeathModel(EntityRenderState state, CameraRenderState camera,
            double x, double y, double z, PoseStack poses, SubmitNodeCollector nodes, CallbackInfo ci) {
        if (Boolean.TRUE.equals(state.getRenderData(cleavetime$replaced))) ci.cancel();
    }
}
"""
    if minor >= 11 and path == "mixin/WardCameraMixin.java":
        text = text.replace("BlockGetter", "Level")
    return text


def adapt(path: str, text: str, minor: int) -> str:
    if minor < 5 or not path.startswith(("client/", "mixin/")):
        return text
    if path in ("client/StaffControls.java","client/SpellWheelScreen.java","client/PalmCasting.java","client/HomecomingEffect.java",
                "client/AvengerEffects.java","client/FlowerControls.java"):
        text = text.replace("getInventory().selected = slot;", "getInventory().setSelectedSlot(slot);")
        text = text.replace("getInventory().selected", "getInventory().getSelectedSlot()")
        text = text.replace("getInventory().items", "getInventory().getNonEquipmentItems()")
        text = text.replace("inventory.selected = net.minecraft.client.ScrollWheelHandler.getNextScrollWheelSelection(",
                            "inventory.setSelectedSlot(net.minecraft.client.ScrollWheelHandler.getNextScrollWheelSelection(")
        text = text.replace("vertical, inventory.selected, 9);", "vertical, inventory.getSelectedSlot(), 9));")
    if path == "client/MoonEffects.java":
        source = "mc.getItemRenderer().renderStatic(p,tool,display,sign<0,mat,out,p.level(),light,OverlayTexture.NO_OVERLAY,p.getId());"
        text = _replace(text, source, """var item = new net.minecraft.client.renderer.item.ItemStackRenderState();
            mc.getItemModelResolver().updateForLiving(item,tool,display,p);
            SubmissionBuffers.drawItem(item,mat,out,light,OverlayTexture.NO_OVERLAY);""" if minor >= 9
                        else source.replace("display,sign<0,", "display,"))
    elif path == "client/VaultItemModel.java":
        text = _vault(text, minor)
    elif path == "client/SwordCarry.java":
        text = _carry(text)
    elif path == "client/StructureRenderer.java":
        text = _structure(text, minor)
    elif path == "mixin/ClientImpactMixin.java":
        text = _replace(text, "Lcom/mojang/blaze3d/pipeline/RenderTarget;bindWrite(Z)V",
                        "Lcom/mojang/blaze3d/systems/CommandEncoder;clearDepthTexture(Lcom/mojang/blaze3d/textures/GpuTexture;D)V")
        text = text.replace("rebind the main target", "clear the main depth buffer")
    if minor >= 6 and path in ("client/StaffControls.java","client/SpellWheelScreen.java","client/SlashInscription.java","client/SwordRelic.java","client/FoldControls.java"):
        text = _gui(text, path, minor)
        if minor < 9 and path == "client/SlashInscription.java":
            text = text.replace("buildVertices(VertexConsumer out)", "buildVertices(VertexConsumer out, float depth)")
            text = re.sub(r"(\.addVertex\(\(float\)\w+\.x,\(float\)\w+\.y,)0\)", r"\1depth)", text)
    if minor >= 9:
        text = _submission(path, text, minor)
    return text


def resource(path, data, minor):
    # 1.21.11 uses a separate item atlas. Avoid reusing the block atlas sprite ID.
    if minor >= 11 and path == "assets/cleavetime/models/item/vault_base.json":
        data = _replace(data, b'"neoforge:white"', b'"cleavetime:item/vault_metal"')
    return {path: data}


def finalize(sources, resources, minor):
    if minor < 11:
        return
    # The command buffer is added by the 1.21.9 overlay, after adapt().
    path = "client/SubmissionBuffers.java"
    text = _replace(sources[path], "float u, v, nx, ny, nz;", "float u, v, nx, ny, nz, width;")
    text = _replace(text, "        void draw(VertexConsumer out) {", """        @Override public VertexConsumer setLineWidth(float width) {
            current.width = width;
            return this;
        }

        void draw(VertexConsumer out) {""")
    sources[path] = _replace(text, "                    .setNormal(point.nx, point.ny, point.nz);",
                             "                    .setNormal(point.nx, point.ny, point.nz);\n                if (point.width != 0) out.setLineWidth(point.width);")
