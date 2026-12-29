package dev.cleavetime.caps;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.MappingResolver;
import net.fabricmc.loader.impl.launch.FabricLauncherBase;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import static org.objectweb.asm.Opcodes.*;

/** Discover rolling limits without initializing foreign classes or depending on a boss registry. */
public final class CapPlugin implements IMixinConfigPlugin {
    private static final Logger LOG = LoggerFactory.getLogger("cleavetime/combat");
    private static final String MARKER = "SpellWindowTargets";
    private static final String NS = "intermediary";
    private static final String SOURCE = "net.minecraft.class_1282";
    private static final String ENTITY = "net.minecraft.class_1297";
    private static final String DAMAGE = "Lnet/minecraft/class_1282;F)";
    private String mixinPackage;
    private WindowCaps names;
    private String actuallyHurt;

    @Override public void onLoad(String mixinPackage) {
        this.mixinPackage = mixinPackage;
        MappingResolver m = FabricLoader.getInstance().getMappingResolver();
        String payment = m.mapMethodName(NS, "net.minecraft.class_1309", "method_6074", "(" + DAMAGE + "V");
        actuallyHurt = payment.equals("method_6074")
                ? m.mapMethodName(NS, "net.minecraft.class_1309", "method_6074", "(Lnet/minecraft/class_3218;" + DAMAGE + "V")
                : payment;
        names = new WindowCaps(m.mapClassName(NS, SOURCE).replace('.', '/'),
                m.mapClassName(NS, "net.minecraft.class_3218").replace('.', '/'),
                m.mapClassName(NS, "net.minecraft.class_6862").replace('.', '/'),
                m.mapMethodName(NS, SOURCE, "method_48789", "(Lnet/minecraft/class_6862;)Z"),
                m.mapMethodName(NS, ENTITY, "method_5643", "(" + DAMAGE + "Z"),
                m.mapMethodName(NS, ENTITY, "method_64397", "(Lnet/minecraft/class_3218;" + DAMAGE + "Z"),
                m.mapMethodName(NS, "net.minecraft.class_1309", "method_6036", "(" + DAMAGE + "F"));
    }

    @Override public List<String> getMixins() {
        Set<String> targets = new TreeSet<>();
        for (var mod : FabricLoader.getInstance().getAllMods()) {
            if (mod.getMetadata().getType().equals("builtin")) continue;
            for (Path root : mod.getRootPaths()) {
                try (var files = Files.find(root, Integer.MAX_VALUE, (file, attrs) ->
                        attrs.isRegularFile() && file.toString().endsWith(".class"))) {
                    files.forEach(file -> inspect(file, targets));
                } catch (IOException | UncheckedIOException ex) {
                    LOG.warn("Cannot inspect damage limits in {}", mod.getMetadata().getId(), ex);
                }
            }
        }
        if (targets.isEmpty()) return List.of();
        try {
            marker(targets);
            return List.of(MARKER);
        } catch (IOException | RuntimeException | LinkageError unavailable) {
            LOG.warn("Fabric could not register rolling damage limits. Direct caps remain enabled.", unavailable);
            return List.of();
        }
    }

    private void inspect(Path file, Set<String> targets) {
        try (var input = Files.newInputStream(file)) {
            var reader = new ClassReader(input);
            String owner = reader.getClassName();
            if (owner.startsWith("net/minecraft/") || owner.startsWith("META-INF/")) return;
            reader.accept(new ClassVisitor(ASM9) {
                private boolean mixin;
                @Override public AnnotationVisitor visitAnnotation(String desc, boolean visible) {
                    if (desc.equals("Lorg/spongepowered/asm/mixin/Mixin;")) mixin = true;
                    return null;
                }
                @Override public MethodVisitor visitMethod(int access, String name, String desc, String signature,
                                                           String[] exceptions) {
                    if (mixin || !names.candidate(name, desc) || (access & (ACC_ABSTRACT | ACC_STATIC)) != 0)
                        return null;
                    return new MethodNode(ASM9, access, name, desc, signature, exceptions) {
                        @Override public void visitEnd() {
                            if (names.patch(this)) targets.add(owner.replace('/', '.'));
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        } catch (IOException | RuntimeException malformed) {
            LOG.debug("Skipping unsupported class {}", file, malformed);
        }
    }

    // Mixin's public plugin API accepts a list of mixin classes, not a list of targets.
    // Supply one empty @Pseudo mixin with only the verified class names. Restrict the
    // loader path to that marker. No foreign code or modified class is written to disk.
    private void marker(Set<String> targets) throws IOException {
        String name = mixinPackage + "." + MARKER;
        var writer = new ClassWriter(0);
        writer.visit(V21, ACC_ABSTRACT | ACC_SUPER, name.replace('.', '/'), null, "java/lang/Object", null);
        writer.visitAnnotation("Lorg/spongepowered/asm/mixin/Pseudo;", false).visitEnd();
        var mixin = writer.visitAnnotation("Lorg/spongepowered/asm/mixin/Mixin;", false);
        var list = mixin.visitArray("targets");
        for (String target : targets) list.visit(null, target);
        list.visitEnd();
        mixin.visit("remap", false);
        mixin.visitEnd();
        writer.visitEnd();
        Path root = Files.createTempDirectory("cleavetime-caps-");
        root.toFile().deleteOnExit();
        Path folder = root;
        for (String part : mixinPackage.split("\\.")) {
            folder = Files.createDirectory(folder.resolve(part));
            folder.toFile().deleteOnExit();
        }
        Path file = Files.write(folder.resolve(MARKER + ".class"), writer.toByteArray());
        file.toFile().deleteOnExit();
        FabricLauncherBase.getLauncher().addToClassPath(root, name);
    }

    @Override public void postApply(String targetName, ClassNode node, String mixin, IMixinInfo info) {
        if (mixin.equals(mixinPackage + "." + MARKER)) node.methods.forEach(names::patch);
        if (mixin.equals(mixinPackage + ".SpellHitMixin")) AmountCaps.apply(node, names, actuallyHurt);
    }

    @Override public void preApply(String t, ClassNode c, String mixin, IMixinInfo info) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public boolean shouldApplyMixin(String target, String mixin) { return true; }
    @Override public void acceptTargets(Set<String> mine, Set<String> others) {}
}
