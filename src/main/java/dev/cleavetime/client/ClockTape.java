package dev.cleavetime.client;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/** Overlapping sources share the original time axis. Slots are tagged so silence never replays stale samples. */
final class ClockTape {
    static final int CAPACITY = ClockPcm.RATE * 3;
    static final int SPEED = 3;
    private final long[] stamp = new long[CAPACITY];
    private final float[] left = new float[CAPACITY], right = new float[CAPACITY];

    ClockTape() { Arrays.fill(stamp, Long.MIN_VALUE); }

    interface Sample { float at(double seconds, int channel); }

    void mix(long start, long end, double offset, float pitch, float l, float r, boolean stereo, Sample source) {
        long first = Math.max(start, end - CAPACITY);
        double step = pitch / (double)ClockPcm.RATE;
        for (long frame = first; frame < end; frame++) {
            double t = offset + (frame-start)*step;
            float a = source.at(t,0), b = stereo ? source.at(t,1) : a;
            if (a == 0 && b == 0) continue;
            int slot = (int)Math.floorMod(frame, (long)CAPACITY);
            if (stamp[slot] != frame) {
                stamp[slot] = frame;
                left[slot] = right[slot] = 0;
            }
            left[slot] += a*l;
            right[slot] += b*r;
        }
    }

    record Echo(ByteBuffer pcm, int peak) {}
    Echo reverse(long end) {
        ByteBuffer pcm = ByteBuffer.allocateDirect(CAPACITY / SPEED * 4).order(ByteOrder.nativeOrder());
        int peak = 0, first = -1, last = 0;
        for (int i = 0; i < CAPACITY / SPEED; i++) {
            float l = 0, r = 0;
            for (int j = 0; j < SPEED; j++) {
                long frame = end-1-(long)i*SPEED-j;
                int slot = (int)Math.floorMod(frame, (long)CAPACITY);
                if (stamp[slot] == frame) { l += left[slot]; r += right[slot]; }
            }
            short a = (short)Math.clamp(Math.round(l/SPEED), -32768, 32767);
            short b = (short)Math.clamp(Math.round(r/SPEED), -32768, 32767);
            pcm.putShort(a).putShort(b);
            int magnitude = Math.max(Math.abs((int)a), Math.abs((int)b));
            peak = Math.max(peak, magnitude);
            if (magnitude > 2) {
                if (first < 0) first = i;
                last = i;
            }
        }
        if (first < 0) return null;
        pcm.flip().position(first * 4).limit((last+1)*4);
        return new Echo(pcm.slice().order(ByteOrder.nativeOrder()), peak);
    }
}
