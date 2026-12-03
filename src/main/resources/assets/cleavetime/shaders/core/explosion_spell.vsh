#version 150
in vec3 Position;
uniform mat4 WorldToClip;
uniform vec3 Center, Across, Up;
uniform vec4 Pass;
out vec2 p;
void main() {
    p=Position.xy;
    vec3 xyz=Center+Across*p.x+Up*p.y;
    gl_Position=(Pass.x==9. || Pass.x==10. || Pass.x==13.)?vec4(p,0.,1.):WorldToClip*vec4(xyz,1.);
}
