package dev.cleavetime.combat;

import dev.cleavetime.CleaveTime;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Locale;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import static org.objectweb.asm.Opcodes.*;

/** Match an explicit clamp or a pack-declared ceiling. A reduction alone is not evidence. */
public final class DamageCaps {
    private DamageCaps() {}

    public static boolean declared(LivingEntity target, float reduced, boolean afterArmor) {
        String number = Float.toString(reduced);
        if (number.endsWith(".0")) number = number.substring(0, number.length() - 2);
        String path = (afterArmor ? "damage_cap_after_armor/" : "damage_cap/") + number;
        return target.getType().builtInRegistryHolder().tags().anyMatch(tag -> tag.location().getNamespace().equals(CleaveTime.ID)
                && tag.location().getPath().equals(path));
    }

    private static final float NAMED_LIMIT = -1;

    static boolean matches(LivingEntity target, float reduced) {
        float cap = DIRECT.get(target.getClass());
        return cap == reduced || cap == NAMED_LIMIT || declared(target, reduced, false);
    }

    // Only inspect a class the first time a spell reaches vanilla with a smaller
    // positive amount. No re-execution of hurt, class rewriting or second hit.
    private static final ClassValue<Float> DIRECT = new ClassValue<>() {
        @Override protected Float computeValue(Class<?> type) {
            float cap = 0;
            for (Class<?> c = type; c != Mob.class && c != null; c = c.getSuperclass()) {
                if (c.getName().startsWith("net.minecraft.")) break;
                try (var stream = c.getResourceAsStream("/" + Type.getInternalName(c) + ".class")) {
                    if (stream == null) return 0f;
                    var node = new ClassNode();
                    new ClassReader(stream).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                    for (var m : node.methods) {
                        if ((m.access & (ACC_STATIC | ACC_PUBLIC)) != ACC_PUBLIC) continue;
                        int slot = m.desc.equals(HURT) ? 2 : m.desc.equals(HURT_SERVER) ? 3 : 0;
                        if (slot == 0) continue;
                        // Multiple overrides may apply separate multipliers.
                        if (cap != 0) return 0f;
                        cap = ceiling(m, slot, node.superName);
                        if (cap == 0 || !Float.isFinite(cap)) return 0f;
                    }
                } catch (IOException | RuntimeException unavailable) {
                    // Some mod loaders do not expose the original class as a resource.
                    return 0f;
                }
            }
            return cap;
        }
    };
    private static final String HURT = Type.getMethodDescriptor(Type.BOOLEAN_TYPE,
            Type.getType(DamageSource.class), Type.FLOAT_TYPE);
    private static final String HURT_SERVER = Type.getMethodDescriptor(Type.BOOLEAN_TYPE,
            Type.getType(ServerLevel.class), Type.getType(DamageSource.class), Type.FLOAT_TYPE);

    private static boolean variable(AbstractInsnNode i, int opcode, int slot) {
        return i instanceof VarInsnNode v && v.getOpcode() == opcode && v.var == slot;
    }

    private static float literal(AbstractInsnNode i) {
        if (i instanceof LdcInsnNode l && l.cst instanceof Float f && f > 0) return f;
        return i.getOpcode() == FCONST_1 ? 1 : i.getOpcode() == FCONST_2 ? 2 : 0;
    }

    // A named cap can be configured per boss. Never invoke a foreign getter to
    // re-evaluate it, and don't treat health, phase floors or ratios as caps.
    private static boolean namedLimit(AbstractInsnNode i) {
        String name;
        if (i instanceof FieldInsnNode f && f.desc.equals("F")) name = f.name;
        else if (i instanceof MethodInsnNode m && m.desc.equals("()F")) name = m.name;
        else return false;
        return switch (name.replace("_", "").toLowerCase(Locale.ROOT)) {
            case "damagecap", "getdamagecap", "damagelimit", "getdamagelimit",
                    "maxdamageperhit", "getmaxdamageperhit" -> true;
            default -> false;
        };
    }

    private static float ceiling(MethodNode m, int slot, String parent) {
        var code = new ArrayList<AbstractInsnNode>();
        int call = -1, store = -1;
        for (var i : m.instructions) {
            if (i.getOpcode() < 0) continue;
            if (variable(i, FSTORE, slot)) {
                if (store >= 0) return 0;
                store = code.size();
            }
            if (i instanceof MethodInsnNode op && op.name.equals(m.name) && op.desc.equals(m.desc)) {
                if (call >= 0 || op.getOpcode() != INVOKESPECIAL || !op.owner.equals(parent)) return 0;
                call = code.size();
            }
            code.add(i);
        }
        if (call < 3) return 0;
        // super.hurt(..., Math.min(amount, C)), or a single assignment before super.
        if (store >= 0 && (store >= call || !variable(code.get(call-1), FLOAD, slot))) return 0;
        int end = store < 0 ? call : store;
        if (end < 3) return 0;
        if (code.get(end-1) instanceof MethodInsnNode min && min.owner.equals("java/lang/Math")
                && min.name.equals("min") && min.desc.equals("(FF)F")) {
            var a = code.get(end-3);
            var b = code.get(end-2);
            if (variable(b, FLOAD, slot)) return namedLimit(a) ? NAMED_LIMIT : literal(a);
            if (variable(a, FLOAD, slot)) return namedLimit(b) ? NAMED_LIMIT : literal(b);
            if (end >= 4 && variable(code.get(end-4), FLOAD, slot)
                    && variable(a, ALOAD, 0) && namedLimit(b)) return NAMED_LIMIT;
        }
        // if (amount > C) amount = C;
        if (store >= 5 && variable(code.get(store-5), FLOAD, slot)
                && code.get(store-3).getOpcode() == FCMPL && code.get(store-2).getOpcode() == IFLE
                && literal(code.get(store-4)) == literal(code.get(store-1))) return literal(code.get(store-1));
        return 0;
    }
}
