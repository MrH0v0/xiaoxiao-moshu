"""Install Fabric client callbacks and inject the missing vanilla render phases."""
import re


def method(text, name, transform):
    match = re.search(r'public static void ' + name + r'\([^)]*\)\s*\{', text)
    end = text.index('\n    }', match.end()) + 6
    return text[:match.start()] + transform(text[match.start():end]) + text[end:]


def world(text):
    # The modern NeoForge port emits one entry point for each concrete stage.
    text = re.sub(r'^ +@SubscribeEvent(?:\([^\n]*?\))? public static void \w+'
                  r'\(RenderLevelStageEvent\.After\w+ event\) \{ \w+\(event\); \}\n', '', text, flags=re.M)
    text = re.sub(r'\((\w+) instanceof RenderLevelStageEvent\.After(\w+)\)',
                  lambda m: '(' + m[1] + '.stage() == RenderHooks.Stage.AFTER_' +
                  re.sub(r'(?<!^)(?=[A-Z])', '_', m[2]).upper().replace('OPAQUE_BLOCKS', 'CUTOUT_BLOCKS') + ')', text)
    text = text.replace('RenderLevelStageEvent.Stage.', 'RenderHooks.Stage.')
    text = text.replace('RenderLevelStageEvent', 'RenderHooks.Frame')
    for field in ('Stage', 'Camera', 'PartialTick', 'ModelViewMatrix', 'ProjectionMatrix', 'PoseStack',
                  'Frustum', 'LevelRenderer'):
        text = re.sub(r'\b(e|event)\.get' + field + r'\(\)', r'\1.' + field[0].lower() + field[1:] + '()', text)
    return text


def hand(text):
    def convert(body):
        body = body.replace('void hand(', 'boolean hand(')
        if "MoonEffects.hand(" in body:
            body = re.sub(r"(MoonEffects\.hand\([^\n]+\) \{)\s*e\.setCanceled\(true\);\s*return;", r"\1\n            return true;", body)
        body = body.replace('if (pastEa) event.setCanceled(true);\n            return;', 'return pastEa;')
        body = body.replace('if(s.usesSupport())e.setCanceled(true);return;', 'return s.usesSupport();')
        body = re.sub(r'(\{\s*)(?:e|event)\.setCanceled\(true\);\s*return;', r'\1return true;', body)
        body = re.sub(r'^ *\w+\.setCanceled\(true\);\n', '', body, flags=re.M)
        body = body.replace('return;', 'return false;').replace('mat.popPose();\n            return false;', 'mat.popPose();\n            return true;')
        return body[:-5] + '        return true;\n    }'

    text = method(text, 'hand', convert).replace('RenderHandEvent', 'RenderHooks.Hand')
    for field in ('Hand', 'ItemStack', 'PartialTick', 'PoseStack', 'PackedLight', 'SwingProgress', 'EquipProgress'):
        text = re.sub(r'\b(e|event)\.get' + field + r'\(\)', r'\1.' + field[0].lower() + field[1:] + '()', text)
    return re.sub(r'\b(e|event)\.get(?:MultiBufferSource|SubmitNodeCollector)\(\)', r'\1.buffers()', text)


def viewport(text):
    text = text.replace('ViewportEvent.ComputeCameraAngles', 'RenderHooks.Angles')
    text = text.replace('ViewportEvent.ComputeFov', 'RenderHooks.Lens')
    for field in ('Yaw', 'Pitch', 'Roll', 'FOV'):
        name = 'fov' if field == 'FOV' else field[0].lower() + field[1:]
        text = re.sub(r'\b(e|event)\.get' + field + r'\(\)', r'\1.' + name, text)
        text = re.sub(r'\b(e|event)\.set' + field + r'\(([^;]*)\);', r'\1.' + name + r' = \2;', text)
    if 'RenderHooks.Frame' not in text:
        text = text.replace('.getPartialTick()', '.partialTick()').replace('.getCamera()', '.camera()')
    return text.replace('.usedConfiguredFov()', '.usedConfiguredFov')


