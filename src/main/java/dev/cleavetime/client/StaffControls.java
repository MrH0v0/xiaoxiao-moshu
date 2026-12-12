package dev.cleavetime.client;

import com.mojang.math.Axis;
import dev.cleavetime.ea.EaCast;
import dev.cleavetime.ea.EaSignal;
import dev.cleavetime.vault.VaultSignal;
import dev.cleavetime.explosion.ExplosionCast;
import dev.cleavetime.fold.FoldField;
import dev.cleavetime.net.SpellNet;
import dev.cleavetime.net.SpellNet.Action;
import dev.cleavetime.net.SpellNet.Mode;
import dev.cleavetime.net.MindMenu;
import dev.cleavetime.sword.ProjectedSword;
import dev.cleavetime.sword.SwordForm;
import java.util.List;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = "cleavetime", value = Dist.CLIENT)
public final class StaffControls {
    private static final Matrix4f inverse = new Matrix4f();
    private static Vec3 cameraEye;
    private static int heldSlot = -1, spellSlot = -1;
    private static Mode mode = Mode.CLEAVE, heldMode;
    private static boolean eaLiftRequested;
    private static boolean projectionReady;
    private static int tabTicks = -1, modeGrace;
    private static final int RESULT_DELAY_MS = 100;
    private static int resultTicks;
    private static int clockNoticeTicks;
    private static Component clockNotice;
    private static boolean awaitingReveal, swingFramePending, contactPose;
    private static long releasedAt, revealTime, showResultAfter;
    private static int gestureSlot = -1;
    private static PalmRelief relief;
    static PalmRelief relief() { return relief; }
    private static PalmEclipse eclipse;
    static PalmEclipse eclipse() { return eclipse; }

    // A large cut can take several ticks. Hold the split sun until the real world cue arrives.
    static double eclipseEnd() {
        if (releasedAt == 0) return -1;
        long time = now();
        return Math.min(time - releasedAt, 110 + (awaitingReveal ? 0 : time - revealTime)) / 50.0;
    }
    private static float strokeX, strokeY, preparation;
    private static Component cutResult = Component.empty(), pendingCutResult;
    private static Object level;

    static boolean holding(Minecraft game) {
        return game.player != null && SpellNet.canChannel(game.player)
                && (!game.player.getMainHandItem().isEmpty() || spellSlot == game.player.getInventory().selected);
    }

    static Mode activeMode(Minecraft game) {
        Mode item = SpellNet.relic(game.player.getMainHandItem());
        return item == null ? mode : item;
    }

    private static boolean canHold(Minecraft game) {
        return holding(game) && game.isWindowActive() && game.getOverlay() == null
                && game.screen == null && heldSlot == game.player.getInventory().selected
                && activeMode(game) == heldMode;
    }

    static boolean available(Minecraft game) {
        return game.player != null && SpellNet.canCast(game.player) && game.isWindowActive() && game.getOverlay() == null;
    }
    static boolean holdingHour(int h) { return heldMode==Mode.TIME && MindMenu.clientHour()==h; }

    private static long now() { return net.minecraft.Util.getMillis(); }

    private static void resetGesture() {
        releasedAt = revealTime = showResultAfter = 0;
        preparation = 0;
        gestureSlot = -1;
        relief = null;
        eclipse = null;
        awaitingReveal = swingFramePending = contactPose = false;
        pendingCutResult = null;
        resultTicks = clockNoticeTicks = 0;
    }

    static double strokeAngle() { return preparation > 0 ? Math.atan2(-strokeY,strokeX) : .38; }

    static boolean needsSwingFrame() { return swingFramePending; }

    static void onCleaveContact() {
        if (releasedAt != 0) {
            contactPose = true;
            if (relief != null) relief.contact(now());
        }
    }

    static void onCleaveRevealed() {
        if (awaitingReveal) revealTime = now();
        awaitingReveal = false;
    }

    // Called after a color world frame, including the equipped hand, and before the HUD.
    static void onCleaveWorldFrame(boolean waitingForContact) {
        swingFramePending = false;
        if (pendingCutResult == null || waitingForContact) return;
        if (showResultAfter == 0) {
            onCleaveRevealed(); // A successful cut can have no visible blade contact.
            showResultAfter = now() + RESULT_DELAY_MS;
        } else if (now() >= showResultAfter) {
            cutResult = pendingCutResult;
            pendingCutResult = null;
            resultTicks = 24;
            Minecraft.getInstance().getNarrator().say(cutResult);
        }
    }

