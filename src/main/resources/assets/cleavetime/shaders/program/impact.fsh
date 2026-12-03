#version 150

uniform sampler2D DiffuseSampler;
uniform vec2 OutSize;
uniform float Strength;
in vec2 texCoord;
out vec4 fragColor;

float luminance(vec3 color) {
    return dot(color, vec3(0.2126, 0.7152, 0.0722));
}

void main() {
    vec3 scene = texture(DiffuseSampler, texCoord).rgb;
    vec2 d = vec2(max(2.0, OutSize.y * 0.008)) / OutSize;
    // Group stone texels into masses while retaining the silhouette of the cut and timber.
    vec3 mass = scene * 0.28;
    mass += 0.12 * (texture(DiffuseSampler, texCoord + vec2(d.x, 0)).rgb
                  + texture(DiffuseSampler, texCoord - vec2(d.x, 0)).rgb
                  + texture(DiffuseSampler, texCoord + vec2(0, d.y)).rgb
                  + texture(DiffuseSampler, texCoord - vec2(0, d.y)).rgb);
    mass += 0.06 * (texture(DiffuseSampler, texCoord + d).rgb
                  + texture(DiffuseSampler, texCoord - d).rgb
                  + texture(DiffuseSampler, texCoord + vec2(d.x, -d.y)).rgb
                  + texture(DiffuseSampler, texCoord + vec2(-d.x, d.y)).rgb);
    float tone = luminance(mass) - 0.28 * max(mass.g - mass.r, 0.0);
    float ink = mix(0.06, 0.39, smoothstep(0.22, 0.47, tone));
    ink = mix(ink, 0.77, smoothstep(0.59, 0.70, tone));
    float sky = smoothstep(0.065, 0.22, scene.b - scene.r)
              * smoothstep(0.025, 0.13, scene.b - scene.g);
    ink = mix(ink, 0.82, sky);
    // Preserve the white edge and dark backing at the exact pixels occupied by the world blade.
    ink = mix(ink, 0.018, 1.0 - smoothstep(0.08, 0.18, luminance(scene)));
    ink = mix(ink, 1.0, smoothstep(0.78, 0.94, min(scene.r, min(scene.g, scene.b))));
    fragColor = vec4(mix(scene, vec3(ink), Strength), 1.0);
}
