package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.VertexFormat;
import dev.cleavetime.CleaveTime;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;

/** Keep the mod's GLSL programs independent of the vanilla pipeline cache. */
final class SpellPrograms {
    private static final Map<String, Consumer<SpellProgram>> bindings = new LinkedHashMap<>();
    private static Map<String, SpellProgram> programs = Map.of();

    static synchronized void register(AddClientReloadListenersEvent event, String name, VertexFormat format,
                                      Consumer<SpellProgram> bind) throws IOException {
        if (bindings.isEmpty()) {
            event.addListener(CleaveTime.id("spell_programs"), (ResourceManagerReloadListener)SpellPrograms::reload);
        }
        if (bindings.putIfAbsent(name, bind) != null) throw new IOException("Duplicate program " + name);
    }

    static SpellProgram get(String name) {
        return java.util.Objects.requireNonNull(programs.get(name), name);
    }

    private static void reload(ResourceManager manager) {
        Map<String, SpellProgram> next = new LinkedHashMap<>();
        try {
            for (String name : bindings.keySet()) next.put(name, new SpellProgram(manager, "core/" + name));
            for (String name : new String[]{"flat", "textured"}) next.put(name, SpellProgram.simple(name));
            for (String name : new String[]{"impact", "ea_burst", "rewind"})
                next.put(name, new SpellProgram(manager, "program/" + name));
            bindings.forEach((name, bind) -> bind.accept(next.get(name)));
        } catch (IOException | RuntimeException ex) {
            next.values().forEach(SpellProgram::close);
            throw new IllegalStateException("Cannot load spell shaders", ex);
        }
        programs.values().forEach(SpellProgram::close);
        programs = next;
    }
}
