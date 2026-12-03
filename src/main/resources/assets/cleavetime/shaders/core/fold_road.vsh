#version 150
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;
uniform mat4 WorldToClip;
uniform sampler2D Sampler2;
uniform vec3 Origin;
uniform vec3 Axis;
uniform float Shift;
uniform float Period;
uniform float Strength;
out vec2 texCoord;
out vec4 lighting;
out vec3 moved;
out float sourceAlong;
out float destAlong;

void main() {
    sourceAlong = dot(Position,Axis);
    destAlong = sourceAlong + Shift;
    // A sleeper is compressed near the caster, then opens out as it travels down the mine.
    float stretch = -.057*Period*sin(6.2831853*destAlong/Period)*Strength;
    moved = Position + Axis*(Shift+stretch);
    gl_Position = WorldToClip*vec4(Origin+moved,1);
    texCoord = UV0;
    lighting = Color*texture(Sampler2,clamp(vec2(UV2)/256.0,vec2(.03125),vec2(.96875)));
}
