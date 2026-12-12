#version 150
in vec3 Position;
uniform mat4 WorldToClip;
uniform vec3 Origin;
uniform int Wet;
out vec2 lake;

void main() {
    lake = Position.xz;
    gl_Position = Wet == 1 ? WorldToClip*vec4(Origin+Position,1.0) : vec4(Position,1.0);
}
