package dev.cleavetime.caps;

import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.tree.*;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.objectweb.asm.Opcodes.*;

/** Use FML's class and subscriber index without initializing game classes. */
final class CapTargets {
    private CapTargets() {}
    static final String PRE = "net/neoforged/neoforge/event/entity/living/LivingDamageEvent$Pre";
    static final String INCOMING = "net/neoforged/neoforge/event/entity/living/LivingIncomingDamageEvent";

    static Set<String> discover() {
        var classes = new HashSet<String>();
        Map<String, String> parents = new HashMap<>();
        for (var info : LoadingModList.get().getModFiles()) {
            var scan = info.getFile().getScanResult();
            for (var c : scan.getClasses()) {
                if (c.parent() != null && external(c.clazz().getInternalName()))
                    parents.put(c.clazz().getInternalName(), c.parent().getInternalName());
            }
            for (var a : scan.getAnnotations()) {
                if (external(a.clazz().getInternalName()) && eventHandler(a.memberName())
                        && a.annotationType().getInternalName().equals("net/neoforged/bus/api/SubscribeEvent"))
                    classes.add(a.clazz().getClassName());
            }
        }
        for (var entry : parents.entrySet()) {
            String base = entry.getValue();
            for (int depth = 0; depth < 64 && parents.containsKey(base); depth++) base = parents.get(base);
            if (base.startsWith("net/minecraft/world/entity/"))
                classes.add(entry.getKey().replace('/', '.'));
        }
        return classes;
    }

    private static boolean external(String owner) {
        return !owner.startsWith("net/minecraft/") && !owner.startsWith("net/neoforged/");
    }

    private static boolean eventHandler(String signature) {
        return signature.endsWith("(L" + PRE + ";)V") || signature.endsWith("(L" + INCOMING + ";)V");
    }

    static void apply(ClassNode owner) {
        for (var method : owner.methods) {
            if (eventHandler(method.desc)) EventCaps.patch(owner.name, method);
            else if ((method.access & ACC_STATIC) == 0) WindowCaps.MOJANG.patch(method);
        }
    }
}