def staff(text):
    text = text.replace('import net.neoforged.neoforge.client.gui.VanillaGuiLayers;\n', '')
    text = text.replace('InputEvent.Key event', 'int key, int action')
    text = text.replace('event.getKey()', 'key').replace('event.getAction()', 'action')
    text = text.replace('InputEvent.MouseButton.Pre event', 'int button, int action, int modifiers')
    text = text.replace('event.getButton()', 'button').replace('event.getModifiers()', 'modifiers')
    text = text.replace('void mouse(', 'boolean mouse(')
    start = text.index('public static boolean mouse(')
    end = text.index('\n    }', start)
    body = text[start:end]
    before, after = body.rsplit('event.setCanceled(true);', 1)
    before = before.replace('return;', 'return false;')
    before = re.sub(r'event.setCanceled\(true\);\s*return false;', 'return true;', before)
    text = text[:start] + before + after.replace('return;', 'return true;') + '\n        return true;' + text[end:]
    start = text.index('public static void interaction(')
    end = text.index('\n    }', start)
    # Keep shared attack logic, including cooldown, aim and target filters, in
    # StaffControls. Cancelling startAttack also suppresses the vanilla swing.
    body = text[text.index('{', start) + 1:end]
    use = re.search(r'        if \(event.isUseItem\(\) && (.+)\) \{\s*event.setCanceled\(true\);\s*'
                    r'event.setSwingHand\(false\);\s*}\s*$', body)
    if not use:
        raise ValueError('Review Fabric interaction cancellation')
    attack = body[:use.start()].replace('Minecraft game = Minecraft.getInstance();', '').strip()
    extra = ''
    if attack:
        if 'event.isAttack() && ' not in attack:
            raise ValueError('Unrecognised interaction handler')
        attack = attack.replace('event.isAttack() && ', '').replace('event.setCanceled(true);', 'cancel = true;')
        attack = attack.replace('event.setSwingHand(false);', '')
        extra = '''public static boolean blockAttack() {
        var game = Minecraft.getInstance();
        boolean cancel = false;
        ''' + attack + '''
        return cancel;
    }

    '''
    text = text[:start] + extra + '''public static boolean blockUse() {
        var game = Minecraft.getInstance();
        return ''' + use[1] + ';' + text[end:]
    start = text.index('public static void hideItemName(')
    end = text.index('\n    }', start)
    text = text[:start] + '''public static boolean hideItemName() {
        return Minecraft.getInstance().screen instanceof StaffScreen || holding(Minecraft.getInstance());''' + text[end:]
    text = text.replace('RenderGuiEvent.Post event', 'GuiGraphics gui').replace('event.getGuiGraphics()', 'gui')
    text = text.replace('        GuiGraphics gui = gui;\n', '')
    text = text.replace('void cutFeedback(ClientChatReceivedEvent.System event)', 'Component cutFeedback(Component original)')
    text = text.replace('!event.isOverlay() || ', '').replace('event.getMessage()', 'original')
    text = text.replace('if (source == null) return;', 'if (source == null) return original;')
    text = text.replace('if (!(original.getContents() instanceof TranslatableContents text)) return;',
                        'if (!(original.getContents() instanceof TranslatableContents text)) return original;')
    text = text.replace('event.setCanceled(true);\n                    if (mode.cleave())', 'if (mode.cleave())')
    text = text.replace('        Mode source = switch (key)', '        boolean suppress = false;\n        Mode source = switch (key)')
    text = text.replace('                    if (mode.cleave()) {\n                        pendingCutResult = original;',
                        '                    suppress = true;\n                    if (mode.cleave()) {\n                        pendingCutResult = original;')
    text = text.replace('if (source == null) return original;', 'if (source == null) return suppress ? null : original;')
    text = re.sub(r'event.setCanceled\(true\);\n            (game.getNarrator\(\).\w+\(message\);)',
                  r'\1\n            return null;', text)
    return text.replace('event.setMessage(message);', 'return message;')


