package dev.cleavetime.combat;

import net.minecraft.world.entity.LivingEntity;

/** Called only at verified clamp sites. The original method still owns the hit and its side effects. */
public final class CapGuard {
    private CapGuard() {}

    private static boolean active(Object target, Object source) {
        return source instanceof SpellDamage spell && target instanceof LivingEntity mob && spell.deliveringTo(mob);
    }

    public static float ceiling(float limited, float input, Object mob, Object source) {
        return limited > 0 && limited < input && Float.isFinite(input) && active(mob, source) ? input : limited;
    }

    /** An exhausted window may have no allowance left. A disabled damage phase has a zero single-hit limit. */
    public static float window(float single, float remaining, Object mob, Object source) {
        return single > 0 && remaining >= 0 && active(mob, source) ? Float.MAX_VALUE : Math.min(single, remaining);
    }

    public static boolean skipBudget(boolean originallyExempt, Object mob, Object source) {
        return originallyExempt || active(mob, source);
    }

    public static float cost(float cost, Object mob, Object source) {
        return active(mob, source) ? 0 : cost;
    }
}
