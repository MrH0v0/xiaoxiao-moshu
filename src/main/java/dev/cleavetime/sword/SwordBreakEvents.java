package dev.cleavetime.sword;

import net.minecraft.server.level.ServerLevel;

/** Identifies synchronous support-loss effects without touching drops or later world ticks. */
public final class SwordBreakEvents {
    private static final ThreadLocal<ServerLevel> editing = new ThreadLocal<>();

    private SwordBreakEvents() {}

    public static boolean active(ServerLevel level) {
        return editing.get() == level;
    }

    static void during(ServerLevel level, Runnable edit) {
        var previous = editing.get();
        editing.set(level);
        try {
            edit.run();
        } finally {
            if (previous == null) editing.remove();
            else editing.set(previous);
        }
    }
}
