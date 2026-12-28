package dev.cleavetime.gaebolg;

import dev.cleavetime.sword.SwordForm;

/** Release power belongs to the server. Only the throw stores energy after the second click. */
public final class GaeBolgCharge {
    public static final int FULL=GaeBolg.READY+SwordForm.OVERCHARGE_TICKS;
    public static final int LIMIT=SwordForm.MAX_POWER;
    private GaeBolgCharge() {}

    public static double power(double held) { return SwordForm.powerAfterReady(held-GaeBolg.READY); }
    public static double drive(double power) { return SwordForm.overdriveAtPower(power); }
    // A bounded troop-scale footprint. More energy goes into the damage, not excavation.
    public static double radius(double power) { return GaeBolgSignal.BLAST+10*drive(power); }
    public static double range(double power) { return GaeBolgSignal.RANGE+24*drive(power); }
    public static int aftermath(double power) { return 990+(int)Math.round(780*drive(power)); }
    static boolean ready(boolean throwing,long age) {
        return throwing ? age>=GaeBolg.READY : GaeBolg.ready(age);
    }
}
