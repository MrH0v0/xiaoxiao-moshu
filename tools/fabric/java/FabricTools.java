import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import net.fabricmc.mappingio.MappingReader;
import net.fabricmc.mappingio.MappingWriter;
import net.fabricmc.mappingio.adapter.MappingNsCompleter;
import net.fabricmc.mappingio.adapter.MappingNsRenamer;
import net.fabricmc.mappingio.adapter.MappingSourceNsSwitch;
import net.fabricmc.mappingio.format.MappingFormat;
import net.fabricmc.mappingio.tree.MemoryMappingTree;
import net.fabricmc.tinyremapper.TinyRemapper;
import net.fabricmc.tinyremapper.TinyUtils;
import net.fabricmc.tinyremapper.extension.mixin.MixinExtension;
import org.objectweb.asm.*;

/** Build-time only. The game, mappings and remapper are never bundled with the mod. */
public final class FabricTools {
    public static void main(String[] args) throws IOException {
        Path input = Path.of(args[1]), output = Path.of(args[2]), mapping = Path.of(args[3]);
        switch (args[0]) {
            case "names" -> names(input, output, mapping);
            case "widen" -> widen(input, output, mapping);
            case "remap" -> remap(input, output, mapping, args[4], args[5],
                    Arrays.stream(args, 6, args.length).map(Path::of).toArray(Path[]::new));
            default -> throw new IllegalArgumentException(args[0]);
        }
    }

    // Join the two mapping sets by the obfuscated owner, name and descriptor.
    private static void names(Path input, Path output, Path mojang) throws IOException {
        var result = new MemoryMappingTree();
        MappingReader.read(input, result);
        var namespaces = new MappingNsRenamer(result, Map.of("source", "named", "target", "official"));
        MappingReader.read(mojang, MappingFormat.PROGUARD_FILE, new MappingSourceNsSwitch(namespaces, "target"));
        try (var writer = MappingWriter.create(output, MappingFormat.TINY_2_FILE)) {
            result.accept(new MappingNsCompleter(writer,
                    Map.of("named", "official", "intermediary", "official"), true));
        }
    }

    private static void remap(Path input, Path output, Path mapping, String from, String to,
                              Path[] classpath) throws IOException {
        var builder = TinyRemapper.newRemapper()
                .withMappings(TinyUtils.createTinyMappingProvider(mapping, from, to))
                .threads(3).renameInvalidLocals(true).rebuildSourceFilenames(true);
        if (from.equals("named")) builder.extension(new MixinExtension());
        else builder.ignoreConflicts(true); // upstream bridge methods in the game and Fabric APIs
        var remapper = builder.build();
        try (var out = archive(output)) {
            if (classpath.length > 0) remapper.readClassPath(classpath);
            remapper.readInputs(input);
            remapper.apply((name, bytes) -> {
                synchronized (out) {
                    try {
                        write(out, name, bytes);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                }
            });
        } finally {
            remapper.finish();
        }
    }

    private static ZipOutputStream archive(Path output) throws IOException {
        var out = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(output)));
        out.setLevel(1);
        return out;
    }

    private static void write(ZipOutputStream out, String name, byte[] bytes) throws IOException {
        var entry = new ZipEntry(name + ".class");
        entry.setTime(0);
        out.putNextEntry(entry);
        out.write(bytes);
        out.closeEntry();
    }

    // Compile against only the members the loader will widen from the packaged file.
    private static void widen(Path input, Path output, Path access) throws IOException {
        Set<String> types = new HashSet<>(), classes = new HashSet<>(), members = new HashSet<>();
        for (String line : Files.readAllLines(access)) {
            if (line.startsWith("accessWidener ")) continue;
            if (!line.startsWith("accessible ")) throw new IllegalArgumentException(line);
            String[] row = line.split(" ");
            types.add(row[2]);
            types.add(row[2].split("\\$")[0]);
            if (row[1].equals("class")) classes.add(row[2]);
            else members.add(row[2] + " " + row[3] + row[4]);
        }
        try (var zip = new ZipFile(input.toFile()); var out = archive(output)) {
            for (String owner : types) {
                var reader = new ClassReader(zip.getInputStream(zip.getEntry(owner + ".class")));
                var writer = new ClassWriter(0);
                reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
                    int open(int flags) {
                        return (flags & ~(Opcodes.ACC_PROTECTED | Opcodes.ACC_PRIVATE)) | Opcodes.ACC_PUBLIC;
                    }
                    @Override public void visit(int version, int flags, String name, String signature,
                                                String parent, String[] interfaces) {
                        super.visit(version, classes.contains(name) ? open(flags) : flags, name, signature, parent, interfaces);
                    }
                    @Override public void visitInnerClass(String name, String outer, String inner, int flags) {
                        super.visitInnerClass(name, outer, inner, classes.contains(name) ? open(flags) : flags);
                    }
                    @Override public FieldVisitor visitField(int flags, String name, String desc, String sig, Object value) {
                        return super.visitField(members.remove(owner + " " + name + desc) ? open(flags) : flags,
                                name, desc, sig, value);
                    }
                    @Override public MethodVisitor visitMethod(int flags, String name, String desc, String sig, String[] ex) {
                        return super.visitMethod(members.remove(owner + " " + name + desc) ? open(flags) : flags,
                                name, desc, sig, ex);
                    }
                }, 0);
                write(out, owner, writer.toByteArray());
            }
        }
        if (!members.isEmpty()) throw new IllegalStateException("Missing members " + members);
    }
}
