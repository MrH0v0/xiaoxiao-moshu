#version 150

in vec3 Position;
in vec2 UV0;
in vec4 Color;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec2 flow;
out vec4 pigment;
out vec3 fromEye;

void main() {
    flow = UV0;
    pigment = Color;
    fromEye = Position;
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
}