def client(path, text, minor):
    name = path.split('/')[-1].removesuffix('.java')
    text = re.sub(r'^import net\.neoforged\.neoforge\.(?:client\.event|event)\.'
                  r'(?!RegisterShadersEvent|RegisterClientReloadListenersEvent|AddClientReloadListenersEvent|ModelEvent|EntityRenderersEvent).*;\n',
                  '', text, flags=re.M)
    text = re.sub(r'\((?:ClientPlayerNetworkEvent.LoggingOut|ClientTickEvent.Post|RenderFrameEvent.Pre|RenderGuiEvent.Pre) (?:event|e)\)', '()', text)
    if 'RenderLevelStageEvent' in text:
        text = world(text)
    if 'RenderHandEvent' in text:
        text = hand(text)
    if 'ViewportEvent' in text:
        text = viewport(text)
    if name == 'StaffControls':
        text = staff(text)
    elif name == 'FoldControls':
        text = text.replace('import net.neoforged.neoforge.client.settings.KeyConflictContext;\n', '')
        text = text.replace('KeyConflictContext.IN_GAME,\n            ', '')
        text = text.replace('register(RegisterKeyMappingsEvent event)', 'register()')
        text = text.replace('event.register(SWITCH);', 'net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.registerKeyBinding(SWITCH);')
    elif name == 'EaAtmosphere':
        text = text.replace('PlayerTickEvent.Pre event', 'LocalPlayer player')
        text = text.replace('        if (!(event.getEntity() instanceof LocalPlayer player)) return;\n', '')
    elif name == 'MobPieces':
        text = text.replace('EntityJoinLevelEvent event', 'net.minecraft.world.entity.Entity entity, net.minecraft.client.multiplayer.ClientLevel level')
        text = text.replace('if (event.getLevel().isClientSide()) models.remove(event.getEntity().getUUID());', 'models.remove(entity.getUUID());')
    elif name == 'SwordEffects':
        text = text.replace('levelRenderer.getTicks()', 'levelRenderer.ticks')
        text = text.replace('net.neoforged.neoforge.event.level.ChunkEvent.Load event',
                            'net.minecraft.client.multiplayer.ClientLevel world, net.minecraft.world.level.chunk.LevelChunk chunk')
        text = text.replace('if(event.getLevel()!=level\n                || !(event.getChunk() instanceof net.minecraft.world.level.chunk.LevelChunk chunk))return;', 'if(world!=level)return;')
        text = re.sub(r'RenderPlayerEvent.Pre(?:<\?>)? e', 'AbstractClientPlayer actor, PlayerModel model, float partial', text)
        text = re.sub(r'RenderPlayerEvent.Post(?:<\?>)? e', 'AbstractClientPlayer actor', text)
        text = re.sub(r'        (?:if\(!\(e.getEntity\(\).*|var actor=RenderActors.player\(e.getRenderState\(\)\);\n        if\(actor==null\)return;)\n', '', text)
        text = text.replace('e.getRenderer().getModel()', 'model').replace('casting(actor,e.partialTick());\n        if(s!=null)body=new Body(model,actor,s,e.partialTick());',
                                                                                  'casting(actor,partial);\n        if(s!=null)body=new Body(model,actor,s,partial);')
        text = text.replace('body.actor==e.getEntity()', 'body.actor==actor').replace('body.actor==RenderActors.player(e.getRenderState())', 'body.actor==actor')
    elif name == 'TemporalAudio':
        text = text.replace('@Override public CompletableFuture<AudioStream> getStream(', 'public CompletableFuture<AudioStream> getStream(')
        text = text.replace('static final class EchoSound', 'public static final class EchoSound')
        text = text.replace('LevelEvent.Unload event', 'net.minecraft.client.multiplayer.ClientLevel old').replace('event.getLevel()', 'old')
        text = re.sub(r'    @SubscribeEvent public static void staticSound\(.*?\n    private static ClockVoice voice',
                      '''    public static void started(Channel channel, SoundInstance sound) {
        voice(channel).started(sound);
    }
    private static ClockVoice voice''', text, flags=re.S)
    elif name == 'RelicText':
        text = text.replace('ItemTooltipEvent event', 'ItemStack stack, java.util.List<Component> lines')
        text = text.replace('        var stack = event.getItemStack();\n', '').replace('        var lines = event.getToolTip();\n', '')
        text = text.replace('void frame(RenderTooltipEvent.Color event)', 'int[] frame(ItemStack stack)')
        text = text.replace('void frame(RenderTooltipEvent.Texture event)', 'net.minecraft.resources.' +
                            ('Identifier' if minor >= 11 else 'ResourceLocation') + ' frame(ItemStack stack)')
        text = text.replace('if (mode == null && treasure(stack) == null) return;', 'if (mode == null && treasure(stack) == null) return null;')
        text = text.replace('event.setTexture(CleaveTime.id(name));', 'return CleaveTime.id(name);')
        text = re.sub(r'        event.setBackgroundStart.*?event.setBorderEnd\(.*?\);',
                      '        return new int[]{0xf3100e1b, 0xf5090811, 0xe0000000 | ink.title, 0xd0000000 | ink.shadow};', text, flags=re.S)
    if 'RenderHooks.' in text:
        text = text.replace('package dev.cleavetime.client;\n', 'package dev.cleavetime.client;\n\nimport dev.cleavetime.fabric.RenderHooks;\n')
    return text


