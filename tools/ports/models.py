"""Render-state, item model and GUI ports for Minecraft 1.21.2–1.21.4."""
import json
import re


def resource(path: str, data: bytes, minor: int) -> dict[str, bytes]:
    result = {path: data}
    item = re.fullmatch(r"assets/cleavetime/models/item/([^/]+)\.json", path)
    if minor >= 4 and item and item[1] not in {"vault_base", "vault_pole"}:
        model = {"type": "minecraft:model", "model": "cleavetime:item/" + item[1]}
        result[f"assets/cleavetime/items/{item[1]}.json"] = (
            json.dumps({"model": model}, indent=2) + "\n"
        ).encode()
    return result


def _replace(text, old, new):
    if text.count(old) != 1:
        raise ValueError(f"Expected one occurrence of {old!r}")
    return text.replace(old, new)


def _structure(text, minor):
    text = _replace(text, "EntityRenderer<FlyingStructure>", "EntityRenderer<FlyingStructure, StructureRenderer.State>")
    start = text.index("    @Override\n    public ResourceLocation getTextureLocation")
    end = text.index("        Minecraft game =", start)
    text = text[:start] + """    public static final class State extends net.minecraft.client.renderer.entity.state.EntityRenderState {
        private Map<BlockPos, BlockState> blocks;
        private BlockPos origin;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(FlyingStructure entity, State state, float partialTick) {
        super.extractRenderState(entity, state, partialTick);
        state.blocks = entity.getRenderBlocks();
        state.origin = entity.blockPosition();
    }

    @Override
    public void render(State structure, PoseStack poses, MultiBufferSource buffers, int light) {
""" + text[end:]
    text = _replace(text, "entity.getRenderBlocks().forEach", "structure.blocks.forEach")
    text = _replace(text, "entity.blockPosition().offset(offset)", "structure.origin.offset(offset)")
    text = _replace(text, "getLightColor(entity.level(),", "getLightColor(chestLevel,")
    text = _replace(text, "super.render(entity, yaw, partialTick,", "super.render(structure,")
    if minor >= 4:
        text = _replace(text, "game.getBlockEntityRenderDispatcher().renderItem(model,poses,buffers,blockLight,OverlayTexture.NO_OVERLAY);",
                        """var renderer = game.getBlockEntityRenderDispatcher().getRenderer(model);
                if (renderer != null)
                    renderer.render(model, 0, poses, buffers, blockLight, OverlayTexture.NO_OVERLAY);""")
    return text


def _vault(text):
    text = re.sub(r"^import (?:java\.util\.function\.Function|net\.minecraft\.client\.resources\.model\.Material|"
                  r"net\.neoforged\.neoforge\.client\.model\.(?:IModelBuilder|geometry\.[^;]+));\n", "", text, flags=re.M)
    text = _replace(text, "import net.minecraft.client.resources.model.ModelBaker;", """import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.block.model.TextureSlots;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.client.resources.model.UnbakedModel;
import net.neoforged.neoforge.client.model.UnbakedModelLoader;""")
    text = _replace(text, "extends SimpleUnbakedGeometry<VaultItemModel>", "implements UnbakedModel")
    text = _replace(text, "    private VaultItemModel(VaultTreasure treasure) {", """    private final BlockModel base;

    private VaultItemModel(VaultTreasure treasure, BlockModel base) {
        this.base = base;""")
    text = _replace(text, "RegisterGeometryLoaders", "RegisterLoaders")
    text = _replace(text, "IGeometryLoader<VaultItemModel>", "UnbakedModelLoader<VaultItemModel>")
    text = _replace(text, 'getAsString(json, "treasure").toUpperCase(Locale.ROOT)));',
                    '''getAsString(json, "treasure").toUpperCase(Locale.ROOT)),
                new BlockModel.Deserializer().deserialize(json, BlockModel.class, context));''')
    start = text.index("    @Override\n    protected void addQuads")
    end = text.index("        var quad =", start)
    text = text[:start] + """    @Override
    public void resolveDependencies(Resolver resolver) {
        base.resolveDependencies(resolver);
    }

    @Override public UnbakedModel getParent() { return base.getParent(); }
    @Override public TextureSlots.Data getTextureSlots() { return base.getTextureSlots(); }
    @Override public ItemTransforms getTransforms() { return base.getTransforms(); }
    @Override public GuiLight getGuiLight() { return base.getGuiLight(); }
    @Override public Boolean getAmbientOcclusion() { return base.getAmbientOcclusion(); }

    @Override
    public BakedModel bake(TextureSlots slots, ModelBaker baker, ModelState state,
                           boolean ambientOcclusion, boolean usesBlockLight, ItemTransforms transforms) {
        var model = new SimpleBakedModel.Builder(ambientOcclusion, usesBlockLight, true, transforms)
                .particle(baker.sprites().get(slots.getMaterial("particle"))).item();
        var white = baker.sprites().get(slots.getMaterial("metal"));
""" + text[end:]
    return _replace(text, "        }).draw();", "        }).draw();\n        return model.build();")


