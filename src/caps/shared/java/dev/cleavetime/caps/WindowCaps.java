package dev.cleavetime.caps;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.objectweb.asm.tree.*;

import static org.objectweb.asm.Opcodes.*;

/** A rolling cap must both subtract and charge the same float field. Match only local expressions. */
public record WindowCaps(String source, String level, String tag, String isTag,
                         String hurt, String hurtServer, String afterMagic) {
    static final WindowCaps MOJANG = new WindowCaps("net/minecraft/world/damagesource/DamageSource",
            "net/minecraft/server/level/ServerLevel", "net/minecraft/tags/TagKey",
            "is", "hurt", "hurtServer", "getDamageAfterMagicAbsorb");
    private static final String GUARD = "dev/cleavetime/combat/CapGuard";
    private static final String ACTORS = "Ljava/lang/Object;Ljava/lang/Object;";

    public boolean candidate(String name, String desc) {
        return name.equals(hurt) && desc.equals("(L" + source + ";F)Z")
                || name.equals(hurtServer) && desc.equals("(L" + level + ";L" + source + ";F)Z")
                || name.equals(afterMagic) && desc.equals("(L" + source + ";F)F");
    }

    /** Return true only after verifying and rewriting a complete accounting expression. */
    public boolean patch(MethodNode method) {
        if ((method.access & ACC_STATIC) != 0 || !candidate(method.name, method.desc)) return false;
        boolean early = !method.name.equals(afterMagic);
        int amount = method.name.equals(hurtServer) ? 3 : 2;
        List<AbstractInsnNode> code = new ArrayList<>();
        for (var op : method.instructions) {
            if (op instanceof MethodInsnNode call && call.owner.equals(GUARD)) return false;
            if (op.getOpcode() >= 0) code.add(op);
        }
        for (int i = 3; i + 3 < code.size(); i++) {
            // this.used += amount
            if (!(code.get(i) instanceof VarInsnNode load) || load.getOpcode() != FLOAD
                    || !var(code.get(i-3), ALOAD, 0) || code.get(i-2).getOpcode() != DUP
                    || !(code.get(i-1) instanceof FieldInsnNode field) || field.getOpcode() != GETFIELD
                    || !field.desc.equals("F") || code.get(i+1).getOpcode() != FADD
                    || !field(code.get(i+2), PUTFIELD, field)) continue;
            if (early && load.var == amount) return early(method, code, i, field, amount);
            if (!early) return late(method, code, i, field, load.var);
        }
        return false;
    }

    private static boolean field(AbstractInsnNode op, int opcode, FieldInsnNode f) {
        return op instanceof FieldInsnNode other && op.getOpcode() == opcode
                && other.name.equals(f.name) && other.owner.equals(f.owner) && other.desc.equals(f.desc);
    }

    private static boolean var(AbstractInsnNode op, int opcode, int slot) {
        return op instanceof VarInsnNode v && v.getOpcode() == opcode && v.var == slot;
    }

    private static boolean math(AbstractInsnNode op, String name) {
        return op instanceof MethodInsnNode call && call.owner.equals("java/lang/Math")
                && call.name.equals(name) && call.desc.equals("(FF)F");
    }

    private static boolean limit(AbstractInsnNode op) {
        if (!(op instanceof MethodInsnNode call) || !call.desc.equals("()F")) return false;
        return switch (call.name.replace("_", "").toLowerCase(Locale.ROOT)) {
            case "damagecap", "getdamagecap", "damagelimit", "getdamagelimit",
                    "maxdamageperhit", "getmaxdamageperhit" -> true;
            default -> false;
        };
    }

    private boolean early(MethodNode m, List<AbstractInsnNode> c, int charge, FieldInsnNode used, int amount) {
        // Math.min(limit(), amount) followed by an independent cooldown exemption.
        // Leave every check and multiplier between these two operations intact.
        int min = -1, gate = -1;
        for (int k = 3; k < charge; k++) {
            if (math(c.get(k), "min") && var(c.get(k+1), FSTORE, amount)
                    && ((var(c.get(k-3), ALOAD, 0) && limit(c.get(k-2)) && var(c.get(k-1), FLOAD, amount))
                    || (var(c.get(k-3), FLOAD, amount) && var(c.get(k-2), ALOAD, 0) && limit(c.get(k-1))))) {
                if (min >= 0) return false;
                min = k;
            }
            if (min >= 0 && c.get(k) instanceof MethodInsnNode call && call.name.equals(isTag)
                    && call.owner.equals(source)
                    && call.desc.equals("(L" + tag + ";)Z") && var(c.get(k-2), ALOAD, amount-1)
                    && c.get(k-1).getOpcode() == GETSTATIC && c.get(k+1) instanceof JumpInsnNode branch
                    && branch.getOpcode() == IFNE && next(branch.label) == c.get(charge+3)) gate = k;
        }
        if (gate < 0) return false;
        boolean subtract = false, bound = false;
        for (int k = gate+2; k < charge; k++) {
            var op = c.get(k);
            if (field(op, GETFIELD, used) && c.get(k+1).getOpcode() == FSUB) subtract = true;
            if (limit(op)) bound = true;
            // Only the isolated accounting branch may be skipped. Never jump over a rejection.
            if (op instanceof MethodInsnNode && !limit(op)) return false;
            if (op instanceof FieldInsnNode && !field(op, GETFIELD, used) && !field(op, PUTFIELD, used)) return false;
            if (op instanceof JumpInsnNode jump) {
                int dest = c.indexOf(next(jump.label));
                if (dest <= k || dest > charge+3) return false;
            }
            if (!accounting(op.getOpcode())) return false;
        }
        if (!subtract || !bound) return false;
        m.instructions.insert(c.get(min), guard("ceiling", "FF", "F", amount, amount-1));
        m.instructions.insert(c.get(gate), guard("skipBudget", "Z", "Z", -1, amount-1));
        m.maxStack += 3;
        return true;
    }

    private static boolean accounting(int opcode) {
        return switch (opcode) {
            case ALOAD, FLOAD, FSTORE, INVOKEVIRTUAL, GETFIELD, PUTFIELD, DUP, FCONST_0, FCONST_1,
                    FCONST_2, LDC, FADD, FSUB, FCMPL, FCMPG, IFLE, IFLT, IFGE, IFGT, GOTO -> true;
            default -> false;
        };
    }

    private static AbstractInsnNode next(AbstractInsnNode label) {
        while (label != null && label.getOpcode() < 0) label = label.getNext();
        return label;
    }

    private static boolean late(MethodNode m, List<AbstractInsnNode> c, int i, FieldInsnNode used, int slot) {
        // remaining = min(single, max(0, total - used)); value = min(value, remaining);
        // Keep the second min, so any earlier armor, resistance or multiplier is respected.
        if (i < 12 || !field(c.get(i-12), GETFIELD, used) || c.get(i-11).getOpcode() != FSUB
                || !math(c.get(i-10), "max") || !math(c.get(i-9), "min")
                || !(c.get(i-8) instanceof VarInsnNode rest) || rest.getOpcode() != FSTORE
                || !var(c.get(i-7), FLOAD, slot) || !var(c.get(i-6), FLOAD, rest.var)
                || !math(c.get(i-5), "min") || !var(c.get(i-4), FSTORE, slot)) return false;
        m.instructions.insertBefore(c.get(i-9), guard("window", "FF", "F", -1, 1));
        m.instructions.remove(c.get(i-9));
        m.instructions.insert(c.get(i), guard("cost", "F", "F", -1, 1));
        m.maxStack += 3;
        return true;
    }

    private static InsnList guard(String name, String args, String result, int slot, int sourceSlot) {
        var code = new InsnList();
        if (slot >= 0) code.add(new VarInsnNode(FLOAD, slot));
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new VarInsnNode(ALOAD, sourceSlot));
        code.add(new MethodInsnNode(INVOKESTATIC, GUARD, name, "(" + args + ACTORS + ")" + result, false));
        return code;
    }
}
