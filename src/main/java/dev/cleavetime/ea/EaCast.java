package dev.cleavetime.ea;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.sword.SwordForm;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** One physical projection and its levitation. Creative flight and other gravity modifiers keep their owners. */
public final class EaCast {
    public static final int DRAW_TICKS = 198, READY_TICKS = 254, IN_HAND_READY_TICKS = 64;
    public static final int IGNITION_TICKS = 12;
    public static final int RECOVERY_TICKS = IGNITION_TICKS + EaRift.BEAM_END + 12;
    private static final double RISE_SPEED = .60;
    private static final double MAX_STEP = 26;
    private static final double FULL_ROTOR_GAIN = 1.65;
    private static final AttributeModifier WEIGHTLESS = new AttributeModifier(CleaveTime.id("ea_levitation"),
            -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    private final ServerPlayer owner;
    private final ServerLevel level;
    private final long started;
    private final Vec3 feet;
    private final Vec3 openingDirection;
    private final boolean summoning;
    private Vec3 lastPosition;
    private EaSignal.Lift lift;
    private boolean rising;

    public EaCast(ServerPlayer owner) {
        EaRift.releaseSupport(owner);
        this.owner = owner;
        level = owner.serverLevel();
        started = level.getGameTime();
        feet = owner.position();
        lastPosition = feet;
        openingDirection = owner.getLookAngle();
        summoning = owner.getMainHandItem().isEmpty();
        hold();
    }

    public int age() { return (int)Math.clamp(level.getGameTime() - started, 0L, Integer.MAX_VALUE); }

    public static int readyTicks(boolean summoning) { return summoning ? READY_TICKS : IN_HAND_READY_TICKS; }

    /** Holding past the first available release continues storing pressure on either draw path. */
    public static float powerAt(double heldTicks) {
        return powerAt(heldTicks, true);
    }

    public static float powerAt(double heldTicks, boolean summoning) {
        return (float)SwordForm.powerAfterReady(heldTicks - readyTicks(summoning));
    }

    public static double overdrive(double power) {
        return SwordForm.overdriveAtPower(power);
    }

    public static double rotorSpeed(double heldTicks, boolean summoning) {
        return 1 + FULL_ROTOR_GAIN * (powerAt(heldTicks,summoning)-1)/(SwordForm.MAX_POWER-1);
    }

    /** Integral of the extra rotor speed, so a released rotor inherits its angle and velocity. */
    public static double extraRotorTicks(double heldTicks, boolean summoning) {
        double extra = Math.max(0, heldTicks - readyTicks(summoning));
        double ramp = (SwordForm.MAX_POWER - 1) * 20 / SwordForm.POWER_PER_SECOND;
        double elapsed = Math.min(extra,ramp);
        return FULL_ROTOR_GAIN * (.5 * elapsed * elapsed / ramp + extra - elapsed);
    }

    public static boolean canRise(Player p) { return !p.isPassenger() && !p.isSleeping() && !p.isFallFlying(); }

    public boolean displaced() {
        return owner.position().distanceToSqr(lastPosition) > MAX_STEP * MAX_STEP || !canRise(owner);
    }

    private void hold() {
        new EaSignal(owner.getId(), EaSignal.Stage.HOLD, started, feet, openingDirection, summoning, lift)
                .broadcast(level, owner.position());
    }

    public void setRising(boolean jumpDown) {
        if (rising == jumpDown || !canRise(owner)) return;
        rising = jumpDown;
        if (lift == null) {
            // Keep the original takeoff height across pauses for the eventual descent.
            lift = new EaSignal.Lift(level.getGameTime(), owner.getY());
            owner.getAttribute(Attributes.GRAVITY).addOrUpdateTransientModifier(WEIGHTLESS);
            hold();
        }
        if (!rising) guide(owner, false);
    }

    public void tick() {
        long elapsed = level.getGameTime() - started;
        lastPosition = owner.position();
        if (lift != null) guide(owner, rising);
        if (elapsed % 20 == 0) hold();
    }

    /** Drive velocity, not elapsed height. Hitting a roof never banks extra travel. */
    public static void guide(Player player, boolean rising) {
        Vec3 v = player.getDeltaMovement();
        double headroom = player.level().getMaxBuildHeight() - player.getBoundingBox().maxY;
        double speed = Math.min(RISE_SPEED, Math.max(0, v.y) + .10);
        double dy = rising ? Math.clamp(headroom, 0, speed) : 0;
        player.setDeltaMovement(v.x, dy, v.z);
        player.fallDistance = 0;
    }

    /** Hold the release altitude only after an ascent chosen by the player. */
    public static boolean supportDischarge(Player player, double height) {
        if (!canRise(player) || !player.isAlive() || player.isShiftKeyDown() || player.getAbilities().flying
                || player.isSpectator() || !player.getMainHandItem().is(CleaveTime.EA.get())
                || Math.abs(height - player.getY()) > 2.5) return false;
        Vec3 v = player.getDeltaMovement();
        player.setDeltaMovement(v.x, Math.clamp(height - player.getY(), -.36, .36), v.z);
        player.fallDistance = 0;
        return true;
    }

    /** A rift can remove the takeoff surface. Renew only our own effect until the first landing. */
    public record Descent(MobEffectInstance effect, long deadline) {
        public boolean tick(ServerPlayer player) {
            if (!player.isAlive() || player.onGround() || player.isInWater() || player.getAbilities().flying
                    || !canRise(player) || player.level().getGameTime() >= deadline
                    || player.getEffect(MobEffects.SLOW_FALLING) != effect) return false;
            if (effect.getDuration() <= 10)
                player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 40, 0, false, false, false));
            return true;
        }
    }

    public Descent finish(boolean release) {
        var gravity = owner.getAttribute(Attributes.GRAVITY);
        if (lift != null) gravity.removeModifier(WEIGHTLESS.id());
        boolean sameWorld = owner.serverLevel() == level && owner.isAlive();
        int heldTicks = age();
        boolean fire = release && sameWorld && heldTicks >= readyTicks(summoning);
        boolean raised = sameWorld && lift != null && owner.getY() > lift.baseY() + 1
                && !owner.onGround() && !owner.getAbilities().flying;
        Descent landing = null;
        if (raised) {
            guide(owner, false);
            int support = fire ? IGNITION_TICKS + EaRift.FEED_TICKS : 0;
            int descent = Math.max(120, 52 + (int)Math.ceil((owner.getY() - lift.baseY()) / .45));
            var effect = new MobEffectInstance(MobEffects.SLOW_FALLING, descent + support, 0, false, false, false);
            owner.addEffect(effect);
            // Bound protection even if the fall is interrupted high above the floor.
            double distance = Math.max(0, owner.getY() - level.getMinBuildHeight());
            if (owner.getEffect(MobEffects.SLOW_FALLING) == effect)
                landing = new Descent(effect, level.getGameTime() + support + 120 + (long)Math.ceil(distance / .45));
        }
        Vec3 dir = owner.getLookAngle().normalize();
        // The crosshair, traced target and authoritative front all use the same ray, for either hand.
        Vec3 origin = fire ? owner.getEyePosition().add(dir.scale(.08)) : feet;
        float reach = fire ? EaRift.sightDistance(owner, origin, dir, powerAt(heldTicks, summoning)) : EaRift.RANGE;
        var signal = new EaSignal(owner.getId(), fire ? EaSignal.Stage.RELEASE : EaSignal.Stage.CANCEL,
                level.getGameTime(), origin, dir, fire && summoning,
                fire && raised ? new EaSignal.Lift(level.getGameTime(), owner.getY()) : null, fire ? heldTicks : 0, reach);
        signal.broadcast(level, sameWorld ? owner.position() : lastPosition);
        if (fire) {
            EaRift.launch(owner, origin, dir, IGNITION_TICKS, signal.power(), reach, signal.lift());
            level.playSound(null, origin.x, origin.y, origin.z, CleaveTime.EA_RELEASE.get(), SoundSource.PLAYERS, 1.2f, 1);
        }
        return landing;
    }
}
