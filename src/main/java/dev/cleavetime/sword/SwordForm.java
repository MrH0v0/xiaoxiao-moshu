package dev.cleavetime.sword;

public enum SwordForm {
    EXCALIBUR(40, 96, 1.5, 160, 8, 15, 12, 6),
    MORGAN(60, 64, 2.5, 240, 7, 10, 18, 10);

    /** Only energy propagation and dissipation are stretched. Sword poses use unscaled game ticks. */
    public static final double ENERGY_STRETCH = 2.5;
    public static final double ENDPOINT_BEATS = 53;
    public static final double MORGAN_BURST = 12.10;
    public static final int MAX_POWER = 15;
    public static final double POWER_PER_SECOND = 1.5;
    public static final int OVERCHARGE_TICKS = (int)Math.ceil((MAX_POWER - 1) * 20 / POWER_PER_SECOND);
    public final int blocksPerBeat;
    public final int chargeTicks;
    public final int reach;
    public final double radius;
    public final float damage;
    public final int blastRadius;
    public final int blastDepth;

    /** Only the materialization runs at quarter speed. Grip and charge use ordinary game ticks. */
    public int projectionTicks() { return this == MORGAN ? 44 : 32; }
    public int gripTicks() { return this == MORGAN ? 10 : 7; }
    public int introTicks() { return projectionTicks() + gripTicks(); }

    public int fullChargeTicks() { return chargeTicks + OVERCHARGE_TICKS; }

    public double power(double held) {
        return powerAfterReady(held - chargeTicks);
    }

    public static double powerAfterReady(double extraTicks) {
        return Math.clamp(1 + extraTicks * POWER_PER_SECOND / 20, 1, MAX_POWER);
    }

    public static final double CHARGE_WAVE_LIFE = 15.8;
    public int pulsePeriod() { return this==MORGAN ? 12 : 11; }
    public double pulseBirth(int n) {
        return switch(n) {
            case 0 -> .32*chargeTicks;
            case 1 -> .61*chargeTicks;
            case 2 -> .84*chargeTicks;
            default -> chargeTicks+(n-3.)*pulsePeriod();
        };
    }
    public double pulseStrength(int n) { return n==0?.48:n==1?.70:n==2?.88:1; }
    public double overdrive(double held) {
        return overdriveAtPower(power(held));
    }
    public static double overdriveAtPower(double power) {
        return (Math.sqrt(Math.clamp(power,1,MAX_POWER))-1)/(Math.sqrt(MAX_POWER)-1);
    }
    public double pulseRadius(double phase,int wave) {
        return .78+(this==MORGAN?24:21)*(1+.32*overdrive(pulseBirth(wave)))*(1-Math.pow(1-phase,1.48));
    }
    public double pathWidth(double held) { return (this==MORGAN ? 5.5 : 3.5) * power(held); }

    public double range(double held) { return reach * Math.sqrt(power(held)); }

    public int burstDelay() {
        return this == MORGAN ? (int)Math.round(ENERGY_STRETCH * MORGAN_BURST) : 0;
    }

    double blastHeight(double offsetY) {
        return offsetY < 0 ? blastDepth : .76 * blastRadius;
    }

    /** Time from release to the first blade impact in the effects sample, in game ticks. */
    public final int impactTick;

    public final double blocksPerTick;
    public static double energyBeat(double gameTicks) { return gameTicks / ENERGY_STRETCH; }
    public double visualLifetime(double distance) { return impactTick + distance / blocksPerTick + ENERGY_STRETCH * ENDPOINT_BEATS; }

    /** Distance covered by the damaging front after the blade has finished its stroke. */
    public double waveDistance(double ticksAfterStroke) {
        return Math.clamp(ticksAfterStroke * blocksPerTick, 0.0, range(fullChargeTicks()));
    }

    SwordForm(int chargeTicks, int reach, double radius, float damage, int impactTick, int blocksPerTick,
              int blastRadius, int blastDepth) {
        blocksPerBeat = blocksPerTick;
        this.chargeTicks = chargeTicks;
        this.reach = reach;
        this.radius = radius;
        this.damage = damage;
        this.blastRadius = blastRadius;
        this.blastDepth = blastDepth;
        this.impactTick = impactTick;
        this.blocksPerTick = blocksPerBeat / ENERGY_STRETCH;
    }
}