def camera(text, minor):
    text = text.replace('    @Shadow public abstract float getRoll();', '''
    @org.spongepowered.asm.mixin.Unique private float cleavetime$roll;

    @org.spongepowered.asm.mixin.injection.ModifyArg(method = "setRotation", at = @At(value = "INVOKE",
            target = "Lorg/joml/Quaternionf;rotationYXZ(FFF)Lorg/joml/Quaternionf;", remap = false), index = 2)
    private float cleavetime$roll(float original) {
        return (float)Math.toRadians(cleavetime$roll);
    }

    @Inject(method = "setup", at = @At("HEAD"))
    private void cleavetime$resetRoll(CallbackInfo ci) {
        cleavetime$roll = 0;
    }
''')
    text = text.replace('setRotation(float yaw,float pitch,float roll)', 'setRotation(float yaw,float pitch)')
    text = text.replace('-(float)tilt,\n                getRoll()+(float)(tilt*.72*hand));',
                        '-(float)tilt);\n        cleavetime$roll = (float)(tilt*.72*hand);')
    yaw, pitch = ('yRot()', 'xRot()') if 'float yRot()' in text else ('getYRot()', 'getXRot()')
    return text[:-2] + f'''
    @Inject(method = "setup", at = @At("TAIL"), order = 1100)
    private void cleavetime$angles(net.minecraft.world.level.{'Level' if minor >= 11 else 'BlockGetter'} world,
            Entity actor, boolean detached, boolean reversed, float partial, CallbackInfo ci) {{
        var angles = new dev.cleavetime.fabric.RenderHooks.Angles((Camera)(Object)this,
                partial, {yaw}, {pitch}, cleavetime$roll);
        angles.apply();
        cleavetime$roll = angles.roll;
        setRotation(angles.yaw, angles.pitch);
    }}
}}
'''


def add(sources, mixins, name, target, body):
    path = 'mixin/' + name + '.java'
    sources[path] = f'''package dev.cleavetime.mixin;

import dev.cleavetime.fabric.RenderHooks;
import dev.cleavetime.client.*;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({target}.class)
abstract class {name} {{
{body}
}}
'''
    mixins['client'].append(name)


def input_hooks(sources, mixins, minor):
    modern = minor >= 9
    window = 'Minecraft.getInstance().getWindow().' + ('handle()' if modern else 'getWindow()')
    key = 'int action, net.minecraft.client.input.KeyEvent event' if modern else 'int key, int scan, int action, int modifiers'
    button = 'net.minecraft.client.input.MouseButtonInfo event, int action' if modern else 'int button, int action, int modifiers'
    add(sources, mixins, 'SpellKeyboardMixin', 'net.minecraft.client.KeyboardHandler', f'''    @Inject(method = "keyPress", at = @At("HEAD"))
    private void cleavetime$key(long window, {key}, CallbackInfo ci) {{
        if (window == {window}) StaffControls.key({'event.key()' if modern else 'key'}, action);
    }}''')
    add(sources, mixins, 'SpellMouseMixin', 'net.minecraft.client.MouseHandler', f'''    @Inject(method = "{'onButton' if modern else 'onPress'}", at = @At("HEAD"), cancellable = true)
    private void cleavetime$mouse(long window, {button}, CallbackInfo ci) {{
        if (window == {window} && StaffControls.mouse({'event.button()' if modern else 'button'},
                action, {'event.modifiers()' if modern else 'modifiers'})) ci.cancel();
    }}''')
    add(sources, mixins, 'SpellUseMixin', 'net.minecraft.client.Minecraft', '''    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void cleavetime$use(CallbackInfo ci) {
        if (StaffControls.blockUse()) ci.cancel();
    }''')
    if 'boolean blockAttack()' in sources['client/StaffControls.java']:
        add(sources, mixins, 'SpellAttackMixin', 'net.minecraft.client.Minecraft', '''    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void cleavetime$attack(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> ci) {
        if (StaffControls.blockAttack()) ci.setReturnValue(false);
    }''')
    add(sources, mixins, 'SpellChatMixin', 'net.minecraft.client.multiplayer.ClientPacketListener', '''    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "handleSystemChat",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/chat/ChatListener;handleSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
    private void cleavetime$feedback(net.minecraft.client.multiplayer.chat.ChatListener listener,
            net.minecraft.network.chat.Component message, boolean overlay,
            com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original) {
        var result = overlay ? StaffControls.cutFeedback(message) : message;
        if (result != null) original.call(listener, result, overlay);
    }''')
    add(sources, mixins, 'SpellGuiMixin', 'net.minecraft.client.gui.Gui', '''    @Inject(method = "renderSelectedItemName", at = @At("HEAD"), cancellable = true)
    private void cleavetime$hideName(CallbackInfo ci) {
        if (StaffControls.hideItemName()) ci.cancel();
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void cleavetime$pre(CallbackInfo ci) {
        SwordAtmosphere.exposeHand();
        dev.cleavetime.client.RhongoLight.exposeHand();
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void cleavetime$hud(net.minecraft.client.gui.GuiGraphics gui, net.minecraft.client.DeltaTracker ticks, CallbackInfo ci) {
        StaffControls.hud(gui);
    }''')


