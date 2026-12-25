package dev.cleavetime.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.ea.EaCast;
import dev.cleavetime.ea.EaSignal;
import dev.cleavetime.ea.EaRift;
import dev.cleavetime.sword.SwordForm;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.util.Mth;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

@EventBusSubscriber(modid = "cleavetime", value = Dist.CLIENT)
public final class EaRelicHands {
    private static final double POINT_UNTIL = EaCast.IGNITION_TICKS + EaRift.FEED_TICKS + 3;
    private static final Matrix4f worldClip = new Matrix4f();
    private static final boolean TRACE_AIM = Boolean.getBoolean("cleavetime.ea.traceAim");
    private static AimSample lastAim;
    private static EaSignal handSignal;
    private static Vec3 muzzleOffset = Vec3.ZERO;

    public record AimSample(long releaseStarted, double age, Vec3 grip, Vec3 tip, Vec3 axis, Vec3 target,
                            Vec3 gripScreen, Vec3 tipScreen, Vec3 targetScreen, Vec3 worldTarget) {}

    public static AimSample lastAim() { return lastAim; }

    @SubscribeEvent
    public static void worldProjection(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        lastAim = null;
        worldClip.set(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
    }

    private static final double VIEW_SCALE = 1.04;
    private static final double VIEW_TAN = Math.tan(Math.toRadians(35));
    private static final double KEY_IN = EaTreasury.KEY_SEATED,
            BLADE_GRIPPED = EaTreasury.GRASP, BLADE_OUT = EaCast.DRAW_TICKS;
    // Undo PlayerRenderer's uniform model shrink so the mesh dimensions are world blocks.
    private static final double BODY_SCALE = EaStance.BODY_SCALE;
    private static final double TAU = 2 * Math.PI;
    private static final Vec3 VIEW_RIGHT = new Vec3(1, 0, 0);
    private static final Frame CARRY = new Frame(null, 0, 0, false, 0);
    private static final ViewMark VIEW_CARRY = new ViewMark(.765, .905, .99, .047, -.32);
    private static final ViewMark VIEW_RAISED = new ViewMark(.785, .875, 1.04, .070, -.19);
    private static final ViewMark VIEW_BRACED = new ViewMark(.793, .865, 1.02, .070, -.12);

    private record Frame(EaSignal.Stage stage, double time, double age, boolean fromVault, int chargedTicks) {
        boolean summoning() { return stage == EaSignal.Stage.HOLD && fromVault; }
        int ready() { return EaCast.readyTicks(fromVault); }
        double swordLift() {
            return ease((age - EaTreasury.TIP_FREE) / (BLADE_OUT - EaTreasury.TIP_FREE));
        }
        double keyTurn() {
            return summoning() ? EaKey.turn(age) : 0;
        }

        double keyOpacity() {
            return summoning() ? ease(age / 4) * (1-EaKey.retreat(age)) : 0;
        }

        double reaching() {
            return summoning() ? ease((age - EaTreasury.REACH) / (BLADE_GRIPPED - EaTreasury.REACH))
                    * (1 - ease((age - BLADE_GRIPPED) / 6)) : 0;
        }

        double recoil() {
            return summoning() ? ease((age - BLADE_GRIPPED) / 4) * (1 - ease((age - EaTreasury.LIFT) / 8)) : 0;
        }

        double bladeClip() {
            if (!summoning() || age >= BLADE_OUT) return EaRelic.TIP + .003;
            return EaTreasury.exposed(age);
        }

        double raised() {
            if (stage == EaSignal.Stage.HOLD) {
                return summoning() ? ease(age / KEY_IN) : ease((age - 1) / 16);
            }
            if (stage == EaSignal.Stage.RELEASE) {
                return 1 - ease((age - POINT_UNTIL) / (EaCast.RECOVERY_TICKS - POINT_UNTIL));
            }
            return 0;
        }

        double loadShoulder() {
            return stage == EaSignal.Stage.RELEASE ? ease(age / 1.8) * (1 - ease((age - 1.8) / 3.2)) : 0;
        }

        // Spend the first two ticks loading the shoulder. Seat the point before ignition
        // so the long hold reads as a deliberate strike followed by sustained pressure.
        double delivery() {
            return stage == EaSignal.Stage.RELEASE ? releaseStroke(age) : 0;
        }

        double push() { return raised() * delivery(); }

        double pressureBrace() {
            if (stage == null) return 0;
            boolean holding = stage == EaSignal.Stage.HOLD;
            double held = holding ? age : chargedTicks;
            double stored = EaCast.overdrive(EaCast.powerAt(held, fromVault));
            double crest = held - ready() - SwordForm.OVERCHARGE_TICKS;
            double catchAtLimit = ease(crest / 1.8) * (1 - ease((crest - 1.8) / 6.2));
            return (stored + .64 * catchAtLimit) * (holding ? 1 : 1 - delivery());
        }

        double axialTravel() {
            if (stage != EaSignal.Stage.RELEASE) return 0;
            double plant = ease((age - 3.2) / 3.2) * (1 - ease((age - 6.4) / 3.6));
            double pressure = age - EaCast.IGNITION_TICKS;
            double kick = ease(pressure / 1.4) * (1 - ease((pressure - 1.4) / 4.6));
            return .115 * plant - .092 * kick;
        }

        boolean feeding() {
            return stage == EaSignal.Stage.RELEASE && push() > .88;
        }

        double fire() {
            if (stage == EaSignal.Stage.HOLD) {
                double begins = summoning() ? BLADE_OUT : 0;
                return ease((age - begins) / (ready() - begins));
            }
            if (stage == EaSignal.Stage.RELEASE) return 1 - ease((age - POINT_UNTIL) / 10);
            return 0;
        }

        double turn(double speed) {
            if (stage == null) return 0;
            double started = time - age;
            if (stage == EaSignal.Stage.HOLD) {
                if (age >= ready()) return Math.IEEEremainder((time + EaCast.extraRotorTicks(age, fromVault)) * speed, TAU);
                // Approach the free-running phase at full charge so any release time inherits its angle.
                double begins = summoning() ? EaTreasury.LIFT : 0;
                double ramp = ready() - begins;
                double p = Math.clamp((age - begins) / ramp, 0, 1);
                double expected = ramp * Math.abs(speed) * .5;
                double correction = (started + ready()) * Math.abs(speed) - expected;
                correction -= Math.floor(correction / TAU) * TAU;
                return Math.copySign(expected * p * p + correction * ease(p), speed);
            }
            double startAngle = Math.IEEEremainder((started + EaCast.extraRotorTicks(chargedTicks, fromVault)) * speed, TAU);
            double releaseSpeed = speed * EaCast.rotorSpeed(chargedTicks, fromVault);
            double flight = age - EaCast.IGNITION_TICKS;
            if (flight < 0) return startAngle + age * releaseSpeed;
            double ignitionAngle = startAngle + EaCast.IGNITION_TICKS * releaseSpeed;
            double coast = Math.clamp((flight - EaRift.FEED_TICKS) / 12, 0, 1);
            return ignitionAngle + releaseSpeed * (Math.min(flight, EaRift.FEED_TICKS) + 12 * coast * (1 - .5 * coast));
        }
    }

    private record ViewMark(double gripX, double gripY, double gripDepth, double lean, double tilt) {
        ViewMark toward(ViewMark other, double t) {
            return new ViewMark(mix(gripX, other.gripX, t), mix(gripY, other.gripY, t),
                    mix(gripDepth, other.gripDepth, t), mix(lean, other.lean, t), mix(tilt, other.tilt, t));
        }

        Vec3 grip(double aspect) {
            return viewRay(gripX, gripY, aspect).scale(gripDepth);
        }

        Vec3 axis() { return new Vec3(lean,1,tilt).normalize(); }
    }

    private EaRelicHands() {}

    private static Frame frame(LivingEntity actor, float partial) {
        if (!(actor instanceof Player player) || !player.isAlive() || player.isSpectator()) return CARRY;
        ItemStack main = actor.getMainHandItem();
        if (!main.isEmpty() && !isEa(main)) return CARRY;
        double now = actor.level().getGameTime() + (double) partial;
        EaSignal signal = EaSignal.held(actor.level(), actor.getId());
        if (signal != null && signal.stage() == EaSignal.Stage.HOLD && now >= signal.started()) {
            return new Frame(signal.stage(), now, now - signal.started(), signal.summoning(), 0);
        }
        // The server puts the drawn relic in the main hand before a valid release.
        if (main.isEmpty()) return CARRY;
        signal = EaSignal.latestRelease(actor.level(), actor.getId());
        if (signal != null && signal.stage() == EaSignal.Stage.RELEASE && now >= signal.started()
                && now < signal.started() + EaCast.RECOVERY_TICKS) {
            return new Frame(signal.stage(), now, now - signal.started(), signal.summoning(), signal.chargedTicks());
        }
        return CARRY;
    }

    private static boolean isEa(ItemStack stack) {
        return stack.is(CleaveTime.EA.get());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void hand(RenderHandEvent event) {
        var game = Minecraft.getInstance();
        var player = game.player;
        if (player == null || player.isScoping()) return;
        boolean main = event.getHand() == InteractionHand.MAIN_HAND;
        ItemStack actual = player.getItemInHand(event.getHand());
        boolean held = isEa(actual);
        boolean pastEa = isEa(event.getItemStack());
        Frame frame = main ? frame(player, event.getPartialTick()) : CARRY;
        boolean projection = actual.isEmpty() && frame.stage() != null && !player.isInvisible();
        if (!held && !projection) {
            // The vanilla equip animation can retain the previous stack during a slot change.
            if (pastEa) event.setCanceled(true);
            return;
        }
        if (held && !pastEa && !event.getItemStack().isEmpty()) return;

        event.setCanceled(true);
        HumanoidArm arm = main ? player.getMainArm() : player.getMainArm().getOpposite();
        PoseStack poses = event.getPoseStack();
        poses.pushPose();
        try {
            drawFirstPerson(event, game, player, arm, frame, poses);
        } finally {
            poses.popPose();
        }
    }

    private static void drawFirstPerson(RenderHandEvent event, Minecraft game, LocalPlayer player, HumanoidArm arm,
                                        Frame frame, PoseStack poses) {
        // Until the point clears the seal, the owner, other players and the vault all
        // see the same opaque skin and metal through a single translucent world surface.
        if(frame.summoning() && frame.age()<EaTreasury.TIP_FREE) return;
        var window = game.getWindow();
        double aspect = (double) window.getWidth() / Math.max(1, window.getHeight());
        var placement = inView(arm, frame, event.getSwingProgress(), event.getEquipProgress(), aspect);
        placement = followTurn(placement, player, event.getPartialTick());
        if (frame.stage() == EaSignal.Stage.RELEASE) {
            var wave = EaSignal.latestRelease(player.level(), player.getId());
            Vec3 target = wave.target();
            var camera = game.gameRenderer.getMainCamera();
            Vec3 toTarget = target.subtract(camera.getPosition());
            // Turn the whole arm, including its shoulder, out of the frustum with the fired ray.
            // The camera remains entirely under player control. The centre uses the normal hand FOV.
            var aim = new Quaternionf(camera.rotation()).conjugate().transform(toTarget.normalize().toVector3f());
            float weight = (float)(frame.push() * ease((.94 + aim.z) / .39));
            if (weight > 0 && aim.lengthSquared() > .5f) {
                var rotation = new Quaternionf().rotationTo(0, 0, -1, aim.x, aim.y, aim.z);
                poses.mulPose(new Quaternionf().slerp(rotation, weight));
            }
            var handClip = handClip(poses);
            Vec3 local = targetInHand(toTarget, worldClip, handClip);
            // Aim once at release. Project the actual hit through every subsequent
            // camera transform so pressure shake and parallax carry the blade with it.
            placement = aimInView(placement, arm, frame.push(), local, frame.axialTravel(), handClip);
            Vec3 tipPixel = screen(handClip,placement.along(EaRelic.TIP));
            if(frame.push()>.88 && inFront(wave,camera)) rememberMuzzle(wave,camera,event.getPartialTick(),tipPixel);
            else if(handSignal==wave) handSignal=null;
            if (frame.age()>=EaCast.IGNITION_TICKS && frame.age()<EaCast.IGNITION_TICKS+5)
                EaImpactBurst.alignMuzzle(wave,tipPixel);
            if (TRACE_AIM) {
                Vec3 tip = placement.along(EaRelic.TIP);
                lastAim = new AimSample(wave.started(), frame.age(), placement.grip(), tip, placement.axis(), local,
                        screen(handClip, placement.grip()), screen(handClip, tip), screen(handClip, local), target);
            }
        }
        if (frame.summoning() && frame.age()<BLADE_OUT) {
            var hold=EaSignal.held(player.level(),player.getId());
            var camera=game.gameRenderer.getMainCamera();
            var world=drawPlacement(player,hold,frame);
            var at=inViewOfWorld(poses,camera,world);
            if (at!=null) {
                placement=blend(at,placement,frame.swordLift());
            } else if(frame.swordLift()<.02) {
                return;
            }
        }
        MultiBufferSource buffers = event.getMultiBufferSource();
        int light = event.getPackedLight();
        if (!player.isInvisible()) {
            double strike = frame.push();
            // Widen the square cross section independently of reach. Keep the
            // same skin and sleeve throughout the draw, thrust and recovery.
            int side = arm == HumanoidArm.RIGHT ? 1 : -1;
            // Cross the shaft through the fist, clear of the gold guard.
            // Carry the elbow with the wrist as the pressure shakes the view.
            Vec3 fist = placement.along(-.042*strike).add(side*.048*strike,.018*strike,.13*strike);
            Vec3 shoulder = new Vec3(side*.46,-.66,-.035)
                    .lerp(fist.add(side*1.40,-.132,1.04),strike);
            double rest = 1 + .93 * RitualFrame.smooth((-placement.grip().z-.9)/.61);
            // Roll the vanilla sleeve about its long axis without moving
            // the palm off the hilt. The opposite hand mirrors the roll.
            Vec3 armAxis=fist.subtract(shoulder).normalize();
            poses.pushPose();
            // Keep the skin on the near side of the pommel. Scaling from
            // the eye changes depth without sliding the fist on screen.
            float palmDepth=(float)mix(1,.89,strike);
            poses.scale(palmDepth,palmDepth,palmDepth);
            poses.translate(fist.x,fist.y,fist.z);
            poses.mulPose(new Quaternionf().rotationAxis((float)(side*.43*strike),armAxis.toVector3f()));
            poses.translate(-fist.x,-fist.y,-fist.z);
            SwordArms.drawArm(poses,buffers,light,player,arm,shoulder,fist,1.12f,(float)mix(rest,1.74,strike));
            poses.popPose();
        }
        render(poses, buffers, light, placement, frame, arm, true);
        if (frame.feeding() && frame.age() < POINT_UNTIL + 1) {
            var wave = EaSignal.latestRelease(player.level(), player.getId());
            if (wave != null) EaPressure.fromTipInView(poses, buffers, placement, wave, frame.age());
        }
    }

    private static EaRelic.Placement inView(HumanoidArm arm, Frame frame, float swingProgress, float equipProgress,
                                           double aspect) {
        int side = arm == HumanoidArm.RIGHT ? 1 : -1;
        double lift = frame.raised();
        double swing = Math.sin(Math.PI * Math.sqrt(swingProgress)) * (1 - lift);
        double equip = frame.stage() == null ? equipProgress : 0;
        double reaching = frame.reaching();
        double recoil = frame.recoil();
        double fitting = Math.clamp(aspect, 1, 2.2);
        ViewMark raised=VIEW_RAISED.toward(VIEW_BRACED,frame.stage()==EaSignal.Stage.RELEASE ? 1 : frame.fire());
        ViewMark mark = VIEW_CARRY.toward(raised, lift);
        Vec3 centered = mark.grip(fitting);
        double load = frame.loadShoulder();
        double brace = frame.pressureBrace();
        Vec3 grip = centered.add(-.08 * swing + .061 * recoil + .065 * reaching + .066 * load - .085 * brace,
                .05 * swing - .51 * equip - .075 * recoil + .047 * reaching + .062 * load + .060 * brace,
                -.08 * swing + .13 * recoil - .16 * reaching + .125 * load + .088 * brace);
        grip = new Vec3(side * grip.x, grip.y, grip.z);

        Vec3 axis = mark.axis().add(.07 * swing + .08 * load, -.08 * swing, -.18 * swing + .19 * load);
        axis = new Vec3(side * axis.x, axis.y, axis.z);

        // Roll the wide gold and blue face toward the eye as the wrist settles behind the spindle.
        double guardRoll = mix(-.48, -.19, lift) + .23 * recoil - .28 * load - .21 * brace;
        Vec3 across = roll(VIEW_RIGHT, axis, side * guardRoll);
        return new EaRelic.Placement(grip, axis, across, VIEW_SCALE);
    }

    // Map the locked world point through the actual world and hand render passes, including both FOVs,
    // hurt/view bob and vanilla's damped hand rotation. Only the local wrist and sword are repositioned.
    static Vec3 worldPointInHand(PoseStack poses, Vec3 relativeToCamera) {
        return targetInHand(relativeToCamera, worldClip, handClip(poses));
    }

    private static Matrix4f handClip(PoseStack poses) {
        return new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix())
                .mul(poses.last().pose());
    }

    static Vec3 targetInHand(Vec3 relative, Matrix4f world, Matrix4f hand) {
        var p = new Vector4f((float)relative.x, (float)relative.y, (float)relative.z, 1);
        world.transform(p);
        hand.invert(new Matrix4f()).transform(p);
        return new Vec3(p.x / p.w, p.y / p.w, p.z / p.w);
    }

    private static Vec3 screen(Matrix4f matrix, Vec3 position) {
        var p = matrix.transformProject(position.toVector3f());
        return new Vec3(.5 + p.x * .5, .5 - p.y * .5, p.z);
    }

    // Keep the tip and column attached even when a free look moves them
    // away from the middle of the screen.
    static boolean inFront(EaSignal wave, Camera camera) {
        Vec3 toHit = wave.target().subtract(camera.getPosition());
        return toHit.dot(new Vec3(camera.getLookVector())) > .25 * toHit.length();
    }

    private static void rememberMuzzle(EaSignal wave, Camera camera, float partial, Vec3 tip) {
        Vec3 relative = EaColumn.mouth(wave,Minecraft.getInstance().level,partial).subtract(camera.getPosition());
        var clip = worldClip.transform(new Vector4f((float)relative.x,(float)relative.y,(float)relative.z,1));
        if(clip.w<=.02) return;
        clip.x=(float)(tip.x*2-1)*clip.w;
        clip.y=(float)(1-tip.y*2)*clip.w;
        new Matrix4f(worldClip).invert().transform(clip);
        var offset=new Vector3f(clip.x,clip.y,clip.z).div(clip.w);
        var inverse=new Quaternionf(camera.rotation()).conjugate();
        Vec3 muzzle=new Vec3(inverse.transform(offset));
        Vec3 aim=new Vec3(inverse.transform(wave.target().subtract(camera.getPosition()).toVector3f()));
        if(aim.z>=-.02) { handSignal=null; return; }
        muzzleOffset=new Vec3(muzzle.x-aim.x*muzzle.z/aim.z,muzzle.y-aim.y*muzzle.z/aim.z,muzzle.z);
        handSignal=wave;
    }

    // Hands are drawn after the world. Carry the offset from the same
    // world hit across passes, even while moving or turning.
    static Vec3 muzzleForWorld(EaSignal wave,Camera camera,Vec3 fallback) {
        if(wave!=handSignal || !inFront(wave,camera)) return fallback;
        Vec3 aim=new Vec3(new Quaternionf(camera.rotation()).conjugate()
                .transform(wave.target().subtract(camera.getPosition()).toVector3f()));
        if(aim.z>=-.02) return fallback;
        double k=muzzleOffset.z/aim.z;
        Vec3 local=muzzleOffset.add(k*aim.x,k*aim.y,0);
        Vec3 p=camera.getPosition().add(new Vec3(camera.rotation().transform(local.toVector3f())));
        return p.distanceToSqr(fallback)<2.25 ? p : fallback;
    }

    static EaRelic.Placement aimInView(EaRelic.Placement base, HumanoidArm arm, double blend, Vec3 target) {
        return aimInView(base, arm, blend, target, 0, null);
    }

    private static EaRelic.Placement aimInView(EaRelic.Placement base, HumanoidArm arm, double blend, Vec3 target,
                                               double axialTravel, Matrix4f clip) {
        if (blend <= 0) return base;
        int side = arm == HumanoidArm.RIGHT ? 1 : -1;
        // At full reach, leave room between the projected point and the
        // impact for the stream to read lengthwise, even looking down its axis.
        double depth = Math.clamp(-target.z * .57, .065, 1.51);
        // The shooter looks down the centreline. Put the pivot below the
        // projected hit using the hand pass itself (including roll and bob).
        // Off-axis turns hand back to the normal free-look transform.
        double nearAxis = ease((-target.normalize().z-.74)/.20);
        Vec3 rest = new Vec3(side*.47*depth,-.55*depth,-depth);
        Vec3 extended = rest;
        if (nearAxis>0) {
            Vec3 centered = target.scale(-depth/target.z).add(0,-.47*depth,0);
            if (clip!=null) {
                var hit = screen(clip,target);
                var wrist = screen(clip,centered);
                double y = Math.min(.862,hit.y+.299);
                var p = new Vector3f((float)(2*hit.x-1),(float)(1-2*y),(float)wrist.z);
                centered = new Vec3(new Matrix4f(clip).invert().transformProject(p));
            }
            extended=rest.lerp(centered,nearAxis);
        }
        Vec3 direction = target.subtract(extended).normalize();
        // Limit the foreground thrust's foreshortening, keeping the full
        // recoil and the external arm motion intact.
        double travel = axialTravel > 0 ? axialTravel * .61 : axialTravel;
        extended = extended.add(direction.scale(Math.min(travel, .14 * target.distanceTo(extended))));
        Vec3 grip = base.grip().lerp(extended, blend);
        Vec3 axis = base.axis().lerp(direction, blend).normalize();
        Vec3 right = base.right().lerp(roll(VIEW_RIGHT, direction, side * -.14), blend);
        // Within the viewmodel's own reach, shorten its presentation so the visible tip stays
        // in front of the contact surface. The world mesh retains its full dimensions.
        double scale = Math.min(base.scale(), .93 * target.distanceTo(extended) / EaRelic.TIP);
        return new EaRelic.Placement(grip, axis, right, mix(base.scale(), scale, blend));
    }

    private static Vec3 viewRay(double x, double y, double aspect) {
        return new Vec3((2 * x - 1) * VIEW_TAN * aspect, (1 - 2 * y) * VIEW_TAN, -1);
    }

    private static EaRelic.Placement drawPlacement(Player player, EaSignal signal, Frame frame) {
        var palm=EaTreasury.keyInPalm(player,frame.age());
        if (signal==null) return palm;
        double age=frame.age(), scale=player.getScale();
        float partial=(float)(age-Math.floor(age));
        var key=EaTreasury.keyObject(signal,player,age);
        Vec3 outward=palm.right().scale(player.getMainArm()==HumanoidArm.RIGHT ? 1 : -1);
        Vec3 sight=player.getViewVector(partial);
        Vec3 up=palm.right().cross(sight).normalize();
        Vec3 waiting=player.getEyePosition(partial).add(sight.scale(.40*scale))
                .add(outward.scale(.37*scale)).add(up.scale(-.26*scale));
        var wait=new EaRelic.Placement(waiting,palm.axis(),palm.right(),palm.scale());
        if(age<KEY_IN) return blend(wait,key,ease((age-4)/(KEY_IN-4)));
        if(age<EaTreasury.REACH) return blend(key,wait,ease((age-EaTreasury.KEY_RETREATS)/14.));
        var hilt=EaTreasury.hanging(signal,player,frame.age());
        double reach=ease((age-EaTreasury.REACH)/(BLADE_GRIPPED-EaTreasury.REACH));
        var wrist=blend(wait,hilt,reach);
        // Lead with the outside of the palm, then curl the wrist in around the grip.
        return new EaRelic.Placement(wrist.grip().add(outward.scale(.124*scale*Math.sin(Math.PI*reach)))
                        .add(up.scale(-.083*scale*Math.sin(Math.PI*reach))),
                wrist.axis(),wrist.right(),wrist.scale());
    }

    static void vaultHand(PoseStack poses,MultiBufferSource buffers,Player actor,EaSignal hold,Vec3 eye,double age) {
        var game=Minecraft.getInstance();
        Camera camera=game.gameRenderer.getMainCamera();
        if(actor!=game.player || camera.getEntity()!=actor || camera.isDetached() || game.options.hideGui
                || actor.isScoping() || age>=EaTreasury.TIP_FREE) return;
        float partial=(float)(age-Math.floor(age));
        var state=frame(actor,partial);
        if(!state.summoning()) return;
        var world=drawPlacement(actor,hold,state);
        var at=new EaRelic.Placement(world.grip().subtract(eye),world.axis(),world.right(),world.scale());
        var arm=actor.getMainArm();
        int side=arm==HumanoidArm.RIGHT?1:-1;
        double units=actor.getScale();
        Vec3 outward=new Vec3(camera.getLeftVector()).scale(-side*units);
        Vec3 up=new Vec3(camera.getUpVector()).scale(units), forward=new Vec3(camera.getLookVector()).scale(units);
        double presented=ease((age-EaTreasury.REACH)/17)*(1-ease((age-EaTreasury.LIFT)/22));
        Vec3 shoulder=outward.scale(.37+.235*presented).subtract(up.scale(.37+.058*presented)).subtract(forward.scale(.09));
        int light=LevelRenderer.getLightColor(actor.level(),BlockPos.containing(world.grip()));
        float reach=(float)Math.max(units,shoulder.distanceTo(at.grip())/.66);
        SwordArms.drawArm(poses,buffers,light,game.player,arm,shoulder,at.grip(),(float)units,reach);
        render(poses,buffers,light,at,state,arm,true);
    }

    private static EaRelic.Placement blend(EaRelic.Placement a,EaRelic.Placement b,double t) {
        return new EaRelic.Placement(a.grip().lerp(b.grip(),t),a.axis().lerp(b.axis(),t),
                a.right().lerp(b.right(),t),mix(a.scale(),b.scale(),t));
    }

    // Use the same world and hand projection matrices as the release sight line. Sampling
    // the two local axes keeps the hanging guard continuous across world/hand render passes.
    private static EaRelic.Placement inViewOfWorld(PoseStack poses, Camera camera, EaRelic.Placement world) {
        Vec3 rel=world.grip().subtract(camera.getPosition());
        if (rel.dot(new Vec3(camera.getLookVector()))<.14) return null;
        Matrix4f hand=handClip(poses);
        Vec3 grip=targetInHand(rel,worldClip,hand);
        Vec3 up=targetInHand(rel.add(world.axis().scale(world.scale())),worldClip,hand).subtract(grip);
        Vec3 right=targetInHand(rel.add(world.right().scale(world.scale())),worldClip,hand).subtract(grip);
        if (!Double.isFinite(grip.lengthSqr()) || grip.z>=-.08 || up.lengthSqr()<1e-6 || right.lengthSqr()<1e-6) return null;
        double factor=1.03/-grip.z;
        return new EaRelic.Placement(grip.scale(factor),up,right,up.length()*factor);
    }

    /** The wrist follows the mouse with the player's own damped arm rotation. Only the hand frame moves. */
    private static EaRelic.Placement followTurn(EaRelic.Placement at, LocalPlayer player, float partial) {
        float armYaw = Mth.rotLerp(partial, player.yBobO, player.yBob);
        float armPitch = Mth.lerp(partial, player.xBobO, player.xBob);
        float yaw = Mth.clamp(Mth.wrapDegrees(player.getViewYRot(partial) - armYaw), -27, 27);
        float pitch = Mth.clamp(player.getViewXRot(partial) - armPitch, -23, 23);
        float wristYaw = (float)Math.toRadians(yaw * .28);
        float wristPitch = (float)Math.toRadians(-pitch * .25);
        Vec3 grip = at.grip().add(-.0016 * yaw, .0015 * pitch, 0);
        return new EaRelic.Placement(grip, at.axis().yRot(wristYaw).xRot(wristPitch),
                at.right().yRot(wristYaw).xRot(wristPitch), at.scale());
    }

    public static void poseArms(PlayerModel<?> model, LivingEntity actor, float partial) {
        Frame frame = frame(actor, partial);
        double blend = frame.raised();
        if (blend <= 0) return;
        Vec3 target = frame.push() > 0 ? targetOnModel(actor, model, partial) : null;
        int side = actor.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        double thrust = frame.push();
        double twist = side * (.29 * frame.loadShoulder() + .16 * frame.pressureBrace()
                - .40 * thrust + .52 * frame.axialTravel());
        if (frame.summoning() && frame.age()<BLADE_OUT && actor instanceof Player player) {
            var hold=EaSignal.held(actor.level(),actor.getId());
            var reachPose=drawOnModel(player,model,partial,drawPlacement(player,hold,frame));
            target=reachPose.grip();
            double keyReach=ease((frame.age()-4)/(KEY_IN-4))*(1-ease((frame.age()-KEY_IN)/14));
            double reach=ease((frame.age()-EaTreasury.REACH)/(BLADE_GRIPPED-EaTreasury.REACH))*(1-frame.swordLift());
            // Follow the seal with the upper body. Walking direction can stay
            // independent of the view, especially just after a lateral step.
            twist = model.head.yRot*blend*(1-frame.swordLift()) - side * (.46 * keyReach + .38 * reach);
        }
        if (twist != 0) {
            model.body.yRot+=twist;
            float cos = Mth.cos((float)twist), sin = Mth.sin((float)twist);
            for (var shoulder:java.util.List.of(model.leftArm,model.rightArm)) {
                float x=shoulder.x,z=shoulder.z;
                shoulder.x=x*cos+z*sin;
                shoulder.z=z*cos-x*sin;
            }
        }
        poseArm(model, actor.getMainArm(), frame, target);
        // Let the other shoulder counter the draw. Respect an item being used in the other hand.
        double stance = frame.summoning() ? ease((frame.age()-EaTreasury.GRASP)/26.) : blend;
        if (actor.getOffhandItem().isEmpty() && stance > 0) {
            var free = side > 0 ? model.leftArm : model.rightArm;
            free.xRot = (float)mix(free.xRot, .12 + .24 * thrust - .30 * frame.loadShoulder(), stance);
            free.zRot = (float)mix(free.zRot, -side * (.12 + .16 * thrust), stance);
        }
        if (!actor.onGround()) {
            double stride = .074 + .11*thrust + .075*frame.loadShoulder();
            model.leftLeg.xRot = (float)mix(model.leftLeg.xRot, side*stride, .91*stance);
            model.rightLeg.xRot = (float)mix(model.rightLeg.xRot, -side*stride, .91*stance);
        }
    }

    private static void poseArm(PlayerModel<?> model, HumanoidArm hand, Frame frame, Vec3 target) {
        double blend = frame.raised();
        int side = hand == HumanoidArm.RIGHT ? 1 : -1;
        var arm = side > 0 ? model.rightArm : model.leftArm;
        double recoil = frame.recoil();
        double reaching = frame.reaching();
        float aim = Math.clamp(model.head.xRot, -1.43F, 1.43F);
        double brace=frame.stage()==EaSignal.Stage.HOLD ? frame.fire() : frame.stage()==EaSignal.Stage.RELEASE ? 1 : 0;
        double load = frame.loadShoulder();
        double pitch = -2.08 - .23 * brace + aim * .18 + .31 * recoil - .25 * reaching - .28 * load - .18 * frame.pressureBrace();
        double yaw = EaStance.highYaw(side,model.head.yRot,load);
        double roll = side * (.065 + .10 * frame.keyTurn() * frame.keyOpacity() + .10 * load);
        if (target != null) {
            var bone = new PoseStack();
            model.translateToHand(hand, bone);
            Vec3 shoulder = new Vec3(bone.last().pose().getTranslation(new Vector3f()));
            Vec3 dir = target.subtract(shoulder).normalize();
            // Vanilla binds the arm along +Y and rotates ZYX. Forward is -Z, down is +Y.
            double t = frame.summoning() ? 1-frame.swordLift() : frame.delivery();
            if(frame.summoning()) {
                Vec3 shift=dir.scale(Math.clamp(target.distanceTo(shoulder)-EaStance.WRIST,-.115,.115)*t);
                arm.setPos(arm.x+(float)(shift.x*16),arm.y+(float)(shift.y*16),arm.z+(float)(shift.z*16));
            } else {
                Vec3 shift = dir.scale(10 * frame.axialTravel());
                arm.setPos(arm.x+(float)shift.x,arm.y+(float)shift.y,arm.z+(float)shift.z);
                // The forearm supports the weapon from below, leaving the pommel clear of the sleeve.
                dir = dir.add(-side*.15, .145, -.065).normalize();
            }
            pitch = mix(pitch, -Math.acos(Math.clamp(dir.y, -1, 1)), t);
            yaw += Mth.wrapDegrees((float)Math.toDegrees(Math.atan2(-dir.x, -dir.z) - yaw)) * Math.PI / 180 * t;
            roll *= 1 - t;
        }
        arm.xRot = (float)mix(arm.xRot, pitch, blend);
        arm.yRot = (float)mix(arm.yRot, yaw, blend);
        arm.zRot = (float)mix(arm.zRot, roll, blend);
    }

    public static boolean replaceHeldItem(LivingEntity actor, PlayerModel<?> model, ItemStack stack, HumanoidArm arm,
                                          PoseStack poses, MultiBufferSource buffers, int light) {
        if (!isEa(stack)) return false;
        float partial = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        Frame frame = arm == actor.getMainArm() ? frame(actor, partial) : CARRY;
        Vec3 target = frame.push() > 0 ? targetOnModel(actor, model, partial) : null;
        EaRelic.Placement placement = drawInHand(actor,model,arm,frame,partial,target);
        render(poses, buffers, light, placement, frame, arm, false);
        if (frame.stage()==EaSignal.Stage.HOLD) {
            rememberPoint(actor,model,EaSignal.held(actor.level(),actor.getId()),partial,placement);
        } else if (frame.stage()==EaSignal.Stage.RELEASE) {
            var wave = EaSignal.latestRelease(actor.level(), actor.getId());
            if (wave != null) {
                rememberPoint(actor, model, wave, partial, placement);
                if(frame.feeding()) EaPressure.discharge(poses, buffers, placement, placement.along(EaRelic.TIP + 3.5), frame.age());
            }
        }
        return true;
    }

    public static boolean projectionLayer(LivingEntity actor, PlayerModel<?> model, PoseStack poses,
                                          MultiBufferSource buffers, int light, float partial) {
        if (actor.isInvisible() || !actor.getMainHandItem().isEmpty()) return false;
        Frame frame = frame(actor, partial);
        if (frame.stage() == null) return false;
        var arm = actor.getMainArm();
        var placement=drawInHand(actor,model,arm,frame,partial,null);
        render(poses, buffers, light, placement, frame, arm, false);
        if(frame.age()>=BLADE_OUT) rememberPoint(actor,model,EaSignal.held(actor.level(),actor.getId()),partial,placement);
        return true;
    }

    private static EaRelic.Placement drawInHand(LivingEntity actor, PlayerModel<?> model, HumanoidArm arm, Frame frame,
                                                 float partial, Vec3 target) {
        var held=inHand(model,arm,frame,target);
        if (!frame.summoning() || frame.age()>=BLADE_OUT || !(actor instanceof Player player)) return held;
        var hold=EaSignal.held(actor.level(),actor.getId());
        var world=drawPlacement(player,hold,frame);
        var pose=drawOnModel(player,model,partial,world);
        var turning = blend(pose,held,frame.swordLift());
        // Once the hand closes there is only one grip. The item swap at DRAW_TICKS
        // uses this exact same bone transform, including on slim and left-handed skins.
        return new EaRelic.Placement(held.grip(),turning.axis(),turning.right(),turning.scale());
    }

    private static EaRelic.Placement drawOnModel(Player actor, PlayerModel<?> model,float partial,EaRelic.Placement world) {
        float yaw=Mth.rotLerp(partial,actor.yHeadRotO,actor.yHeadRot)-(float)Math.toDegrees(model.head.yRot);
        Vec3 feet=actor.getPosition(partial);
        if(actor.isCrouching()) feet=feet.add(0,-actor.getScale()/8,0);
        Vec3 relative=world.grip().subtract(feet);
        Vec3 grip=targetOnModel(relative,yaw,actor.getScale());
        Vec3 up=targetOnModel(relative.add(world.axis()),yaw,actor.getScale()).subtract(grip);
        Vec3 right=targetOnModel(relative.add(world.right()),yaw,actor.getScale()).subtract(grip);
        return new EaRelic.Placement(grip,up,right,world.scale()*BODY_SCALE/actor.getScale());
    }

    private static Vec3 targetOnModel(LivingEntity actor, PlayerModel<?> model, float partial) {
        var wave = EaSignal.latestRelease(actor.level(), actor.getId());
        float bodyYaw = Mth.rotLerp(partial, actor.yHeadRotO, actor.yHeadRot)
                - (float)Math.toDegrees(model.head.yRot);
        Vec3 feet = actor.getPosition(partial);
        if (actor.isCrouching()) feet = feet.add(0, -actor.getScale() / 8, 0);
        return targetOnModel(wave.target().subtract(feet), bodyYaw, actor.getScale());
    }

    static Vec3 targetOnModel(Vec3 relativeToFeet, float bodyYaw, float entityScale) {
        return EaStance.modelPoint(relativeToFeet,bodyYaw,entityScale);
    }

    private record Point(long started, long tick, float partial, Vec3 position) {}
    private static final java.util.Map<LivingEntity, Point> points = new java.util.WeakHashMap<>();

    private static void rememberPoint(LivingEntity actor, PlayerModel<?> model, EaSignal wave, float partial,
                                      EaRelic.Placement placement) {
        if(wave==null) return;
        float yaw = Mth.rotLerp(partial,actor.yHeadRotO,actor.yHeadRot) - (float)Math.toDegrees(model.head.yRot);
        Vec3 feet = actor.getPosition(partial);
        if (actor.isCrouching()) feet = feet.add(0,-actor.getScale()/8,0);
        Vec3 tip = feet.add(EaStance.feetOffset(placement.along(EaRelic.TIP),yaw,actor.getScale()));
        points.put(actor,new Point(wave.started(),actor.level().getGameTime(),partial,tip));
    }

    static Vec3 renderedPoint(LivingEntity actor, EaSignal wave, float partial) {
        Point p = points.get(actor);
        return p != null && p.started == wave.started() && p.tick == actor.level().getGameTime()
                && Math.abs(partial-p.partial)<.002 ? p.position : null;
    }

    private static EaRelic.Placement inHand(PlayerModel<?> model, HumanoidArm arm, Frame frame, Vec3 target) {
        var bone = new PoseStack();
        model.translateToHand(arm, bone);
        var hand = bone.last().pose();
        int side = arm == HumanoidArm.RIGHT ? 1 : -1;
        float rest = (float)(1 - frame.raised());
        Vec3 grip = new Vec3(hand.transformPosition(new Vector3f(-side * .028F * rest, (float)EaStance.WRIST, -.022F * rest)));
        Vec3 carryAxis = new Vec3(hand.transformDirection(new Vector3f(-side * .23F, -.47F, -.85F)));
        Vec3 forward = target != null ? target.subtract(grip).normalize()
                : new Vec3(0, 0, -1).xRot(model.head.xRot).yRot(model.head.yRot);
        double load = frame.loadShoulder();
        Vec3 high = new Vec3(-side * (.051 + .044*load), -1, -.055 + .24*load);
        Vec3 sweep = new Vec3(0,0,-1).yRot(model.head.yRot);
        // On recovery, carry straight out of the thrust. Returning through
        // the raised keyframe used to swing the tip back across the face.
        Vec3 start = frame.delivery()>=1. ? carryAxis : carryAxis.lerp(high, frame.raised());
        Vec3 axis = EaStance.stroke(start, forward, sweep, frame.push());
        Vec3 carryRight = new Vec3(hand.transformDirection(new Vector3f(1, 0, 0)));
        Vec3 heldRight = VIEW_RIGHT.yRot(model.head.yRot);
        if(target!=null && forward.horizontalDistanceSqr()>.015) {
            Vec3 cross = new Vec3(-forward.z,0,forward.x).normalize();
            heldRight = heldRight.lerp(cross,frame.delivery());
        }
        Vec3 across = roll(carryRight.lerp(heldRight, frame.raised()), axis, side * .68 * frame.push());
        return new EaRelic.Placement(grip, axis, across, BODY_SCALE);
    }

    private static void render(PoseStack poses, MultiBufferSource buffers, int light, EaRelic.Placement at,
                               Frame frame, HumanoidArm arm, boolean firstPerson) {
        int side = arm == HumanoidArm.RIGHT ? 1 : -1;
        boolean mirrorView = firstPerson && side < 0;
        double clip = frame.bladeClip();
        if (clip > EaRelic.POMMEL && (!frame.summoning() || frame.age() >= BLADE_GRIPPED)) {
            if (frame.summoning() && frame.age()<BLADE_OUT) {
                EaRelic.drawUnsealing(poses,buffers,light,at,clip,clip,frame.turn(.29),frame.turn(-.36),
                        frame.turn(.42),frame.fire(),mirrorView);
            } else {
                EaRelic.draw(poses,buffers,light,at,clip,frame.turn(.29),frame.turn(-.36),
                        frame.turn(.42),frame.fire(),mirrorView);
            }
        }
        boolean holding = frame.stage() == EaSignal.Stage.HOLD;
        boolean pointing = frame.stage() == EaSignal.Stage.RELEASE && frame.age() < EaCast.IGNITION_TICKS + 3;
        if (clip >= EaRelic.TIP && (holding || pointing) && frame.fire() > .02) {
            double charged = holding ? frame.age() : frame.chargedTicks();
            double spinTime = holding ? charged : charged + frame.age();
            double stored = 1 + .58 * EaCast.overdrive(EaCast.powerAt(charged, frame.fromVault()));
            double wake = holding ? 1 : 1 - ease((frame.age() - 4.3) / 5.1);
            EaPressure.blade(poses, buffers, at, spinTime, frame.ready(), frame.fire() * stored * wake, firstPerson,
                    frame.turn(.29),frame.turn(-.36),frame.turn(.42),mirrorView,holding);
        }
        if (frame.stage() == EaSignal.Stage.RELEASE && frame.age() < EaCast.IGNITION_TICKS + 1.5) {
            double heat = Math.pow(1 + .58 * EaCast.overdrive(EaCast.powerAt(frame.chargedTicks(), frame.fromVault())), 2)
                    * (1 - ease((frame.age() - EaCast.IGNITION_TICKS + .7) / 2.2));
            EaPressure.crown(poses, buffers, at, frame.chargedTicks() + frame.age(), heat, frame.age());
        }
        if (firstPerson && frame.feeding()) {
            double flight = frame.age() - EaCast.IGNITION_TICKS;
            double glow = ease(flight / 2.0) * EaRift.feed(flight, 0);
            double spill=glow*(.86+.08*Math.sin(flight*.66)+.06*Math.cos(flight*1.1));
            EaPressure.tipLight(poses, buffers, at, .21, spill);
            if (spill>.01) {
                // Red light catches the two receding edges of the dark rotor.
                // Depth testing keeps the centre and the engraved channels visible.
                HandLight lightRim=new HandLight(poses,buffers.getBuffer(EaPressure.RADIANCE));
                Vec3 edge=at.grip().cross(at.axis()).normalize().scale(at.scale());
                for (int sign=-1;sign<=1;sign+=2) {
                    lightRim.stroke(at.along(.38).add(edge.scale(sign*.115)),
                            at.along(EaRelic.TIP-.12).add(edge.scale(sign*.096)),
                            .003,.023,0xff390c,.34*spill);
                }
            }
        }
        if (!firstPerson && frame.stage() == EaSignal.Stage.RELEASE && frame.age() < EaCast.IGNITION_TICKS + 5) {
            // The star follows the turning blade through ignition and fades as the pressure leaves it.
            double flight = frame.age() - EaCast.IGNITION_TICKS;
            double peak = ease(frame.age() / EaCast.IGNITION_TICKS) * (1 - ease((flight - .5) / 3.5));
            double handoff = 1 - ease((flight - 1.8) / 3.2);
            EaPressure.tipLight(poses, buffers, at, 1.28 + 4.0 * peak, handoff);
        }

        if (frame.summoning() && frame.age() >= BLADE_GRIPPED && frame.age() < BLADE_OUT + 1) {
            double opacity = 1 - ease((frame.age() - EaTreasury.LIFT - 10) / 12);
            Vec3 front = at.along(Math.clamp(clip, .035, EaRelic.TIP));
            new HandLight(poses,buffers.getBuffer(EaPressure.RADIANCE)).star(front,.026*at.scale(),0xffb25b,.4*opacity*ease((frame.age()-EaTreasury.LIFT)/4));
        }
    }

    private static Vec3 roll(Vec3 horizontal, Vec3 axis, double angle) {
        Vec3 dir = axis.normalize();
        var rolled = new Quaterniond().rotationAxis(angle, dir.x, dir.y, dir.z)
                .transform(new Vector3d(horizontal.x, horizontal.y, horizontal.z));
        return new Vec3(rolled.x, rolled.y, rolled.z);
    }

    static double releaseStroke(double age) {
        return ease((age - 1.8) / 4.6);
    }

    private static double ease(double progress) {
        double t = Math.clamp(progress, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static double mix(double a, double b, double t) {
        return a + (b - a) * t;
    }
}
