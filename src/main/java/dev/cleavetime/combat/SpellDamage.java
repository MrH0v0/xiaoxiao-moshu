package dev.cleavetime.combat;

import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/** Per-hit marker. Keep the original damage type, attribution, equipment and death rules. */
public class SpellDamage extends DamageSource {
    private LivingEntity recipient;
    private LivingEntity activeTarget;
    private float offered;

    public SpellDamage(DamageSource source) {
        super(source.typeHolder(), source.getDirectEntity(), source.getEntity());
    }

    @Override public boolean is(TagKey<DamageType> tag) {
        // Do not clear the victim's timer or grant BYPASSES_INVULNERABILITY (also defeats totems).
        return tag == DamageTypeTags.BYPASSES_COOLDOWN || super.is(tag);
    }

    /** Standard entry point for a spell or treasure attributed to its caster. */
    public static boolean magic(ServerLevel level, LivingEntity target, Entity caster, float amount) {
        return hit(level, target, level.damageSources().indirectMagic(caster, caster), amount);
    }

    /** For beams, projectiles and custom damage types. Invoke once per intended server hit. */
    public static boolean hit(ServerLevel level, LivingEntity target, DamageSource source, float amount) {
        if (!(amount > 0) || !Float.isFinite(amount) || target.level() != level) return false;
        SpellDamage spell = source instanceof SpellDamage s ? s : new SpellDamage(source);
        return spell.deliver(target, amount, () -> target.hurt(spell, amount));
    }

    /** An override may clamp the number before calling LivingEntity. Keep the offer
     * local to this call, including nested attacks which reuse a damage source. */
    public boolean deliver(LivingEntity target, float amount, BooleanSupplier hurt) {
        LivingEntity previous = recipient;
        LivingEntity previousTarget = activeTarget;
        float saved = offered;
        activeTarget = recipient = target;
        offered = amount;
        try {
            return hurt.getAsBoolean();
        } finally {
            recipient = previous;
            activeTarget = previousTarget;
            offered = saved;
        }
    }

    /** Limit exemptions to the original recipient even after entering vanilla consumes the offer. */
    public boolean deliveringTo(LivingEntity target) {
        return activeTarget == target && offered > 0 && Float.isFinite(offered) && pierces(target, this);
    }

    public static float entering(LivingEntity target, DamageSource source, float amount) {
        if (!(source instanceof SpellDamage spell) || spell.recipient != target) return amount;
        spell.recipient = null;
        if (!(amount > 0 && amount < spell.offered) || !Float.isFinite(spell.offered)
                || !pierces(target, source)) return amount;
        return DamageCaps.matches(target, amount) ? spell.offered : amount;
    }

    /** Passive mob barriers only. Leave PvP, deliberate blocking and hard invulnerability alone. */
    public static boolean pierces(LivingEntity target, DamageSource source) {
        return source instanceof SpellDamage spell && (spell.activeTarget == null || spell.activeTarget == target)
                && target instanceof Mob && target.isAlive()
                && !target.isInvulnerable() && !target.isBlocking()
                && (source.getEntity() == null || !target.isAlliedTo(source.getEntity()));
    }
}