def actor_hooks(sources, mixins, minor):
    buffers = 'SubmitNodeCollector' if minor >= 9 else 'MultiBufferSource'
    add(sources, mixins, 'SpellHandMixin', 'net.minecraft.client.renderer.ItemInHandRenderer', f'''    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true)
    private void cleavetime$hand(net.minecraft.client.player.AbstractClientPlayer player, float partial,
            float pitch, net.minecraft.world.InteractionHand hand, float swing, net.minecraft.world.item.ItemStack stack,
            float equip, com.mojang.blaze3d.vertex.PoseStack poses, net.minecraft.client.renderer.{buffers} buffers,
            int light, CallbackInfo ci) {{
        if (RenderHooks.hand(new RenderHooks.Hand(hand, stack, partial, swing, equip, poses, buffers, light))) ci.cancel();
    }}''')
    if minor < 2:
        target = 'net.minecraft.client.renderer.entity.player.PlayerRenderer'
        signature = 'render(Lnet/minecraft/client/player/AbstractClientPlayer;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V'
        params = 'net.minecraft.client.player.AbstractClientPlayer actor, float yaw, float partial'
        resolve = ''
    else:
        target = 'net.minecraft.client.renderer.entity.LivingEntityRenderer'
        signature = ('submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/CameraRenderState;)V' if minor >= 9 else
                     'render(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V')
        params = 'net.minecraft.client.renderer.entity.state.LivingEntityRenderState state'
        resolve = f'''        if (!(state instanceof net.minecraft.client.renderer.entity.state.{'Avatar' if minor >= 9 else 'Player'}RenderState player)) return;
        var actor = RenderActors.player(player);
        if (actor == null) return;
        float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
'''
    model = 'net.minecraft.client.model.' + ('player.' if minor >= 11 else '') + 'PlayerModel'
    if minor < 2:
        params += ', com.mojang.blaze3d.vertex.PoseStack poses, net.minecraft.client.renderer.MultiBufferSource buffers, int light'
    elif minor >= 9:
        params += ', com.mojang.blaze3d.vertex.PoseStack poses, net.minecraft.client.renderer.SubmitNodeCollector buffers, net.minecraft.client.renderer.state.CameraRenderState camera'
    else:
        params += ', com.mojang.blaze3d.vertex.PoseStack poses, net.minecraft.client.renderer.MultiBufferSource buffers, int light'
    add(sources, mixins, 'SpellPlayerMixin', target, f'''    @Inject(method = "{signature}", at = @At("HEAD"))
    private void cleavetime$before({params}, CallbackInfo ci) {{
{resolve}        var renderer = (net.minecraft.client.renderer.entity.LivingEntityRenderer<{'?, ?' if minor < 2 else '?, ?, ?'}>)(Object)this;
        if (renderer.getModel() instanceof {model} model) SwordEffects.beforePlayer(actor, model, partial);
    }}

    @Inject(method = "{signature}", at = @At("RETURN"))
    private void cleavetime$after({params}, CallbackInfo ci) {{
{resolve}        SwordEffects.afterPlayer(actor);
    }}''')
    add(sources, mixins, 'SpellLocalPlayerMixin', 'net.minecraft.client.player.LocalPlayer', '''    @Inject(method = "tick", at = @At("HEAD"))
    private void cleavetime$guide(CallbackInfo ci) {
        EaAtmosphere.guide((net.minecraft.client.player.LocalPlayer)(Object)this);
    }''')


