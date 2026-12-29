package dev.cleavetime.combat;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class DamageCapTests {
    private static final class Fixed extends Pig {
        boolean phased;
        DamageSource last;
        Fixed(ServerLevel level) { super(EntityType.PIG, level); }
        @Override public boolean hurt(DamageSource source, float amount) {
            last = source;
            if (phased) return false;
            return super.hurt(source, Math.min(amount, 21f));
        }
    }

    private static final class Branch extends Pig {
        Branch(ServerLevel level) { super(EntityType.PIG, level); }
        @Override public boolean hurt(DamageSource source, float amount) {
            if (amount > 17.5f) amount = 17.5f;
            return super.hurt(source, amount);
        }
    }

    private static final class Resistant extends Pig {
        Resistant(ServerLevel level) { super(EntityType.PIG, level); }
        @Override public boolean hurt(DamageSource source, float amount) {
            return super.hurt(source, amount * .05f);
        }
    }

    private static final class Configured extends Pig {
        int calls;
        Configured(ServerLevel level) { super(EntityType.PIG, level); }
        float getDamageCap() { return ++calls == 1 ? 3 : 6; }
        @Override public boolean hurt(DamageSource source, float amount) {
            return super.hurt(source, Math.min(getDamageCap(), amount));
        }
    }

    @GameTest(template="arena", batch="cleavetime_combat")
    public static void distinguishCapsFromResistance(GameTestHelper test) {
        var level = test.getLevel();
        var fixed = new Fixed(level);
        var branch = new Branch(level);
        var resistant = new Resistant(level);
        for (var mob : new Pig[]{fixed, branch, resistant}) {
            mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
            mob.setHealth(1000);
        }
        var magic = level.damageSources().magic();
        fixed.hurt(magic, 420);
        resistant.hurt(magic, 420);
        test.assertTrue(fixed.getHealth() == 979 && resistant.getHealth() == 979,
                "Unmarked controls must both lose 21");
        fixed.phased = true;
        test.assertTrue(!SpellDamage.hit(level, fixed, magic, 420) && fixed.getHealth() == 979,
                "Phase immunity bypassed");
        fixed.phased = false;
        SpellDamage.hit(level, fixed, magic, 420);
        SpellDamage.hit(level, resistant, magic, 420);
        SpellDamage.hit(level, branch, magic, 7);
        SpellDamage.hit(level, branch, magic, 89);
        test.assertTrue(fixed.getHealth() == 559 && resistant.getHealth() == 958 && branch.getHealth() == 904,
                "Cap, resistance or small hit changed: " + fixed.getHealth() + ", "
                        + resistant.getHealth() + ", " + branch.getHealth());
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_combat")
    public static void newSpellNeedsOnlyTheCombatApi(GameTestHelper test) {
        var level = test.getLevel();
        var target = new Fixed(level);
        var caster = new Pig(EntityType.PIG, level);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        target.setHealth(1000);
        test.assertTrue(!SpellDamage.magic(level, target, caster, Float.NaN)
                && !SpellDamage.magic(level, target, caster, Float.POSITIVE_INFINITY)
                && !SpellDamage.magic(level, target, caster, 0)
                && target.last == null, "Invalid offer reached a target");
        target.phased = true;
        test.assertTrue(!SpellDamage.magic(level, target, caster, 87) && target.getHealth() == 1000,
                "A new spell bypassed a phase");
        target.phased = false;
        test.assertTrue(SpellDamage.magic(level, target, caster, 87) && target.getHealth() == 913
                && target.last.getEntity() == caster && target.last.getDirectEntity() == caster,
                "A new spell lost its damage or caster");
        var beam = new BeamHits();
        var magic = level.damageSources().magic();
        test.assertTrue(beam.strike(level, target, magic, 96, 0) && !beam.strike(level, target, magic, 96, 1)
                && target.getHealth() == 817, "A beam lost or duplicated a payment");
        test.succeed();
    }

    @GameTest(template="arena", batch="cleavetime_combat")
    public static void capBelongsToTheCurrentAttack(GameTestHelper test) {
        var level = test.getLevel();
        var first = new Configured(level);
        var other = new Configured(level);
        var spell = new SpellDamage(level.damageSources().magic());
        spell.deliver(first, 9, () -> {
            test.assertTrue(spell.deliveringTo(first) && !spell.deliveringTo(other)
                    && !SpellDamage.pierces(other, spell), "Wrong cap target");
            other.hurt(spell, 9);
            boolean accepted = first.hurt(spell, 9);
            spell.deliver(other, 1, () -> {
                test.assertTrue(spell.deliveringTo(other) && !spell.deliveringTo(first), "Nested cap target");
                return false;
            });
            test.assertTrue(spell.deliveringTo(first) && !spell.deliveringTo(other), "Outer cap scope lost");
            return accepted;
        });
        test.assertTrue(!spell.deliveringTo(first) && !spell.deliveringTo(other), "Leaked cap exemption");
        test.assertTrue(first.getHealth() == 1 && other.getHealth() == 7,
                "Damage from a forwarded source inherited another target's offer");
        other.hurt(spell, 9);
        test.assertTrue(first.calls == 1 && other.calls == 2 && other.getHealth() == 1,
                "Replayed a getter or leaked priority after returning");
        test.succeed();
    }
}