def _wheel(text):
    text = _replace(text, "g.setColor(1,1,1,rise*(1-entry));", "int tint = (Math.round(255*rise*(1-entry))<<24) | 0xffffff;")
    text = _replace(text, "g.setColor(1,1,1,1); BED", "BED")
    text = _replace(text, "g.setColor(1,1,1,1); p.popPose();", "p.popPose();")
    text = _replace(text, "draw(g,x,y,w,h,frame); }", """draw(g,x,y,w,h,frame); }
        void drawTinted(GuiGraphics g,int x,int y,int frame,int tint) {
            draw(g,x,y,w,h,frame,tint);
        }""")
    text = _replace(text, "int width,int height,int frame) {", """int width,int height,int frame) {
            draw(g,x,y,width,height,frame,-1);
        }
        void draw(GuiGraphics g,int x,int y,int width,int height,int frame,int tint) {""")
    text = _replace(text, "g.blit(texture,x,y,width,height,(float)(frame%cols*w),(float)(frame/cols*h),w,h,w*cols,h*rows);",
                    """g.blit(net.minecraft.client.renderer.RenderType::guiTextured,texture,x,y,
                    (float)(frame%cols*w),(float)(frame/cols*h),width,height,w,h,w*cols,h*rows,tint);""")
    text = re.sub(r"((?:OCEAN|STREAMS\.get\(seal\)|BUBBLES\.get\(s\))\.)draw\((.*)\);",
                  r"\1drawTinted(\2,tint);", text)
    return _replace(text, "gui.blit(RITUAL_MARKS,x-w/2,y,w,10,mark.u0()*1024,mark.v0()*1024,",
                    "gui.blit(net.minecraft.client.renderer.RenderType::guiTextured,RITUAL_MARKS,x-w/2,y,mark.u0()*1024,mark.v0()*1024,w,10,")


def _player_mixin(text, minor):
    player = "net.minecraft.client.renderer.entity.state.PlayerRenderState"
    text = _replace(text, "import net.minecraft.world.entity.LivingEntity;", f"import {player};\nimport dev.cleavetime.client.RenderActors;")
    if "@Mixin(HumanoidModel.class)" in text:
        text = _replace(text, "import net.minecraft.client.model.HumanoidModel;\n", "")
        text = _replace(text, "@Mixin(HumanoidModel.class)", "@Mixin(PlayerModel.class)")
        text = _replace(text, "Lnet/minecraft/world/entity/LivingEntity;FFFFF", f"L{player.replace('.', '/')};")
        text = _replace(text, "LivingEntity actor,float walk,float step,float age,float yaw,float pitch,CallbackInfo ci) {\n        if ((Object)this instanceof PlayerModel model) {",
                        """PlayerRenderState state,CallbackInfo ci) {
        var actor = RenderActors.player(state);
        if (actor != null) {
            var model = (PlayerModel)(Object)this;
            float partial = state.partialTick;""")
        return text.replace("age-actor.tickCount", "partial")
    state = "ArmedEntityRenderState" if minor >= 4 else "LivingEntityRenderState"
    qualified = "net.minecraft.client.renderer.entity.state." + state
    text = _replace(text, f"import {player};", f"import {player};\nimport {qualified};")
    text = _replace(text, "Lnet/minecraft/world/entity/LivingEntity;FFFFFF", f"L{qualified.replace('.', '/')};FF")
    text = _replace(text, "LivingEntity actor,\n            float walk,float speed,float partial,float age,float yaw,float pitch,CallbackInfo ci) {",
                    f"""{state} state,
            float walk,float speed,CallbackInfo ci) {{
        if (!(state instanceof PlayerRenderState player)) return;
        var actor = RenderActors.player(player);
        if (actor == null) return;
        float partial = state.partialTick;""")
    if minor >= 4:
        text = _replace(text, "import net.minecraft.world.item.ItemDisplayContext;", "import net.minecraft.client.renderer.item.ItemStackRenderState;")
        text = _replace(text, "LivingEntity actor,ItemStack stack,ItemDisplayContext display,", f"{state} state,ItemStackRenderState item,")
        stack = "        ItemStack stack = actor.getItemHeldByArm(arm);\n"
    else:
        text = _replace(text, "LivingEntity actor,ItemStack stack,", f"{state} state,net.minecraft.client.resources.model.BakedModel baked,ItemStack stack,")
        stack = ""
    return _replace(text, "        // The shared projection renderer", """        if (!(state instanceof PlayerRenderState player)) return;
        var actor = RenderActors.player(player);
        if (actor == null) return;
""" + stack + "        // The shared projection renderer")


