#version 150

in vec3 Position;
in vec2 UV0;
in vec4 Color;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec2 seam;
out float strength;
out float openSky;
out vec4 otherBank;

void main() {
    seam = UV0;
    strength = Color.a;
    openSky = 1.0 - Color.r;
    vec3 mirror = Position - vec3(0.0, 1.76 * UV0.x, 0.0);
    otherBank = ProjMat * ModelViewMat * vec4(mirror, 1.0);
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
}
