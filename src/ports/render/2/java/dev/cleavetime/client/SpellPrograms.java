package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.VertexFormat;
import dev.cleavetime.CleaveTime;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.renderer.CompiledShaderProgram;
import net.minecraft.client.renderer.ShaderDefines;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.client.renderer.ShaderProgram;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

/** 1.21.2 registers program keys once. Compiled programs belong to the current resource reload. */
public final class SpellPrograms {
    private static final Map<ShaderProgram, Consumer<CompiledShaderProgram>> bindings = new LinkedHashMap<>();

    static ShaderProgram key(String name, VertexFormat format) {
        return new ShaderProgram(CleaveTime.id("core/" + name), format, ShaderDefines.EMPTY);
    }

    static void register(RegisterShadersEvent event, String name, VertexFormat format,
                         Consumer<CompiledShaderProgram> bind) throws IOException {
        ShaderProgram key = key(name, format);
        if (bindings.putIfAbsent(key, bind) != null) throw new IOException("Duplicate spell program " + name);
        event.registerShader(key);
    }

    public static void reload(ShaderManager manager) {
        bindings.forEach((key, bind) -> bind.accept(java.util.Objects.requireNonNull(
                manager.getProgram(key), () -> "Missing spell program " + key.configId())));
    }
}
