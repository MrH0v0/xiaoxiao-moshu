#version 150
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform sampler2D Sampler3;
in vec2 uv;
out vec4 fragColor;

void main() {
    vec4 road = texture(Sampler2,uv);
    if (road.a < .012) discard;
    vec4 world = texture(Sampler0,uv);
    fragColor = vec4(mix(world.rgb,road.rgb,road.a),world.a);
    // The subsequent vanilla entity pass sees the sliding support in front of or behind the walker.
    gl_FragDepth = road.a > .55 ? texture(Sampler3,uv).r : texture(Sampler1,uv).r;
}
