#version 150
in vec3 Position;
in vec4 Color;
in vec2 UV0;
uniform mat4 WorldToClip;
uniform vec3 Origin;
uniform int Wet;
uniform float Plane;
out vec2 uv;
out vec3 tint;
out vec3 local;

void main() {
    local = Position;
    uv = UV0;
    tint = Color.rgb;
    vec3 p = Position;
    if (Wet == 1) p.y = 2.0*Plane-p.y;
    gl_Position = WorldToClip*vec4(Origin+p,1.0);
}
