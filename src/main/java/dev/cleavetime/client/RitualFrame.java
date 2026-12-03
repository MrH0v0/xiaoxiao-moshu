package dev.cleavetime.client;

import dev.cleavetime.net.SpellNet;

/** One server-backed instant shared by all four levels of the inscription. */
record RitualFrame(SpellNet.Phase phase, double progress, double time, double end, double elapsedTicks) {
    static final double GLASS_HEIGHT = 46;

    boolean ready() { return phase == SpellNet.Phase.READY; }
    boolean released() { return phase == SpellNet.Phase.RELEASED; }
    boolean cancelled() { return phase == SpellNet.Phase.CANCELLED; }

    double releaseTicks() { return released() ? Math.max(0, time - elapsedTicks) : -1; }

    double opacity() {
        return released() ? 1 : 1 - smooth((end - .61) / .39);
    }

    static double smooth(double value) {
        double t = Math.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