def world_hooks(sources, mixins, minor):
    early = minor < 2
    main = 'renderLevel' if early else 'lambda$addMainPass$' + ('2' if 6 <= minor < 9 else '1')
    level = 'Lnet/minecraft/client/renderer/LevelRenderer;'
    check = level + 'checkPoseStack(Lcom/mojang/blaze3d/vertex/PoseStack;)V'
    if minor < 6:
        opaque = level + 'renderSectionLayer(Lnet/minecraft/client/renderer/RenderType;DDDLorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V'
    else:
        opaque = ('Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;renderGroup('
                  'Lnet/minecraft/client/renderer/chunk/ChunkSectionLayerGroup;' +
                  ('Lcom/mojang/blaze3d/textures/GpuSampler;' if minor >= 11 else '') + ')V')
    body = '''    @org.spongepowered.asm.mixin.Unique private org.joml.Matrix4f cleavetime$view;
    @org.spongepowered.asm.mixin.Unique private org.joml.Matrix4f cleavetime$projection;

    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void cleavetime$matrices(CallbackInfo ci,
            @com.llamalad7.mixinextras.sugar.Local(argsOnly = true, ordinal = 0) org.joml.Matrix4f view,
            @com.llamalad7.mixinextras.sugar.Local(argsOnly = true, ordinal = 1) org.joml.Matrix4f projection) {
        cleavetime$view = view;
        cleavetime$projection = projection;
    }
'''
    if minor >= 9:
        body += '''
    @org.spongepowered.asm.mixin.Unique private net.minecraft.client.renderer.culling.Frustum cleavetime$frustum;

    @com.llamalad7.mixinextras.injector.ModifyReturnValue(method = "prepareCullFrustum", at = @At("RETURN"))
    private net.minecraft.client.renderer.culling.Frustum cleavetime$cull(net.minecraft.client.renderer.culling.Frustum frustum) {
        cleavetime$frustum = frustum;
        return frustum;
    }
'''
        frustum = 'cleavetime$frustum'
    else:
        body += '''
    @org.spongepowered.asm.mixin.Shadow private net.minecraft.client.renderer.culling.Frustum cullingFrustum;
    @org.spongepowered.asm.mixin.Shadow private net.minecraft.client.renderer.culling.Frustum capturedFrustum;
'''
        frustum = 'capturedFrustum == null ? cullingFrustum : capturedFrustum'
    body += f'''
    @org.spongepowered.asm.mixin.Unique
    private void cleavetime$draw(RenderHooks.Stage stage) {{
        RenderHooks.draw(stage, cleavetime$view, cleavetime$projection, {frustum});
    }}
'''
    def inject(method, stage, target=None, ordinal=None):
        at = '"HEAD"' if stage == 'SKY' else '"TAIL"'
        if target:
            at = 'value = "INVOKE", target = "' + target + '", shift = At.Shift.AFTER'
            if ordinal is not None:
                at += f', ordinal = {ordinal}'
        return f'''
    @Inject(method = "{method}", at = @At({at}))
    private void cleavetime$after{stage.title().replace('_', '')}(CallbackInfo ci) {{
        cleavetime$draw(RenderHooks.Stage.AFTER_{stage});
    }}
'''
    sky = level + 'renderSky(Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;FLnet/minecraft/client/Camera;ZLjava/lang/Runnable;)V'
    body += inject(main, 'SKY', sky if early else None)
    body += inject(main, 'CUTOUT_BLOCKS', opaque, 2 if minor < 6 else 0)
    body += inject(main, 'ENTITIES', check, 0)
    if minor < 9:
        body += inject(main, 'BLOCK_ENTITIES', check, 1)
    if early:
        body += inject(main, 'PARTICLES', 'Lnet/minecraft/client/particle/ParticleEngine;render(Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;F)V')
        body += inject(main, 'WEATHER', level + 'renderWorldBorder(Lnet/minecraft/client/Camera;)V')
    else:
        body += inject('lambda$addParticlesPass$' + ('3' if 6 <= minor < 9 else '2'), 'PARTICLES')
        body += inject('lambda$addWeatherPass$' + ('5' if 6 <= minor < 9 else '4'), 'WEATHER')
    body += inject('renderLevel', 'LEVEL')
    add(sources, mixins, 'SpellWorldMixin', 'net.minecraft.client.renderer.LevelRenderer', body)
    typ = 'float' if minor >= 2 else 'double'
    add(sources, mixins, 'SpellFrameMixin', 'net.minecraft.client.renderer.GameRenderer', f'''    @Inject(method = "render", at = @At("HEAD"))
    private void cleavetime$begin(CallbackInfo ci) {{
        CasterImpact.beginFrame();
    }}

    @com.llamalad7.mixinextras.injector.ModifyReturnValue(method = "getFov", at = @At("RETURN"))
    private {typ} cleavetime$lens({typ} value, net.minecraft.client.Camera camera, float partial, boolean configured) {{
        return ({typ})new RenderHooks.Lens(value, partial, configured).apply();
    }}''')


