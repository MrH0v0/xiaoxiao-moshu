package dev.cleavetime.ea;

import net.minecraft.world.phys.Vec3;

/** Angular response to the advancing shaft and its trailing pressure. Time starts at ignition. */
public final class EaDischargeWind {
    private EaDischargeWind() {}

    public static Vec3 angles(double flight, Vec3 source, Vec3 target, Vec3 eye, double power, int actor) {
        if (flight <= 0 || flight >= EaRift.LIFETIME) return Vec3.ZERO;
        Vec3 path = target.subtract(source);
        double length = path.length();
        if (length < .02) return Vec3.ZERO;
        Vec3 axis = path.scale(1 / length);
        double station = Math.clamp(eye.subtract(source).dot(axis),0,Math.min(length,EaRift.front(flight,power)));
        double distance = eye.distanceTo(source.add(axis.scale(station)));
        double stored = EaCast.overdrive(power);
        double range = 40 + 28*stored;
        if (distance >= range) return Vec3.ZERO;
        double local = flight - station * EaRift.TRAVEL_TICKS / EaRift.range(power) - distance / 9;
        if (local <= 0) return Vec3.ZERO;
        double off = Math.clamp((flight-EaRift.FEED_TICKS)/(EaRift.LIFETIME-EaRift.FEED_TICKS),0,1);
        double tail = 1-off*off*(3-2*off);
        double gain = (1-Math.exp(-1.45*local))*tail*Math.pow(1-distance/range,2)*(.86+1.02*stored);
        double seed = actor*.79;
        double eddy = .5+.5*Math.sin(.19*local+.73*Math.sin(.091*local)+seed);
        double surge = Math.exp(-.19*local);
        double bass = Math.sin(.46*local+.48*Math.sin(.16*local));
        double flutter = Math.sin(1.27*local+.64*Math.sin(.32*local+seed));
        double pitch = -(1.85*surge+.60+.34*eddy)*bass - (.22+.36*eddy)*flutter;
        double yaw = .58*Math.sin(.37*local+seed)+(.20+.43*eddy)*Math.sin(.89*local+.81*eddy);
        double roll = .45*Math.sin(.28*local+.39*seed)+.27*Math.sin(.72*local+eddy);
        return new Vec3(pitch*gain,yaw*gain,roll*gain);
    }
}