    static void transformGesture(com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.world.entity.HumanoidArm arm) {
        var game = Minecraft.getInstance();
        if (!available(game) || game.level != level || gestureSlot != game.player.getInventory().selected
                || arm != game.player.getMainArm()) return;
        if (releasedAt == 0) {
            if (!(game.screen instanceof AimScreen aim)) return;
            aim.prepare(aim.path.vertices());
        }
        float side = arm == net.minecraft.world.entity.HumanoidArm.RIGHT ? 1 : -1;
        float along = -0.42f * preparation, lower = 0, engaged = preparation;
        if (releasedAt != 0) {
            float age = now() - releasedAt;
            float travel = contactPose ? 1 : Mth.clamp((age + 20) / 100f, 0, 1);
            float recovery = awaitingReveal ? 0 : Mth.clamp(
                    (now() - Math.max(releasedAt + 115, revealTime)) / 170f, 0, 1);
            recovery = recovery * recovery * (3 - 2 * recovery);
            along = Mth.lerp(travel, along, 0.65f) * (1 - recovery);
            lower = travel * (1 - recovery);
            engaged = Mth.lerp(travel, preparation, 1f) * (1 - recovery);
        }
        // The open hand and its seal sweep together along the last segment.
        pose.translate(-side * .18f * engaged + strokeX * along * .17f,
                -.035f * lower - strokeY * along * .13f, -.12f * engaged);
        pose.translate(side * .56f, -.52f, -.72f);
        pose.mulPose(Axis.ZP.rotationDegrees(-strokeX * along * 15));
        pose.mulPose(Axis.XP.rotationDegrees(strokeY * along * 10));
        pose.translate(-side * .56f, .52f, .72f);
    }