def audio_hooks(sources, mixins, minor):
    id_type = 'Identifier' if minor >= 11 else 'ResourceLocation'
    add(sources, mixins, 'SpellSoundMixin', 'net.minecraft.client.sounds.SoundEngine', f'''    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "play",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/SoundBufferLibrary;getStream(Lnet/minecraft/resources/{id_type};Z)Ljava/util/concurrent/CompletableFuture;"))
    private java.util.concurrent.CompletableFuture<net.minecraft.client.sounds.AudioStream> cleavetime$stream(
            net.minecraft.client.sounds.SoundBufferLibrary library, net.minecraft.resources.{id_type} path, boolean looping,
            com.llamalad7.mixinextras.injector.wrapoperation.Operation<java.util.concurrent.CompletableFuture<net.minecraft.client.sounds.AudioStream>> original,
            @com.llamalad7.mixinextras.sugar.Local(argsOnly = true) net.minecraft.client.resources.sounds.SoundInstance sound) {{
        if (sound instanceof TemporalAudio.EchoSound echo) return echo.getStream(library, sound.getSound(), looping);
        return original.call(library, path, looping);
    }}

    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "play",
            at = @At(value = "INVOKE", target = "Ljava/util/concurrent/CompletableFuture;thenAccept(Ljava/util/function/Consumer;)Ljava/util/concurrent/CompletableFuture;", remap = false))
    private java.util.concurrent.CompletableFuture<Void> cleavetime$started(java.util.concurrent.CompletableFuture<?> future,
            java.util.function.Consumer<Object> play,
            com.llamalad7.mixinextras.injector.wrapoperation.Operation<java.util.concurrent.CompletableFuture<Void>> original,
            @com.llamalad7.mixinextras.sugar.Local(argsOnly = true) net.minecraft.client.resources.sounds.SoundInstance sound,
            @com.llamalad7.mixinextras.sugar.Local net.minecraft.client.sounds.ChannelAccess.ChannelHandle handle) {{
        return original.call(future, (java.util.function.Consumer<Object>)value -> {{
            play.accept(value);
            handle.execute(channel -> TemporalAudio.started(channel, sound));
        }});
    }}''')


