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
    if(flow.x>1.5) {
        vec2 local=vec2(mod(flow.x,2.),flow.y);
        vec2 p=2.*local-1.;
        vec2 cell=flow*vec2(4.,3.);
        float roll=field(cell+1.12*field(cell*.61));
        float fold=field(2.25*cell+2.*roll);
        float edge=length(p)+.39*(roll-.5)+.17*(fold-.5);
        float density=(1.-smoothstep(.48,.88,edge))*(.44+.56*fold);
        float rim=exp(-17.*abs(edge-.69))*smoothstep(.19,.84,local.y);
        float opacity=pigment.a*(density+.27*rim)*smoothstep(.8,3.3,length(fromEye));
        if(opacity<.009) discard;
        result=vec4(pigment.rgb*(.51+.68*roll+.26*fold)+vec3(.48,.32,.14)*rim,opacity);
        return;
    }
    vec2 p=flow*2.-1.;
    float whorl=field(flow*4.+.7*field(flow*2.));
    float edge=length(p)+.22*(whorl-.5);
    float opacity=pigment.a*(1.-smoothstep(.16,.93,edge))*(.48+.52*whorl)
                                *smoothstep(.42,1.85,length(fromEye));
    if(opacity<.009) discard;
    result=vec4(pigment.rgb*(.78+.38*whorl),opacity);
}