    @SubscribeEvent
    public static void captureCamera(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            event.getProjectionMatrix().mul(event.getModelViewMatrix(), inverse).invert();
            // View bobbing can translate the optical centre inside the supplied projection.
            // In homogeneous clip space the perspective eye has only a nonzero Z component.
            Vector4f eye = inverse.transform(new Vector4f(0,0,1,0));
            projectionReady = Float.isFinite(eye.w) && Math.abs(eye.w) > 1e-6f;
            if (projectionReady) cameraEye = event.getCamera().getPosition().add(eye.x/eye.w, eye.y/eye.w, eye.z/eye.w);
        }
    }

    private static Vec3 ray(double x, double y, int width, int height) {
        float nx = (float)(2 * x / width - 1);
        float ny = (float)(1 - 2 * y / height);
        Vector4f near = inverse.transform(new Vector4f(nx, ny, -1, 1));
        Vector4f far = inverse.transform(new Vector4f(nx, ny, 0.5f, 1));
        near.div(near.w);
        far.div(far.w);
        return new Vec3(far.x - near.x, far.y - near.y, far.z - near.z).normalize();
    }

    @SubscribeEvent
    public static void key(InputEvent.Key event) {
        Minecraft game = Minecraft.getInstance();
        // Consume the binding before a right-button release in the same tick.
        switchFoldIfPressed(game);
        if (event.getKey() == GLFW.GLFW_KEY_ESCAPE && event.getAction() == GLFW.GLFW_PRESS) endHold(false);
        if (event.getKey() != GLFW.GLFW_KEY_TAB) return;
        if (event.getAction() == GLFW.GLFW_RELEASE) tabTicks = -1;
        else if (event.getAction() == GLFW.GLFW_PRESS && available(game) && game.screen == null
                && game.mouseHandler.isMouseGrabbed()) tabTicks = 0;
    }

    private static void switchFoldIfPressed(Minecraft game) {
        if (!FoldControls.switchPressed() || !mode.fold() || !holding(game) || !available(game)
                || game.screen != null || !game.mouseHandler.isMouseGrabbed()) return;
        tabTicks = -1;
        select(mode == Mode.FOLD ? Mode.FOLD_AUTO : Mode.FOLD);
    }

    static void select(Mode next) {
        Minecraft game = Minecraft.getInstance();
        spellSlot = game.player.getInventory().selected;
        if (mode == next) return;
        if (next.fold()) sendCurrentRotation(game);
        if (next.fold() && heldMode != null && heldMode.fold() && canHold(game)) {
            heldMode = next;
            PalmCasting.begin(game, next);
        } else endHold(false);
        mode = next;
        resetGesture();
        modeGrace = 12;
        SpellNet.send(next.select);
    }

    static void loadHour(int hour) {
        spellSlot = Minecraft.getInstance().player.getInventory().selected;
        endHold(false);
        mode=Mode.TIME;
        resetGesture();
        modeGrace=12;
        MindMenu.send(hour);
    }

    private static boolean openingSwordStation(Minecraft game) {
        if (heldMode != null || game.player.isSecondaryUseActive()
                || !(game.player.getMainHandItem().getItem() instanceof ProjectedSword)
                || !(game.hitResult instanceof BlockHitResult block) || block.getType() != HitResult.Type.BLOCK)
            return false;
        var state = game.level.getBlockState(block.getBlockPos());
        return state.is(Blocks.ENCHANTING_TABLE) || state.is(BlockTags.ANVIL) || state.is(Blocks.GRINDSTONE);
    }

    @SubscribeEvent
    public static void mouse(InputEvent.MouseButton.Pre event) {
        if(event.getButton()==GLFW.GLFW_MOUSE_BUTTON_LEFT && event.getAction()==GLFW.GLFW_PRESS
                && mode==Mode.TIME && MindMenu.clientHour()==10) {
            var game=Minecraft.getInstance();
            if(game.screen==null && holding(game) && available(game) && game.player.isShiftKeyDown() && dev.cleavetime.time.HourField.in(game.level).stream()
                    .anyMatch(f->f.hour()==10 && f.owner().equals(game.player.getUUID()) && f.end()>game.level.getGameTime())) {
                sendCurrentRotation(game);
                SpellNet.send(Action.HOUR_CUT);
                game.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                event.setCanceled(true);
                return;
            }
        }
        if (event.getButton() != GLFW.GLFW_MOUSE_BUTTON_RIGHT) return;
        Minecraft game = Minecraft.getInstance();
        if (heldMode != null && heldMode.fold()) switchFoldIfPressed(game);
        if (event.getAction() == GLFW.GLFW_RELEASE && heldMode != null) {
            boolean release = canHold(game);
            if (release && heldMode.fold()) sendCurrentRotation(game);
            endHold(release);
            event.setCanceled(true);
            return;
        }
        if (game.screen != null || game.getOverlay() != null || !game.isWindowActive() || !holding(game)) return;
        if (event.getAction() != GLFW.GLFW_PRESS || openingSwordStation(game)) return;
        event.setCanceled(true);
        tabTicks = -1;
        Mode mode = activeMode(game);
        if (!game.mouseHandler.isMouseGrabbed()) {
            game.mouseHandler.grabMouse();
            if (mode != Mode.EA) return;
        }
        if (heldMode==null && (mode==Mode.VAULT || mode==Mode.VAULT_SKY)) {
            boolean recall=(event.getModifiers() & GLFW.GLFW_MOD_ALT)!=0;
            if (recall || VaultSignal.station(game.player.getId())!=null) {
                SpellNet.send(recall ? Action.VAULT_RECALL : Action.VAULT_FIRE);
                return;
            }
            if (game.options.keyShift.isDown() || game.player.isShiftKeyDown()) {
                sendCurrentRotation(game);
                SpellNet.send(Action.VAULT_PARK);
                return;
            }
        }
        if (!mode.cleave()) {
            if (heldMode == null) {
                PalmCasting.begin(game, mode);
                heldMode = mode;
                eaLiftRequested = false;
                heldSlot = game.player.getInventory().selected;
                sendCurrentRotation(game);
                SpellNet.send(mode.treasury() ? Action.VAULT_PRESS :
                        mode == Mode.EA ? Action.EA_PRESS : mode == Mode.EXPLOSION ? Action.EXPLOSION_PRESS : mode.fold() ? Action.FOLD_PRESS : mode == Mode.TIME ? Action.TIME_PRESS :
                        mode == Mode.RHO_AIAS ? Action.WARD_PRESS : Action.SWORD_PRESS);
            }
        } else {
            sendCurrentRotation(game);
            PalmCasting.begin(game, mode);
            SpellNet.send(Action.AIM);
            game.setScreen(new AimScreen());
        }
    }

    // A right press may land between movement packets just after a fast camera turn.
    private static void sendCurrentRotation(Minecraft game) {
        game.getConnection().send(new ServerboundMovePlayerPacket.Rot(
                game.player.getYRot(), game.player.getXRot(), game.player.onGround()));
    }

    private static void endHold(boolean release) {
        if (heldMode == null) return;
        PalmCasting.end(release);
        var game = Minecraft.getInstance();
        if (heldMode == Mode.TIME && MindMenu.clientHour()==12) TemporalAudio.endHold();
        if (heldMode == Mode.EA && game.player != null) {
            var hold = EaSignal.held(game.level, game.player.getId());
            if (!release || hold == null || game.level.getGameTime() - hold.started() < hold.readyTicks())
                EaSignal.dismissHold(game.level, game.player.getId());
        }
        if (game.getConnection() != null) {
            if (release && (heldMode.treasury() || heldMode == Mode.EA || heldMode.sword != null || heldMode==Mode.TIME && MindMenu.clientHour()!=12)) sendCurrentRotation(game);
            SpellNet.send(!release ? Action.CANCEL : heldMode.treasury() ? Action.VAULT_RELEASE :
                    heldMode == Mode.EA ? Action.EA_RELEASE : heldMode == Mode.EXPLOSION ? Action.EXPLOSION_RELEASE : heldMode.fold() ? Action.FOLD_RELEASE :
                    heldMode == Mode.TIME ? Action.TIME_RELEASE : heldMode == Mode.RHO_AIAS ? Action.WARD_RELEASE : Action.SWORD_RELEASE);
        }
        heldMode = null;
        heldSlot = -1;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        SpellNet.clearClientState();
        mode = Mode.CLEAVE;
        spellSlot = -1;
        PalmCasting.end(false);
        heldMode = null;
        projectionReady = false;
        heldSlot = -1;
        modeGrace = resultTicks = 0;
        tabTicks = -1;
        resetGesture();
        level = null;
    }

    @SubscribeEvent
    public static void interaction(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft game = Minecraft.getInstance();
        if (event.isUseItem() && holding(game) && !openingSwordStation(game)) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft game = Minecraft.getInstance();
        if (game.level != level) {
            if (game.screen instanceof AimScreen aim) aim.onClose();
            resetGesture();
            level = game.level;
            endHold(false);
            PalmCasting.end(false);
            SpellNet.clearClientState();
            if (game.level!=null && game.player!=null && game.getConnection()!=null) MindMenu.send(MindMenu.SYNC);
            projectionReady = false;
            modeGrace = resultTicks = 0;
            tabTicks = -1;
        }
        if (game.level == null) return;
        VaultSignal.expire(game.level);
        dev.cleavetime.time.HourField.expire(game.level);
        dev.cleavetime.time.HourTrace.expire(game.level);
        if (modeGrace > 0) modeGrace--;
        else if (game.player != null && game.player.getMainHandItem().isEmpty()) mode = SpellNet.clientState().mode();
        if (gestureSlot >= 0 && (!available(game) || gestureSlot != game.player.getInventory().selected)) resetGesture();
        if (awaitingReveal && pendingCutResult == null && !CasterImpact.waitingForReveal()
                && now() - releasedAt > 2500) onCleaveRevealed();
        if (resultTicks > 0 && !awaitingReveal) resultTicks--;
        if (clockNoticeTicks > 0)
            clockNoticeTicks = holding(game) && activeMode(game) == Mode.TIME ? clockNoticeTicks - 1 : 0;
        if (!available(game) || game.screen != null) tabTicks = -1;
        if (heldMode != null && !canHold(game)) endHold(false);
        switchFoldIfPressed(game); // Also support mouse-button bindings.
        if (heldMode == Mode.EA && !eaLiftRequested && game.options.keyJump.isDown()) {
            eaLiftRequested = true;
            SpellNet.send(Action.EA_RISE);
        }
        if (game.screen instanceof StaffScreen screen && !available(game)) screen.onClose();
        if (game.screen instanceof AimScreen aim && aim.endedOnServer()) aim.onClose();
        if (tabTicks >= 0 && ++tabTicks >= 4) {
            tabTicks = -1;
            endHold(false);
            game.setScreen(new SpellWheelScreen());
        }
    }

    @SubscribeEvent
    public static void hideItemName(RenderGuiLayerEvent.Pre event) {
        if (event.getName().equals(VanillaGuiLayers.SELECTED_ITEM_NAME)
                && (Minecraft.getInstance().screen instanceof StaffScreen || holding(Minecraft.getInstance())))
            event.setCanceled(true);
    }

    @SubscribeEvent
    public static void cutFeedback(ClientChatReceivedEvent.System event) {
        if (!event.isOverlay() || !(event.getMessage().getContents() instanceof TranslatableContents text)) return;
        String key = text.getKey();
        Mode source = switch (key) {
            case "message.cleavetime.sun", "message.cleavetime.moon", "message.cleavetime.gash", "message.cleavetime.mob_cut", "message.cleavetime.mob_gash" -> {
                if (holding(Minecraft.getInstance())) {
                    event.setCanceled(true);
                    if (mode.cleave()) {
                        pendingCutResult = event.getMessage();
                        showResultAfter = 0;
                    }
                }
                yield null;
            }
            case "message.cleavetime.short_swipe", "message.cleavetime.no_cut" -> {
                onCleaveRevealed();
                yield Mode.CLEAVE;
            }
            case "message.cleavetime.explosion_aim" -> Mode.EXPLOSION;
            case "message.cleavetime.fold_target" -> Mode.FOLD;
            case "hud.cleavetime.vault_recalled", "hud.cleavetime.sky_blocked" -> Mode.VAULT;
            case "mind.cleavetime.loaded", "message.cleavetime.history_unavailable" -> Mode.TIME;
            default -> key.startsWith("mind.cleavetime.h") || key.startsWith("message.cleavetime.time_") ? Mode.TIME : null;
        };
        if (source == null) return;
        var message = event.getMessage().copy().withColor(RelicText.color(source));
        var game = Minecraft.getInstance();
        // When the clock owns the hotbar, replace the idle hint instead of stacking another
        // copy of the hour above it. Keep late notices for other slots on vanilla's action bar.
        boolean loaded = key.equals("mind.cleavetime.loaded");
        if (source == Mode.TIME && game.screen == null && !game.options.hideGui && holding(game) && activeMode(game) == Mode.TIME
                && (loaded || key.startsWith("mind.cleavetime.h" + MindMenu.clientHour() + "."))) {
            clockNotice = message;
            clockNoticeTicks = loaded ? 18 : 54;
            event.setCanceled(true);
            game.getNarrator().say(message);
        } else {
            event.setMessage(message);
        }
    }

    private static Component power(double power) {
        return RelicText.value(power >= SwordForm.MAX_POWER ? Integer.toString(SwordForm.MAX_POWER)
                : String.format(java.util.Locale.ROOT, "%.2f", power));
    }

    private static void stationMeter(GuiGraphics gui, Minecraft game, VaultSignal station) {
        // This stays visible while the player uses other items. Measure from the original
        // feet position, just as the server does, so crouching cannot shift the boundary.
        double left=station.anchor().remaining(game.player.position());
        boolean queued=station.anchor().queued();
        int tint=queued?0xffedb1:left<=4?0xff8758:0xffd680;
        int x=8, y=8;
        Component label=queued ? Component.translatable("hud.cleavetime.vault_pending")
                : Component.translatable("hud.cleavetime.vault_distance", (int)Math.ceil(left));
        int width=game.font.width(label)+12;
        gui.fill(x-3,y-3,x+width+3,y+13,0x92200f10);
        gui.fill(x-3,y+11,x+width+3,y+12,0x80513620);
        double ratio=queued?1:left/dev.cleavetime.vault.VaultPattern.STATION_RANGE;
        gui.fill(x-3,y+11,x-3+(int)Math.ceil((width+6)*ratio),y+12,0xff000000|tint);
        for(int row=-3;row<=3;row++) {
            int d=3-Math.abs(row);
            gui.fill(x+3-d,y+4+row,x+4+d,y+5+row,0xff000000|tint);
        }
        gui.fill(x+3,y+3,x+4,y+6,0xff804021);
        gui.drawString(game.font,label,x+12,y,tint);
    }

    @SubscribeEvent
    public static void hud(RenderGuiEvent.Post event) {
        Minecraft game = Minecraft.getInstance();
        if (game.player == null || game.screen != null || game.options.hideGui) return;
        FoldField fold = FoldField.active(game.player);
        if (fold != null) FoldControls.timer(event.getGuiGraphics(),game,fold);
        var station=VaultSignal.station(game.player.getId());
        if (station!=null) stationMeter(event.getGuiGraphics(),game,station);
        if (!holding(game)) return;
        Mode mode = activeMode(game);
        if (mode.cleave() && (awaitingReveal || pendingCutResult != null || now() - revealTime < RESULT_DELAY_MS
                || releasedAt != 0 && resultTicks == 0 && now() - releasedAt < 295)) return;
        var state = SpellNet.clientState();
        GuiGraphics gui = event.getGuiGraphics();
        int cx = gui.guiWidth()/2, y = gui.guiHeight()-55;
        Component status;
        if ((mode==Mode.VAULT || mode==Mode.VAULT_SKY) && station!=null) {
            long age=game.level.getGameTime()-station.opened();
            int full=station.canopy()?dev.cleavetime.vault.VaultPattern.SKY_READY:dev.cleavetime.vault.VaultPattern.FULL;
            status=station.anchor().queued() ? Component.translatable("hud.cleavetime.vault_committed")
                    : Component.translatable(age>=full?"hud.cleavetime.vault_parked":"hud.cleavetime.vault_parking",
                            RelicText.value(station.shots().size()));
        } else if (mode == Mode.CHAIN) {
            var lock=VaultSignal.tether(game.player.getId());
            long now=game.level.getGameTime();
            if (heldMode==mode) {
                var f=dev.cleavetime.vault.VaultPattern.Frame.of(game.player,1);
                var target=dev.cleavetime.vault.HeavenChain.select(game.player,f);
                status=target==null ? Component.translatable("hud.cleavetime.chain_aim")
                        : Component.translatable("hud.cleavetime.chain_lock",
                                game.font.plainSubstrByWidth(target.getDisplayName().getString(), Math.min(128, cx)));
            } else if (lock!=null && lock.end()>now) {
                status=now<lock.start()+dev.cleavetime.vault.HeavenChain.TRAVEL
                        ? Component.translatable("hud.cleavetime.chain_flight")
                        : Component.translatable("hud.cleavetime.chain_bound",RelicText.value((lock.end()-now+19)/20));
            } else status=Component.translatable("hud.cleavetime.chain");
        } else if (mode==Mode.VAULT_SKY) {
            var open=VaultSignal.held(game.player.getId());
            int n=VaultEffects.ready(game.player);
            boolean full=open!=null && game.level.getGameTime()-open.opened()>=dev.cleavetime.vault.VaultPattern.SKY_READY;
            status=open==null ? Component.translatable("hud.cleavetime.vault_sky")
                    : n==0 ? Component.translatable("hud.cleavetime.sky_blocked")
                    : Component.translatable(full?"hud.cleavetime.sky_ready":"hud.cleavetime.sky_open",RelicText.value(n));
        } else if (mode == Mode.VAULT) {
            int n = VaultEffects.ready(game.player);
            status = n == 0 ? Component.translatable("hud.cleavetime.vault")
                    : Component.translatable("hud.cleavetime.vault_ready", RelicText.value(n));
        } else if (mode == Mode.EA) {
            int actor = game.player.getId();
            var hold = EaSignal.held(game.level, actor);
            if (hold == null && EaSignal.releases(game.level).stream().anyMatch(wave -> wave.actor() == actor)) return;
            long age = hold == null ? -1 : game.level.getGameTime() - hold.started();
            String key = age < 0 ? "ea" : hold.summoning() && age < EaCast.DRAW_TICKS ? "ea_draw"
                    : age < hold.readyTicks() ? "ea_rise" : "ea_ready";
            status = hold != null && age >= hold.readyTicks()
                    ? Component.translatable("hud.cleavetime.ea_ready", RelicText.inscription("ea"), power(hold.powerAt(age)))
                    : Component.translatable("hud.cleavetime." + key);
        } else if (mode == Mode.EXPLOSION) {
            var cast = ExplosionCast.get(game.level, game.player.getUUID());
            if (cast == null || cast.stage() != ExplosionCast.Stage.CHANT)
                status = Component.translatable("hud.cleavetime.explosion");
            else {
                long left = cast.opened() + ExplosionCast.CHARGE - game.level.getGameTime();
                status = left > ExplosionCast.CHARGE ? Component.translatable("hud.cleavetime.project_staff")
                        : left > 0 ? Component.translatable("hud.cleavetime.explosion_chant", RelicText.value((left+19)/20))
                        : Component.translatable("hud.cleavetime.explosion_ready", RelicText.inscription("explosion_staff"));
            }
        } else if (mode == Mode.RHO_AIAS) {
            var ward = dev.cleavetime.ward.WardFrame.get(game.level, game.player.getUUID());
            status = Component.translatable("hud.cleavetime.ward");
            if (heldMode == mode && ward != null && !ward.released()) {
                long age=game.level.getGameTime()-ward.opened();
                int standing=dev.cleavetime.ward.WardGeometry.standing(ward.mask(),age);
                SpellWheelScreen.countMark(gui,cx,y-11,standing);
                status=Component.translatable(age<dev.cleavetime.ward.WardGeometry.FULLY_OPEN
                        ? "hud.cleavetime.ward_forming" : "hud.cleavetime.ward_layers",RelicText.value(standing));
            }
        } else if (mode.fold()) {
            status = FoldControls.hint(gui,game,mode,heldMode == mode && state.aiming(),fold);
        } else if (mode.sword != null) {
            int ticks = state.mode() == mode ? state.swordTicks() : -1;
            if (ticks < 0 && state.introTicks()<0 && SwordEffects.discharging(mode.sword)) return;
            Component name = Component.translatable(mode == Mode.MORGAN ? "item.cleavetime.morgan" : "item.cleavetime.excalibur")
                    .withColor(RelicText.color(mode));
            if (state.mode()==mode && state.introTicks()>=0)
                status = Component.translatable(state.introTicks()<mode.sword.projectionTicks()
                        ? "hud.cleavetime.project_sword" : "hud.cleavetime.catch_sword", name);
            else if (ticks < 0) {
                boolean held = !game.player.getMainHandItem().isEmpty();
                status = Component.translatable(held ? "hud.cleavetime.held_sword" : "hud.cleavetime.sword",
                        name, RelicText.value(mode.sword.chargeTicks / 20));
                if (held && game.options.getCameraType().isFirstPerson()) {
                    SwordRelic.heldHint(gui, game.font, status, game.player.getMainArm(), cx, y, RelicText.color(mode));
                    return;
                }
            } else if (ticks < mode.sword.chargeTicks) status = Component.translatable("hud.cleavetime.sword_charging",
                    name, RelicText.value((mode.sword.chargeTicks - ticks + 19) / 20));
            else status = Component.translatable(ticks >= mode.sword.fullChargeTicks()
                    ? "hud.cleavetime.sword_peak" : "hud.cleavetime.sword_ready", name, power(mode.sword.power(ticks)));
            if (ticks >= 0) SwordRelic.covenant(gui,cx,y-11,ticks >= mode.sword.chargeTicks ? 2 : mode == Mode.MORGAN ? 1 : 0);
        } else if (mode.cleave()) status = resultTicks > 0 ? cutResult : Component.translatable(mode == Mode.SKY ? "hud.cleavetime.sky" : mode == Mode.UNBOUND ? "hud.cleavetime.unbound" : "hud.cleavetime.cut");
        else if (clockNoticeTicks > 0 && (MindMenu.clientHour() != 12 || state.phase() == SpellNet.Phase.IDLE)) status = clockNotice;
        else if (MindMenu.clientHour()!=12) {
            int h=MindMenu.clientHour();
            status=Component.translatable("mind.cleavetime.equipped",SpellWheelScreen.hourName(h),
                    Component.translatable("mind.cleavetime.h"+h+".hint").withColor(0xffefdc));
        }
        else switch (state.phase()) {
            case CHARGING -> status = Component.translatable("hud.cleavetime.charging",
                    RelicText.value((SpellNet.CAST_TICKS - state.ticks() + 19) / 20));
            case READY -> status = Component.translatable("hud.cleavetime.ready");
            case RELEASED, CANCELLED -> { return; }
            default -> status = Component.translatable("hud.cleavetime.time");
        }
        RelicText.hint(gui, game.font, status.getVisualOrderText(), cx, y, RelicText.color(mode));
    }

    private static void aimGuide(GuiGraphics gui, List<SwipePath.Point> points) {
        if (points.size() < 2) return;
        var pose = gui.pose();
        for (int i = 1; i < points.size(); i++) {
            var a = points.get(i-1);
            var b = points.get(i);
            int length = (int)Math.round(a.distance(b));
            pose.pushPose();
            pose.translate(a.x(), a.y(), 0);
            pose.mulPose(Axis.ZP.rotation((float)Math.atan2(b.y()-a.y(), b.x()-a.x())));
            gui.fill(0, 0, length, 1, 0xcaeee9ef);
            gui.fill(0, 1, length, 2, 0x82362c46);
            if (i == points.size()-1) {
                gui.fill(Math.max(0,length-4), -1, length, 0, 0xcdad86df);
                gui.fill(length-1, -1, length+1, 1, 0xfffaf2ff);
            }
            pose.popPose();
        }
    }

    static abstract class StaffScreen extends Screen {
        StaffScreen(String key) { super(Component.translatable(key)); }
        @Override public boolean isPauseScreen() { return false; }
        @Override public boolean keyPressed(int key, int scan, int mods) {
            var game = Minecraft.getInstance();
            for (int slot = 0; slot < game.options.keyHotbarSlots.length; slot++) {
                if (game.options.keyHotbarSlots[slot].matches(key, scan) && game.player != null) {
                    game.player.getInventory().selected = slot;
                    onClose();
                    return true;
                }
            }
            return super.keyPressed(key, scan, mods);
        }
    }

    public static void sampleCursor(long window,double x,double y) {
        var game=Minecraft.getInstance();
        if (!(game.screen instanceof AimScreen aim) || !game.isWindowActive() || game.getOverlay()!=null) return;
        var display=game.getWindow();
        if (display.getWindow()!=window || aim.width<=0 || aim.height<=0) return;
        aim.sample(x*aim.width/display.getScreenWidth(),y*aim.height/display.getScreenHeight());
    }

    private static final class AimScreen extends StaffScreen {
        private final CameraType previousCamera;
        private final SwipePath path = new SwipePath(SpellNet.MAX_STROKE_POINTS);
        private boolean sent, acknowledged;
        private int awaiting;
        AimScreen() {
            super("hud.cleavetime.aim");
            var game = Minecraft.getInstance();
            resetGesture();
            gestureSlot = game.player.getInventory().selected;
            previousCamera = game.options.getCameraType();
            if (previousCamera != CameraType.FIRST_PERSON) {
                game.options.setCameraType(CameraType.FIRST_PERSON);
                projectionReady = false;
            }
        }
        @Override protected void init() {
            // Vanilla grabs the pointer at the crosshair; opening this screen releases it there.
            if (path.vertices().isEmpty()) path.add(width/2.0, height/2.0);
        }
        @Override public void resize(Minecraft game, int w, int h) { onClose(); }
        private void sample(double x, double y) {
            path.add(Mth.clamp(x, 0, width), Mth.clamp(y, 0, height));
        }
        boolean endedOnServer() {
            awaiting++;
            if (SpellNet.clientState().aiming()) {
                acknowledged = true;
                return false;
            }
            return acknowledged || awaiting > 100;
        }
        @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
            if (vertical != 0 && minecraft.player != null) {
                minecraft.player.getInventory().swapPaint(vertical);
                onClose();
            }
            return true;
        }
        private void prepare(List<SwipePath.Point> points) {
            if (mode == Mode.SKY) {
                if (eclipse == null) eclipse = new PalmEclipse();
                eclipse.trace(points, height);
            }
            if (mode == Mode.UNBOUND && projectionReady) {
                if (relief == null) relief = PalmRelief.sample(minecraft, cameraEye, (u,v) -> ray(u,v,1,1));
                relief.trace(points, width, height);
            }
            preparation = (float)Math.min(1, path.length() / Math.max(12, height * .15));
            if (points.size() < 2) return;
            var a = points.get(points.size()-2);
            var b = points.getLast();
            double distance = a.distance(b);
            if (distance < .01) return;
            strokeX = (float)((b.x()-a.x())/distance);
            strokeY = (float)((b.y()-a.y())/distance);
        }

        @Override public boolean mouseReleased(double x, double y, int button) {
            if (button != GLFW.GLFW_MOUSE_BUTTON_RIGHT) return true;
            sample(x,y);
            var points = path.vertices();
            if (available(minecraft) && projectionReady && gestureSlot == minecraft.player.getInventory().selected
                    && points.size() >= 2 && path.length() >= Math.max(5, Math.min(width,height)*.018)) {
                prepare(points);
                releasedAt = now();
                swingFramePending = awaitingReveal = true;
                SpellNet.cut(cameraEye, points.stream().map(p -> ray(p.x(),p.y(),width,height)).toList());
                sent = true;
            }
            onClose();
            return true;
        }
        @Override public void removed() {
            minecraft.options.setCameraType(previousCamera);
            PalmCasting.end(sent);
            if (!sent) resetGesture();
            if (!sent && minecraft.getConnection() != null) SpellNet.send(Action.CANCEL);
            sent = true;
        }
        @Override public void render(GuiGraphics gui, int x, int y, float partialTick) {
            var points = path.vertices();
            aimGuide(gui,points);
            var type=SlashInscription.Texture.TYPE;
            SlashInscription.hud(points,width,height,SlashInscription.textured(gui.bufferSource().getBuffer(type),gui.pose().last().pose()));
            gui.flush();
            RelicText.hint(gui, font, title.getVisualOrderText(), width/2, height-40, RelicText.color(mode));
        }
    }
}
