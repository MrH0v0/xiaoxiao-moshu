package dev.cleavetime.caps;

import java.util.HashSet;
import java.util.Set;
import net.neoforged.neoforgespi.transformation.*;
import org.objectweb.asm.tree.ClassNode;

/** FML 10 uses a class processor instead of ModLauncher. */
public final class CapProcessor extends SimpleClassProcessor implements ClassProcessorProvider {
    private final Set<Target> classes = new HashSet<>();

    @Override public void createProcessors(Context context, Collector collector) {
        for (String name : CapTargets.discover()) classes.add(new Target(name));
        if (!classes.isEmpty()) collector.add(this);
    }

    @Override public Set<Target> targets() { return classes; }
    @Override public ProcessorName name() { return new ProcessorName("cleavetime", "damage_caps"); }
    @Override public void transform(ClassNode owner, SimpleTransformationContext context) {
        CapTargets.apply(owner);
    }
}
