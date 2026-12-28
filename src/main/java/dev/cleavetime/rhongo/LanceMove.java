package dev.cleavetime.rhongo;

/** A beat is a fresh collision check, never another attack input. Positive yaw turns left. */
public enum LanceMove {
    REST(0), THRUST(9, 3), CHARGE(14, 1,2,3,4,5,6), HEAVY(12, 4),
    LEFT(8, 2,5), RIGHT(8, 2,5), CHASE(8, 2,4,6), EXTRA(14, 4,10,15,21,31);

    public final int damage;
    private final int[] beats;
    LanceMove(int damage, int... beats) {
        this.damage = damage;
        this.beats = beats;
    }

    public static LanceMove choose(int rings, int combo, int side, boolean forward, boolean mounted) {
        if (combo == 3 && rings == 13) return EXTRA;
        if (combo == 0) return mounted ? CHARGE : THRUST;
        if (rings >= 4 && side != 0) return side > 0 ? LEFT : RIGHT;
        return rings >= 7 && forward ? CHASE : HEAVY;
    }

    public int count() { return beats.length; }
    public int tick(int beat) { return beats[beat]; }
    public int last() { return beats.length == 0 ? 0 : beats[beats.length - 1]; }
    public int recovery() { return this == EXTRA ? 18 : 10; }
    public int beat(int age) {
        for (int i = 0; i < beats.length; i++) if (beats[i] == age) return i;
        return -1;
    }

    public double reach(int i) {
        return switch (this) {
            case HEAVY -> 5;
            case LEFT, RIGHT -> i == 0 ? 2 : 4;
            case CHASE -> (i + 1) * 2;
            case EXTRA -> i == 4 ? 7 : 3;
            default -> 4;
        };
    }

    public float yaw(int i) {
        return switch (this) {
            case LEFT, RIGHT -> i == 0 ? (this == LEFT ? 68 : -68) : 0;
            case EXTRA -> switch (i) { case 0 -> 40; case 1 -> -40; case 2 -> 20; case 3 -> -20; default -> 0; };
            default -> 0;
        };
    }
}
