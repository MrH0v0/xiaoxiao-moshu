package dev.cleavetime.combat;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/** One direct or terminal hit per cast. Only a fresh geometric intersection may retry a refusal. */
public final class BeamHits {
    private final Map<UUID, Integer> nextContact = new HashMap<>();

    public boolean ready(LivingEntity target, int age) {
        return age >= nextContact.getOrDefault(target.getUUID(), 0);
    }

    public void shelter(LivingEntity target) {
        nextContact.put(target.getUUID(), Integer.MAX_VALUE);
    }

    public boolean strike(ServerLevel level, LivingEntity target, DamageSource source, float amount, int age) {
        if (!ready(target, age)) return false;
        boolean retryable = !(target instanceof Player) && !target.isBlocking();
        float health = target.getHealth(), absorption = target.getAbsorptionAmount();
        boolean accepted = SpellDamage.hit(level, target, source, amount);
        // Some hooks return false after taking damage themselves. Never repeat a paid hit.
        int next = Integer.MAX_VALUE;
        if (!accepted && retryable && target.isAlive() && target.getHealth() >= health
                && target.getAbsorptionAmount() >= absorption) {
            next = age + (nextContact.containsKey(target.getUUID()) ? 30 : 10);
        }
        nextContact.put(target.getUUID(), next);
        return accepted;
    }
}
