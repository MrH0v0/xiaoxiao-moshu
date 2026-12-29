package dev.cleavetime.caps;

import java.util.HashSet;
import java.util.List;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.AnalyzerException;
import org.objectweb.asm.tree.analysis.SourceInterpreter;
import org.objectweb.asm.tree.analysis.SourceValue;

import static org.objectweb.asm.Opcodes.*;

/** A Fabric @ModifyVariable handler can cap an amount without creating a mob subclass.
 * At its call site the previous value and the damage source are both still in locals. */
final class AmountCaps {
    private AmountCaps() {}

    static void apply(ClassNode owner, WindowCaps names, String actuallyHurt) {
        var clamps = new HashSet<String>();
        for (MethodNode method : owner.methods) {
            if (method.desc.startsWith("(F") && method.desc.endsWith(")F")
                    && merged(method.visibleAnnotations) && onlyCaps(owner.name, method))
                clamps.add(method.name + method.desc);
        }
        if (clamps.isEmpty()) return;
        for (MethodNode method : owner.methods) {
            if ((method.access & ACC_STATIC) != 0) continue;
            String args = "L" + names.source() + ";F)";
            boolean payment = method.name.equals(actuallyHurt)
                    && (method.desc.equals("(" + args + "V")
                    || method.desc.equals("(L" + names.level() + ";" + args + "V"));
            if (!payment && !names.candidate(method.name, method.desc)) continue;
            int amount = Type.getArgumentTypes(method.desc).length;
            for (var op : method.instructions.toArray()) {
                if (!(op instanceof MethodInsnNode call) || !call.owner.equals(owner.name)
                        || !clamps.contains(call.name + call.desc)
                        || !variable(step(op, true), FSTORE, amount)) continue;
                // Require a direct read/modify/write of this method's amount argument.
                var arg = op;
                for (int i = Type.getArgumentTypes(call.desc).length; i > 0 && arg != null; i--) {
                    arg = step(arg, false);
                    if (!(arg instanceof VarInsnNode)) { arg = null; break; }
                }
                if (!variable(arg, FLOAD, amount)) continue;
                var filter = new InsnList();
                filter.add(new VarInsnNode(FLOAD, amount));
                filter.add(new VarInsnNode(ALOAD, 0));
                filter.add(new VarInsnNode(ALOAD, amount - 1));
                filter.add(new MethodInsnNode(INVOKESTATIC, "dev/cleavetime/combat/CapGuard", "ceiling",
                        "(FFLjava/lang/Object;Ljava/lang/Object;)F", false));
                method.instructions.insert(op, filter);
                method.maxStack += 3;
            }
        }
    }

    private static boolean merged(List<AnnotationNode> annotations) {
        return annotations != null && annotations.stream().anyMatch(a ->
                a.desc.equals("Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;"));
    }

    private static AbstractInsnNode step(AbstractInsnNode node, boolean forward) {
        do { node = forward ? node.getNext() : node.getPrevious(); }
        while (node != null && node.getOpcode() < 0);
        return node;
    }

    private static boolean variable(AbstractInsnNode op, int opcode, int slot) {
        return op instanceof VarInsnNode v && v.getOpcode() == opcode && v.var == slot;
    }

    private static AbstractInsnNode single(SourceValue value) {
        return value.insns.size() == 1 ? value.insns.iterator().next() : null;
    }

    private static boolean constant(AbstractInsnNode op) {
        return op instanceof LdcInsnNode c && c.cst instanceof Float v && Float.isFinite(v) && v > 0
                || op != null && (op.getOpcode() == FCONST_1 || op.getOpcode() == FCONST_2);
    }

    // Every exit must be either the unchanged argument or min(argument, positive constant).
    // A single alternate reduction, health floor or rewritten argument invalidates the match.
    private static boolean onlyCaps(String owner, MethodNode method) {
        int input = (method.access & ACC_STATIC) == 0 ? 1 : 0;
        boolean minPresent = false;
        for (var op : method.instructions) {
            if (variable(op, FSTORE, input)) return false;
            if (op instanceof MethodInsnNode call && call.name.equals("min")) minPresent = true;
        }
        if (!minPresent) return false;
        // A ternary expression may have a single FRETURN but several possible producers.
        try {
            var frames = new Analyzer<>(new SourceInterpreter()).analyze(owner, method);
            boolean found = false;
            for (var op : method.instructions) {
                if (op.getOpcode() != FRETURN) continue;
                var exit = frames[method.instructions.indexOf(op)];
                if (exit == null || exit.getStackSize() != 1) return false;
                for (var value : exit.getStack(0).insns) {
                    if (variable(value, FLOAD, input)) continue;
                    if (!(value instanceof MethodInsnNode min) || !min.owner.equals("java/lang/Math")
                            || !min.name.equals("min") || !min.desc.equals("(FF)F")) return false;
                    var frame = frames[method.instructions.indexOf(min)];
                    if (frame == null || frame.getStackSize() != 2) return false;
                    var a = single(frame.getStack(0));
                    var b = single(frame.getStack(1));
                    if (!(variable(a, FLOAD, input) && constant(b) || variable(b, FLOAD, input) && constant(a)))
                        return false;
                    found = true;
                }
            }
            return found;
        } catch (AnalyzerException unsupported) {
            return false;
        }
    }
}