def adapt(path: str, text: str, minor: int) -> str:
    if minor < 2 or not path.startswith(("client/", "mixin/")):
        return text
    if path.startswith("client/") or path in ("mixin/HolySwordArmsMixin.java", "mixin/HolySwordItemLayerMixin.java"):
        text = re.sub(r"PlayerModel<(?:\?|AbstractClientPlayer)?>", "PlayerModel", text)
    if path.startswith("client/") and "import net.minecraft.client.model.PlayerModel;" in text:
        # Outer skin parts are now children. Copying a parent's pose would transform them twice.
        text = re.sub(r"^ +[^\n;]*\b(?:hat|jacket|leftPants|rightPants|leftSleeve|rightSleeve)\)?"
                      r"\.copyFrom\([^;]+\);(?: m\.rightSleeve\.copyFrom\(m\.rightArm\);)?\n", "", text, flags=re.M)
    if path == "client/SwordArms.java":
        return _replace(text, """        renderPart(right?model.rightArm:model.leftArm,pose,skin,light);
        if(player.isModelPartShown(right?PlayerModelPart.RIGHT_SLEEVE:PlayerModelPart.LEFT_SLEEVE))
            renderPart(right?model.rightSleeve:model.leftSleeve,pose,skin,light);""",
                        """        var sleeve = right ? model.rightSleeve : model.leftSleeve;
        boolean shown = sleeve.visible;
        try {
            sleeve.visible = player.isModelPartShown(right ? PlayerModelPart.RIGHT_SLEEVE : PlayerModelPart.LEFT_SLEEVE);
            renderPart(right ? model.rightArm : model.leftArm, pose, skin, light);
        } finally {
            sleeve.visible = shown;
        }""")
    if path in ("mixin/HolySwordArmsMixin.java", "mixin/HolySwordItemLayerMixin.java"):
        return _player_mixin(text, minor)
    if path == "mixin/PhaseMobRenderMixin.java":
        text = _replace(text, 'method="render"', 'method="render(Lnet/minecraft/world/entity/Entity;DDDFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"')
        return _replace(text, "double z, float yaw,", "double z,")
    if path == "client/SwordEffects.java":
        text = _replace(text, "if(!(e.getEntity() instanceof AbstractClientPlayer actor))return;",
                        "var actor=RenderActors.player(e.getRenderState());\n        if(actor==null)return;")
        return _replace(text, "body.actor==e.getEntity()", "body.actor==RenderActors.player(e.getRenderState())")
    if path == "client/MobPieces.java":
        text = _replace(text, "import net.minecraft.client.renderer.RenderType;", """import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;""")
        text = _replace(text, """            PoseStack poses = new PoseStack();
            Vec3 offset = renderer.getRenderOffset(mob, 1);
            poses.translate(offset.x, offset.y, offset.z);
            renderer.render(mob, mob.getYRot(), 1, poses, capture, light);""",
                        "            captureModel(renderer, mob, capture, light);")
        return _replace(text, "    public static void show(Slices slice) {", """    private static <S extends EntityRenderState> void captureModel(
            EntityRenderer<? super Mob, S> renderer, Mob mob, SliceCapture capture, int light) {
        var state = renderer.createRenderState(mob, 1);
        PoseStack poses = new PoseStack();
        Vec3 offset = renderer.getRenderOffset(state);
        poses.translate(offset.x, offset.y, offset.z);
        renderer.render(state, poses, capture, light);
    }

    public static void show(Slices slice) {""")
    if path == "client/StructureRenderer.java":
        return _structure(text, minor)
    if path == "client/VaultItemModel.java" and minor >= 4:
        return _vault(text)
    if path == "client/SwordCarry.java" and minor >= 4:
        return _replace(text, """var diamond = game.getItemRenderer().getModel(Items.DIAMOND_SWORD.getDefaultInstance(), game.level, game.player, 0);
        diamond.applyTransform(context, pose, left);""", """var diamond = new net.minecraft.client.renderer.item.ItemStackRenderState();
        game.getItemModelResolver().updateForLiving(diamond, Items.DIAMOND_SWORD.getDefaultInstance(), context, left, game.player);
        diamond.transform().apply(left, pose);""")
    if path == "client/StaffControls.java":
        text = _replace(text, "game.player.onGround()))", "game.player.onGround(), game.player.horizontalCollision))")
        text = _replace(text, "minecraft.player.getInventory().swapPaint(vertical);", """var inventory = minecraft.player.getInventory();
                inventory.selected = net.minecraft.client.ScrollWheelHandler.getNextScrollWheelSelection(
                        vertical, inventory.selected, 9);""")
        return _replace(text, "SlashInscription.hud(points,width,height,SlashInscription.textured(gui.bufferSource().getBuffer(type),gui.pose().last().pose()));",
                        """gui.drawSpecial(buffers -> SlashInscription.hud(points,width,height,
                    SlashInscription.textured(buffers.getBuffer(type),gui.pose().last().pose())));""")
    if path == "client/SpellWheelScreen.java":
        return _wheel(text)
    if path == "client/SwordRelic.java":
        text = _replace(text, "gui.blit(dark ? BLACK_ICON : GOLD_ICON,x-13,y-14,27,29,0,0,48,70,48,70);",
                        "gui.blit(RenderType::guiTextured,dark ? BLACK_ICON : GOLD_ICON,x-13,y-14,0,0,27,29,48,70,48,70);")
        return _replace(text, "gui.blit(WORDS,x-40,y,80,10,0,row*64,512,64,512,256);",
                        "gui.blit(RenderType::guiTextured,WORDS,x-40,y,0,row*64,80,10,512,64,512,256);")
    return text
