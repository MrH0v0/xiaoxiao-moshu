package dev.cleavetime.combat;

import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/** Read the current value at the exact point where a listener is about to cap it. */
public final class NeoEventGuard {
    private NeoEventGuard() {}

    public static float limit(float value, LivingDamageEvent.Pre event) {
        if (!(event.getSource() instanceof SpellDamage) || !(value > 0)) return value;
        return CapGuard.ceiling(value, event.getNewDamage(), event.getEntity(), event.getSource());
    }

    public static float limit(float value, LivingIncomingDamageEvent event) {
        if (!(event.getSource() instanceof SpellDamage) || !(value > 0)) return value;
        return CapGuard.ceiling(value, event.getAmount(), event.getEntity(), event.getSource());
    }
}
