package dev.cleavetime.client;

import net.minecraft.world.phys.Vec3;

/** Player model coordinates: down is +Y, the player's right is -X and forward is -Z. */
final class EaStance {
    private EaStance() {}

    static final double WRIST = 9.3 / 16.;
    static final double BODY_SCALE = 1. / .9375;

    static Vec3 modelPoint(Vec3 feetOffset, float bodyYaw, float scale) {
        double a = Math.toRadians(bodyYaw), c = Math.cos(a), s = Math.sin(a);
        double k = BODY_SCALE / scale;
        return new Vec3((feetOffset.x*c + feetOffset.z*s)*k, 1.501 - feetOffset.y*k,
                (feetOffset.x*s - feetOffset.z*c)*k);
    }

    static Vec3 feetOffset(Vec3 point, float bodyYaw, float scale) {
        double a = Math.toRadians(bodyYaw), c = Math.cos(a), s = Math.sin(a);
        return new Vec3(point.x*c + point.z*s, 1.501 - point.y, point.x*s - point.z*c)
                .scale(scale / BODY_SCALE);
    }

    // Keep the high arm outside the cheek, even when the head turns before the torso.
    static double highYaw(int side, double headYaw, double pull) {
        return side * (.29 + .22 * Math.tanh(side * headYaw * 1.6) + .14 * pull);
    }

    // The suspended gate keeps its original bearing for small head movements.
    // If the view has turned past the hilt, bring the grip around the outside
    // shoulder before closing the hand. Crossing +/-180 must not swap sides.
    static Vec3 reachBearing(Vec3 bearing, double viewYaw, int side, double closing) {
        double view = Math.toRadians(viewYaw);
        double delta = Math.IEEEremainder(Math.atan2(-bearing.x,bearing.z)-view,2*Math.PI);
        double limit = side*delta < 0 ? .21 : .75;
        double excess = Math.max(0,Math.abs(delta)-limit);
        double kept = Math.min(Math.abs(delta),limit) * (1.-excess/(Math.PI-limit));
        double yaw = view + delta*(1.-closing) + Math.copySign(kept,delta)*closing;
        return new Vec3(-Math.sin(yaw),0,Math.cos(yaw));
    }

    // The point sweeps through the forward half-space. A linear blend of up and
    // down collapses at mid-stroke for a shot vertically into the ground.
    static Vec3 stroke(Vec3 raised, Vec3 aim, Vec3 forward, double progress) {
        Vec3 a = raised.normalize(), b = aim.normalize();
        if (progress <= 0) return a;
        if (progress >= 1) return b;
        double opposed = Math.clamp((-a.dot(b) - .46) / .41, 0, 1);
        Vec3 mid = forward.scale(.82 * opposed * Math.sin(Math.PI * progress));
        return a.lerp(b, progress).add(mid).normalize();
    }
}
