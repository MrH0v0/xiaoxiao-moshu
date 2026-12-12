#version 150
in vec3 Position;
uniform mat4 WorldToClip;
uniform vec3 Center, Across, Up;
uniform vec4 Pass;
out vec2 p;
flat out vec4 rock;

float rand(float n) { return fract(sin(n*67.149)*13854.618); }

// Three visible cube faces and a short incandescent wake for each piece of airborne material.
void fragment() {
    int face=gl_InstanceID%4;
    float id=float(gl_InstanceID/4);
    p=vec2(gl_VertexID==0 || gl_VertexID==3 ? -1. : 1.,gl_VertexID<2 ? -1. : 1.);
    float angle=2.3999632*id+.32*rand(id);
    float launch=.10+.59*rand(id+1.8);
    float t=max(0.,Pass.y-length(Across)*launch/Pass.z);
    vec3 outwards=vec3(cos(angle),0.,sin(angle));
    // Some incandescent chips are caught by the updraft and fall back after the heavy blocks.
    bool cinder=rand(id+6.3)<.40;
    float spin=id*.53+t*(.10+.18*rand(id+.8));
    vec3 velocity=outwards*(.88+2.55*rand(id+.7))+vec3(0.,.70+1.51*rand(id+3.4),0.);
    if(cinder) velocity=outwards*(.04+.31*rand(id+.7))+vec3(0.,.62+.78*rand(id+3.4),0.);
    vec3 pos=Center+length(Across)*launch*outwards+t*velocity;
    float fall=cinder?.0095:.042;
    pos.y+=.65-fall*t*t;
    float size=.036+.52*pow(rand(id+6.3),3.1);
    if(cinder) {
        pos.xz+=vec2(-outwards.z,outwards.x)*sin(spin*.38)*min(4.,t*.14);
        size=.037+.085*rand(id+3.12);
    }
    float opacity=smoothstep(.0,1.6,t)*smoothstep(-3.,1.,pos.y-Center.y)*smoothstep(2.,9.,length(pos));
    if(opacity<.003){gl_Position=vec4(2.,2.,2.,1.);return;}
    float heat=(1.-smoothstep(15.,48.,t))*(.48+.52*rand(id+.4));
    if(cinder) heat=1.-smoothstep(62.,146.,t);
    if(face==3) {
        vec3 v=velocity-vec3(0.,2.*fall*t,0.);
        vec3 side=normalize(cross(pos,v));
        pos+=side*p.x*size*.61-(1.-p.y)*v*(.48+size);
        rock=vec4(0.,opacity,heat,1.);
    } else {
        vec3 x=normalize(vec3(sin(spin),.37,cos(spin)));
        vec3 y=normalize(cross(x,vec3(.42,.85*cos(spin),.75*sin(spin))));
        mat3 basis=mat3(x,y,cross(x,y));
        vec3 n=basis[face];
        n*=sign(dot(n,-pos));
        float lambert=max(0.,dot(n,normalize(Center+vec3(0.,17.,0.)-pos)));
        rock=vec4(cinder?1.85:lambert,opacity,heat,0.);
        pos+=size*(n+p.x*basis[(face+1)%3]+p.y*basis[(face+2)%3]);
    }
    gl_Position=WorldToClip*vec4(pos,1.);
}

void main() {
    rock=vec4(0.);
    if(Pass.x==14.) { fragment(); return; }
    p=Position.xy;
    // Widen the distant end of the channel while keeping its origin on the gem.
    if(Pass.x==16.) p.x*=mix(1.,Pass.z,.5+.5*p.y);
    vec3 xyz=Center+Across*p.x+Up*p.y;
    gl_Position=(Pass.x==9. || Pass.x==10. || Pass.x==13. || Pass.x==15.)?vec4(p,0.,1.):WorldToClip*vec4(xyz,1.);
}
