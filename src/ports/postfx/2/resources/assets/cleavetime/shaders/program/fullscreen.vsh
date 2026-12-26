#version 150

uniform mat4 ProjMat;
uniform vec2 OutSize;
out vec2 texCoord;

void main() {
    texCoord = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
    vec4 position = ProjMat * vec4(texCoord * OutSize, 0.0, 1.0);
    gl_Position = vec4(position.xy, 0.2, 1.0);
}
