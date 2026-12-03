#version 150
in vec3 Position;
out vec2 screen;
void main(){ screen=Position.xy;gl_Position=vec4(screen,0,1); }
