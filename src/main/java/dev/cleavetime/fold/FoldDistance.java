package dev.cleavetime.fold;

/** Physical blocks of road that have passed one planted walker, sampled at render time. */
public final class FoldDistance {
    static final int UNITS = 64;
    private double distance, measuredAt;
    private float rate;

    public void setStride(double tick, int encoded) {
        if (tick < measuredAt) return;
        distance = at(tick);
        measuredAt = tick;
        rate = blocksPerTick(encoded);
    }

    public float at(double tick) { return (float)(distance + Math.max(0,tick-measuredAt)*rate); }

    static float blocksPerTick(int encoded) { return encoded / (float)UNITS; }
}
