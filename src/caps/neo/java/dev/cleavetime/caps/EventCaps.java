package dev.cleavetime.caps;

import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.AnalyzerException;
import org.objectweb.asm.tree.analysis.Frame;
import org.objectweb.asm.tree.analysis.SourceInterpreter;
import org.objectweb.asm.tree.analysis.SourceValue;

import java.util.ArrayList;
import java.util.Locale;

import static dev.cleavetime.caps.CapTargets.*;
import static org.objectweb.asm.Opcodes.*;

/** Match the expression written by a listener, never the amount left by the whole event bus. */
final class EventCaps {
    private static final String GUARD = "dev/cleavetime/combat/NeoEventGuard";
    private final MethodNode method;
    private final Frame<SourceValue>[] frames;
    private final String event;
    private final int receiver;

    private EventCaps(String owner, MethodNode method) throws AnalyzerException {
        this.method = method;
        this.frames = new Analyzer<>(new SourceInterpreter()).analyze(owner, method);
        this.event = method.desc.substring(2, method.desc.length()-3);
        this.receiver = (method.access & ACC_STATIC) == 0 ? 1 : 0;
    }

    static void patch(String owner, MethodNode method) {
        var writes = new ArrayList<MethodInsnNode>();
        for (var op : method.instructions) {
            if (!(op instanceof MethodInsnNode call)) continue;
            if (call.owner.equals(GUARD)) return;
            if (call.desc.equals("(F)V") && (call.owner.equals(PRE) && call.name.equals("setNewDamage")
                    || call.owner.equals(INCOMING) && call.name.equals("setAmount"))) writes.add(call);
        }
        if (writes.isEmpty()) return;
        try {
            var caps = new EventCaps(owner, method);
            // Analyze every original instruction before changing indices or stack layout.
            writes.removeIf(call -> !caps.isCap(call));
            for (var write : writes) {
                var filter = new InsnList();
                filter.add(new VarInsnNode(ALOAD, caps.receiver));
                filter.add(new MethodInsnNode(INVOKESTATIC, GUARD, "limit", "(FL" + caps.event + ";)F", false));
                method.instructions.insertBefore(write, filter);
            }
            if (!writes.isEmpty()) method.maxStack++;
        } catch (AnalyzerException unsupported) {
            // A listener with an unknown stack layout must run unchanged.
        }
    }

    private static AbstractInsnNode single(SourceValue v) {
        return v != null && v.insns.size() == 1 ? v.insns.iterator().next() : null;
    }

    private Frame<SourceValue> before(AbstractInsnNode op) {
        return frames[method.instructions.indexOf(op)];
    }

    private AbstractInsnNode input(AbstractInsnNode op, int depth) {
        var frame = before(op);
        return frame == null || frame.getStackSize() <= depth ? null
                : single(frame.getStack(frame.getStackSize()-1-depth));
    }

    private boolean onEvent(AbstractInsnNode op) {
        return op instanceof VarInsnNode v && v.getOpcode() == ALOAD && v.var == receiver
                && before(v).getLocal(receiver).insns.isEmpty();
    }

    private static AbstractInsnNode previous(AbstractInsnNode op) {
        do { op = op.getPrevious(); } while (op != null && op.getOpcode() < 0);
        return op;
    }

