#version 150
uniform sampler2D Sampler0;
uniform float Plane;
uniform int Wet;
uniform float Lit;
uniform float Clock;
in vec2 uv;
in vec3 tint;
in vec3 local;
out vec4 fragColor;

void main() {
    if (Wet == 1 && local.y < Plane) discard;
    vec4 texel = texture(Sampler0,uv);
    if (texel.a < .12) discard;
    vec3 c = texel.rgb*tint;
    float dist = length(local-.5);
    float light = Lit*exp(-1.24*dist);
    float luma = dot(c,vec3(.22,.68,.10));
    vec3 silver = vec3(.19,.50,.65) + vec3(.70,.54,.38)*luma;
    vec3 memory = mix(c,silver,Wet == 1 ? .43 : .69);
    memory += (vec3(.94,.46,.09)+texel.rgb*.54)*light;
    if (Wet == 0) {
        // The thin moving edge stays on the old masonry as the camera turns.
        float sweep = abs(fract((local.y+.115*local.x)*.21+Clock/60.0)-.5);
        float thread = 1.0-smoothstep(.004,.014+fwidth(local.y)*.21,sweep);
        memory += vec3(.50,.28,.045)*(thread+.34*exp(-sweep*15.0));
    }
    float falloff = Wet == 1 ? 1.0-smoothstep(12.0,17.0,dist) : 1.0;
    if (falloff <= .003) discard;
    fragColor = vec4(memory,falloff);
}
