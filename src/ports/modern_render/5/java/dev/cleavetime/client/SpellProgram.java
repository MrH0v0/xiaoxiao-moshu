package dev.cleavetime.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.cleavetime.CleaveTime;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Matrix4f;
import org.lwjgl.opengl.*;

/** Runs the mod's GLSL 150 effects on the OpenGL backend introduced in 1.21.5. */
final class SpellProgram implements AutoCloseable {
    private final int program;
    private final Map<String, Value> uniforms = new LinkedHashMap<>();
    private final Map<String, Integer> samplers = new LinkedHashMap<>();
    private final int[] saved = new int[16];
    private int oldProgram = -1, oldUnit;
    final Value COLOR_MODULATOR;

    private static String read(ResourceManager resources, String path) throws IOException {
        try (var stream = resources.getResourceOrThrow(CleaveTime.id("shaders/" + path)).open()) {
            return new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
    }

    SpellProgram(ResourceManager resources, String path) throws IOException {
        this(resources, path, JsonParser.parseString(read(resources, path + ".json")).getAsJsonObject());
    }

    private SpellProgram(ResourceManager resources, String path, JsonObject config) throws IOException {
        this(path, read(resources, config.get("vertex").getAsString().split(":")[1] + ".vsh"),
                   read(resources, config.get("fragment").getAsString().split(":")[1] + ".fsh"));
        for (var entry : config.getAsJsonArray("samplers")) samplers.put(entry.getAsJsonObject().get("name").getAsString(), -1);
        for (var entry : config.getAsJsonArray("uniforms")) {
            var u = entry.getAsJsonObject();
            var value = getUniform(u.get("name").getAsString());
            var values = u.getAsJsonArray("values");
            float[] numbers = new float[u.get("count").getAsInt()];
            for (int i = 0; i < numbers.length; i++) numbers[i] = values.get(i % values.size()).getAsFloat();
            value.matrix = u.get("type").getAsString().equals("matrix4x4");
            if (u.get("type").getAsString().equals("int")) value.set((int)numbers[0]);
            else value.set(numbers);
        }
    }

    static SpellProgram simple(String name) {
        boolean tex = name.equals("textured");
        var shader = new SpellProgram(name, """
                #version 150
                in vec3 Position;
                in vec4 Color;
                in vec2 UV0;
                uniform mat4 ModelViewMat, ProjMat;
                out vec4 ink;
                out vec2 uv;
                void main() { gl_Position=ProjMat*ModelViewMat*vec4(Position,1); ink=Color; uv=UV0; }
                """, """
                #version 150
                uniform vec4 ColorModulator;
                uniform sampler2D Sampler0;
                in vec4 ink;
                in vec2 uv;
                out vec4 fragColor;
                void main() { fragColor=ink*ColorModulator""" + (tex ? "*texture(Sampler0,uv)" : "") + "; }");
        if (tex) shader.samplers.put("Sampler0", -1);
        return shader;
    }

    private SpellProgram(String name, String vertex, String fragment) {
        program = GL20.glCreateProgram();
        try {
            attach(name, GL20.GL_VERTEX_SHADER, vertex);
            attach(name, GL20.GL_FRAGMENT_SHADER, fragment);
            String[] names = {"Position", "Color", "UV0", "UV1", "UV2", "Normal"};
            for (int i = 0; i < names.length; i++) GL20.glBindAttribLocation(program, i, names[i]);
            GL20.glLinkProgram(program);
            if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == 0)
                throw new IllegalStateException(name + " " + GL20.glGetProgramInfoLog(program));
        } catch (RuntimeException ex) {
            close();
            throw ex;
        }
        COLOR_MODULATOR = getUniform("ColorModulator");
        COLOR_MODULATOR.set(1f, 1f, 1f, 1f);
    }

    private void attach(String name, int type, String source) {
        int id = GL20.glCreateShader(type);
        try {
            GL20.glShaderSource(id, source);
            GL20.glCompileShader(id);
            if (GL20.glGetShaderi(id, GL20.GL_COMPILE_STATUS) == 0)
                throw new IllegalStateException(name + " " + GL20.glGetShaderInfoLog(id));
            GL20.glAttachShader(program, id);
        } finally {
            GL20.glDeleteShader(id);
        }
    }

    Value getUniform(String name) {
        return uniforms.computeIfAbsent(name, n -> new Value(GL20.glGetUniformLocation(program, n)));
    }

    void setDefaultUniforms(VertexFormat.Mode mode, Matrix4f view, Matrix4f projection, Window window) {
        getUniform("ModelViewMat").set(view);
        getUniform("ProjMat").set(projection);
        getUniform("ScreenSize").set((float)window.getWidth(), (float)window.getHeight());
    }

    void bindSampler(String name, int texture) { samplers.put(name, texture); }

    void apply() {
        boolean first = oldProgram == -1;
        if (first) {
            oldProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
            oldUnit = GlStateManager._getActiveTexture();
        }
        GlStateManager._glUseProgram(program);
        int i = 0;
        for (var sampler : samplers.entrySet()) {
            GlStateManager._activeTexture(GL13.GL_TEXTURE0 + i);
            if (first) saved[i] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            int id = sampler.getValue();
            GlStateManager._bindTexture(id < 0 ? SpellGL.getShaderTexture(i) : id);
            getUniform(sampler.getKey()).set(i++);
        }
        GlStateManager._activeTexture(oldUnit);
        uniforms.values().forEach(Value::upload);
    }

    void clear() {
        if (oldProgram == -1) return;
        for (int i = 0; i < samplers.size(); i++) {
            GlStateManager._activeTexture(GL13.GL_TEXTURE0 + i);
            GlStateManager._bindTexture(saved[i]);
        }
        GlStateManager._activeTexture(oldUnit);
        GlStateManager._glUseProgram(oldProgram);
        oldProgram = -1;
    }

    public void close() { GL20.glDeleteProgram(program); }

    static final class Value {
        private final int location;
        private boolean matrix, integer;
        private int number;
        private float[] values;
        Value(int location) { this.location = location; }
        void set(int n) { integer = true; number = n; }
        void set(float... data) { integer = false; values = data; }
        void set(Matrix4f m) { matrix = true; set(m.get(new float[16])); }
        private void upload() {
            if (location < 0) return;
            if (integer) GL20.glUniform1i(location, number);
            else if (values == null) return;
            else if (matrix) GL20.glUniformMatrix4fv(location, false, values);
            else switch (values.length) {
                case 2 -> GL20.glUniform2fv(location, values);
                case 3 -> GL20.glUniform3fv(location, values);
                case 4 -> GL20.glUniform4fv(location, values);
                default -> GL20.glUniform1fv(location, values);
            }
        }
    }
}
