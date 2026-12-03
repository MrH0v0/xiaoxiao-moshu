package dev.cleavetime.client;

import dev.cleavetime.net.SpellNet;
import dev.cleavetime.net.SpellNet.Phase;
import dev.cleavetime.net.SpellNet.State;

/** The two clock faces share a beat number. Skipped render frames advance directly to the current beat. */
final class ClockCadence {
    State current;
    private long readySince, lastBeat;
    private boolean tensionPassed;
    private int released = -1, cancelled = -1;

    boolean update(State incoming, long tick) {
        if (current != null) {
            if (incoming.castId() < current.castId()) return false;
            if (incoming.castId() == current.castId()) {
                Phase old = current.phase(), next = incoming.phase();
                if (next == old) {
                    if (incoming.ticks() >= current.ticks()) current = incoming;
                    return false;
                }
                if (old == Phase.IDLE || (old == Phase.READY && next == Phase.CHARGING) ||
                        ((old == Phase.RELEASED || old == Phase.CANCELLED) && next != Phase.IDLE)) return false;
            }
        }
        current = incoming;
        tensionPassed = false;
        readySince = tick;
        lastBeat = beat(tick);
        return true;
    }

    boolean result(State outcome) {
        if (outcome == null || outcome.anchor() == null) return false;
        int id = outcome.castId();
        if (current != null && current.castId() == id &&
                (current.phase() == Phase.CANCELLED && outcome.phase() == Phase.RELEASED ||
                 current.phase() == Phase.RELEASED && outcome.phase() == Phase.CANCELLED)) return false;
        if (outcome.phase() == Phase.RELEASED && id > released && id != cancelled) {
            released = id;
            return true;
        }
        if (outcome.phase() == Phase.CANCELLED && id > cancelled && id != released) {
            cancelled = id;
            return true;
        }
        return false;
    }

    long nextBeat(long tick) {
        long beat = beat(tick);
        if (beat <= lastBeat) return -1;
        lastBeat = beat;
        return beat;
    }

    boolean tension() {
        if (current.phase() != Phase.CHARGING || tensionPassed || current.ticks() < 128) return false;
        tensionPassed = true;
        return current.ticks() <= 130;
    }

    private long beat(long tick) {
        return switch (current.phase()) {
            case CHARGING -> current.ticks()/10L;
            case READY -> SpellNet.CAST_TICKS/10L - 1 + Math.max(0,tick-readySince)/16;
            default -> -1;
        };
    }
}
