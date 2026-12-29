package dev.cleavetime.caps;

import cpw.mods.modlauncher.api.ITransformer;
import cpw.mods.modlauncher.api.ITransformerVotingContext;
import cpw.mods.modlauncher.api.TargetType;
import cpw.mods.modlauncher.api.TransformerVoteResult;
import net.neoforged.neoforgespi.coremod.ICoreMod;
import org.objectweb.asm.tree.ClassNode;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** FML 4–9. */
public final class CapTransformer implements ICoreMod, ITransformer<ClassNode> {
    private final Set<Target<ClassNode>> classes = new HashSet<>();

    @Override public Iterable<? extends ITransformer<?>> getTransformers() {
        for (String name : CapTargets.discover()) classes.add(Target.targetClass(name));
        return classes.isEmpty() ? List.of() : List.of(this);
    }

    @Override public Set<Target<ClassNode>> targets() { return classes; }
    @Override public TargetType<ClassNode> getTargetType() { return TargetType.CLASS; }
    @Override public TransformerVoteResult castVote(ITransformerVotingContext context) { return TransformerVoteResult.YES; }

    @Override public ClassNode transform(ClassNode owner, ITransformerVotingContext context) {
        CapTargets.apply(owner);
        return owner;
    }
}
