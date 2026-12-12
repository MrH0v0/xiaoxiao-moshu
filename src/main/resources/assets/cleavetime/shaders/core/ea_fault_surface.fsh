#version 150
in vec2 flow;
in vec4 pigment;
in vec3 fromEye;
out vec4 result;

float hash(vec2 p) {
    vec3 n = fract(vec3(p.xyx) * vec3(.1031,.1030,.0973));
    n += dot(n,n.yzx+33.33);
    return fract((n.x+n.y)*n.z);
}
float field(vec2 p) {
    vec2 cell=floor(p), s=fract(p);
    s=s*s*(3.-2.*s);
    return mix(mix(hash(cell),hash(cell+vec2(1,0)),s.x),
               mix(hash(cell+vec2(0,1)),hash(cell+1.),s.x),s.y);
}
void main() {
    vec2 p=flow*2.-1.;
    float whorl=field(flow*4.+.7*field(flow*2.));
    float edge=length(p)+.22*(whorl-.5);
    float opacity=pigment.a*(1.-smoothstep(.16,.93,edge))*(.48+.52*whorl)
                                *smoothstep(.42,1.85,length(fromEye));
    if(opacity<.009) discard;
    result=vec4(pigment.rgb*(.78+.38*whorl),opacity);
}