    private boolean isCap(MethodInsnNode write) {
        if (!write.owner.equals(event) || !onEvent(input(write,1))) return false;
        var value = input(write,0);
        if (value instanceof MethodInsnNode min && min.owner.equals("java/lang/Math")
                && min.name.equals("min") && min.desc.equals("(FF)F")) {
            var a = expression(input(min,1), 0);
            var b = expression(input(min,0), 0);
            if (a == null || b == null) return false;
            return (a == AMOUNT) != (b == AMOUNT) || a.named && b.named;
        }
        var limit = expression(value,0);
        if (limit == null || limit == AMOUNT) return false;
        // if (amount > cap) event.set(cap), or if (amount < cap) return; event.set(cap).
        // Check both sides of the comparison; a percentage of the incoming hit is not a ceiling.
        AbstractInsnNode next = write;
        for (int n = 0; n < 16; n++) {
            var op = previous(next);
            if (op == null) return false;
            if (op instanceof JumpInsnNode jump) {
                var cmp = previous(op);
                if (cmp == null || (cmp.getOpcode() != FCMPL && cmp.getOpcode() != FCMPG)) return false;
                int target = method.instructions.indexOf(jump.label);
                boolean guarded = (op.getOpcode() == IFLE || op.getOpcode() == IFLT)
                        && target > method.instructions.indexOf(write);
                boolean earlyReturn = (op.getOpcode() == IFGE || op.getOpcode() == IFGT)
                        && next.getOpcode() == RETURN && target > method.instructions.indexOf(next)
                        && target < method.instructions.indexOf(write);
                return (guarded || earlyReturn) && expression(input(cmp,1),0) == AMOUNT
                        && limit.equals(expression(input(cmp,0),0));
            }
            if (op instanceof MethodInsnNode call && call.desc.endsWith("V")) return false;
            next = op;
        }
        return false;
    }

    private record Expr(String key, boolean named) {}
    private static final Expr AMOUNT = new Expr("incoming",false);
    private static final Expr MAX = new Expr("maxHealth",false);

    // Follow single-definition locals. Ambiguous joins, health floors and arbitrary functions fail closed.
    private Expr expression(AbstractInsnNode op, int depth) {
        if (op == null || depth > 18) return null;
        int code = op.getOpcode();
        if (op instanceof VarInsnNode v) {
            if (code == ALOAD || code == FLOAD || code == DLOAD || code == ILOAD)
                return expression(single(before(op).getLocal(v.var)),depth+1);
            if (code == ASTORE || code == FSTORE || code == DSTORE || code == ISTORE)
                return expression(input(op,0),depth+1);
        }
        if (op instanceof LdcInsnNode ldc && ldc.cst instanceof Number n && n.doubleValue() > 0)
            return new Expr(n.toString(),false);
        if (code == FCONST_1 || code == FCONST_2) return new Expr(Integer.toString(code-FCONST_0),false);
        if (code == CHECKCAST || code == I2F || code == D2F || code == F2D)
            return expression(input(op,0),depth+1);
        if (op instanceof FieldInsnNode f && code == GETSTATIC) {
            String name = f.name.replace("_","").toLowerCase(Locale.ROOT);
            boolean named = name.contains("damagecap") || name.contains("damagelimit") || name.contains("maxdamageperhit");
            if (named || f.desc.contains("/ModConfigSpec$")) return new Expr(f.owner + "." + f.name,named);
        }
        if (op instanceof MethodInsnNode call) {
            if (call.owner.equals(event) && (call.name.equals("getNewDamage") || call.name.equals("getAmount"))
                    && onEvent(input(op,0))) return AMOUNT;
            if (call.name.equals("getMaxHealth") && call.desc.equals("()F")) return MAX;
            if (call.name.equals("getData") && call.desc.contains("/DataMapType;"))
                return expression(input(op,1),depth+1);
            if (call.name.equals("get") && call.owner.contains("/ModConfigSpec$")
                    || call.owner.startsWith("java/lang/") && (call.name.equals("intValue")
                    || call.name.equals("floatValue") || call.name.equals("doubleValue")))
                return expression(input(op,0),depth+1);
        }
        if (code == FMUL || code == DMUL || code == FDIV || code == DDIV) {
            var left = expression(input(op,1),depth+1);
            var right = expression(input(op,0),depth+1);
            boolean multiply = code == FMUL || code == DMUL;
            if (multiply && right == MAX) { right = left; left = MAX; }
            if (left == MAX && right != null && right != AMOUNT && right != MAX)
                return new Expr((multiply ? "max*" : "max/") + right.key, right.named);
        }
        return null;
    }
}