def tooltip_hooks(sources, mixins, minor):
    method_name = 'setTooltipForNextFrame' if minor >= 6 else 'renderTooltip'
    method = method_name + '(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;II)V'
    if minor >= 2:
        id_type = 'Identifier' if minor >= 11 else 'ResourceLocation'
        target = ('Lnet/minecraft/client/gui/GuiGraphics;' + method_name +
                  '(Lnet/minecraft/client/gui/Font;Ljava/util/List;Ljava/util/Optional;IILnet/minecraft/resources/' + id_type + ';)V')
        body = f'''    @org.spongepowered.asm.mixin.injection.ModifyArg(method = "{method}",
            at = @At(value = "INVOKE", target = "{target}"), index = 5)
    private net.minecraft.resources.{id_type} cleavetime$texture(net.minecraft.resources.{id_type} original,
            @com.llamalad7.mixinextras.sugar.Local(argsOnly = true) net.minecraft.world.item.ItemStack stack) {{
        var texture = RelicText.frame(stack);
        return texture == null ? original : texture;
    }}'''
    else:
        body = f'''    @org.spongepowered.asm.mixin.Unique private int[] cleavetime$colors;

    @com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod(method = "{method}")
    private void cleavetime$palette(net.minecraft.client.gui.Font font, net.minecraft.world.item.ItemStack stack,
            int x, int y, com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original) {{
        int[] previous = cleavetime$colors;
        cleavetime$colors = RelicText.frame(stack);
        try {{
            original.call(font, stack, x, y);
        }} finally {{
            cleavetime$colors = previous;
        }}
    }}

    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "lambda$renderTooltipInternal$4",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/inventory/tooltip/TooltipRenderUtil;renderTooltipBackground(Lnet/minecraft/client/gui/GuiGraphics;IIIII)V"))
    private void cleavetime$background(net.minecraft.client.gui.GuiGraphics gui, int x, int y, int width, int height,
            int z, com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original) {{
        int[] colors = cleavetime$colors;
        if (colors == null) {{
            original.call(gui, x, y, width, height, z);
            return;
        }}
        int left = x - 3, top = y - 3, right = x + width + 3, bottom = y + height + 3;
        gui.fillGradient(left - 1, top, right + 1, bottom, z, colors[0], colors[1]);
        gui.fill(left, top - 1, right, top, z, colors[0]);
        gui.fill(left, bottom, right, bottom + 1, z, colors[1]);
        gui.fillGradient(left, top + 1, left + 1, bottom - 1, z, colors[2], colors[3]);
        gui.fillGradient(right - 1, top + 1, right, bottom - 1, z, colors[2], colors[3]);
        gui.fill(left, top, right, top + 1, z, colors[2]);
        gui.fill(left, bottom - 1, right, bottom, z, colors[3]);
    }}'''
    add(sources, mixins, 'SpellTooltipMixin', 'net.minecraft.client.gui.GuiGraphics', body)


def apply(sources, resources, minor, mixins):
    for path, text in list(sources.items()):
        if path.startswith('client/'):
            sources[path] = client(path, text, minor)
    sources['mixin/WardCameraMixin.java'] = camera(sources['mixin/WardCameraMixin.java'], minor)
    input_hooks(sources, mixins, minor)
    actor_hooks(sources, mixins, minor)
    world_hooks(sources, mixins, minor)
    audio_hooks(sources, mixins, minor)
    tooltip_hooks(sources, mixins, minor)
    for name in ('HolySwordArmsMixin', 'HolySwordItemLayerMixin'):
        path = 'mixin/' + name + '.java'
        sources[path] = sources[path].replace('state.partialTick', 'net.minecraft.client.Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false)')
    if minor >= 6:
        path = 'client/SlashInscription.java'
        sources[path] = sources[path].replace('gui.submitGuiElementRenderState(', '((dev.cleavetime.mixin.SpellGuiAccessor)(Object)gui).cleavetime$state().submitGuiElement(')
        mixins['client'].append('SpellGuiAccessor')
        sources['mixin/SpellGuiAccessor.java'] = '''package dev.cleavetime.mixin;

@org.spongepowered.asm.mixin.Mixin(net.minecraft.client.gui.GuiGraphics.class)
public interface SpellGuiAccessor {
    @org.spongepowered.asm.mixin.gen.Accessor("guiRenderState")
    net.minecraft.client.gui.render.state.GuiRenderState cleavetime$state();
}
'''
    path = 'fabric/RenderHooks.java'
    text = sources[path]
    if minor < 2:
        text = text.replace('game.getDeltaTracker()', 'game.getTimer()')
    if minor >= 9:
        text = text.replace('MultiBufferSource', 'SubmitNodeCollector')
        text = text.replace('AFTER_ENTITIES -> MobPieces.draw(frame);', 'AFTER_ENTITIES -> {\n                MobPieces.draw(frame);\n                EaPressure.draw(frame);\n                WardLight.draw(frame);\n            }')
        text = text.replace('            case AFTER_BLOCK_ENTITIES -> {\n                EaPressure.draw(frame);\n                WardLight.draw(frame);\n            }\n', '')
        text = text.replace('AFTER_BLOCK_ENTITIES, ', '')
    sources[path] = text.replace('        FoldControls.register();', '''        FoldControls.register();
        net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback.EVENT.register(
                (stack, context, flags, lines) -> RelicText.describe(stack, lines));''')
